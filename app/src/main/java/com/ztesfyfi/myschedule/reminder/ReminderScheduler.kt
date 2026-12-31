package com.ztesfyfi.myschedule.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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
import com.ztesfyfi.myschedule.data.CURRENT_SCHEDULE_SCHEMA
import com.ztesfyfi.myschedule.data.reminderDataStore
import com.ztesfyfi.myschedule.data.scheduleDataStore
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

internal object ReminderTiming {
    fun isValidRequest(eventType: String, minutesBefore: Int): Boolean =
        eventType in setOf("start", "end") && minutesBefore in 0..1440

    fun triggerAt(eventAt: LocalDateTime, minutesBefore: Int, now: LocalDateTime): LocalDateTime? {
        if (!eventAt.isAfter(now)) return null
        val scheduled = eventAt.minusMinutes(minutesBefore.coerceIn(0, 1440).toLong())
        return if (scheduled.isAfter(now)) scheduled else now.plusSeconds(1)
    }

    fun fallbackDelayMillis(now: LocalDateTime, target: LocalDateTime, zone: ZoneId): Long =
        Duration.between(now.atZone(zone).toInstant(), target.atZone(zone).toInstant())
            .toMillis().coerceAtLeast(1_000L)
}

internal object ReminderEventTime {
    fun endAt(date: LocalDate, start: LocalTime, end: LocalTime): LocalDateTime {
        val value = date.atTime(end)
        return if (end.isAfter(start)) value else value.plusDays(1)
    }
}

/** A bounded set of channels prevents one channel being created for every shift ID. */
internal object ReminderChannelPolicy {
    fun channelId(soundEnabled: Boolean, vibrationEnabled: Boolean): String =
        "shift_reminders_v2_s${if (soundEnabled) 1 else 0}_v${if (vibrationEnabled) 1 else 0}"

    fun channelName(soundEnabled: Boolean, vibrationEnabled: Boolean): String = when {
        soundEnabled && vibrationEnabled -> "排班提醒（声音和震动）"
        soundEnabled -> "排班提醒（声音）"
        vibrationEnabled -> "排班提醒（震动）"
        else -> "排班提醒（静音）"
    }
}

internal object ReminderScheduleDataPolicy {
    fun payloadOrNull(schema: Int?, payload: String?): String? {
        if ((schema == null || schema == 0) && payload == null) return null
        check(schema == CURRENT_SCHEDULE_SCHEMA) {
            "排班数据版本异常（${schema?.toString() ?: "缺失"}），提醒调度已停止以保护原数据"
        }
        return requireNotNull(payload?.takeIf { it.isNotBlank() }) {
            "排班数据内容缺失，提醒调度已停止以保护原数据"
        }
    }
}

object ReminderScheduler {
    private const val UNIQUE_WORK = "myschedule_upcoming_shift_reminder"
    private const val LEGACY_UNIQUE_WORK = "myschedule_daily_shift_reminder"
    private const val ALARM_PREFS = "myschedule_reminder_alarms"
    private const val SCHEDULED_KEYS = "scheduled_keys_v1"
    private const val HORIZON_DAYS = 30L
    private val FIRED_KEY = stringPreferencesKey("fired_reminders_v2")
    private val CLAIMED_KEY = stringPreferencesKey("claimed_reminders_v1")
    private const val CLAIM_LEASE_MILLIS = 5 * 60 * 1000L
    private val schedulingMutex = Mutex()

    private data class ReminderPlan(
        val date: LocalDate,
        val shiftId: String,
        val eventType: String,
        val minutesBefore: Int,
        val triggerAt: LocalDateTime
    ) {
        val key: String get() = reminderKey(date, shiftId, eventType, minutesBefore)
    }

    suspend fun scheduleNext(context: Context) = schedulingMutex.withLock {
        WorkManager.getInstance(context).cancelUniqueWork(LEGACY_UNIQUE_WORK)
        val notificationPermissionGranted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!notificationPermissionGranted) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK)
            cancelExactAlarms(context)
            return@withLock
        }
        if (canUseExactAlarms(context)) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK)
            try {
                scheduleExactAlarms(context)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                // Never report success after exact-alarm publication failed. Remove stale
                // schedules where possible, then propagate so the caller can show the
                // failure and coordinated mutations (such as shift deletion) can roll back.
                runCatching { cancelExactAlarms(context) }
                    .onFailure(failure::addSuppressed)
                runCatching { WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK) }
                    .onFailure(failure::addSuppressed)
                throw IllegalStateException(
                    "精确闹钟同步失败；已尝试清理旧提醒，请重试",
                    failure
                )
            }
        } else {
            cancelExactAlarms(context)
            enqueueFallback(context, ExistingWorkPolicy.REPLACE)
        }
    }

    fun canUseExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val manager = context.getSystemService(AlarmManager::class.java)
        return manager.canScheduleExactAlarms()
    }

    private suspend fun scheduleExactAlarms(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val settings = readReminderSettings(context)
        val schedule = readSchedule(context)
        if (schedule == null) {
            cancelExactAlarms(context)
            return
        }
        val fired = readFiredReminders(context)
        val claims = readClaimedReminders(context)
        val now = LocalDateTime.now()
        val nowMillis = now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val plans = mutableListOf<ReminderPlan>()
        for (offset in 0L..HORIZON_DAYS) {
            val date = LocalDate.now().plusDays(offset)
            val shiftId = ScheduleCalculator.shiftFor(schedule, date)
            val shift = schedule.shiftById(shiftId) ?: continue
            val config = settings.forShift(shiftId)
            val start = shift.startTime ?: continue
            val end = shift.endTime ?: continue
            if (start == end) continue
            if (config.startEnabled) {
                val eventAt = date.atTime(start)
                config.startMinutesBefore.forEach { minutes ->
                    val key = reminderKey(date, shiftId, "start", minutes)
                    if (key !in fired) ReminderTiming.triggerAt(eventAt, minutes, now)?.let {
                        plans += ReminderPlan(date, shiftId, "start", minutes, deferForActiveClaim(
                            reminderKey(date, shiftId, "start", minutes), it, claims, nowMillis
                        ))
                    }
                }
            }
            if (config.endEnabled) {
                val eventAt = ReminderEventTime.endAt(date, start, end)
                config.endMinutesBefore.forEach { minutes ->
                    val key = reminderKey(date, shiftId, "end", minutes)
                    if (key !in fired) ReminderTiming.triggerAt(eventAt, minutes, now)?.let {
                        plans += ReminderPlan(date, shiftId, "end", minutes, deferForActiveClaim(
                            reminderKey(date, shiftId, "end", minutes), it, claims, nowMillis
                        ))
                    }
                }
            }
        }

        val newKeys = plans.mapTo(mutableSetOf()) { it.key }
        val prefs = context.getSharedPreferences(ALARM_PREFS, Context.MODE_PRIVATE)
        val oldKeys = prefs.getStringSet(SCHEDULED_KEYS, emptySet()).orEmpty().toSet()
        // Reconcile removed alarms first, then persist the complete desired ledger before
        // creating new alarms. If the process dies mid-scheduling, the next run can
        // safely recreate every desired alarm and still knows which stale alarms to cancel.
        (oldKeys - newKeys).forEach { cancelAlarm(context, it) }
        check(prefs.edit().putStringSet(SCHEDULED_KEYS, newKeys).commit()) {
            "无法持久化后台提醒计划记录，已停止发布新闹钟以避免产生无法追踪的提醒"
        }

        plans.forEach { plan ->
            val pending = pendingIntent(context, plan, PendingIntent.FLAG_UPDATE_CURRENT)
            val triggerMillis = plan.triggerAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pending)
            } catch (_: SecurityException) {
                // Permission can be revoked between the permission check and scheduling.
                plans.forEach { scheduled -> cancelAlarm(context, scheduled.key) }
                cancelExactAlarms(context)
                enqueueFallback(context, ExistingWorkPolicy.REPLACE)
                return
            }
        }
    }

    private fun pendingIntent(context: Context, plan: ReminderPlan, extraFlags: Int = 0): PendingIntent {
        val key = plan.key
        val intent = Intent(context, ShiftReminderReceiver::class.java).apply {
            action = ACTION_FIRE
            data = Uri.parse("myschedule://reminder/${Uri.encode(key)}")
            putExtra("shift_date", plan.date.toString())
            putExtra("shift_id", plan.shiftId)
            putExtra("event_type", plan.eventType)
            putExtra("minutes_before", plan.minutesBefore)
        }
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or extraFlags
        )
    }

    private fun cancelAlarm(context: Context, key: String) {
        val intent = Intent(context, ShiftReminderReceiver::class.java).apply {
            action = ACTION_FIRE
            data = Uri.parse("myschedule://reminder/${Uri.encode(key)}")
        }
        val manager = context.getSystemService(AlarmManager::class.java)
        listOf(key.hashCode(), 0).distinct().forEach { requestCode ->
            val pending = PendingIntent.getBroadcast(
                context, requestCode, intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            ) ?: return@forEach
            manager.cancel(pending)
            pending.cancel()
        }
    }

    private fun cancelExactAlarms(context: Context) {
        val prefs = context.getSharedPreferences(ALARM_PREFS, Context.MODE_PRIVATE)
        prefs.getStringSet(SCHEDULED_KEYS, emptySet()).orEmpty().toList().forEach { cancelAlarm(context, it) }
        check(prefs.edit().remove(SCHEDULED_KEYS).commit()) {
            "后台提醒已尝试取消，但计划记录未能清理；下次同步将安全重试"
        }
    }

    private suspend fun enqueueFallback(context: Context, policy: ExistingWorkPolicy) {
        val plan = runCatching { findNextPlan(context) }.getOrNull()
        if (plan == null) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK)
            return
        }
        val delay = ReminderTiming.fallbackDelayMillis(LocalDateTime.now(), plan.triggerAt, ZoneId.systemDefault())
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
        val claims = readClaimedReminders(context)
        val now = LocalDateTime.now()
        val nowMillis = now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        var best: ReminderPlan? = null
        for (offset in 0L..HORIZON_DAYS) {
            val date = LocalDate.now().plusDays(offset)
            val shiftId = ScheduleCalculator.shiftFor(schedule, date)
            val shift = schedule.shiftById(shiftId) ?: continue
            val config = settings.forShift(shiftId)
            val start = shift.startTime ?: continue
            val end = shift.endTime ?: continue
            if (start == end) continue
            if (config.startEnabled) {
                val eventAt = date.atTime(start)
                config.startMinutesBefore.forEach { minutes ->
                    if (reminderKey(date, shiftId, "start", minutes) in fired) return@forEach
                    val trigger = ReminderTiming.triggerAt(eventAt, minutes, now) ?: return@forEach
                    val candidate = ReminderPlan(
                        date, shiftId, "start", minutes,
                        deferForActiveClaim(reminderKey(date, shiftId, "start", minutes), trigger, claims, nowMillis)
                    )
                    if (best == null || candidate.triggerAt.isBefore(best!!.triggerAt)) best = candidate
                }
            }
            if (config.endEnabled) {
                val eventAt = ReminderEventTime.endAt(date, start, end)
                config.endMinutesBefore.forEach { minutes ->
                    if (reminderKey(date, shiftId, "end", minutes) in fired) return@forEach
                    val trigger = ReminderTiming.triggerAt(eventAt, minutes, now) ?: return@forEach
                    val candidate = ReminderPlan(
                        date, shiftId, "end", minutes,
                        deferForActiveClaim(reminderKey(date, shiftId, "end", minutes), trigger, claims, nowMillis)
                    )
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
        var kept = emptySet<String>()
        context.reminderDataStore.edit { values ->
            kept = ReminderStatePolicy.pruneFired(decodeFired(values[FIRED_KEY]), cutoff)
            val encoded = JSONArray(kept.sorted()).toString()
            if (values[FIRED_KEY] != encoded) values[FIRED_KEY] = encoded
        }
        return kept
    }

    private suspend fun readClaimedReminders(context: Context): Map<String, Long> {
        val now = System.currentTimeMillis()
        var kept = emptyMap<String, Long>()
        context.reminderDataStore.edit { values ->
            val root = runCatching { JSONObject(values[CLAIMED_KEY].orEmpty()) }.getOrDefault(JSONObject())
            val decoded = buildMap {
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    put(key, root.optLong(key, 0L))
                }
            }
            kept = ReminderStatePolicy.pruneClaims(decoded, now, CLAIM_LEASE_MILLIS)
            val encoded = JSONObject().apply { kept.toSortedMap().forEach { (key, timestamp) -> put(key, timestamp) } }.toString()
            if (values[CLAIMED_KEY] != encoded) values[CLAIMED_KEY] = encoded
        }
        return kept
    }

    private fun deferForActiveClaim(
        key: String,
        plannedAt: LocalDateTime,
        claims: Map<String, Long>,
        nowMillis: Long
    ): LocalDateTime {
        val plannedMillis = plannedAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val deferredMillis = ReminderClaimPolicy.deferUntilLeaseExpires(
            plannedMillis, claims[key], nowMillis, CLAIM_LEASE_MILLIS
        )
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(deferredMillis), ZoneId.systemDefault())
    }

    private fun reminderKey(dateText: String, shiftId: String, eventType: String, minutes: Int): String =
        "$dateText|$shiftId|$eventType|$minutes"

    internal suspend fun claimReminder(
        context: Context, dateText: String, shiftId: String, eventType: String, minutesBefore: Int
    ): Boolean {
        val key = reminderKey(dateText, shiftId, eventType, minutesBefore)
        val now = System.currentTimeMillis()
        val cutoff = LocalDate.now().minusDays(2)
        var claimed = false
        context.reminderDataStore.edit { values ->
            val fired = ReminderStatePolicy.pruneFired(decodeFired(values[FIRED_KEY]), cutoff)
            val claims = runCatching { JSONObject(values[CLAIMED_KEY].orEmpty()) }.getOrDefault(JSONObject())
            val activeClaims = ReminderStatePolicy.pruneClaims(
                buildMap {
                    claims.keys().asSequence().forEach { oldKey -> put(oldKey, claims.optLong(oldKey, 0L)) }
                },
                now,
                CLAIM_LEASE_MILLIS
            )
            claims.keys().asSequence().toList().forEach(claims::remove)
            activeClaims.forEach { (claimKey, timestamp) -> claims.put(claimKey, timestamp) }
            val existingClaim = if (claims.has(key)) claims.optLong(key, 0L) else null
            if (ReminderClaimPolicy.canClaim(key in fired, existingClaim, now, CLAIM_LEASE_MILLIS)) {
                claims.put(key, now)
                claimed = true
            }
            values[FIRED_KEY] = JSONArray(fired.sorted()).toString()
            values[CLAIMED_KEY] = claims.toString()
        }
        return claimed
    }

    internal suspend fun markReminderFired(
        context: Context, dateText: String, shiftId: String, eventType: String, minutesBefore: Int
    ) {
        val key = reminderKey(dateText, shiftId, eventType, minutesBefore)
        val cutoff = LocalDate.now().minusDays(2)
        context.reminderDataStore.edit { values ->
            val kept = ReminderStatePolicy.pruneFired(decodeFired(values[FIRED_KEY]), cutoff)
            val updated = kept + key
            values[FIRED_KEY] = JSONArray(updated.sorted()).toString()
            val claims = runCatching { JSONObject(values[CLAIMED_KEY].orEmpty()) }.getOrDefault(JSONObject())
            claims.remove(key)
            values[CLAIMED_KEY] = claims.toString()
        }
    }

    internal suspend fun releaseReminderClaim(
        context: Context, dateText: String, shiftId: String, eventType: String, minutesBefore: Int
    ) {
        val key = reminderKey(dateText, shiftId, eventType, minutesBefore)
        context.reminderDataStore.edit { values ->
            val claims = runCatching { JSONObject(values[CLAIMED_KEY].orEmpty()) }.getOrDefault(JSONObject())
            claims.remove(key)
            values[CLAIMED_KEY] = claims.toString()
        }
    }

    internal suspend fun deliverReminder(
        context: Context, dateText: String, shiftId: String, eventType: String, minutesBefore: Int
    ): Boolean {
        if (!claimReminder(context, dateText, shiftId, eventType, minutesBefore)) return false
        var delivered = false
        try {
            delivered = showReminder(context, dateText, shiftId, eventType, minutesBefore)
            if (delivered) markReminderFired(context, dateText, shiftId, eventType, minutesBefore)
            return delivered
        } finally {
            if (!delivered) releaseReminderClaim(context, dateText, shiftId, eventType, minutesBefore)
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
        val values = context.scheduleDataStore.data.first()
        val storedPayload = ReminderScheduleDataPolicy.payloadOrNull(
            values[intPreferencesKey("schema_version")],
            values[stringPreferencesKey("schedule_json")]
        ) ?: return null
        return ScheduleCodec.decode(storedPayload)
    }

    internal suspend fun showReminder(
        context: Context, dateText: String, shiftId: String, eventType: String, minutesBefore: Int
    ): Boolean {
        if (!ReminderTiming.isValidRequest(eventType, minutesBefore)) return false
        val settings = readReminderSettings(context)
        val date = runCatching { LocalDate.parse(dateText) }.getOrNull() ?: return false
        val schedule = readSchedule(context) ?: return false
        if (ScheduleCalculator.shiftFor(schedule, date) != shiftId) return false
        val shift = schedule.shiftById(shiftId) ?: return false
        val config = settings.forShift(shiftId)
        val enabled = if (eventType == "start") {
            config.startEnabled && minutesBefore in config.startMinutesBefore
        } else {
            config.endEnabled && minutesBefore in config.endMinutesBefore
        }
        if (!enabled) return false
        val start = shift.startTime ?: return false
        val eventAt = if (eventType == "start") date.atTime(start)
            else ReminderEventTime.endAt(date, start, shift.endTime ?: return false)
        val label = if (eventType == "start") "上班" else "下班"
        val lead = if (minutesBefore == 0) "到达${label}时间" else "${label}前 $minutesBefore 分钟"
        val channelId = ReminderChannelPolicy.channelId(config.soundEnabled, config.vibrationEnabled)
        createChannel(context, channelId, config.soundEnabled, config.vibrationEnabled)
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("${shift.name}${label}提醒")
            .setContentText("$lead：${eventAt.toLocalTime()}")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$date · ${shift.name} · $lead · ${eventAt.toLocalTime()}"))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        val permissionGranted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!permissionGranted) return false
        val notificationId = notificationIdFor(context, "$dateText|$shiftId|$eventType|$minutesBefore")
        NotificationManagerCompat.from(context).notify(notificationId, notification)
        return true
    }

    private fun notificationIdFor(context: Context, key: String): Int {
        val prefs = context.getSharedPreferences(ALARM_PREFS, Context.MODE_PRIVATE)
        val root = runCatching { JSONObject(prefs.getString("notification_ids_v1", "{}").orEmpty()) }
            .getOrDefault(JSONObject())
        val entries = buildMap {
            val keys = root.keys()
            while (keys.hasNext()) {
                val oldKey = keys.next()
                put(oldKey, root.optInt(oldKey, 0))
            }
        }
        val allocation = NotificationIdRegistry.allocate(entries, key, LocalDate.now().minusDays(30))
        val cleaned = JSONObject()
        allocation.first.toSortedMap().forEach { (entryKey, id) -> cleaned.put(entryKey, id) }
        // Persist pruning even when the requested key already had an ID.
        prefs.edit().putString("notification_ids_v1", cleaned.toString()).apply()
        return allocation.second
    }

    private fun createChannel(context: Context, id: String, soundEnabled: Boolean, vibrationEnabled: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                id,
                ReminderChannelPolicy.channelName(soundEnabled, vibrationEnabled),
                NotificationManager.IMPORTANCE_DEFAULT
            )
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

    suspend fun rescheduleIfEnabled(context: Context) = scheduleNext(context)

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK)
        WorkManager.getInstance(context).cancelUniqueWork(LEGACY_UNIQUE_WORK)
        cancelExactAlarms(context)
    }

    internal suspend fun scheduleAfterWorker(context: Context) {
        // Re-evaluate permissions and cancel stale work/alarms before scheduling the next item.
        scheduleNext(context)
    }

    private const val ACTION_FIRE = "com.ztesfyfi.myschedule.action.FIRE_SHIFT_REMINDER"
}

class ShiftReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "com.ztesfyfi.myschedule.action.FIRE_SHIFT_REMINDER") return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val date = intent.getStringExtra("shift_date") ?: return@launch
                val shiftId = intent.getStringExtra("shift_id") ?: return@launch
                val eventType = intent.getStringExtra("event_type") ?: return@launch
                val minutes = intent.getIntExtra("minutes_before", -1)
                try {
                    ReminderScheduler.deliverReminder(context, date, shiftId, eventType, minutes)
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    Log.e("MyScheduleReminder", "提醒送达失败：$date/$shiftId/$eventType", failure)
                }
                try {
                    ReminderScheduler.scheduleNext(context)
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    Log.e("MyScheduleReminder", "提醒送达后重新安排下一条提醒失败", failure)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

class ReminderRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val accepted = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.DATE_CHANGED",
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
        )
        if (intent.action !in accepted) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                ReminderScheduler.scheduleNext(context)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                Log.e("MyScheduleReminder", "系统事件触发提醒重新同步失败", failure)
            } finally {
                pending.finish()
            }
        }
    }
}

class ShiftReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val date = inputData.getString("shift_date") ?: return Result.failure()
        val shiftId = inputData.getString("shift_id") ?: return Result.failure()
        val eventType = inputData.getString("event_type") ?: return Result.failure()
        val minutes = inputData.getInt("minutes_before", -1)
        ReminderScheduler.deliverReminder(applicationContext, date, shiftId, eventType, minutes)
        ReminderScheduler.scheduleAfterWorker(applicationContext)
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }
}
