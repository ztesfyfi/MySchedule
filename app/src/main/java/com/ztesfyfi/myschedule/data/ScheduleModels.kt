package com.ztesfyfi.myschedule.data

import java.time.LocalDate
import java.time.LocalTime
import java.time.Duration
import java.util.UUID

const val UNASSIGNED_SHIFT_ID = "unassigned"

data class Shift(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val start: String = "",
    val end: String = "",
    val color: Long = 0xFF777777
) {
    /** Parsed start time. Empty values remain null for rest/un-timed shifts. */
    val startTime: LocalTime?
        get() = parseOptionalTime(start)

    /** Parsed end time. Empty values remain null for rest/un-timed shifts. */
    val endTime: LocalTime?
        get() = parseOptionalTime(end)

    /** Shift length in minutes; an end time not later than the start is treated as next day. */
    val durationMinutes: Int?
        get() {
            if (start.isBlank() && end.isBlank()) return null
            require(start.isNotBlank() && end.isNotBlank()) { "班次开始和结束时间必须同时填写" }
            val from = requireNotNull(startTime)
            val to = requireNotNull(endTime)
            require(from != to) { "班次开始和结束时间不能相同" }
            val minutes = Duration.between(from, to).toMinutes()
            return (if (minutes < 0) minutes + 24 * 60 else minutes).toInt()
        }

    private fun parseOptionalTime(value: String): LocalTime? =
        if (value.isBlank()) null else LocalTime.parse(value)
}

data class ScheduleData(
    val shifts: List<Shift> = defaultShifts(),
    val cycle: List<String> = defaultCycle(),
    val anchor: LocalDate = LocalDate.now(),
    val durationDays: Int = 365,
    val overrides: Map<String, String> = emptyMap()
) {
    fun shiftFor(date: LocalDate): String = ScheduleCalculator.shiftFor(this, date)

    fun shiftById(id: String?): Shift? = shifts.firstOrNull { it.id == id }
        ?: if (id == UNASSIGNED_SHIFT_ID) Shift(UNASSIGNED_SHIFT_ID, "未排班", color = 0xFF777777) else null

    fun validate() {
        require(shifts.isNotEmpty()) { "至少保留一个班次" }
        require(shifts.map { it.id }.distinct().size == shifts.size) { "班次 ID 重复" }
        require(shifts.map { it.name }.distinct().size == shifts.size) { "班次名称不能重复" }
        require(shifts.all { it.name.isNotBlank() && it.name.length <= 20 && ',' !in it.name && '\n' !in it.name }) { "班次名称应为 1–20 个字符，且不能包含逗号或换行" }
        shifts.forEach { shift ->
            require((shift.start.isBlank() && shift.end.isBlank()) || (shift.start.isNotBlank() && shift.end.isNotBlank())) {
                "班次开始和结束时间必须同时填写"
            }
            require(runCatching { shift.durationMinutes }.isSuccess) { "班次时间格式无效" }
        }
        require(cycle.all { id -> shifts.any { it.id == id } }) { "循环班表包含已删除班次" }
        require(overrides.all { (date, id) ->
            val parsed = runCatching { LocalDate.parse(date) }.getOrNull()
            val offset = parsed?.let { java.time.temporal.ChronoUnit.DAYS.between(anchor, it) }
            parsed != null && offset != null && offset >= 0 && offset < durationDays && shiftById(id) != null
        }) { "单日调整包含范围外日期或无效班次" }
        require(durationDays in 1..3650) { "排班持续天数应在 1–3650 天之间" }
    }
}

object ScheduleCalculator {
    fun baseShiftId(data: ScheduleData, date: LocalDate): String {
        if (data.cycle.isEmpty()) return UNASSIGNED_SHIFT_ID
        val offset = java.time.temporal.ChronoUnit.DAYS.between(data.anchor, date)
        if (offset < 0 || offset >= data.durationDays) return UNASSIGNED_SHIFT_ID
        val index = Math.floorMod(offset, data.cycle.size.toLong()).toInt()
        return data.cycle[index]
    }

    fun shiftFor(data: ScheduleData, date: LocalDate): String {
        val offset = java.time.temporal.ChronoUnit.DAYS.between(data.anchor, date)
        if (offset < 0 || offset >= data.durationDays) return UNASSIGNED_SHIFT_ID
        return data.overrides[date.toString()] ?: baseShiftId(data, date)
    }
}

private fun defaultShifts(): List<Shift> = listOf(
    Shift("rest", "休息", color = 0xFF269866),
    Shift("morning", "早班", "07:00", "15:00", 0xFFF47D35),
    Shift("afternoon", "中班", "15:00", "22:00", 0xFFF2A000),
    Shift("night", "夜班", "22:00", "07:00", 0xFF205B94),
    Shift("late-night", "出夜", color = 0xFF713C43)
)

private fun defaultCycle(): List<String> = listOf(
    "morning", "morning", "afternoon", "afternoon", "night", "night", "late-night", "rest", "rest", "rest"
)
