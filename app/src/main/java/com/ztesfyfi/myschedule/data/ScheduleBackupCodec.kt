package com.ztesfyfi.myschedule.data

import kotlinx.serialization.Serializable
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
    private const val FORMAT = "myschedule"
    private const val CURRENT_VERSION = 2
    private const val MIN_SUPPORTED_VERSION = 1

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
        return json.encodeToString(BackupEnvelope(FORMAT, CURRENT_VERSION, payload))
    }

    fun decode(payload: String): ScheduleBackupContents {
        val root = JSONObject(payload)
        require(root.optString("format") == FORMAT) {
            "不是有效的我的排班备份文件"
        }
        val rawVersion = root.opt("version") as? Number
            ?: throw IllegalArgumentException("备份文件缺少有效的版本号")
        val version = rawVersion.toInt()
        require(rawVersion.toDouble() == version.toDouble() &&
            version in MIN_SUPPORTED_VERSION..CURRENT_VERSION) {
            "备份文件版本暂不支持（${rawVersion}）"
        }
        val data = root.optJSONObject("data")
            ?: throw IllegalArgumentException("备份文件缺少有效的数据内容")

        // v1 contains schedule data only. v2 adds per-shift reminder settings.
        val reminders = if (version >= 2) {
            require(!data.has("reminders") || data.opt("reminders") is JSONObject) {
                "备份中的提醒设置格式无效"
            }
            ReminderConfigCodec.decode(data.optJSONObject("reminders")?.toString())
        } else {
            emptyMap()
        }
        data.remove("reminders")
        return ScheduleBackupContents(ScheduleCodec.decode(data), reminders)
    }
}
