package com.ztesfyfi.myschedule.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.json.JSONObject

/**
 * Versioned backup envelope. The inner schedule payload remains owned by ScheduleCodec.
 * Kept outside ScheduleRepository so persistence and interchange formats evolve independently.
 */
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

    fun encode(data: ScheduleData): String = json.encodeToString(
        BackupEnvelope(
            format = "myschedule",
            version = 2,
            data = json.parseToJsonElement(ScheduleCodec.encode(data)).jsonObject
        )
    )

    fun decode(payload: String): ScheduleData {
        val envelope = runCatching { json.decodeFromString<BackupEnvelope>(payload) }
            .getOrElse {
                // Compatibility with older backups emitted through org.json.
                val root = JSONObject(payload)
                require(root.optString("format") == "myschedule" && root.optInt("version") in 1..2) {
                    "不是有效的我的排班备份文件，或版本暂不支持"
                }
                return ScheduleCodec.decode(root.getJSONObject("data"))
            }
        require(envelope.format == "myschedule" && envelope.version in 1..2) {
            "不是有效的我的排班备份文件，或版本暂不支持"
        }
        return ScheduleCodec.decode(envelope.data.toString())
    }
}
