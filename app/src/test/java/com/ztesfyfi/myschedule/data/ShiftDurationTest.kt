package com.ztesfyfi.myschedule.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ShiftDurationTest {
    @Test fun regularShiftUsesSameDayDuration() {
        assertEquals(480, Shift("a", "早班", "07:00", "15:00").durationMinutes)
    }

    @Test fun overnightShiftCrossesMidnight() {
        assertEquals(540, Shift("n", "夜班", "22:00", "07:00").durationMinutes)
    }

    @Test fun equalStartAndEndMeansTwentyFourHours() {
        assertEquals(1440, Shift("x", "全天", "08:00", "08:00").durationMinutes)
    }

    @Test fun shiftsWithoutTimesHaveNoDuration() {
        assertEquals(null, Shift("r", "休息").durationMinutes)
    }

    @Test(expected = IllegalArgumentException::class)
    fun incompleteTimePairIsRejected() {
        Shift("a", "早班", "07:00", "").durationMinutes
    }

    @Test(expected = java.time.format.DateTimeParseException::class)
    fun invalidTimeIsRejected() {
        Shift("a", "早班", "25:00", "07:00").durationMinutes
    }
}
