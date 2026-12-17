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
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.ztesfyfi.myschedule.R
import com.ztesfyfi.myschedule.data.ReminderRepository
import com.ztesfyfi.myschedule.data.ScheduleCalculator
import com.ztesfyfi.myschedule.data.ScheduleCodec
import com.ztesfyfi.myschedule.data.scheduleDataStore
import com.ztesfyfi.myschedule.data.reminderDataStore
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.json.JSONObject

object ReminderScheduler {
    private const val UNIQUE_WORK = "myschedule_daily_shift_reminder"
    private const val CHANNEL_ID = "shift_reminders"

    fun scheduleNext(context: Context, hour: Int, minute: Int) {
        enqueue(context, hour, minute, ExistingWorkPolicy.REPLACE)
    }

    private fun enqueue(context: Context, hour: Int, minute: Int, policy: ExistingWorkPolicy) {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59)))
        if (!next.isAfter(now)) next = next.plusDays(1)
        val delay = Duration.between(now, next).toMillis().coerceAtLeast(1_000)
        val request = OneTimeWorkRequestBuilder<ShiftReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_WORK, policy, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK)
    }

    internal fun scheduleFromWorker(context: Context, hour: Int, minute: Int) =
        enqueue(context, hour, minute, ExistingWorkPolicy.APPEND_OR_REPLACE)

    internal fun showTomorrowShift(context: Context) {
        val settings = runBlocking {
            context.reminderDataStore.data.first()
        }
        if (settings[ReminderRepository.ENABLED] != true) return
        val hour = (settings[ReminderRepository.HOUR] ?: 20).coerceIn(0, 23)
        val minute = (settings[ReminderRepository.MINUTE] ?: 0).coerceIn(0, 59)
        val data = runBlocking {
            val prefs = context.scheduleDataStore.data.first()
            val json = prefs[stringPreferencesKey("schedule_json")]
            if (json.isNullOrBlank()) null else runCatching { ScheduleCodec.decode(JSONObject(json)) }.getOrNull()
        }
        val tomorrow = LocalDateTime.now().toLocalDate().plusDays(1)
        val shiftId = data?.let { ScheduleCalculator.shiftFor(it, tomorrow) }
        val shift = data?.shiftById(shiftId)
        val label = shift?.name ?: "未排班"
        val time = if (shift != null && shift.start.isNotBlank() && shift.end.isNotBlank()) {
            "（${shift.start}–${shift.end}）"
        } else ""
        createChannel(context)
        runCatching {
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("明日排班提醒")
                .setContentText("${tomorrow.monthValue}月${tomorrow.dayOfMonth}日：${label}${time}")
                .setStyle(NotificationCompat.BigTextStyle().bigText("${tomorrow} · ${label}${time}"))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .build()
            val permissionGranted = Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (permissionGranted) {
                NotificationManagerCompat.from(context).notify(202612, notification)
            }
        }
        scheduleFromWorker(context, hour, minute)
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "排班提醒", NotificationManager.IMPORTANCE_DEFAULT))
        }
    }
}

class ShiftReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = try {
        ReminderScheduler.showTomorrowShift(applicationContext)
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }
}
