package com.ztesfyfi.myschedule.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ztesfyfi.myschedule.reminder.ReminderScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first

internal val Context.reminderDataStore by preferencesDataStore(name = "shift_reminder_v1")

data class ReminderSettings(
    val enabled: Boolean = false,
    val minutesBefore: Int = 30
)

class ReminderRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    val settings: Flow<ReminderSettings> = context.reminderDataStore.data.map { values ->
        ReminderSettings(
            enabled = values[ENABLED] ?: false,
            // The old hour/minute keys are intentionally retained on disk for downgrade safety.
            minutesBefore = (values[MINUTES_BEFORE] ?: 30).coerceIn(0, 1440)
        )
    }

    suspend fun rescheduleOnStartup() {
        if (settings.first().enabled) ReminderScheduler.scheduleNext(context)
        else ReminderScheduler.cancel(context)
    }

    suspend fun save(settings: ReminderSettings) {
        val safe = settings.copy(minutesBefore = settings.minutesBefore.coerceIn(0, 1440))
        context.reminderDataStore.edit {
            it[ENABLED] = safe.enabled
            it[MINUTES_BEFORE] = safe.minutesBefore
        }
        if (safe.enabled) ReminderScheduler.scheduleNext(context)
        else ReminderScheduler.cancel(context)
    }

    companion object {
        internal val ENABLED = booleanPreferencesKey("enabled")
        // Legacy fixed-time keys remain readable by older app builds.
        internal val HOUR = intPreferencesKey("hour")
        internal val MINUTE = intPreferencesKey("minute")
        internal val MINUTES_BEFORE = intPreferencesKey("minutes_before")
    }
}
