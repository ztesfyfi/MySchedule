package com.ztesfyfi.myschedule.counter

import java.time.LocalDate
import java.time.Period
import java.time.temporal.ChronoUnit

data class LunarDate(
    val year: Int,
    val month: Int,
    val day: Int,
    val leapMonth: Boolean = false
) {
    init {
        require(year in 1900..2100)
        require(month in 1..12)
        require(day in 1..30)
    }
}

data class DateCount(
    val totalDays: Long,
    val years: Int,
    val months: Int,
    val days: Int,
    val isFuture: Boolean
)

object LunarHistoryCodec {
    fun decode(text: String): Map<LocalDate, LunarDate> = buildMap {
        text.lineSequence().forEachIndexed { index, line ->
            if (line.isBlank() || line.startsWith("#")) return@forEachIndexed
            val fields = line.split('|')
            require(fields.size == 5) { "农历历史数据第 ${index + 1} 行格式错误" }
            val date = LocalDate.parse(fields[0])
            val lunar = LunarDate(
                year = fields[1].toInt(),
                month = fields[2].toInt(),
                day = fields[3].toInt(),
                leapMonth = fields[4] == "1"
            )
            require(put(date, lunar) == null) { "农历历史数据日期重复：$date" }
        }
    }
}

object DateCounter {
    private data class MonthKey(val year: Int, val month: Int, val leap: Boolean)

    fun countSolar(start: LocalDate, today: LocalDate): DateCount {
        val future = start.isAfter(today)
        val from = if (future) today else start
        val to = if (future) start else today
        val period = Period.between(from, to)
        return DateCount(ChronoUnit.DAYS.between(from, to), period.years, period.months, period.days, future)
    }

    fun findGregorian(target: LunarDate, history: Map<LocalDate, LunarDate>): LocalDate? =
        history.entries.firstOrNull { it.value == target }?.key

    fun countLunar(
        start: LunarDate,
        today: LunarDate,
        history: Map<LocalDate, LunarDate>
    ): DateCount {
        val startDate = requireNotNull(findGregorian(start, history)) { "找不到所选农历日期，请检查年份、月份和闰月设置" }
        val todayDate = requireNotNull(findGregorian(today, history)) { "历史农历数据中没有今天的日期" }
        val future = startDate.isAfter(todayDate)
        val from = if (future) today else start
        val to = if (future) start else today
        val fromDate = if (future) todayDate else startDate
        val toDate = if (future) startDate else todayDate

        val monthsByYear = history.values
            .groupBy { it.year }
            .mapValues { (_, dates) ->
                dates.map { MonthKey(it.year, it.month, it.leapMonth) }.distinct()
            }
        fun monthKeys(year: Int): List<MonthKey> =
            monthsByYear[year].orEmpty()

        val startKeys = monthKeys(from.year)
        val endKeys = monthKeys(to.year)
        val startIndex = startKeys.indexOf(MonthKey(from.year, from.month, from.leapMonth))
        val endIndex = endKeys.indexOf(MonthKey(to.year, to.month, to.leapMonth))
        require(startIndex >= 0 && endIndex >= 0) { "农历月份不在历史数据范围内" }

        var years = to.year - from.year
        var months = endIndex - startIndex
        if (months < 0) {
            years -= 1
            months += monthKeys(to.year - 1).size
        }

        var days = to.day - from.day
        if (days < 0) {
            val allMonthKeys = history.values
                .map { MonthKey(it.year, it.month, it.leapMonth) }
                .distinct()
            val targetKey = MonthKey(to.year, to.month, to.leapMonth)
            val targetIndex = allMonthKeys.indexOf(targetKey)
            require(targetIndex > 0) { "缺少前一个农历月的数据，无法计算日数" }
            val previous = allMonthKeys[targetIndex - 1]
            val previousLength = history.values.count {
                it.year == previous.year && it.month == previous.month && it.leapMonth == previous.leap
            }
            days += previousLength
            months -= 1
        }
        return DateCount(ChronoUnit.DAYS.between(fromDate, toDate), years, months, days, future)
    }
}
