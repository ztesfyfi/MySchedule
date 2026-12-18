package com.ztesfyfi.myschedule.ui

import java.time.LocalDate


internal fun calendarDisplayLabel(date: LocalDate, lunar: String, allLunar: Map<String, String>, solarTerms: Map<String, String> = emptyMap()): String {
    val solarTerm = solarTerms[date.toString()]
    if (solarTerm != null) return solarTerm
    val lunarMonth = (0L..30L).asSequence()
        .mapNotNull { offset -> allLunar[date.minusDays(offset).toString()] }
        .firstOrNull { it.endsWith("月") }
        .orEmpty()
    val nextLunar = allLunar[date.plusDays(1).toString()].orEmpty()
    if (nextLunar == "正月") return "除夕"
    val festival = when {
        lunarMonth == "正月" && lunar == "正月" -> "春节"
        lunarMonth == "正月" && lunar == "十五" -> "元宵"
        lunarMonth == "五月" && lunar == "初五" -> "端午"
        lunarMonth == "七月" && lunar == "初七" -> "七夕"
        lunarMonth == "七月" && lunar == "十五" -> "中元"
        lunarMonth == "八月" && lunar == "十五" -> "中秋"
        lunarMonth == "九月" && lunar == "初九" -> "重阳"
        lunarMonth == "腊月" && lunar == "初八" -> "腊八"
        lunarMonth == "腊月" && (lunar == "廿三" || lunar == "廿四") -> "小年"
        else -> ""
    }
    return festival.ifEmpty { lunar }
}

