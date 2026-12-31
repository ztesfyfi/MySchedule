package com.ztesfyfi.myschedule.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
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
import org.json.JSONObject


@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CalendarScreen(
    modifier: Modifier, data: ScheduleData, month: YearMonth, selected: LocalDate,
    lunarDates: Map<String, String>, syncing: Boolean,
    onSelect: (LocalDate) -> Unit, onMonth: (YearMonth) -> Unit,
    onEdit: () -> Unit, onLongPress: (LocalDate) -> Unit,
    dateFontSize: Float = 16f, lunarFontSize: Float = 9f, shiftFontSize: Float = 10f,
    compactCalendar: Boolean = false
) {
    val context = LocalContext.current
    val solarTerms = remember {
        runCatching {
            context.assets.open("solar_terms.json").bufferedReader(Charsets.UTF_8).use { reader ->
                val json = JSONObject(reader.readText())
                json.keys().asSequence().associateWith { json.getString(it) }
            }
        }.getOrDefault(emptyMap())
    }
    val today = LocalDate.now()
    val days = (1..month.lengthOfMonth()).map(month::atDay)
    val offset = month.atDay(1).dayOfWeek.value % 7
    val cells: List<LocalDate?> = List(42) { index -> days.getOrNull(index - offset) }
    val counts = days.groupingBy { ScheduleCalculator.shiftFor(data, it) }.eachCount()
    val visibleIds = data.cycle.distinct() + counts.keys
    Column(modifier.fillMaxSize().padding(horizontal = 12.dp).pointerInput(month) {
        var dragDistance = 0f
        detectHorizontalDragGestures(
            onHorizontalDrag = { change, amount -> change.consume(); dragDistance += amount },
            onDragEnd = {
                if (dragDistance > 48f) onMonth(month.minusMonths(1))
                else if (dragDistance < -48f) onMonth(month.plusMonths(1))
                dragDistance = 0f
            }
        )
    }) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${month.year}年${month.monthValue}月", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            if (syncing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        }
        if (!compactCalendar) Row(
            Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .semantics { contentDescription = "班次统计，可横向滚动" },
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            visibleIds.distinct().forEach { id ->
                val shift = data.shiftById(id) ?: return@forEach
                val count = counts[id] ?: 0
                Box(
                    Modifier.heightIn(min = 32.dp)
                        .background(shiftColor(shift), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${shift.name} ${count}",
                        color = shiftContentColor(shiftColor(shift)),
                        fontSize = shiftFontSize.sp,
                        lineHeight = (shiftFontSize * 1.1f).sp,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        Card(Modifier.fillMaxWidth().weight(1f).padding(top = 6.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(4.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    listOf("日", "一", "二", "三", "四", "五", "六").forEach {
                        Text(it, Modifier.weight(1f).padding(vertical = 4.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                    val cellGap = 2.dp
                    val cellWidth = maxWidth / 7
                    val responsiveDateFontSize = minOf(heightDateFontSize, (cellWidth.value * 0.38f).coerceAtLeast(9f))
                    val responsiveLunarFontSize = minOf(heightLunarFontSize, (cellWidth.value * 0.22f).coerceAtLeast(6f))
                    val responsiveShiftFontSize = minOf(heightShiftFontSize, (cellWidth.value / 4.5f).coerceAtLeast(6f))
                    val cellHeight = ((maxHeight - cellGap * 5) / 6).coerceAtLeast(20.dp)
                    val cellScale = (cellHeight.value / 48f).coerceIn(0.65f, 1f)
                    val heightDateFontSize = (dateFontSize * cellScale).coerceAtLeast(9f)
                    val heightLunarFontSize = (lunarFontSize * cellScale).coerceAtLeast(6f)
                    val heightShiftFontSize = (shiftFontSize * cellScale).coerceAtLeast(6f)
                    LazyVerticalGrid(columns = GridCells.Fixed(7), modifier = Modifier.fillMaxSize(), userScrollEnabled = false, verticalArrangement = Arrangement.spacedBy(cellGap), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                    items(cells) { date ->
                        Box(Modifier.height(cellHeight).padding(0.5.dp)) {
                            if (date != null) {
                                val shift = data.shiftById(ScheduleCalculator.shiftFor(data, date))
                                    ?: Shift(UNASSIGNED_SHIFT_ID, "未排班", color = 0xFF777777)
                                val lunar = lunarDates[date.toString()].orEmpty()
                                val dayLabel = calendarDisplayLabel(date, lunar, lunarDates, solarTerms)
                                Column(
                                    Modifier.fillMaxSize()
                                        .background(
                                            when {
                                                date == selected -> MaterialTheme.colorScheme.primaryContainer
                                                date.dayOfWeek.value == 6 || date.dayOfWeek.value == 7 -> Color(0xFFFFF4F2)
                                                else -> Color.Transparent
                                            }, RoundedCornerShape(8.dp)
                                        )
                                        .then(
                                            if (date == selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                                            else Modifier
                                        )
                                        .semantics { this.selected = date == selected }
                                        .pointerInput(date) {
                                            detectTapGestures(
                                                onTap = { onSelect(date) }, onLongPress = { onLongPress(date) }
                                            )
                                        }.semantics(mergeDescendants = true) {
                                            contentDescription = buildString {
                                                append("${date.year}年${date.monthValue}月${date.dayOfMonth}日")
                                                append("，${listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[date.dayOfWeek.value - 1]}")
                                                if (dayLabel.isNotBlank()) append("，农历或节日：$dayLabel")
                                                append("，班次：${shift.name}")
                                                if (shift.start.isNotBlank() && shift.end.isNotBlank()) append("，${shift.start}至${shift.end}")
                                                if (date.toString() in data.overrides) append("，单日调整")
                                                if (date == selected) append("，已选中")
                                                if (date == today) append("，今天")
                                            }
                                            role = Role.Button
                                            onClick(label = "选择日期") { onSelect(date); true }
                                            onLongClick(label = "调整该日班次") { onLongPress(date); true }
                                        }.padding(horizontal = 1.dp, vertical = 0.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(Modifier.fillMaxWidth().weight(0.55f), contentAlignment = Alignment.BottomCenter) {
                                        val weekend = date.dayOfWeek.value == 6 || date.dayOfWeek.value == 7
                                        Text("${date.dayOfMonth}", fontWeight = if (date == today) FontWeight.Bold else FontWeight.SemiBold,
                                            color = when {
                                                date == selected -> MaterialTheme.colorScheme.onPrimaryContainer
                                                weekend -> Color(0xFFB42318)
                                                else -> MaterialTheme.colorScheme.onSurface
                                            },
                                            fontSize = responsiveDateFontSize.sp, lineHeight = (responsiveDateFontSize * 1.1f).sp, maxLines = 1)
                                    }
                                    Box(Modifier.fillMaxWidth().weight(0.20f), contentAlignment = Alignment.Center) {
                                        if (dayLabel.isNotEmpty()) Text(dayLabel, color = if (dayLabel == lunar) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.tertiary,
                                            fontSize = responsiveLunarFontSize.sp, lineHeight = (responsiveLunarFontSize * 1.1f).sp, maxLines = 1)
                                    }
                                    Box(Modifier.fillMaxWidth().weight(0.25f).padding(horizontal = 1.dp, vertical = 1.dp)
                                        .background(shiftColor(shift), RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
                                        Text(shift.name, color = shiftContentColor(shiftColor(shift)), fontSize = responsiveShiftFontSize.sp,
                                            lineHeight = (responsiveShiftFontSize * 1.1f).sp, maxLines = 2, textAlign = TextAlign.Center)
                                    }
                                }
                            }
                        }
                    }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton({ onMonth(month.minusMonths(1)) }) { Icon(Icons.Default.ChevronLeft, null); Text("上个月") }
                    TextButton({ onSelect(today) }) { Text("今天", fontWeight = FontWeight.SemiBold) }
                    TextButton({ onMonth(month.plusMonths(1)) }) { Text("下个月"); Icon(Icons.Default.ChevronRight, null) }
                }
            }
        }
        if (!compactCalendar) Text("$selected 班次", Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        val chosen = data.shiftById(ScheduleCalculator.shiftFor(data, selected))
            ?: Shift(UNASSIGNED_SHIFT_ID, "未排班", color = 0xFF777777)
        if (!compactCalendar) Card(Modifier.fillMaxWidth().padding(top = 4.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.background(shiftColor(chosen), RoundedCornerShape(8.dp)).padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(chosen.name, color = shiftContentColor(shiftColor(chosen)), style = MaterialTheme.typography.titleMedium)
                }
                Column(Modifier.padding(start = 12.dp)) {
                    if (chosen.start.isNotBlank() && chosen.end.isNotBlank()) Text("${chosen.start} – ${chosen.end}", style = MaterialTheme.typography.bodySmall)
                    val isOverride = selected.toString() in data.overrides
                    Text(if (isOverride) "单日调整" else if (chosen.id == UNASSIGNED_SHIFT_ID) "自动排班范围外" else "自动循环",
                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
