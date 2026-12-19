package com.ztesfyfi.myschedule.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ztesfyfi.myschedule.R
import com.ztesfyfi.myschedule.data.ReminderRepository
import com.ztesfyfi.myschedule.data.ScheduleCalculator
import com.ztesfyfi.myschedule.data.ScheduleCodec
import com.ztesfyfi.myschedule.data.scheduleDataStore
import com.ztesfyfi.myschedule.data.reminderDataStore
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import org.json.JSONObject

internal object ReminderTiming {
    fun triggerAt(startAt: LocalDateTime, minutesBefore: Int, now: LocalDateTime): LocalDateTime? {
        if (!startAt.isAfter(now)) return null
        val scheduled = startAt.minusMinutes(minutesBefore.coerceIn(0, 1440).toLong())
        return if (scheduled.isAfter(now)) scheduled else now.plusSeconds(1)
    }
}

object ReminderScheduler {
    private const val UNIQUE_WORK = "myschedule_upcoming_shift_reminder"
    private const val LEGACY_UNIQUE_WORK = "myschedule_daily_shift_reminder"
    private const val CHANNEL_ID = "shift_reminders"
    private const val INPUT_DATE = "shift_date"

    private data class ReminderPlan(val date: LocalDate, val startAt: LocalDateTime, val triggerAt: LocalDateTime)

    /** Schedule the next actual shift start, not a recurring wall-clock time. */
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
            .setInputData(Data.Builder().putString(INPUT_DATE, plan.date.toString()).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_WORK, policy, request)
    }

    private suspend fun findNextPlan(context: Context): ReminderPlan? {
        val reminderPrefs = context.reminderDataStore.data.first()
        if (reminderPrefs[ReminderRepository.ENABLED] != true) return null
        val minutesBefore = (reminderPrefs[ReminderRepository.MINUTES_BEFORE] ?: 30).coerceIn(0, 1440)
        val schedulePrefs = context.scheduleDataStore.data.first()
        val payload = schedulePrefs[stringPreferencesKey("schedule_json")]
        if (payload.isNullOrBlank()) return null
        val schedule = runCatching { ScheduleCodec.decode(JSONObject(payload)) }.getOrNull()
            ?: return null

        val now = LocalDateTime.now()
        for (offset in 0L..3650L) {
            val date = LocalDate.now().plusDays(offset)
            val shiftId = ScheduleCalculator.shiftFor(schedule, date)
            val shift = schedule.shiftById(shiftId) ?: continue
            val start = runCatching { shift.startTime }.getOrNull() ?: continue
            val startAt = date.atTime(start)
            if (!startAt.isAfter(now)) continue
            val triggerAt = ReminderTiming.triggerAt(startAt, minutesBefore, now) ?: continue
            return ReminderPlan(date, startAt, triggerAt)
        }
        return null
    }

    suspend fun rescheduleIfEnabled(context: Context) {
        val enabled = context.reminderDataStore.data.first()[ReminderRepository.ENABLED] == true
        if (enabled) scheduleNext(context) else cancel(context)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK)
        WorkManager.getInstance(context).cancelUniqueWork(LEGACY_UNIQUE_WORK)
    }

    internal suspend fun showUpcomingShift(context: Context, dateText: String) {
        val settings = context.reminderDataStore.data.first()
        if (settings[ReminderRepository.ENABLED] != true) return
        val date = runCatching { LocalDate.parse(dateText) }.getOrNull() ?: return
        val schedulePrefs = context.scheduleDataStore.data.first()
        val payload = schedulePrefs[stringPreferencesKey("schedule_json")]
        val schedule = payload?.let { runCatching { ScheduleCodec.decode(JSONObject(it)) }.getOrNull() }
            ?: return
        val shiftId = ScheduleCalculator.shiftFor(schedule, date)
        val shift = schedule.shiftById(shiftId) ?: return
        val start = runCatching { shift.startTime }.getOrNull() ?: return
        val startAt = date.atTime(start)
        val title = "即将上班提醒"
        val message = "${date.monthValue}月${date.dayOfMonth}日 ${start} 开始：${shift.name}"
        createChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${date} · ${shift.name} · ${startAt}"))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        val permissionGranted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (permissionGranted) NotificationManagerCompat.from(context).notify(202612, notification)
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "排班提醒", NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    internal suspend fun scheduleAfterWorker(context: Context) {
        enqueueNext(context, ExistingWorkPolicy.APPEND_OR_REPLACE)
    }
}

class ShiftReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val date = inputData.getString("shift_date") ?: return Result.failure()
        ReminderScheduler.showUpcomingShift(applicationContext, date)
        ReminderScheduler.scheduleAfterWorker(applicationContext)
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }
}
