package com.ztesfyfi.myschedule.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ztesfyfi.myschedule.reminder.ReminderScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal val Context.reminderDataStore by preferencesDataStore(name = "shift_reminder_v1")

data class ShiftReminderConfig(
    val startEnabled: Boolean = false,
    val endEnabled: Boolean = false,
    val startMinutesBefore: List<Int> = emptyList(),
    val endMinutesBefore: List<Int> = emptyList(),
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true
) {
    fun normalized(): ShiftReminderConfig = copy(
        startMinutesBefore = startMinutesBefore.filter { it in 0..1440 }.distinct().sortedDescending(),
        endMinutesBefore = endMinutesBefore.filter { it in 0..1440 }.distinct().sortedDescending()
    )
}

class ReminderSyncException(cause: Throwable) : IllegalStateException(
    "提醒设置已保存，但后台提醒同步失败：${cause.message ?: "请稍后重试"}", cause
)

data class ReminderSettings(
    val byShift: Map<String, ShiftReminderConfig> = emptyMap(),
    val legacyEnabled: Boolean = false,
    val legacyMinutesBefore: Int = 30
) {
    fun forShift(shiftId: String): ShiftReminderConfig = byShift[shiftId]
        ?: if (legacyEnabled) ShiftReminderConfig(
            startEnabled = true,
            startMinutesBefore = listOf(legacyMinutesBefore.coerceIn(0, 1440))
        ) else ShiftReminderConfig()
}

class ReminderRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    val settings: Flow<ReminderSettings> = context.reminderDataStore.data.map { values ->
        ReminderSettings(
            byShift = ReminderConfigCodec.decode(values[SHIFT_CONFIGS]),
            legacyEnabled = values[LEGACY_ENABLED_KEY] ?: false,
            legacyMinutesBefore = (values[LEGACY_MINUTES_KEY] ?: 30).coerceIn(0, 1440)
        )
    }

    suspend fun rescheduleOnStartup() = ReminderScheduler.scheduleNext(context)

    suspend fun save(shiftId: String, config: ShiftReminderConfig) {
        require(shiftId.isNotBlank()) { "班次 ID 无效" }
        context.reminderDataStore.edit { values ->
            val current = ReminderConfigCodec.decode(values[SHIFT_CONFIGS]).toMutableMap()
            current[shiftId] = config.normalized()
            values[SHIFT_CONFIGS] = ReminderConfigCodec.encode(current)
        }
        try {
            ReminderScheduler.scheduleNext(context)
        } catch (failure: kotlinx.coroutines.CancellationException) {
            throw failure
        } catch (failure: Exception) {
            throw ReminderSyncException(failure)
        }
    }

    suspend fun replaceAll(
        configs: Map<String, ShiftReminderConfig>,
        validShiftIds: Set<String>,
        legacyEnabled: Boolean = false,
        legacyMinutesBefore: Int = 30
    ) {
        val safe = configs.filterKeys { it in validShiftIds && it.isNotBlank() }
            .mapValues { it.value.normalized() }
        context.reminderDataStore.edit { values ->
            values[SHIFT_CONFIGS] = ReminderConfigCodec.encode(safe)
            values[LEGACY_ENABLED_KEY] = legacyEnabled
            values[LEGACY_MINUTES_KEY] = legacyMinutesBefore.coerceIn(0, 1440)
        }
        ReminderScheduler.scheduleNext(context)
    }

    suspend fun retainShiftIds(validShiftIds: Set<String>) {
        context.reminderDataStore.edit { values ->
            val current = ReminderConfigCodec.decode(values[SHIFT_CONFIGS])
            val retained = ShiftDeletionPolicy.retainReminderConfigs(current, validShiftIds)
            if (retained != current) values[SHIFT_CONFIGS] = ReminderConfigCodec.encode(retained)
        }
        ReminderScheduler.scheduleNext(context)
    }

    companion object {
        private val SHIFT_CONFIGS = stringPreferencesKey("shift_configs_v2")
        internal val LEGACY_ENABLED_KEY = booleanPreferencesKey("enabled")
        internal val LEGACY_MINUTES_KEY = intPreferencesKey("minutes_before")
        internal val HOUR = intPreferencesKey("hour")
        internal val MINUTE = intPreferencesKey("minute")
    }
}
