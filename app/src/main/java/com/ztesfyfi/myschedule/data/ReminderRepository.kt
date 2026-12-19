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
import org.json.JSONArray
import org.json.JSONObject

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
            byShift = decodeConfigs(values[SHIFT_CONFIGS]),
            legacyEnabled = values[LEGACY_ENABLED_KEY] ?: false,
            legacyMinutesBefore = (values[LEGACY_MINUTES_KEY] ?: 30).coerceIn(0, 1440)
        )
    }

    suspend fun rescheduleOnStartup() = ReminderScheduler.scheduleNext(context)

    suspend fun save(shiftId: String, config: ShiftReminderConfig) {
        require(shiftId.isNotBlank()) { "班次 ID 无效" }
        context.reminderDataStore.edit { values ->
            val current = decodeConfigs(values[SHIFT_CONFIGS]).toMutableMap()
            current[shiftId] = config.normalized()
            values[SHIFT_CONFIGS] = encodeConfigs(current)
        }
        ReminderScheduler.scheduleNext(context)
    }

    private fun decodeConfigs(payload: String?): Map<String, ShiftReminderConfig> {
        if (payload.isNullOrBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(payload)
            buildMap {
                val keys = root.keys()
                while (keys.hasNext()) {
                    val id = keys.next()
                    val item = root.optJSONObject(id) ?: continue
                    put(id, ShiftReminderConfig(
                        startEnabled = item.optBoolean("startEnabled", false),
                        endEnabled = item.optBoolean("endEnabled", false),
                        startMinutesBefore = item.optJSONArray("startMinutesBefore").toIntList(),
                        endMinutesBefore = item.optJSONArray("endMinutesBefore").toIntList(),
                        soundEnabled = item.optBoolean("soundEnabled", true),
                        vibrationEnabled = item.optBoolean("vibrationEnabled", true)
                    ).normalized())
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun encodeConfigs(configs: Map<String, ShiftReminderConfig>): String {
        val root = JSONObject()
        configs.forEach { (id, config) ->
            val safe = config.normalized()
            root.put(id, JSONObject()
                .put("startEnabled", safe.startEnabled)
                .put("endEnabled", safe.endEnabled)
                .put("startMinutesBefore", JSONArray(safe.startMinutesBefore))
                .put("endMinutesBefore", JSONArray(safe.endMinutesBefore))
                .put("soundEnabled", safe.soundEnabled)
                .put("vibrationEnabled", safe.vibrationEnabled))
        }
        return root.toString()
    }

    private fun JSONArray?.toIntList(): List<Int> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { index ->
            optInt(index, Int.MIN_VALUE).takeIf { it in 0..1440 }
        }.distinct().sortedDescending()
    }

    companion object {
        private val SHIFT_CONFIGS = stringPreferencesKey("shift_configs_v2")
        internal val LEGACY_ENABLED_KEY = booleanPreferencesKey("enabled")
        internal val LEGACY_MINUTES_KEY = intPreferencesKey("minutes_before")
        internal val HOUR = intPreferencesKey("hour")
        internal val MINUTE = intPreferencesKey("minute")
    }
}
