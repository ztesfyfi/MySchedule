package com.ztesfyfi.myschedule.data

import java.time.LocalDate
import java.time.YearMonth

object ScheduleStatistics {
    /** Work minutes are attributed to the roster start date; overnight shifts are not split. */
    fun monthlyWorkMinutes(data: ScheduleData, month: YearMonth): Int =
        (1..month.lengthOfMonth()).sumOf { day ->
            val id = ScheduleCalculator.shiftFor(data, month.atDay(day))
            data.shiftById(id)?.durationMinutes ?: 0
        }

    fun monthlyCsv(data: ScheduleData, month: YearMonth): String = buildString {
        append("日期,班次,开始时间,结束时间,时长(分钟，归属排班起始日)\r\n")
        for (day in 1..month.lengthOfMonth()) {
            val date = month.atDay(day)
            val shift = data.shiftById(ScheduleCalculator.shiftFor(data, date))
            append(csv(date.toString())).append(',')
            append(csv(shift?.name ?: "未排班")).append(',')
            append(csv(shift?.start.orEmpty())).append(',')
            append(csv(shift?.end.orEmpty())).append(',')
            append(shift?.durationMinutes ?: 0).append("\r\n")
        }
    }

    private fun csv(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else value
}
