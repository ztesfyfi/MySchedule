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

internal val Context.reminderDataStore by preferencesDataStore(name = "shift_reminder_v1")

data class ReminderSettings(
    val enabled: Boolean = false,
    val hour: Int = 20,
    val minute: Int = 0
)

class ReminderRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    val settings: Flow<ReminderSettings> = context.reminderDataStore.data.map { values ->
        ReminderSettings(
            enabled = values[ENABLED] ?: false,
            hour = (values[HOUR] ?: 20).coerceIn(0, 23),
            minute = (values[MINUTE] ?: 0).coerceIn(0, 59)
        )
    }

    suspend fun save(settings: ReminderSettings) {
        val safe = settings.copy(hour = settings.hour.coerceIn(0, 23), minute = settings.minute.coerceIn(0, 59))
        context.reminderDataStore.edit {
            it[ENABLED] = safe.enabled
            it[HOUR] = safe.hour
            it[MINUTE] = safe.minute
        }
        if (safe.enabled) ReminderScheduler.scheduleNext(context, safe.hour, safe.minute)
        else ReminderScheduler.cancel(context)
    }

    companion object {
        internal val ENABLED = booleanPreferencesKey("enabled")
        internal val HOUR = intPreferencesKey("hour")
        internal val MINUTE = intPreferencesKey("minute")
    }
}
