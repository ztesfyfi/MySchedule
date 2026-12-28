package com.ztesfyfi.myschedule.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.json.JSONObject

internal data class ScheduleBackupContents(
    val schedule: ScheduleData,
    val reminders: Map<String, ShiftReminderConfig>
)

/** Versioned cross-platform backup envelope. */
internal object ScheduleBackupCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    @Serializable
    private data class BackupEnvelope(
        val format: String,
        val version: Int,
        val data: JsonObject
    )

    fun encode(data: ScheduleData, reminders: Map<String, ShiftReminderConfig> = emptyMap()): String {
        val schedule = json.parseToJsonElement(ScheduleCodec.encode(data)).jsonObject
        val payload = buildJsonObject {
            schedule.forEach { (key, value) -> put(key, value) }
            put("reminders", json.parseToJsonElement(ReminderConfigCodec.encode(reminders)))
        }
        return json.encodeToString(BackupEnvelope("myschedule", 2, payload))
    }

    fun decode(payload: String): ScheduleBackupContents {
        val envelope = runCatching { json.decodeFromString<BackupEnvelope>(payload) }.getOrElse {
            val root = JSONObject(payload)
            require(root.optString("format") == "myschedule" && root.optInt("version") in 1..2) {
                "不是有效的我的排班备份文件，或版本暂不支持"
            }
            val data = root.getJSONObject("data")
            val reminders = ReminderConfigCodec.decode(data.optJSONObject("reminders")?.toString())
            data.remove("reminders")
            return ScheduleBackupContents(ScheduleCodec.decode(data), reminders)
        }
        require(envelope.format == "myschedule" && envelope.version in 1..2) {
            "不是有效的我的排班备份文件，或版本暂不支持"
        }
        val reminders = ReminderConfigCodec.decode(envelope.data["reminders"]?.toString())
        val scheduleOnly = buildJsonObject {
            envelope.data.forEach { (key, value) -> if (key != "reminders") put(key, value) }
        }
        return ScheduleBackupContents(ScheduleCodec.decode(scheduleOnly.toString()), reminders)
    }
}
