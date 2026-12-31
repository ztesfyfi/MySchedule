package com.ztesfyfi.myschedule.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ztesfyfi.myschedule.BuildConfig
import com.ztesfyfi.myschedule.data.ScheduleCalculator
import com.ztesfyfi.myschedule.data.ScheduleData
import com.ztesfyfi.myschedule.data.ScheduleStatistics
import com.ztesfyfi.myschedule.data.Shift
import com.ztesfyfi.myschedule.data.UNASSIGNED_SHIFT_ID
import java.time.LocalDate
import java.time.YearMonth


@Composable
internal fun StatsScreen(modifier: Modifier, data: ScheduleData, month: YearMonth, onMonth: (YearMonth) -> Unit, onExportCsv: () -> Unit) {
    val days = (1..month.lengthOfMonth()).map(month::atDay)
    val counts = days.groupingBy { ScheduleCalculator.shiftFor(data, it) }.eachCount()
    val workMinutes = ScheduleStatistics.monthlyWorkMinutes(data, month)
    val previousMinutes = ScheduleStatistics.monthlyWorkMinutes(data, month.minusMonths(1))
    val deltaMinutes = workMinutes - previousMinutes
    fun formatMinutes(minutes: Int): String = "${minutes / 60}小时${minutes % 60}分"
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(ScheduleDimens.screenPadding)) {
        Text("${month.year}年${month.monthValue}月统计", style = MaterialTheme.typography.headlineSmall)
        Card(Modifier.fillMaxWidth().padding(top = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("本月工时", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatMinutes(workMinutes), style = MaterialTheme.typography.headlineMedium)
                Text(
                    "跨午夜班次的全部工时归入排班开始日期，不按自然日拆分。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("较上月${if (deltaMinutes >= 0) "增加" else "减少"} ${formatMinutes(kotlin.math.abs(deltaMinutes))}",
                    color = if (deltaMinutes == 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        androidx.compose.material3.OutlinedButton(onClick = onExportCsv, modifier = Modifier.fillMaxWidth()) { Text("导出本月 CSV") }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton({ onMonth(month.minusMonths(1)) }) { Icon(Icons.Default.ChevronLeft, null); Text("上月") }
            TextButton({ onMonth(month.plusMonths(1)) }) { Text("下月"); Icon(Icons.Default.ChevronRight, null) }
        }
        val orderedStats = counts.entries.filter { it.key != UNASSIGNED_SHIFT_ID }.sortedWith(compareBy<Map.Entry<String, Int>> { data.cycle.indexOf(it.key).let { i -> if (i < 0) Int.MAX_VALUE else i } }.thenBy { it.key })
        val assignedDays = days.count { ScheduleCalculator.shiftFor(data, it) != UNASSIGNED_SHIFT_ID }
        val unassignedDays = days.size - assignedDays
        if (assignedDays == 0) {
            Card(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("本月暂无排班数据", style = MaterialTheme.typography.titleMedium)
                    Text("当前月份没有落在已设置的循环排班范围内的日期。", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                }
            }
        }
        if (orderedStats.isNotEmpty() && assignedDays > 0) {
            val totalDays = assignedDays.toFloat()
            val chartSlices = orderedStats.map { (id, count) ->
                val shift = data.shiftById(id) ?: Shift(UNASSIGNED_SHIFT_ID, "未排班", color = 0xFF777777)
                count to shiftColor(shift)
            }
            Canvas(Modifier.fillMaxWidth().height(220.dp).padding(12.dp)) {
                val diameter = minOf(size.width, size.height)
                val topLeft = androidx.compose.ui.geometry.Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                var startAngle = -90f
                chartSlices.forEach { (count, color) ->
                    val sweep = count / totalDays * 360f
                    drawArc(color = color, startAngle = startAngle, sweepAngle = sweep, useCenter = true, topLeft = topLeft, size = androidx.compose.ui.geometry.Size(diameter, diameter))
                    startAngle += sweep
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                orderedStats.forEach { (id, count) ->
                    val shift = data.shiftById(id) ?: Shift(UNASSIGNED_SHIFT_ID, "未排班", color = 0xFF777777)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).background(shiftColor(shift), RoundedCornerShape(3.dp)))
                        Text(shift.name, Modifier.weight(1f).padding(start = 10.dp), fontWeight = FontWeight.Medium)
                        Text("${count}天 · ${(count * 100f / assignedDays).toInt()}%", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (assignedDays > 0 && unassignedDays > 0) {
            Text("未排班：${unassignedDays} 天", Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        val overrides = data.overrides.keys.count { key -> runCatching { YearMonth.from(LocalDate.parse(key)) == month }.getOrDefault(false) }
        Text("循环长度：${data.cycle.size} 天 · 本月单日调整：$overrides 天", Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
