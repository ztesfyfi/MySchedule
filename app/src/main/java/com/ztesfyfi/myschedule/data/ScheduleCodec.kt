package com.ztesfyfi.myschedule.data

import java.time.LocalDate
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Pure JSON codec for local schedule storage and portable backups. */
object ScheduleCodec {
    fun stableId(name: String): String =
        UUID.nameUUIDFromBytes("shift:$name".toByteArray()).toString()

    fun encode(data: ScheduleData): String = JSONObject().apply {
        put("anchor", data.anchor.toString())
        put("durationDays", data.durationDays)
        put("cycle", JSONArray(data.cycle))
        put("overrides", JSONObject(data.overrides))
        put("shifts", JSONArray().apply {
            data.shifts.forEach { shift ->
                put(JSONObject().apply {
                    put("id", shift.id)
                    put("name", shift.name)
                    put("start", shift.start)
                    put("end", shift.end)
                    put("color", shift.color)
                })
            }
        })
    }.toString()

    fun decode(root: JSONObject): ScheduleData {
        val shiftsJson = root.optJSONArray("shifts") ?: JSONArray()
        val shifts = (0 until shiftsJson.length()).map { index ->
            val item = shiftsJson.getJSONObject(index)
            Shift(
                item.getString("id"), item.getString("name"),
                item.optString("start"), item.optString("end"),
                item.optLong("color", 0xFF777777)
            )
        }
        val cycleJson = root.optJSONArray("cycle") ?: JSONArray()
        val cycle = (0 until cycleJson.length()).map { cycleJson.getString(it) }
        val overrideObj = root.optJSONObject("overrides") ?: JSONObject()
        val overrides = overrideObj.keys().asSequence().associateWith { overrideObj.getString(it) }
        val data = ScheduleData(
            shifts, cycle,
            runCatching { LocalDate.parse(root.getString("anchor")) }.getOrDefault(LocalDate.now()),
            root.optInt("durationDays", 365), overrides
        )
        return data.copy(overrides = overrides.filterValues { id ->
            shifts.any { it.id == id } || id == UNASSIGNED_SHIFT_ID
        })
    }
}
