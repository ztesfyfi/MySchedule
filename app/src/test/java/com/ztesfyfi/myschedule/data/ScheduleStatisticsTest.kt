package com.ztesfyfi.myschedule.data

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleStatisticsTest {
    private val month = YearMonth.of(2026, 12)
    private val data = ScheduleData(
        shifts = listOf(
            Shift("day", "白班", "08:00", "16:00"),
            Shift("night", "夜班", "22:00", "07:00"),
            Shift("rest", "休息")
        ),
        cycle = listOf("day", "night", "rest"),
        anchor = LocalDate.of(2026, 12, 1),
        durationDays = 31
    )

    @Test fun monthlyWorkHoursCountOvernightShifts() {
        // 31 days: 11 day shifts, 10 night shifts, 10 rest days.
        assertEquals(11 * 480 + 10 * 540, ScheduleStatistics.monthlyWorkMinutes(data, month))
    }

    @Test fun csvContainsOneRowPerCalendarDayAndEscapesNames() {
        val csv = ScheduleStatistics.monthlyCsv(data.copy(
            shifts = data.shifts.map { if (it.id == "day") it.copy(name = "白班,支援") else it }
        ), month)
        assertTrue(csv.startsWith("日期,班次,开始时间,结束时间,时长(分钟，归属排班起始日)"))
        assertTrue(csv.contains("\"白班,支援\""))
        assertEquals(32, csv.trimEnd().lines().size)
    }
    @Test
    fun overnightShiftOnMonthEndBelongsWhollyToItsRosterStartMonth() {
        val boundarySchedule = ScheduleData(
            shifts = listOf(Shift("night", "夜班", "22:00", "07:00")),
            cycle = listOf("night"),
            anchor = LocalDate.of(2026, 12, 31),
            durationDays = 2
        )

        assertEquals(540, ScheduleStatistics.monthlyWorkMinutes(boundarySchedule, YearMonth.of(2026, 12)))
        assertEquals(540, ScheduleStatistics.monthlyWorkMinutes(boundarySchedule, YearMonth.of(2027, 1)))
    }

    @Test
    fun csvEscapesQuotesAndReportsUnassignedDaysWithZeroMinutes() {
        val custom = ScheduleData(
            shifts = listOf(Shift("a", "夜\"班", "22:00", "07:00")),
            cycle = listOf("a"),
            anchor = LocalDate.of(2026, 12, 31),
            durationDays = 1
        )
        val csv = ScheduleStatistics.monthlyCsv(custom, YearMonth.of(2026, 12))

        assertTrue(csv.contains("\"夜\"\"班\",22:00,07:00,540"))
        assertTrue(csv.contains("2026-12-30,未排班,,,0"))
    }

}
