package com.ztesfyfi.myschedule.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject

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
        val decoded = runCatching { json.decodeFromString<Map<String, Payload>>(payload) }.getOrNull()
        if (decoded != null) return decoded.mapValues { (_, item) -> item.toConfig() }

        // Recover valid shift entries independently when one legacy entry is malformed.
        return runCatching {
            val root = JSONObject(payload)
            buildMap {
                val keys = root.keys()
                while (keys.hasNext()) {
                    val shiftId = keys.next()
                    val item = root.optJSONObject(shiftId) ?: continue
                    val config = runCatching {
                        json.decodeFromString<Payload>(item.toString()).toConfig()
                    }.getOrNull() ?: continue
                    put(shiftId, config)
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun Payload.toConfig(): ShiftReminderConfig = ShiftReminderConfig(
        startEnabled = startEnabled,
        endEnabled = endEnabled,
        startMinutesBefore = startMinutesBefore,
        endMinutesBefore = endMinutesBefore,
        soundEnabled = soundEnabled,
        vibrationEnabled = vibrationEnabled
    ).normalized()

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
