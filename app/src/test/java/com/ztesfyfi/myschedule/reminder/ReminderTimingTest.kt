package com.ztesfyfi.myschedule.reminder

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReminderTimingTest {
    private val now = LocalDateTime.of(2026, 12, 18, 8, 0)

    @Test
    fun schedulesNMinutesBeforeShiftStart() {
        val start = LocalDateTime.of(2026, 12, 18, 9, 30)
        assertEquals(
            LocalDateTime.of(2026, 12, 18, 9, 0),
            ReminderTiming.triggerAt(start, 30, now)
        )
    }

    @Test
    fun sendsImmediatelyWhenLeadTimeHasAlreadyStarted() {
        val start = LocalDateTime.of(2026, 12, 18, 8, 20)
        assertEquals(now.plusSeconds(1), ReminderTiming.triggerAt(start, 30, now))
    }

    @Test
    fun zeroMinutesMeansAtShiftStart() {
        val start = LocalDateTime.of(2026, 12, 18, 9, 0)
        assertEquals(start, ReminderTiming.triggerAt(start, 0, now))
    }

    @Test
    fun doesNotScheduleAlreadyStartedShift() {
        assertNull(ReminderTiming.triggerAt(now, 30, now))
        assertNull(ReminderTiming.triggerAt(now.minusMinutes(1), 30, now))
    }

    @Test
    fun clampsLeadTimeToOneDay() {
        val start = LocalDateTime.of(2026, 12, 19, 9, 0)
        assertEquals(
            now.plusSeconds(1),
            ReminderTiming.triggerAt(start, 5000, now)
        )
    }
}
