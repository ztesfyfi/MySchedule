package com.ztesfyfi.myschedule.lunar

import java.time.LocalDate

data class LunarMonthStart(
    val gregorianStart: LocalDate,
    val lunarYear: Int,
    val lunarMonth: Int,
    val leapMonth: Boolean,
    val days: Int
)

/**
 * Decodes the compact ChineseZodiac month-start index.
 * The app derives every non-first lunar day from the new-month date and length.
 */
object LunarMonthIndexCodec {
    private val monthNames = listOf(
        "", "正月", "二月", "三月", "四月", "五月", "六月",
        "七月", "八月", "九月", "十月", "冬月", "腊月"
    )
    private val dayDigits = "一二三四五六七八九十"

    fun decode(text: String): List<LunarMonthStart> {
        val months = text.lineSequence()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .mapIndexed { index, line ->
                val fields = line.split('|')
                require(fields.size == 5) { "农历月份索引第 ${index + 1} 行格式错误" }
                val leap = when (fields[3]) {
                    "0" -> false
                    "1" -> true
                    else -> throw IllegalArgumentException("农历月份索引第 ${index + 1} 行闰月标记错误")
                }
                LunarMonthStart(
                    gregorianStart = LocalDate.parse(fields[0]),
                    lunarYear = fields[1].toInt(),
                    lunarMonth = fields[2].toInt(),
                    leapMonth = leap,
                    days = fields[4].toInt()
                ).also {
                    require(it.lunarYear in 1900..2100)
                    require(it.lunarMonth in 1..12)
                    require(it.days in 29..30)
                }
            }.toList()

        require(months.isNotEmpty()) { "农历月份索引为空" }
        months.zipWithNext().forEachIndexed { index, (current, next) ->
            require(next.gregorianStart == current.gregorianStart.plusDays(current.days.toLong())) {
                "农历月份索引第 ${index + 1} 与第 ${index + 2} 个月之间存在日期间断或重叠"
            }
        }
        require(months.map { Triple(it.lunarYear, it.lunarMonth, it.leapMonth) }.distinct().size == months.size) {
            "农历月份索引存在重复月份"
        }
        return months
    }

    fun toDailyLabels(
        months: List<LunarMonthStart>,
        rangeStart: LocalDate? = null,
        rangeEnd: LocalDate? = null
    ): Map<String, String> = buildMap {
        require(rangeStart == null || rangeEnd == null || !rangeStart.isAfter(rangeEnd))
        months.forEach { month ->
            val monthLabel = monthNames[month.lunarMonth].let {
                if (month.leapMonth) "闰$it" else it
            }
            repeat(month.days) { offset ->
                val date = month.gregorianStart.plusDays(offset.toLong())
                if ((rangeStart == null || !date.isBefore(rangeStart)) &&
                    (rangeEnd == null || !date.isAfter(rangeEnd))
                ) {
                    val lunarDay = offset + 1
                    put(date.toString(), if (lunarDay == 1) monthLabel else dayLabel(lunarDay))
                }
            }
        }
    }

    fun toDailyLabels(
        text: String,
        rangeStart: LocalDate? = null,
        rangeEnd: LocalDate? = null
    ): Map<String, String> = toDailyLabels(decode(text), rangeStart, rangeEnd)

    private fun dayLabel(day: Int): String = when (day) {
        in 2..10 -> "初${dayDigits[day - 1]}"
        11 -> "十一"
        12 -> "十二"
        13 -> "十三"
        14 -> "十四"
        15 -> "十五"
        16 -> "十六"
        17 -> "十七"
        18 -> "十八"
        19 -> "十九"
        20 -> "二十"
        in 21..29 -> "廿${dayDigits[day - 21]}"
        30 -> "三十"
        else -> error("无效农历日：$day")
    }
}
