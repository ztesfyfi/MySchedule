package com.ztesfyfi.myschedule.data

import java.time.LocalDate
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject

/**
 * Schedule payload codec. New writes use kotlinx.serialization while reads retain a
 * JSONObject-compatible fallback so existing local data and v1/v2 backups remain readable.
 */
object ScheduleCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = false
    }

    @Serializable
    private data class SchedulePayload(
        val shifts: List<ShiftPayload> = emptyList(),
        val cycle: List<String> = emptyList(),
        val anchor: String = LocalDate.now().toString(),
        val durationDays: Int = 365,
        val overrides: Map<String, String> = emptyMap()
    )

    @Serializable
    private data class ShiftPayload(
        val id: String,
        val name: String,
        val start: String = "",
        val end: String = "",
        val color: Long = 0xFF777777
    )

    fun stableId(name: String): String =
        UUID.nameUUIDFromBytes("shift:$name".toByteArray()).toString()

    fun encode(data: ScheduleData): String = json.encodeToString(
        SchedulePayload(
            shifts = data.shifts.map { ShiftPayload(it.id, it.name, it.start, it.end, it.color) },
            cycle = data.cycle,
            anchor = data.anchor.toString(),
            durationDays = data.durationDays,
            overrides = data.overrides
        )
    )

    fun decode(root: JSONObject): ScheduleData = decode(root.toString())

    private fun validOverrides(
        values: Map<String, String>,
        shifts: List<Shift>,
        anchor: LocalDate,
        durationDays: Int
    ): Map<String, String> {
        if (durationDays !in 1..3650) return emptyMap()
        val validIds = shifts.mapTo(mutableSetOf()) { it.id }.apply { add(UNASSIGNED_SHIFT_ID) }
        return values.filter { (dateText, shiftId) ->
            val date = runCatching { LocalDate.parse(dateText) }.getOrNull()
            date != null &&
                !date.isBefore(anchor) &&
                java.time.temporal.ChronoUnit.DAYS.between(anchor, date) < durationDays &&
                shiftId in validIds
        }
    }

    fun decode(payload: String): ScheduleData {
        val decoded = runCatching { json.decodeFromString<SchedulePayload>(payload) }
            .getOrElse { error ->
                // Transitional legacy reader: preserves compatibility with historical payloads.
                val legacyRoot = runCatching { JSONObject(payload) }.getOrElse {
                throw IllegalArgumentException("排班数据格式损坏，无法读取；原始数据未被覆盖", error)
            }
            return runCatching { decodeLegacy(legacyRoot) }.getOrElse {
                throw IllegalArgumentException("排班数据解码失败，原始数据未被覆盖", it)
            }
            }
        val shifts = decoded.shifts.map { Shift(it.id, it.name, it.start, it.end, it.color) }
        require(shifts.isNotEmpty()) { "排班数据不包含有效班次，已停止加载以保护原数据" }
        val anchorDate = runCatching { LocalDate.parse(decoded.anchor) }
            .getOrElse { throw IllegalArgumentException("排班起始日期无效，已停止加载以保护原数据", it) }
        val duration = decoded.durationDays.coerceIn(1, 3650)
        val validCycle = decoded.cycle.filter { id -> shifts.any { it.id == id } }
        val safeCycle = validCycle.ifEmpty { listOf(shifts.first().id) }
        return ScheduleData(
            shifts = shifts,
            cycle = safeCycle,
            anchor = anchorDate,
            durationDays = duration,
            overrides = validOverrides(decoded.overrides, shifts, anchorDate, duration)
        ).also { it.validate() }
    }

    private fun decodeLegacy(root: JSONObject): ScheduleData {
        val shiftsJson = root.optJSONArray("shifts") ?: org.json.JSONArray()
        val shifts = (0 until shiftsJson.length()).map { index ->
            val item = shiftsJson.getJSONObject(index)
            Shift(
                item.getString("id"), item.getString("name"),
                item.optString("start"), item.optString("end"),
                item.optLong("color", 0xFF777777)
            )
        }
        val cycleJson = root.optJSONArray("cycle") ?: org.json.JSONArray()
        val cycle = (0 until cycleJson.length()).map { cycleJson.getString(it) }
        val overrideObj = root.optJSONObject("overrides") ?: JSONObject()
        val overrides = overrideObj.keys().asSequence().associateWith { overrideObj.getString(it) }
        require(shifts.isNotEmpty()) { "排班数据不包含有效班次，已停止加载以保护原数据" }
        val anchorDate = runCatching { LocalDate.parse(root.getString("anchor")) }
            .getOrElse { throw IllegalArgumentException("排班起始日期无效，已停止加载以保护原数据", it) }
        val duration = root.optInt("durationDays", 365).coerceIn(1, 3650)
        val validCycle = cycle.filter { id -> shifts.any { it.id == id } }
        val safeCycle = validCycle.ifEmpty { listOf(shifts.first().id) }
        return ScheduleData(
            shifts = shifts,
            cycle = safeCycle,
            anchor = anchorDate,
            durationDays = duration,
            overrides = validOverrides(overrides, shifts, anchorDate, duration)
        ).also { it.validate() }
    }
}
