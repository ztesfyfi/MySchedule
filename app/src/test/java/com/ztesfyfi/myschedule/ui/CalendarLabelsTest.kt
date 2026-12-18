package com.ztesfyfi.myschedule.ui

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarLabelsTest {
    @Test
    fun generatedSolarTermOverridesLunarDay() {
        val date = LocalDate.parse("2027-02-04")
        assertEquals(
            "立春",
            calendarDisplayLabel(date, "廿八", emptyMap(), mapOf(date.toString() to "立春"))
        )
    }

    @Test
    fun lunarFestivalFallbackIsPreservedWhenNoSolarTermExists() {
        val date = LocalDate.parse("2027-02-06")
        val lunar = mapOf(
            "2027-02-05" to "正月",
            "2027-02-06" to "初二",
            "2027-02-07" to "初三"
        )
        assertEquals("初二", calendarDisplayLabel(date, "初二", lunar))
    }
}
