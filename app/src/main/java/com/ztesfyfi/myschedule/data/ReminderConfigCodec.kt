package com.ztesfyfi.myschedule.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Version-tolerant codec for per-shift reminder settings.
 *
 * The serialized field names intentionally match the historical JSONObject payload,
 * so existing DataStore values remain readable without a destructive migration.
 */
internal object ReminderConfigCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = false
    }

    @Serializable
    private data class Payload(
        val startEnabled: Boolean = false,
        val endEnabled: Boolean = false,
        val startMinutesBefore: List<Int> = emptyList(),
        val endMinutesBefore: List<Int> = emptyList(),
        val soundEnabled: Boolean = true,
        val vibrationEnabled: Boolean = true
    )

    fun decode(payload: String?): Map<String, ShiftReminderConfig> {
        if (payload.isNullOrBlank()) return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, Payload>>(payload).mapValues { (_, item) ->
                ShiftReminderConfig(
                    startEnabled = item.startEnabled,
                    endEnabled = item.endEnabled,
                    startMinutesBefore = item.startMinutesBefore,
                    endMinutesBefore = item.endMinutesBefore,
                    soundEnabled = item.soundEnabled,
                    vibrationEnabled = item.vibrationEnabled
                ).normalized()
            }
        }.getOrDefault(emptyMap())
    }

    fun encode(configs: Map<String, ShiftReminderConfig>): String =
        json.encodeToString(configs.mapValues { (_, config) ->
            val safe = config.normalized()
            Payload(
                startEnabled = safe.startEnabled,
                endEnabled = safe.endEnabled,
                startMinutesBefore = safe.startMinutesBefore,
                endMinutesBefore = safe.endMinutesBefore,
                soundEnabled = safe.soundEnabled,
                vibrationEnabled = safe.vibrationEnabled
            )
        })
}
