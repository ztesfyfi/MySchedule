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

data class LunarMonth(
    val start: LocalDate,
    val year: Int,
    val month: Int,
    val leapMonth: Boolean,
    val days: Int
) {
    val endInclusive: LocalDate get() = start.plusDays(days.toLong() - 1)

    init {
        require(year in 1900..2100)
        require(month in 1..12)
        require(days in 29..30)
    }

    fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(endInclusive)
    fun asDate(day: Int): LocalDate? = if (day in 1..days) start.plusDays(day.toLong() - 1) else null
}

data class DateCount(
    val totalDays: Long,
    val years: Int,
    val months: Int,
    val days: Int,
    val isFuture: Boolean
)

/** Compact index: one row per lunar month; ordinary dates are derived locally. */
object LunarHistoryCodec {
    fun decode(text: String): List<LunarMonth> {
        val months = text.lineSequence()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .mapIndexed { index, line ->
                val fields = line.split('|')
                require(fields.size == 5) { "农历月份数据第 \${index + 1} 行格式错误" }
                LunarMonth(
                    start = LocalDate.parse(fields[0]),
                    year = fields[1].toInt(),
                    month = fields[2].toInt(),
                    leapMonth = fields[3] == "1",
                    days = fields[4].toInt()
                )
            }
            .toList()

        require(months.isNotEmpty()) { "农历月份数据为空" }
        months.zipWithNext().forEachIndexed { index, (current, next) ->
            require(next.start == current.endInclusive.plusDays(1)) {
                "农历月份数据存在日期间断或重叠：第 \${index + 1} 个月"
            }
        }
        return months
    }

    fun toLunarDate(date: LocalDate, months: List<LunarMonth>): LunarDate? {
        val month = months.firstOrNull { it.contains(date) } ?: return null
        val day = ChronoUnit.DAYS.between(month.start, date).toInt() + 1
        return LunarDate(month.year, month.month, day, month.leapMonth)
    }

    fun findGregorian(target: LunarDate, months: List<LunarMonth>): LocalDate? =
        months.firstOrNull {
            it.year == target.year &&
                it.month == target.month &&
                it.leapMonth == target.leapMonth
        }?.asDate(target.day)
}

object DateCounter {
    private data class MonthIdentity(val year: Int, val month: Int, val leap: Boolean)

    fun countSolar(start: LocalDate, today: LocalDate): DateCount {
        val future = start.isAfter(today)
        val from = if (future) today else start
        val to = if (future) start else today
        val period = Period.between(from, to)
        return DateCount(ChronoUnit.DAYS.between(from, to), period.years, period.months, period.days, future)
    }

    fun findGregorian(target: LunarDate, months: List<LunarMonth>): LocalDate? =
        LunarHistoryCodec.findGregorian(target, months)

    fun countLunar(
        start: LunarDate,
        today: LunarDate,
        months: List<LunarMonth>
    ): DateCount {
        val startDate = requireNotNull(findGregorian(start, months)) {
            "找不到所选农历日期，请检查年份、月份和闰月设置"
        }
        val todayDate = requireNotNull(findGregorian(today, months)) {
            "历史农历数据中没有今天的日期"
        }
        val future = startDate.isAfter(todayDate)
        val from = if (future) today else start
        val to = if (future) start else today
        val fromDate = if (future) todayDate else startDate
        val toDate = if (future) startDate else todayDate

        val fromIdentity = MonthIdentity(from.year, from.month, from.leapMonth)
        val toIdentity = MonthIdentity(to.year, to.month, to.leapMonth)
        val fromIndex = months.indexOfFirst { it.identity() == fromIdentity }
        val toIndex = months.indexOfFirst { it.identity() == toIdentity }
        require(fromIndex >= 0 && toIndex >= fromIndex) { "农历月份顺序无效或数据不完整" }

        val fromYearMonths = months.filter { it.year == from.year }
        val toYearMonths = months.filter { it.year == to.year }
        val startOrdinal = fromYearMonths.indexOfFirst { it.identity() == fromIdentity }
        val endOrdinal = toYearMonths.indexOfFirst { it.identity() == toIdentity }
        require(startOrdinal >= 0 && endOrdinal >= 0) { "农历月份不在历史数据范围内" }

        var years = to.year - from.year
        var monthCount = endOrdinal - startOrdinal
        if (monthCount < 0) {
            years -= 1
            monthCount += months.count { it.year == to.year - 1 }
        }

        var dayCount = to.day - from.day
        if (dayCount < 0) {
            val previousMonth = months.getOrNull(toIndex - 1)
                ?: throw IllegalArgumentException("缺少前一个农历月的数据，无法计算日数")
            dayCount += previousMonth.days
            monthCount -= 1
            if (monthCount < 0) {
                years -= 1
                monthCount += months.count { it.year == to.year - 1 }
            }
        }

        require(years >= 0 && monthCount >= 0 && dayCount >= 0) {
            "农历年月日差计算失败，请检查输入日期"
        }
        return DateCount(ChronoUnit.DAYS.between(fromDate, toDate), years, monthCount, dayCount, future)
    }

    private fun LunarMonth.identity() = MonthIdentity(year, month, leapMonth)
}
