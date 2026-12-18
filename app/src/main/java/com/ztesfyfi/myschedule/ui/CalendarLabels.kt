package com.ztesfyfi.myschedule.ui

import java.time.LocalDate


internal fun calendarDisplayLabel(date: LocalDate, lunar: String, allLunar: Map<String, String>): String {
    val solarTerm = solarTermOn(date)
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

private fun solarTermOn(date: LocalDate): String? {
    val names = listOf("小寒", "大寒", "立春", "雨水", "惊蛰", "春分", "清明", "谷雨",
        "立夏", "小满", "芒种", "夏至", "小暑", "大暑", "立秋", "处暑",
        "白露", "秋分", "寒露", "霜降", "立冬", "小雪", "大雪", "冬至")
    val constants = doubleArrayOf(5.4055, 20.12, 3.87, 18.73, 5.63, 20.646, 4.81, 20.1,
        5.52, 21.04, 5.678, 21.37, 7.108, 22.83, 7.5, 23.13,
        7.646, 23.042, 8.318, 23.438, 7.438, 22.36, 7.18, 21.94)
    val yearPart = date.year % 100
    val index = (date.monthValue - 1) * 2 + if (date.dayOfMonth < 15) 0 else 1
    val calculated = kotlin.math.floor(yearPart * 0.2422 + constants[index]) -
        kotlin.math.floor(yearPart / 4.0)
    return names[index].takeIf { date.dayOfMonth == calculated.toInt() }
}
