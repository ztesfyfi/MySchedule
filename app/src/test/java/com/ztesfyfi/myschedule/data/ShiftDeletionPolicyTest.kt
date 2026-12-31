package com.ztesfyfi.myschedule.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftDeletionPolicyTest {
    private fun sample() = ScheduleData(
        shifts = listOf(
            Shift("a", "早班", "07:00", "15:00"),
            Shift("b", "中班", "15:00", "22:00"),
            Shift("c", "夜班", "22:00", "07:00")
        ),
        cycle = listOf("a", "b", "a", "c", "a"),
        anchor = java.time.LocalDate.of(2026, 12, 1),
        durationDays = 30,
        overrides = mapOf(
            "2026-12-02" to "a",
            "2026-12-03" to "b",
            "2026-12-04" to "c"
        )
    )

    @Test
    fun deletionReplacesEveryCycleAndOverrideReferenceWithSelectedReplacement() {
        val result = ShiftDeletionPolicy.apply(sample(), "a", "b")

        assertEquals(listOf("b", "c"), result.shifts.map { it.id })
        assertEquals(listOf("b", "b", "b", "c", "b"), result.cycle)
        assertEquals(
            mapOf(
                "2026-12-02" to "b",
                "2026-12-03" to "b",
                "2026-12-04" to "c"
            ),
            result.overrides
        )
        result.validate()
    }

    @Test
    fun reminderRetentionDropsDeletedShiftAndKeepsReplacementAndOtherShifts() {
        val configs = mapOf(
            "a" to ShiftReminderConfig(startEnabled = true, startMinutesBefore = listOf(30)),
            "b" to ShiftReminderConfig(endEnabled = true, endMinutesBefore = listOf(15)),
            "c" to ShiftReminderConfig(startEnabled = true, endEnabled = true),
            "" to ShiftReminderConfig(startEnabled = true)
        )

        val retained = ShiftDeletionPolicy.retainReminderConfigs(configs, setOf("b", "c"))

        assertEquals(setOf("b", "c"), retained.keys)
        assertEquals(configs.getValue("b"), retained.getValue("b"))
        assertEquals(configs.getValue("c"), retained.getValue("c"))
    }

    @Test
    fun deletingLastShiftIsRejected() {
        val onlyShift = ScheduleData(
            shifts = listOf(Shift("a", "休息")),
            cycle = listOf("a")
        )

        val error = runCatching { ShiftDeletionPolicy.apply(onlyShift, "a", "a") }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun invalidOrSameReplacementIsRejected() {
        val data = sample()

        assertTrue(runCatching { ShiftDeletionPolicy.apply(data, "a", "missing") }.isFailure)
        assertTrue(runCatching { ShiftDeletionPolicy.apply(data, "a", "a") }.isFailure)
        assertTrue(runCatching { ShiftDeletionPolicy.apply(data, "missing", "b") }.isFailure)
    }
}
