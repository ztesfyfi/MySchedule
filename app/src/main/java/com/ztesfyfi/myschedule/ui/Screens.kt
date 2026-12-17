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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.mergeDescendants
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleTopBar(tab: Int, onCycle: () -> Unit, onEdit: () -> Unit) {
    if (tab == 0) TopAppBar(title = { Text("我的排班") }, actions = {
        TextButton(onClick = onEdit) { Icon(Icons.Default.EditCalendar, null); Text("调整") }
        TextButton(onClick = onCycle) { Icon(Icons.Default.Tune, null); Text("循环") }
    }) else TopAppBar(title = { Text(listOf("排班", "班次", "提醒", "统计", "我的")[tab]) })
}

@Composable
internal fun ScheduleNavigationBar(tab: Int, onSelect: (Int) -> Unit) {
    val labels = listOf("排班", "班次", "提醒", "统计", "我的")
    val icons = listOf(Icons.Default.Home, Icons.AutoMirrored.Filled.EventNote, Icons.Default.Notifications, Icons.Default.QueryStats, Icons.Default.Settings)
    NavigationBar {
        labels.forEachIndexed { index, label ->
            NavigationBarItem(selected = tab == index, onClick = { onSelect(index) }, icon = { Icon(icons[index], label) }, label = { Text(label) })
        }
    }
}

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
        if (!compactCalendar) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            visibleIds.distinct().forEach { id ->
                val shift = data.shiftById(id) ?: return@forEach
                val count = counts[id] ?: 0
                Box(
                    Modifier.weight(1f).height(30.dp)
                        .background(shiftColor(shift), RoundedCornerShape(4.dp))
                        .padding(horizontal = 1.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${shift.name} ${count}", color = Color.White, fontSize = shiftFontSize.sp,
                        lineHeight = (shiftFontSize * 1.1f).sp, maxLines = 2,
                        textAlign = TextAlign.Center)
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
                    val cellHeight = (maxHeight - cellGap * 5) / 6
                    LazyVerticalGrid(columns = GridCells.Fixed(7), modifier = Modifier.fillMaxSize(), userScrollEnabled = false, verticalArrangement = Arrangement.spacedBy(cellGap), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                    items(cells) { date ->
                        Box(Modifier.height(cellHeight).padding(0.5.dp)) {
                            if (date != null) {
                                val shift = data.shiftById(ScheduleCalculator.shiftFor(data, date))
                                    ?: Shift(UNASSIGNED_SHIFT_ID, "未排班", color = 0xFF777777)
                                val lunar = lunarDates[date.toString()].orEmpty()
                                val dayLabel = calendarDisplayLabel(date, lunar, lunarDates)
                                Column(
                                    Modifier.fillMaxSize().background(if (date == selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, RoundedCornerShape(8.dp))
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
                                            color = if (weekend) Color(0xFFE34B4B) else MaterialTheme.colorScheme.onSurface,
                                            fontSize = dateFontSize.sp, lineHeight = (dateFontSize * 1.1f).sp, maxLines = 1)
                                    }
                                    Box(Modifier.fillMaxWidth().weight(0.20f), contentAlignment = Alignment.Center) {
                                        if (dayLabel.isNotEmpty()) Text(dayLabel, color = if (dayLabel == lunar) Color(0xFF777777) else Color(0xFFB36B24),
                                            fontSize = lunarFontSize.sp, lineHeight = (lunarFontSize * 1.1f).sp, maxLines = 1)
                                    }
                                    Box(Modifier.fillMaxWidth().weight(0.25f).padding(horizontal = 1.dp, vertical = 1.dp)
                                        .background(shiftColor(shift), RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
                                        Text(shift.name, color = Color.White, fontSize = shiftFontSize.sp,
                                            lineHeight = (shiftFontSize * 1.1f).sp, maxLines = 2, textAlign = TextAlign.Center)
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
                    Text(chosen.name, color = Color.White, style = MaterialTheme.typography.titleMedium)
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

@Composable
private fun ShiftCountChip(shift: Shift, count: Int) {
    Row(Modifier.background(shiftColor(shift).copy(alpha = 0.12f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(shift.name, color = shiftColor(shift), fontSize = 10.sp, maxLines = 1)
        Text(" $count", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
    }
}

@Composable
internal fun ShiftScreen(modifier: Modifier, shifts: List<Shift>, onAdd: () -> Unit, onEdit: (Shift) -> Unit, onDelete: (Shift) -> Unit) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("我的班次", style = MaterialTheme.typography.headlineSmall)
        Text("建立班次后，可将它们编入循环班表。", Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        shifts.forEach { shift ->
            Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).background(shiftColor(shift), androidx.compose.foundation.shape.CircleShape))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(shift.name, fontWeight = FontWeight.Medium)
                        if (shift.start.isNotBlank() && shift.end.isNotBlank()) Text("${shift.start} – ${shift.end}", color = Color.Gray, fontSize = 12.sp)
                    }
                    TextButton({ onEdit(shift) }) { Text("编辑") }
                    TextButton({ onDelete(shift) }, enabled = shifts.size > 1) { Text("删除", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        androidx.compose.material3.Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("新增班次") }
    }
}

@Composable
internal fun StatsScreen(modifier: Modifier, data: ScheduleData, month: YearMonth, onMonth: (YearMonth) -> Unit, onExportCsv: () -> Unit) {
    val days = (1..month.lengthOfMonth()).map(month::atDay)
    val counts = days.groupingBy { ScheduleCalculator.shiftFor(data, it) }.eachCount()
    val workMinutes = ScheduleStatistics.monthlyWorkMinutes(data, month)
    val previousMinutes = ScheduleStatistics.monthlyWorkMinutes(data, month.minusMonths(1))
    val deltaMinutes = workMinutes - previousMinutes
    fun formatMinutes(minutes: Int): String = "${minutes / 60}小时${minutes % 60}分"
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("${month.year}年${month.monthValue}月统计", style = MaterialTheme.typography.headlineSmall)
        Card(Modifier.fillMaxWidth().padding(top = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("本月工时", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatMinutes(workMinutes), style = MaterialTheme.typography.headlineMedium)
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
        val orderedStats = counts.entries.sortedWith(compareBy<Map.Entry<String, Int>> { data.cycle.indexOf(it.key).let { i -> if (i < 0) Int.MAX_VALUE else i } }.thenBy { it.key })
        if (orderedStats.isNotEmpty()) {
            val totalDays = orderedStats.sumOf { it.value }.toFloat()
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
                        Text("${count}天 · ${(count * 100f / days.size).toInt()}%", color = Color.Gray)
                    }
                }
            }
        }
        val overrides = data.overrides.keys.count { key -> runCatching { YearMonth.from(LocalDate.parse(key)) == month }.getOrDefault(false) }
        Text("循环长度：${data.cycle.size} 天 · 本月单日调整：$overrides 天", Modifier.padding(top = 8.dp), color = Color.Gray)
    }
}


/** 节气与传统节日优先显示；命中时不显示普通农历初几。 */
private fun calendarDisplayLabel(date: LocalDate, lunar: String, allLunar: Map<String, String>): String {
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

@Composable
internal fun ReminderScreen(
    modifier: Modifier,
    settings: com.ztesfyfi.myschedule.data.ReminderSettings,
    onSave: (com.ztesfyfi.myschedule.data.ReminderSettings) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onSave(settings.copy(enabled = true))
        else android.widget.Toast.makeText(context, "未授予通知权限，提醒无法显示", android.widget.Toast.LENGTH_LONG).show()
    }
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("排班提醒", style = MaterialTheme.typography.headlineSmall)
        Text("每天在设定时间提醒你明天的班次。提醒由系统后台任务执行，重启后仍会保留。", color = Color.Gray)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("每日提醒", style = MaterialTheme.typography.titleMedium)
                Text(if (settings.enabled) "已开启" else "已关闭", color = Color.Gray)
            }
            androidx.compose.material3.Switch(checked = settings.enabled, onCheckedChange = { enabled ->
                if (!enabled) onSave(settings.copy(enabled = false))
                else if (android.os.Build.VERSION.SDK_INT >= 33) {
                    permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                } else onSave(settings.copy(enabled = true))
            })
        }
        androidx.compose.material3.OutlinedButton(
            onClick = {
                android.app.TimePickerDialog(
                    context,
                    { _, hour, minute -> onSave(settings.copy(hour = hour, minute = minute)) },
                    settings.hour, settings.minute, true
                ).show()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("提醒时间：%02d:%02d".format(settings.hour, settings.minute))
        }
        Text("提醒内容包含日期、班次名称和已设置的上下班时间。若当天没有排班，会显示“未排班”。", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun ProfileScreen(
    modifier: Modifier, onExport: () -> Unit, onImport: () -> Unit,
    dateFontSize: Float, lunarFontSize: Float, shiftFontSize: Float,
    onDateFontSize: (Float) -> Unit, onLunarFontSize: (Float) -> Unit, onShiftFontSize: (Float) -> Unit,
    themeMode: String, compactCalendar: Boolean,
    onThemeMode: (String) -> Unit, onCompactCalendar: (Boolean) -> Unit
) = Column(
    modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
) {
    Text("我的", style = MaterialTheme.typography.headlineSmall)
    Text("显示设置", style = MaterialTheme.typography.titleMedium)
    FontSizeSetting("公历日期字体", dateFontSize, 12f, 28f, onDateFontSize)
    FontSizeSetting("农历字体", lunarFontSize, 8f, 18f, onLunarFontSize)
    FontSizeSetting("班次字体", shiftFontSize, 8f, 22f, onShiftFontSize)
    Text("主题模式", style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (mode, label) ->
            androidx.compose.material3.FilterChip(selected = themeMode == mode, onClick = { onThemeMode(mode) }, label = { Text(label) })
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)) {
            Text("月历简洁模式", style = MaterialTheme.typography.titleSmall)
            Text("隐藏班次统计图例和选中日期详情，保留公历、农历与班次。", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        androidx.compose.material3.Switch(checked = compactCalendar, onCheckedChange = onCompactCalendar)
    }
    Text("我的排班 · ${BuildConfig.VERSION_NAME}\n排班数据保存在本机，无需注册账号。", color = Color.Gray)
    Text("数据备份", style = MaterialTheme.typography.titleMedium)
    Text("导出包含班次、循环、起点、持续天数和单日调整。恢复备份会替换当前数据。", color = Color.Gray)
    androidx.compose.material3.Button(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text("导出 JSON 备份") }
    androidx.compose.material3.OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("从备份恢复") }
    Text("农历数据：内置本年度至两年后；显示月份会按需与香港天文台同步，成功同步后 30 天内不重复请求。离线时使用最近缓存。", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
}


@Composable
private fun FontSizeSetting(label: String, value: Float, min: Float, max: Float, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label)
            Text("${value.toInt()} sp", color = Color.Gray)
        }
        androidx.compose.material3.Slider(value = value, onValueChange = onChange, valueRange = min..max, steps = (max - min).toInt() - 1)
    }
}
