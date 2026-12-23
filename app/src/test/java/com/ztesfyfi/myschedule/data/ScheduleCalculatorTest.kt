package com.ztesfyfi.myschedule.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleCalculatorTest {
    private val data = ScheduleData(
        shifts = listOf(Shift("a", "早班"), Shift("b", "夜班"), Shift("r", "休息")),
        cycle = listOf("a", "b", "r"), anchor = LocalDate.of(2026, 12, 30), durationDays = 5
    )

    @Test fun `anchor starts at first cycle position`() {
        assertEquals("a", data.shiftFor(data.anchor))
    }

    @Test fun `negative offsets and dates after duration are unassigned`() {
        assertEquals(UNASSIGNED_SHIFT_ID, data.shiftFor(LocalDate.of(2026, 12, 29)))
        assertEquals(UNASSIGNED_SHIFT_ID, data.shiftFor(LocalDate.of(2027, 1, 4)))
        assertEquals("b", data.shiftFor(LocalDate.of(2027, 1, 3)))
    }

    @Test fun `override does not change cycle phase`() {
        val changed = data.copy(overrides = mapOf("2026-12-31" to "r"))
        assertEquals("r", changed.shiftFor(LocalDate.of(2026, 12, 31)))
        assertEquals("r", changed.shiftFor(LocalDate.of(2027, 1, 1)))
        assertEquals("a", changed.shiftFor(LocalDate.of(2027, 1, 2)))
    }

    @Test fun `cross year uses actual elapsed days`() {
        val leap = ScheduleData(shifts = data.shifts, cycle = listOf("a"), anchor = LocalDate.of(2028, 2, 28), durationDays = 3)
        assertEquals("a", leap.shiftFor(LocalDate.of(2028, 2, 29)))
        assertEquals("a", leap.shiftFor(LocalDate.of(2028, 3, 1)))
        assertEquals(UNASSIGNED_SHIFT_ID, leap.shiftFor(LocalDate.of(2028, 3, 2)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid names are rejected`() {
        data.copy(shifts = listOf(Shift("a", "早,班"))).validate()
    }

    @Test fun `maximum 3650 day schedule remains available through its final day`() {
        val longSchedule = ScheduleData(
            shifts = data.shifts,
            cycle = listOf("a", "b", "r"),
            anchor = LocalDate.of(2026, 1, 1),
            durationDays = 3650
        )
        longSchedule.validate()
        assertEquals("a", longSchedule.shiftFor(LocalDate.of(2026, 1, 1)))
        assertEquals("b", longSchedule.shiftFor(LocalDate.of(2035, 12, 29)))
        assertEquals(UNASSIGNED_SHIFT_ID, longSchedule.shiftFor(LocalDate.of(2035, 12, 30)))
    }

    @Test fun `out of range override cannot assign a shift`() {
        val changed = data.copy(overrides = mapOf("2026-12-29" to "b", "2027-01-04" to "a"))
        assertEquals(UNASSIGNED_SHIFT_ID, changed.shiftFor(LocalDate.of(2026, 12, 29)))
        assertEquals(UNASSIGNED_SHIFT_ID, changed.shiftFor(LocalDate.of(2027, 1, 4)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `same start and end time is rejected`() {
        Shift("same", "错误班次", "08:00", "08:00").durationMinutes
    }

    @Test fun `validation accepts unassigned override`() {
        val changed = data.copy(overrides = mapOf("2026-12-30" to UNASSIGNED_SHIFT_ID))
        assertTrue(changed.overrides.values.single() == UNASSIGNED_SHIFT_ID)
        changed.validate()
    }
}
