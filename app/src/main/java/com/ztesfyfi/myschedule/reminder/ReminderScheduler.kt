package com.ztesfyfi.myschedule.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ztesfyfi.myschedule.R
import com.ztesfyfi.myschedule.data.ReminderRepository
import com.ztesfyfi.myschedule.data.ReminderSettings
import com.ztesfyfi.myschedule.data.ShiftReminderConfig
import com.ztesfyfi.myschedule.data.ScheduleCalculator
import com.ztesfyfi.myschedule.data.ScheduleCodec
import com.ztesfyfi.myschedule.data.ScheduleData
import com.ztesfyfi.myschedule.data.reminderDataStore
import com.ztesfyfi.myschedule.data.scheduleDataStore
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

internal object ReminderTiming {
    fun triggerAt(eventAt: LocalDateTime, minutesBefore: Int, now: LocalDateTime): LocalDateTime? {
        if (!eventAt.isAfter(now)) return null
        val scheduled = eventAt.minusMinutes(minutesBefore.coerceIn(0, 1440).toLong())
        return if (scheduled.isAfter(now)) scheduled else now.plusSeconds(1)
    }
}

internal object ReminderEventTime {
    fun endAt(date: LocalDate, start: LocalTime, end: LocalTime): LocalDateTime {
        val value = date.atTime(end)
        return if (end.isAfter(start)) value else value.plusDays(1)
    }
}

object ReminderScheduler {
    private const val UNIQUE_WORK = "myschedule_upcoming_shift_reminder"
    private const val LEGACY_UNIQUE_WORK = "myschedule_daily_shift_reminder"
    private val FIRED_KEY = stringPreferencesKey("fired_reminders_v2")

    private data class ReminderPlan(
        val date: LocalDate,
        val shiftId: String,
        val eventType: String,
        val minutesBefore: Int,
        val triggerAt: LocalDateTime
    )

    suspend fun scheduleNext(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(LEGACY_UNIQUE_WORK)
        enqueueNext(context, ExistingWorkPolicy.REPLACE)
    }

    private suspend fun enqueueNext(context: Context, policy: ExistingWorkPolicy) {
        val plan = runCatching { findNextPlan(context) }.getOrNull()
        if (plan == null) {
            cancel(context)
            return
        }
        val delay = Duration.between(LocalDateTime.now(), plan.triggerAt).toMillis().coerceAtLeast(1_000)
        val request = OneTimeWorkRequestBuilder<ShiftReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(Data.Builder()
                .putString("shift_date", plan.date.toString())
                .putString("shift_id", plan.shiftId)
                .putString("event_type", plan.eventType)
                .putInt("minutes_before", plan.minutesBefore)
                .build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_WORK, policy, request)
    }

    private suspend fun findNextPlan(context: Context): ReminderPlan? {
        val settings = readReminderSettings(context)
        val schedule = readSchedule(context) ?: return null
        val fired = readFiredReminders(context)
        val now = LocalDateTime.now()
        var best: ReminderPlan? = null

        for (offset in 0L..3650L) {
            val date = LocalDate.now().plusDays(offset)
            val shiftId = ScheduleCalculator.shiftFor(schedule, date)
            val shift = schedule.shiftById(shiftId) ?: continue
            val config = settings.forShift(shiftId)
            val start = shift.startTime ?: continue
            val end = shift.endTime ?: continue

            if (config.startEnabled) {
                val eventAt = date.atTime(start)
                config.startMinutesBefore.forEach { minutes ->
                    if (reminderKey(date, shiftId, "start", minutes) in fired) return@forEach
                    val trigger = ReminderTiming.triggerAt(eventAt, minutes, now) ?: return@forEach
                    val candidate = ReminderPlan(date, shiftId, "start", minutes, trigger)
                    if (best == null || candidate.triggerAt.isBefore(best!!.triggerAt)) best = candidate
                }
            }
            if (config.endEnabled) {
                val eventAt = ReminderEventTime.endAt(date, start, end)
                config.endMinutesBefore.forEach { minutes ->
                    if (reminderKey(date, shiftId, "end", minutes) in fired) return@forEach
                    val trigger = ReminderTiming.triggerAt(eventAt, minutes, now) ?: return@forEach
                    val candidate = ReminderPlan(date, shiftId, "end", minutes, trigger)
                    if (best == null || candidate.triggerAt.isBefore(best!!.triggerAt)) best = candidate
                }
            }
        }
        return best
    }

    private fun reminderKey(date: LocalDate, shiftId: String, eventType: String, minutes: Int): String =
        "$date|$shiftId|$eventType|$minutes"

    private fun decodeFired(payload: String?): Set<String> = runCatching {
        val array = JSONArray(payload.orEmpty())
        (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }.toSet()
    }.getOrDefault(emptySet())

    private suspend fun readFiredReminders(context: Context): Set<String> {
        val cutoff = LocalDate.now().minusDays(2)
        val payload = context.reminderDataStore.data.first()[FIRED_KEY]
        return decodeFired(payload).filterTo(mutableSetOf()) { key ->
            val date = runCatching { LocalDate.parse(key.substringBefore("|")) }.getOrNull()
            date != null && !date.isBefore(cutoff)
        }
    }

    internal suspend fun markReminderFired(
        context: Context,
        dateText: String,
        shiftId: String,
        eventType: String,
        minutesBefore: Int
    ) {
        val key = "$dateText|$shiftId|$eventType|$minutesBefore"
        val cutoff = LocalDate.now().minusDays(2)
        context.reminderDataStore.edit { values ->
            val kept = decodeFired(values[FIRED_KEY]).filterTo(mutableSetOf()) { old ->
                val date = runCatching { LocalDate.parse(old.substringBefore("|")) }.getOrNull()
                date != null && !date.isBefore(cutoff)
            }
            kept.add(key)
            values[FIRED_KEY] = JSONArray(kept.sorted()).toString()
        }
    }

    private suspend fun readReminderSettings(context: Context): ReminderSettings {
        val values = context.reminderDataStore.data.first()
        val configs = runCatching {
            val root = JSONObject(values[stringPreferencesKey("shift_configs_v2")].orEmpty())
            buildMap {
                val keys = root.keys()
                while (keys.hasNext()) {
                    val id = keys.next()
                    val item = root.optJSONObject(id) ?: continue
                    fun ints(key: String): List<Int> = item.optJSONArray(key)?.let { array ->
                        (0 until array.length()).mapNotNull { i ->
                            array.optInt(i, Int.MIN_VALUE).takeIf { it in 0..1440 }
                        }
                    }.orEmpty()
                    put(id, ShiftReminderConfig(
                        startEnabled = item.optBoolean("startEnabled", false),
                        endEnabled = item.optBoolean("endEnabled", false),
                        startMinutesBefore = ints("startMinutesBefore"),
                        endMinutesBefore = ints("endMinutesBefore"),
                        soundEnabled = item.optBoolean("soundEnabled", true),
                        vibrationEnabled = item.optBoolean("vibrationEnabled", true)
                    ).normalized())
                }
            }
        }.getOrDefault(emptyMap())
        return ReminderSettings(
            byShift = configs,
            legacyEnabled = values[ReminderRepository.LEGACY_ENABLED_KEY] ?: false,
            legacyMinutesBefore = (values[ReminderRepository.LEGACY_MINUTES_KEY] ?: 30).coerceIn(0, 1440)
        )
    }

    private suspend fun readSchedule(context: Context): ScheduleData? {
        val payload = context.scheduleDataStore.data.first()[stringPreferencesKey("schedule_json")]
        return payload?.takeIf { it.isNotBlank() }?.let {
            runCatching { ScheduleCodec.decode(JSONObject(it)) }.getOrNull()
        }
    }

    internal suspend fun showReminder(
        context: Context,
        dateText: String,
        shiftId: String,
        eventType: String,
        minutesBefore: Int
    ) {
        val settings = readReminderSettings(context)
        val date = runCatching { LocalDate.parse(dateText) }.getOrNull() ?: return
        val schedule = readSchedule(context) ?: return
        if (ScheduleCalculator.shiftFor(schedule, date) != shiftId) return
        val shift = schedule.shiftById(shiftId) ?: return
        val config = settings.forShift(shiftId)
        val enabled = if (eventType == "start") {
            config.startEnabled && minutesBefore in config.startMinutesBefore
        } else {
            config.endEnabled && minutesBefore in config.endMinutesBefore
        }
        if (!enabled) return

        val start = shift.startTime ?: return
        val eventAt = if (eventType == "start") date.atTime(start)
            else ReminderEventTime.endAt(date, start, shift.endTime ?: return)
        val label = if (eventType == "start") "上班" else "下班"
        val lead = if (minutesBefore == 0) "到达${label}时间" else "${label}前 $minutesBefore 分钟"
        val channelId = "shift_reminders_${shiftId}_${if (config.soundEnabled) 1 else 0}_${if (config.vibrationEnabled) 1 else 0}"
        createChannel(context, channelId, config.soundEnabled, config.vibrationEnabled)
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("${shift.name}$label提醒")
            .setContentText("$lead：${eventAt.toLocalTime()}")
            .setStyle(NotificationCompat.BigTextStyle().bigText("${date} · ${shift.name} · $lead · ${eventAt.toLocalTime()}"))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        val permissionGranted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (permissionGranted) {
            val notificationId = listOf(dateText, shiftId, eventType, minutesBefore).joinToString("|").hashCode()
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }

    private fun createChannel(context: Context, id: String, soundEnabled: Boolean, vibrationEnabled: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(id, "排班提醒", NotificationManager.IMPORTANCE_DEFAULT)
            val audio = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build()
            channel.setSound(
                if (soundEnabled) RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) else null,
                audio
            )
            channel.enableVibration(vibrationEnabled)
            if (vibrationEnabled) channel.vibrationPattern = longArrayOf(0, 350, 180, 350)
            manager.createNotificationChannel(channel)
        }
    }

    suspend fun rescheduleIfEnabled(context: Context) {
        // Per-shift rules determine whether any reminder is actually eligible.
        scheduleNext(context)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK)
        WorkManager.getInstance(context).cancelUniqueWork(LEGACY_UNIQUE_WORK)
    }

    internal suspend fun scheduleAfterWorker(context: Context) {
        enqueueNext(context, ExistingWorkPolicy.APPEND_OR_REPLACE)
    }
}

class ShiftReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val date = inputData.getString("shift_date") ?: return Result.failure()
        val shiftId = inputData.getString("shift_id") ?: return Result.failure()
        val eventType = inputData.getString("event_type") ?: return Result.failure()
        val minutes = inputData.getInt("minutes_before", -1)
        ReminderScheduler.markReminderFired(applicationContext, date, shiftId, eventType, minutes)
        ReminderScheduler.showReminder(applicationContext, date, shiftId, eventType, minutes)
        ReminderScheduler.scheduleAfterWorker(applicationContext)
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }
}
