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

    @Test(expected = IllegalArgumentException::class)
    fun equalStartAndEndIsRejected() {
        Shift("x", "全天", "08:00", "08:00").durationMinutes
    }

    @Test fun parsedTimesUseNullableLocalTimeAndKeepExternalStrings() {
        val shift = Shift("a", "早班", "07:05", "15:10")
        assertEquals(java.time.LocalTime.of(7, 5), shift.startTime)
        assertEquals(java.time.LocalTime.of(15, 10), shift.endTime)
        assertEquals("07:05", shift.start)
        assertEquals("15:10", shift.end)
    }

    @Test fun emptyTimesParseAsNull() {
        val shift = Shift("r", "休息")
        assertEquals(null, shift.startTime)
        assertEquals(null, shift.endTime)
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
