package com.ztesfyfi.myschedule.counter

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DateCounterTest {
    @Test
    fun solarCounterUsesGregorianCalendar() {
        val result = DateCounter.countSolar(
            LocalDate.parse("2000-01-01"),
            LocalDate.parse("2001-02-03")
        )
        assertEquals(399L, result.totalDays)
        assertEquals(1, result.years)
        assertEquals(1, result.months)
        assertEquals(2, result.days)
        assertFalse(result.isFuture)
    }

    @Test
    fun futureSolarDateIsReportedAsRemainingTime() {
        val result = DateCounter.countSolar(
            LocalDate.parse("2027-01-01"),
            LocalDate.parse("2026-12-18")
        )
        assertTrue(result.isFuture)
        assertEquals(14L, result.totalDays)
    }

    @Test
    fun lunarCounterUsesLunarYearMonthAndDayFields() {
        val history = LunarHistoryCodec.decode(
            """
            # test data
            2023-01-22|2023|1|1|0
            2023-01-23|2023|1|2|0
            2024-02-10|2024|1|1|0
            """.trimIndent()
        )
        val result = DateCounter.countLunar(
            LunarDate(2023, 1, 1),
            LunarDate(2024, 1, 1),
            history
        )
        assertEquals(384L, result.totalDays)
        assertEquals(1, result.years)
        assertEquals(0, result.months)
        assertEquals(0, result.days)
    }

    @Test
    fun exampleLunarDateInYear2000MapsToHkoGregorianDate() {
        val history = LunarHistoryCodec.decode(
            "2000-08-29|2000|8|1|0"
        )
        assertEquals(
            LocalDate.parse("2000-08-29"),
            DateCounter.findGregorian(LunarDate(2000, 8, 1), history)
        )
    }

    @Test
    fun lunarHistoryCanResolveLeapMonthSeparately() {
        val history = LunarHistoryCodec.decode(
            """
            2023-08-16|2023|7|1|0
            2023-08-17|2023|7|2|0
            2023-09-15|2023|7|1|1
            """.trimIndent()
        )
        assertEquals(LocalDate.parse("2023-09-15"), DateCounter.findGregorian(LunarDate(2023, 7, 1, true), history))
        val elapsed = DateCounter.countLunar(LunarDate(2023, 7, 1), LunarDate(2023, 7, 1, true), history)
        assertEquals(1, elapsed.months)
        assertEquals(0, elapsed.years)
        assertEquals(0, elapsed.days)
    }
}
