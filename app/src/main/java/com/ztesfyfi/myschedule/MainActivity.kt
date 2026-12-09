package com.ztesfyfi.myschedule

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit

private data class Shift(val name: String, val start: String = "", val end: String = "", val color: Long)
private val palette = listOf(0xFF269866, 0xFFF47D35, 0xFFF2A000, 0xFF205B94, 0xFF713C43, 0xFF777777, 0xFF8E63B5, 0xFF159A9C)
private object HkoLunarCalendar {
    private const val CACHE_KEY = "hko_lunar_api_cache"

    fun load(context: Context): Map<String, String> {
        val bundled = runCatching {
            val json = context.assets.open("lunar_dates.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val obj = JSONObject(json)
            buildMap { obj.keys().forEach { key -> put(key, obj.getString(key)) } }
        }.getOrDefault(emptyMap())
        val cached = runCatching {
            val obj = JSONObject(context.getSharedPreferences("myschedule", Context.MODE_PRIVATE).getString(CACHE_KEY, "{}") ?: "{}")
            buildMap { obj.keys().forEach { key -> put(key, obj.getString(key)) } }
        }.getOrDefault(emptyMap())
        return bundled + cached
    }

    suspend fun fetchMonth(context: Context, month: YearMonth): Map<String, String> = kotlinx.coroutines.coroutineScope {
        val year = month.year
        val currentYear = LocalDate.now().year
        if (year !in currentYear..(currentYear + 2)) return@coroutineScope emptyMap()
        val prefs = context.getSharedPreferences("myschedule", Context.MODE_PRIVATE)
        val cache = runCatching {
            val obj = JSONObject(prefs.getString(CACHE_KEY, "{}") ?: "{}")
            buildMap { obj.keys().forEach { key -> put(key, obj.getString(key)) } }
        }.getOrDefault(emptyMap())
        val gate = kotlinx.coroutines.sync.Semaphore(4)
        val results = (1..month.lengthOfMonth()).map { day ->
            async(kotlinx.coroutines.Dispatchers.IO) {
                gate.withPermit {
                    val date = month.atDay(day)
                    runCatching {
                        val connection = java.net.URL("https://data.weather.gov.hk/weatherAPI/opendata/lunardate.php?date=$date")
                            .openConnection() as java.net.HttpURLConnection
                        connection.requestMethod = "GET"
                        connection.connectTimeout = 5000
                        connection.readTimeout = 7000
                        connection.setRequestProperty("Accept", "application/json")
                        try {
                            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                            val value = JSONObject(body).optString("LunarDate").trim().replace("閏", "闰").replace("臘", "腊")
                            val label = if (value.endsWith("初一")) value.removeSuffix("初一") else value.takeLast(2)
                            if (label.isNotEmpty() && label != "null") date.toString() to label else null
                        } finally {
                            connection.disconnect()
                        }
                    }.getOrNull()
                }
            }
        }.awaitAll().filterNotNull().toMap()
        if (results.isNotEmpty()) {
            val merged = cache + results
            val json = JSONObject()
            merged.forEach { (key, value) -> json.put(key, value) }
            prefs.edit().putString(CACHE_KEY, json.toString()).apply()
        }
        results
    }
}

private fun shiftColor(name: String, custom: Map<String, Long> = emptyMap()): Color = custom[name]?.let { Color(it.toInt()) } ?: when {
    name.contains("休") -> Color(0xFF269866)
    name.contains("早") -> Color(0xFFF47D35)
    name.contains("中") -> Color(0xFFF2A000)
    name.contains("夜") -> Color(0xFF205B94)
    name.contains("出") -> Color(0xFF713C43)
    else -> Color(0xFF777777)
}
private val defaultShifts = listOf(
    Shift("休息", color = 0xFF269866),
    Shift("早班", "07:00", "15:00", 0xFFF47D35),
    Shift("中班", "15:00", "22:00", 0xFFF2A000),
    Shift("夜班", "22:00", "07:00", 0xFF205B94),
    Shift("出夜", color = 0xFF713C43)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MyScheduleApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MyScheduleApp() {
    val context = LocalContext.current
    var lunarDates by remember { mutableStateOf(HkoLunarCalendar.load(context)) }
    val prefs = remember { context.getSharedPreferences("myschedule", Context.MODE_PRIVATE) }
    var shiftNames by remember { mutableStateOf(prefs.getString("shifts", "休息,早班,中班,夜班,出夜")!!.split(",").filter { it.isNotBlank() }) }
    var cycle by remember { mutableStateOf(prefs.getString("cycle", "早班,早班,中班,中班,夜班,夜班,出夜,休息,休息,休息")!!.split(",").filter { it.isNotBlank() }) }
    var anchor by remember { mutableStateOf(runCatching { LocalDate.parse(prefs.getString("anchor", LocalDate.now().toString())) }.getOrDefault(LocalDate.now())) }
    var overrides by remember { mutableStateOf(runCatching {
        val obj = JSONObject(prefs.getString("overrides", "{}")!!)
        buildMap { obj.keys().forEach { put(it, obj.getString(it)) } }
    }.getOrDefault(emptyMap())) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var selected by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(month) {
        val live = HkoLunarCalendar.fetchMonth(context, month)
        if (live.isNotEmpty()) lunarDates = lunarDates + live
    }
    var tab by remember { mutableIntStateOf(0) }
    var showCycle by remember { mutableStateOf(false) }
    var showEdit by remember { mutableStateOf(false) }
    var showAddShift by remember { mutableStateOf(false) }
    var cycleDraft by remember { mutableStateOf(cycle.joinToString(",")) }
    var cycleDaysLimit by remember { mutableIntStateOf(prefs.getInt("cycleDaysLimit", 365).coerceIn(1, 365)) }
    var durationDraft by remember { mutableStateOf(cycleDaysLimit.toString()) }
    var shiftDraft by remember { mutableStateOf("") }
    var editingShift by remember { mutableStateOf<String?>(null) }
    var shiftColorDraft by remember { mutableStateOf(palette.first()) }
    var shiftColors by remember { mutableStateOf(runCatching {
        val obj = JSONObject(prefs.getString("shiftColors", "{}")!!)
        buildMap { obj.keys().forEach { put(it, obj.getLong(it)) } }
    }.getOrDefault(emptyMap())) }
    fun persistShiftColors(map: Map<String, Long>) {
        shiftColors = map
        val obj = JSONObject()
        map.forEach { (name, color) -> obj.put(name, color) }
        prefs.edit().putString("shiftColors", obj.toString()).apply()
    }

    fun saveCycle(newCycle: List<String>, newAnchor: LocalDate) {
        cycle = newCycle
        anchor = newAnchor
        prefs.edit().putString("cycle", newCycle.joinToString(",")).putString("anchor", newAnchor.toString()).apply()
    }
    fun baseShift(date: LocalDate): String {
        if (cycle.isEmpty()) return "未排班"
        val offset = ChronoUnit.DAYS.between(anchor, date)
        if (offset < 0 || offset >= cycleDaysLimit) return "未排班"
        val index = Math.floorMod(offset, cycle.size.toLong()).toInt()
        return cycle[index]
    }
    fun shownShift(date: LocalDate) = overrides[date.toString()] ?: baseShift(date)
    fun saveOverrides(map: Map<String, String>) {
        overrides = map
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString("overrides", obj.toString()).apply()
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF269D7B), secondary = Color(0xFFF2A000), background = Color(0xFFF5F5F5))) {
        Scaffold(
            containerColor = Color(0xFFF5F5F5),
            topBar = {
                if (tab == 0) Row(
                    Modifier.fillMaxWidth().statusBarsPadding().height(48.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("我的排班", fontWeight = FontWeight.Bold, fontSize = 22.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showEdit = true }, contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)) {
                        Icon(Icons.Default.EditCalendar, null, modifier = Modifier.size(17.dp))
                        Text("调整班次", fontSize = 12.sp)
                    }
                    TextButton(onClick = { cycleDraft = cycle.joinToString(","); showCycle = true }, contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)) {
                        Icon(Icons.Default.Tune, null, modifier = Modifier.size(17.dp))
                        Text("设置循环班表", fontSize = 12.sp)
                    }
                } else TopAppBar(title = { Text(listOf("排班", "班次", "提醒", "统计", "我的")[tab]) }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFFF5F5F5)))
            },
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    val items = listOf("排班", "班次", "提醒", "统计", "我的")
                    val icons = listOf(Icons.Default.Home, Icons.Default.EventNote, Icons.Default.Notifications, Icons.Default.QueryStats, Icons.Default.Settings)
                    items.forEachIndexed { i, label ->
                        NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(icons[i], label) }, label = { Text(label) })
                    }
                }
            }
        ) { padding ->
            when (tab) {
                0 -> CalendarScreen(
                    modifier = Modifier.padding(padding), month = month, selected = selected,
                    shiftFor = { shownShift(it) }, onSelect = { selected = it },
                    onPrev = { month = month.minusMonths(1) }, onNext = { month = month.plusMonths(1) },
                    onEdit = { showEdit = true }, onLongPressDate = { date -> selected = date; showEdit = true }, onCycle = { cycleDraft = cycle.joinToString(","); showCycle = true }, lunarFor = { lunarDates[it.toString()] ?: "" },
                    customColors = shiftColors, cycle = cycle
                )
                1 -> ShiftScreen(Modifier.padding(padding), shiftNames, shiftColors,
                    onAdd = { editingShift = null; shiftDraft = ""; shiftColorDraft = palette.first(); showAddShift = true },
                    onEdit = { name ->
                        editingShift = name; shiftDraft = name
                        shiftColorDraft = shiftColors[name] ?: defaultShifts.firstOrNull { it.name == name }?.color ?: 0xFF777777
                        showAddShift = true
                    },
                    onDelete = { name ->
                        if (shiftNames.size <= 1) {
                            android.widget.Toast.makeText(context, "至少保留一个班次", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                        shiftNames = shiftNames.filterNot { it == name }
                        cycle = cycle.filterNot { it == name }
                        overrides = overrides.filterValues { it != name }
                        persistShiftColors(shiftColors - name)
                        val obj = JSONObject()
                        overrides.forEach { (k, v) -> obj.put(k, v) }
                        prefs.edit().putString("shifts", shiftNames.joinToString(","))
                            .putString("cycle", cycle.joinToString(",")).putString("overrides", obj.toString()).apply()
                        }
                    }
                )
                2 -> SimpleScreen(Modifier.padding(padding), "排班提醒", "提醒功能将在后续版本加入。")
                3 -> StatsScreen(Modifier.padding(padding), month, cycle, overrides, ::baseShift, shiftColors)
                else -> SimpleScreen(Modifier.padding(padding), "我的", "我的排班 · ${BuildConfig.VERSION_NAME}\n数据保存在本机，无需注册账号。")
            }
        }

        if (showCycle) AlertDialog(
            onDismissRequest = { showCycle = false },
            title = { Text("设置循环班表") },
            text = {
                Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("先点击下方候选班次，按顺序排列；点击已选班次可移除。", fontSize = 12.sp, color = Color.Gray)
                    val selectedCycle = cycleDraft.split(",", "，", "\n").map { it.trim() }.filter { it.isNotEmpty() }
                    Text("班次候选", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        shiftNames.chunked(3).forEach { group ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                group.forEach { name ->
                                    AssistChip(onClick = { cycleDraft = (selectedCycle + name).joinToString(",") }, colors = AssistChipDefaults.assistChipColors(containerColor = shiftColor(name, shiftColors).copy(alpha = 0.14f), labelColor = shiftColor(name, shiftColors)), label = { Text("+ $name") })
                                }
                            }
                        }
                    }
                    Text("排列好的班表 · 点击右上角 × 删除", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        selectedCycle.forEachIndexed { index, name ->
                            Box(
                                Modifier.background(shiftColor(name, shiftColors).copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                                    .border(1.dp, shiftColor(name, shiftColors).copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                    .padding(start = 10.dp, end = 22.dp, top = 9.dp, bottom = 9.dp)
                            ) {
                                Text("${index + 1}. $name", color = shiftColor(name, shiftColors), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Box(
                                    Modifier.align(Alignment.TopEnd).size(18.dp).offset(x = 5.dp, y = (-5).dp)
                                        .background(shiftColor(name, shiftColors).copy(alpha = 0.22f), RoundedCornerShape(50))
                                        .clickable { cycleDraft = selectedCycle.filterIndexed { i, _ -> i != index }.joinToString(",") },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "删除班次", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(13.dp))
                                }
                            }
                        }
                    }
                    if (selectedCycle.isEmpty()) Text("还没有添加班次", color = Color.Gray, fontSize = 12.sp)
                    OutlinedTextField(
                        value = durationDraft,
                        onValueChange = { durationDraft = it.filter(Char::isDigit).take(3) },
                        label = { Text("排班持续天数") },
                        supportingText = { Text("最多 365 天；到期后显示“未排班”") },
                        singleLine = true
                    )
                    Text("当前起点：${anchor}（第1个班次）", fontSize = 12.sp, color = Color.Gray)
                    Text("提示：将日历选中日期设为新起点，可从该日重新开始循环。", fontSize = 12.sp)
                }
            },
            confirmButton = { TextButton(onClick = {
                val list = cycleDraft.split(",", "，", "\n").map { it.trim() }.filter { it.isNotEmpty() }.take(365)
                if (list.isNotEmpty()) {
                    cycleDaysLimit = (durationDraft.toIntOrNull() ?: 365).coerceIn(1, 365)
                    durationDraft = cycleDaysLimit.toString()
                    prefs.edit().putInt("cycleDaysLimit", cycleDaysLimit).apply()
                    saveCycle(list, selected)
                    showCycle = false
                }
            }) { Text("保存并以选中日期为起点") } },
            dismissButton = { TextButton(onClick = { showCycle = false }) { Text("取消") } }
        )

        if (showEdit) AlertDialog(
            onDismissRequest = { showEdit = false },
            title = { Text("${selected} · 调整班次") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("选择的新班次只覆盖这一天，不会改变后续循环。", fontSize = 13.sp, color = Color.Gray)
                    shiftNames.forEach { name ->
                        Row(Modifier.fillMaxWidth().clickable {
                            saveOverrides(overrides + (selected.toString() to name))
                            showEdit = false
                        }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(12.dp).background(shiftColor(name, shiftColors), RoundedCornerShape(50)))
                            Spacer(Modifier.width(10.dp))
                            Text(name)
                            Spacer(Modifier.weight(1f))
                            if (shownShift(selected) == name) Text("当前", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                        }
                    }
                    TextButton(onClick = {
                        saveOverrides(overrides - selected.toString())
                        showEdit = false
                    }) { Text("恢复循环自动排班") }
                }
            },
            confirmButton = { TextButton(onClick = { showEdit = false }) { Text("完成") } }
        )

        if (showAddShift) AlertDialog(
            onDismissRequest = { showAddShift = false; editingShift = null },
            title = { Text(if (editingShift == null) "新增班次" else "编辑班次") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(value = shiftDraft, onValueChange = { shiftDraft = it }, label = { Text("班次名称") }, singleLine = true)
                    Text("选择颜色", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        palette.forEach { color ->
                            Box(Modifier.size(30.dp).background(Color(color.toInt()), RoundedCornerShape(50))
                                .border(if (shiftColorDraft == color) 3.dp else 1.dp, Color.DarkGray, RoundedCornerShape(50))
                                .clickable { shiftColorDraft = color })
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = {
                val name = shiftDraft.trim()
                val oldName = editingShift
                if (name.isNotEmpty() && (name !in shiftNames || name == oldName)) {
                    if (oldName == null) shiftNames = shiftNames + name
                    else if (oldName != name) {
                        shiftNames = shiftNames.map { if (it == oldName) name else it }
                        cycle = cycle.map { if (it == oldName) name else it }
                        overrides = overrides.mapValues { if (it.value == oldName) name else it.value }
                        val obj = JSONObject()
                        overrides.forEach { (k, v) -> obj.put(k, v) }
                        prefs.edit().putString("cycle", cycle.joinToString(",")).putString("overrides", obj.toString()).apply()
                    }
                    persistShiftColors((shiftColors - (oldName ?: name)) + (name to shiftColorDraft))
                    prefs.edit().putString("shifts", shiftNames.joinToString(",")).apply()
                    showAddShift = false; editingShift = null; shiftDraft = ""
                }
            }) { Text(if (editingShift == null) "添加" else "保存修改") } },
            dismissButton = { TextButton(onClick = { showAddShift = false; editingShift = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun CalendarScreen(
    modifier: Modifier, month: YearMonth, selected: LocalDate, shiftFor: (LocalDate) -> String, customColors: Map<String, Long>,
    onSelect: (LocalDate) -> Unit, onPrev: () -> Unit, onNext: () -> Unit,
    onEdit: () -> Unit, onLongPressDate: (LocalDate) -> Unit, onCycle: () -> Unit, lunarFor: (LocalDate) -> String, cycle: List<String>
) {
    val today = LocalDate.now()
    // Match the width of a shift badge inside one calendar day cell.
    val calendarBadgeWidth = (LocalConfiguration.current.screenWidthDp.dp - 32.dp) / 7 - 10.dp
    val days = (0 until month.lengthOfMonth()).map { month.atDay(it + 1) }
    val offset = month.atDay(1).dayOfWeek.value % 7
    val cells: List<LocalDate?> = List(offset) { null } + days
    val rows = cells.chunked(7).map { it + List(7 - it.size) { null } }
    val counts = (cycle.distinct() + listOf("休息", "早班", "中班", "夜班", "出夜").filterNot { it in cycle }).map { name -> name to days.count { shiftFor(it) == name } }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().height(25.dp), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
            Text("${month.year}年${month.monthValue}月", fontSize = 18.sp, fontWeight = FontWeight.Medium)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            counts.forEach { (name, count) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.width(calendarBadgeWidth).heightIn(min = 18.dp)
                        .background(shiftColor(name, customColors), RoundedCornerShape(5.dp))
                        .padding(horizontal = 1.dp, vertical = 1.dp), contentAlignment = Alignment.Center) {
                        Text(name, color = Color.White, fontSize = 9.sp, lineHeight = 10.sp,
                            maxLines = 2, textAlign = TextAlign.Center)
                    }
                    Text("${count}次", color = Color.Gray, fontSize = 11.sp)
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Card(
            modifier = Modifier.pointerInput(month) {
                var totalDrag = 0f
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (totalDrag <= -60f) onNext()
                        else if (totalDrag >= 60f) onPrev()
                        totalDrag = 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        totalDrag += dragAmount
                        change.consume()
                    }
                )
            },
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(Modifier.padding(4.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    listOf("日", "一", "二", "三", "四", "五", "六").forEach {
                        Text(it, Modifier.weight(1f).padding(vertical = 4.dp), textAlign = TextAlign.Center, color = Color.Gray, fontSize = 12.sp)
                    }
                }
                rows.forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        week.forEach { date ->
                            Box(Modifier.weight(1f).height(65.dp).padding(2.dp)) {
                                if (date != null) {
                                    val name = shiftFor(date)
                                    val chosen = date == selected
                                    Column(
                                        Modifier.fillMaxSize()
                                            .background(if (chosen) Color(0xFFE8F3EF) else Color.Transparent, RoundedCornerShape(9.dp))
                                            .pointerInput(date) { detectTapGestures(onTap = { onSelect(date) }, onLongPress = { onLongPressDate(date) }) }
                                            .padding(horizontal = 3.dp, vertical = 2.dp),
                                        verticalArrangement = Arrangement.spacedBy(0.dp)
                                    ) {
                                        Row(
                                            Modifier.fillMaxWidth().height(30.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("${date.dayOfMonth}", fontSize = 16.sp, fontWeight = if (date == today) FontWeight.Bold else FontWeight.Normal, color = if (date == today) Color(0xFFE36D79) else Color(0xFF222222))
                                            Spacer(Modifier.width(4.dp))
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                lunarFor(date).take(3).forEach { ch ->
                                                    Text(ch.toString(), fontSize = 7.sp, lineHeight = 8.sp, color = Color(0xFF8A8A8A), maxLines = 1)
                                                }
                                            }
                                        }
                                        Box(Modifier.fillMaxWidth() .heightIn(min = 18.dp).background(shiftColor(name, customColors), RoundedCornerShape(5.dp)).padding(horizontal = 1.dp, vertical = 1.dp), contentAlignment = Alignment.Center) {
                                            Text(name, color = Color.White, fontSize = 9.sp, maxLines = 2, textAlign = TextAlign.Center, lineHeight = 10.sp)
                                        }
                                    }
                                    if (chosen) Box(Modifier.fillMaxSize().background(Color.Transparent, RoundedCornerShape(9.dp)))
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onPrev) { Icon(Icons.Default.ChevronLeft, null); Text("上个月") }
                    TextButton(onClick = onNext) { Text("下个月"); Icon(Icons.Default.ChevronRight, null) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("${selected} 班次", color = Color.Gray, fontSize = 13.sp)
        Card(Modifier.fillMaxWidth().padding(top = 5.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
                val name = shiftFor(selected)
                Box(Modifier.background(shiftColor(name, customColors), RoundedCornerShape(8.dp)).padding(horizontal = 18.dp, vertical = 9.dp)) {
                    Text(name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun ShiftScreen(modifier: Modifier, shifts: List<String>, customColors: Map<String, Long>, onAdd: () -> Unit, onEdit: (String) -> Unit, onDelete: (String) -> Unit) {
    Column(modifier.fillMaxSize().padding(16.dp)) {
        Text("我的班次", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("可先建立常用班次，再将它们编入循环班表。", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 5.dp, bottom = 14.dp))
        shifts.forEach { name ->
            Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).background(shiftColor(name, customColors), RoundedCornerShape(50)))
                    Spacer(Modifier.width(12.dp))
                    Text(name, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onEdit(name) }) { Text("编辑") }
                    TextButton(onClick = { onDelete(name) }) { Text("删除", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Text("新增班次") }
    }
}

@Composable
private fun StatsScreen(modifier: Modifier, month: YearMonth, cycle: List<String>, overrides: Map<String, String>, baseShift: (LocalDate) -> String, customColors: Map<String, Long> = emptyMap()) {
    val counts = (0 until month.lengthOfMonth()).map { month.atDay(it + 1) }.groupingBy { date -> overrides[date.toString()] ?: baseShift(date) }.eachCount()
    // Match the shift badge width and styling used in each calendar day cell.
    val calendarBadgeWidth = (LocalConfiguration.current.screenWidthDp.dp - 32.dp) / 7 - 10.dp
    Column(modifier.fillMaxSize().padding(16.dp)) {
        Text("${month.year}年${month.monthValue}月统计", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        counts.filter { (_, count) -> count > 0 }.toList().sortedBy { (name, _) -> cycle.indexOf(name).let { if (it < 0) Int.MAX_VALUE else it } }.forEach { (name, count) ->
            Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(calendarBadgeWidth).heightIn(min = 18.dp).background(shiftColor(name, customColors), RoundedCornerShape(5.dp)).padding(horizontal = 1.dp, vertical = 1.dp), contentAlignment = Alignment.Center) {
                        Text(name, color = Color.White, fontSize = 9.sp, lineHeight = 10.sp, maxLines = 2, textAlign = TextAlign.Center)
                    }
                    Text("$count 天", Modifier.weight(1f).padding(start = 12.dp), fontWeight = FontWeight.Bold)
                }
            }
        }
        Text("循环长度：${cycle.size} 天", color = Color.Gray, modifier = Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun SimpleScreen(modifier: Modifier, title: String, message: String) {
    Column(modifier.fillMaxSize().padding(20.dp)) {
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(message, color = Color.Gray, lineHeight = 24.sp)
    }
}
