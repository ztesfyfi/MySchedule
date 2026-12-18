package com.ztesfyfi.myschedule.lunar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LunarMonthIndexTest {
    @Test
    fun derivesEveryDayFromMonthStartAndLength() {
        val labels = LunarMonthIndexCodec.toDailyLabels(
            """
            2000-08-29|2000|8|0|30
            2000-09-28|2000|9|0|29
            """.trimIndent()
        )
        assertEquals("八月", labels["2000-08-29"])
        assertEquals("初二", labels["2000-08-30"])
        assertEquals("初十", labels["2000-09-07"])
        assertEquals("十一", labels["2000-09-08"])
        assertEquals("廿九", labels["2000-09-26"])
        assertEquals("三十", labels["2000-09-27"])
        assertEquals("九月", labels["2000-09-28"])
    }

    @Test
    fun leapMonthHasIndependentFirstDayAndLabel() {
        val labels = LunarMonthIndexCodec.toDailyLabels(
            """
            2028-05-24|2028|5|0|30
            2028-06-23|2028|5|1|29
            2028-07-22|2028|6|0|30
            """.trimIndent()
        )
        assertEquals("五月", labels["2028-05-24"])
        assertEquals("闰五月", labels["2028-06-23"])
        assertEquals("初二", labels["2028-06-24"])
        assertEquals("六月", labels["2028-07-22"])
    }

    @Test
    fun knownChineseZodiacNewYearDateIsCorrect() {
        val labels = LunarMonthIndexCodec.toDailyLabels(
            """
            2027-01-08|2026|12|0|29
            2027-02-06|2027|1|0|30
            """.trimIndent()
        )
        assertEquals("腊月", labels["2027-01-08"])
        assertEquals("廿九", labels["2027-02-05"])
        assertEquals("正月", labels["2027-02-06"])
        assertEquals("初二", labels["2027-02-07"])
    }

    @Test
    fun expandsOnlyRequestedGregorianDateRange() {
        val labels = LunarMonthIndexCodec.toDailyLabels(
            """
            2026-12-09|2026|11|0|30
            2027-01-08|2026|12|0|29
            2027-02-06|2027|1|0|30
            """.trimIndent(),
            rangeStart = java.time.LocalDate.parse("2027-01-01"),
            rangeEnd = java.time.LocalDate.parse("2027-02-10")
        )
        assertEquals(null, labels["2026-12-31"])
        assertEquals("廿四", labels["2027-01-01"])
        assertEquals("正月", labels["2027-02-06"])
        assertEquals("初五", labels["2027-02-10"])
    }

    @Test
    fun rejectsDiscontinuousMonthStarts() {
        val invalid = """
            2023-01-22|2023|1|0|30
            2023-02-20|2023|2|0|29
        """.trimIndent()
        assertTrue(runCatching { LunarMonthIndexCodec.decode(invalid) }.isFailure)
    }

    @Test
    fun rejectsDuplicateMonthIdentity() {
        val invalid = """
            2023-01-22|2023|1|0|29
            2023-02-20|2023|1|0|30
        """.trimIndent()
        assertTrue(runCatching { LunarMonthIndexCodec.decode(invalid) }.isFailure)
    }
}
