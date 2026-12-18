package com.ztesfyfi.myschedule.counter

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
    fun monthIndexDerivesOrdinaryLunarDaysFromNewYearStart() {
        val months = LunarHistoryCodec.decode(
            """
            2000-08-29|2000|8|0|30
            2000-09-28|2000|9|0|29
            """.trimIndent()
        )
        assertEquals(LunarDate(2000, 8, 1), LunarHistoryCodec.toLunarDate(LocalDate.parse("2000-08-29"), months))
        assertEquals(LunarDate(2000, 8, 30), LunarHistoryCodec.toLunarDate(LocalDate.parse("2000-09-27"), months))
        assertEquals(LocalDate.parse("2000-09-27"), DateCounter.findGregorian(LunarDate(2000, 8, 30), months))
    }

    @Test
    fun lunarCounterCountsCompleteLunarYearAcrossThirteenMonthYear() {
        val rows = mutableListOf<LunarMonth>()
        var date = LocalDate.parse("2023-01-22")
        val monthSequence = listOf(
            1 to false, 2 to false, 2 to true, 3 to false, 4 to false,
            5 to false, 6 to false, 7 to false, 8 to false, 9 to false,
            10 to false, 11 to false, 12 to false
        )
        val lengths = listOf(30, 29, 30, 29, 30, 29, 30, 29, 30, 29, 30, 29, 30)
        monthSequence.forEachIndexed { index, pair ->
            rows += LunarMonth(date, 2023, pair.first, pair.second, lengths[index])
            date = date.plusDays(lengths[index].toLong())
        }
        rows += LunarMonth(date, 2024, 1, false, 29)
        val encoded = rows.joinToString("\n") {
            "\${it.start}|\${it.year}|\${it.month}|\${if (it.leapMonth) 1 else 0}|\${it.days}"
        }
        val months = LunarHistoryCodec.decode(encoded)
        val result = DateCounter.countLunar(
            LunarDate(2023, 1, 1),
            LunarDate(2024, 1, 1),
            months
        )
        assertEquals(384L, result.totalDays)
        assertEquals(1, result.years)
        assertEquals(0, result.months)
        assertEquals(0, result.days)
    }

    @Test
    fun leapMonthIsASeparateMonthInElapsedLunarTime() {
        val months = LunarHistoryCodec.decode(
            """
            2023-08-16|2023|7|0|30
            2023-09-15|2023|7|1|29
            2023-10-14|2023|8|0|30
            """.trimIndent()
        )
        assertEquals(
            LocalDate.parse("2023-09-15"),
            DateCounter.findGregorian(LunarDate(2023, 7, 1, true), months)
        )
        val elapsed = DateCounter.countLunar(
            LunarDate(2023, 7, 1),
            LunarDate(2023, 7, 1, true),
            months
        )
        assertEquals(1, elapsed.months)
        assertEquals(0, elapsed.years)
        assertEquals(0, elapsed.days)
    }

    @Test
    fun lunarDayBorrowUsesPreviousMonthLength() {
        val months = LunarHistoryCodec.decode(
            """
            2023-01-22|2023|1|0|30
            2023-02-21|2023|2|0|29
            """.trimIndent()
        )
        val result = DateCounter.countLunar(
            LunarDate(2023, 1, 20),
            LunarDate(2023, 2, 5),
            months
        )
        assertEquals(15L, result.totalDays)
        assertEquals(0, result.years)
        assertEquals(0, result.months)
        assertEquals(15, result.days)
    }

    @Test
    fun lunarIndexRejectsGapsAndOverlaps() {
        val invalid = """
            2023-01-22|2023|1|0|29
            2023-02-21|2023|2|0|29
        """.trimIndent()
        val failure = runCatching { LunarHistoryCodec.decode(invalid) }.exceptionOrNull()
        assertNotNull(failure)
    }
}
