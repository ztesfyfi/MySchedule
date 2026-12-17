package com.ztesfyfi.myschedule

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dagger.hilt.android.AndroidEntryPoint
import com.ztesfyfi.myschedule.data.ScheduleStatistics
import com.ztesfyfi.myschedule.ui.CalendarScreen
import com.ztesfyfi.myschedule.ui.CycleDialog
import com.ztesfyfi.myschedule.ui.DayAdjustDialog
import com.ztesfyfi.myschedule.ui.DeleteShiftDialog
import com.ztesfyfi.myschedule.ui.ImportConfirmDialog
import com.ztesfyfi.myschedule.ui.ReminderScreen
import com.ztesfyfi.myschedule.ui.ScheduleNavigationBar
import com.ztesfyfi.myschedule.ui.ScheduleTopBar
import com.ztesfyfi.myschedule.ui.ShiftEditorDialog
import com.ztesfyfi.myschedule.ui.ProfileScreen
import com.ztesfyfi.myschedule.ui.ShiftScreen
import com.ztesfyfi.myschedule.ui.StatsScreen
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val configuration = LocalConfiguration.current
            val baseDensity = LocalDensity.current
            val widthScale = configuration.screenWidthDp / 393f
            val heightScale = configuration.screenHeightDp / 852f
            val uiScale = minOf(widthScale, heightScale).coerceIn(0.85f, 1.15f)
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density * uiScale,
                    fontScale = baseDensity.fontScale
                )
            ) {
                ScheduleApp()
            }
        }
    }
}

@Composable
private fun ScheduleApp() {
    val context = LocalContext.current
    val vm: ScheduleViewModel = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val darkTheme = when (state.displaySettings.themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(colorScheme = if (darkTheme) darkColorScheme(primary = Color(0xFF65C7A5), secondary = Color(0xFFFFC15A)) else lightColorScheme(primary = Color(0xFF269D7B), secondary = Color(0xFFF2A000))) {
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var monthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val month = runCatching { YearMonth.parse(monthText) }.getOrDefault(YearMonth.now())
    var selectedDay by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    val selected = LocalDate.ofEpochDay(selectedDay)
    var showCycle by rememberSaveable { mutableStateOf(false) }
    var showEdit by rememberSaveable { mutableStateOf(false) }
    var editingShiftId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddShift by rememberSaveable { mutableStateOf(false) }
    var deletingShiftId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingImport by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val dateFontSize = state.displaySettings.dateFontSize
    val lunarFontSize = state.displaySettings.lunarFontSize
    val shiftFontSize = state.displaySettings.shiftFontSize

    LaunchedEffect(month) { vm.syncLunar(month) }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            vm.consumeMessage()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { target ->
            scope.launch {
                runCatching {
                    val text = vm.export(state.data)
                    withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(target)?.use { it.write(text.toByteArray()) } }
                }.onFailure { Toast.makeText(context, "导出失败：${it.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { target ->
            scope.launch {
                runCatching {
                    val csv = ScheduleStatistics.monthlyCsv(state.data, month)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(target)?.use { output ->
                            output.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                            output.write(csv.toByteArray(Charsets.UTF_8))
                        } ?: error("无法创建 CSV 文件")
                    }
                }.onFailure { Toast.makeText(context, "CSV 导出失败：${it.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { source ->
            scope.launch {
                runCatching {
                    val text = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(source)?.bufferedReader()?.use { it.readText() } }
                    if (text.isNullOrBlank()) error("备份文件为空") else pendingImport = text
                }.onFailure { Toast.makeText(context, "读取失败：${it.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { ScheduleTopBar(tab, onCycle = { showCycle = true }, onEdit = { showEdit = true }) },
        bottomBar = {
            ScheduleNavigationBar(tab) { tab = it }
        }
    ) { padding ->
        when (tab) {
            0 -> CalendarScreen(
                Modifier.padding(padding), state.data, month, selected, state.lunarDates, state.syncingLunar,
                onSelect = { selectedDay = it.toEpochDay(); monthText = YearMonth.from(it).toString() },
                onMonth = { monthText = it.toString(); selectedDay = it.atDay(1).toEpochDay() },
                onEdit = { showEdit = true }, onLongPress = { selectedDay = it.toEpochDay(); showEdit = true },
                dateFontSize = dateFontSize, lunarFontSize = lunarFontSize, shiftFontSize = shiftFontSize,
                compactCalendar = state.displaySettings.compactCalendar
            )
            1 -> ShiftScreen(Modifier.padding(padding), state.data.shifts,
                onAdd = { showAddShift = true }, onEdit = { editingShiftId = it.id }, onDelete = { deletingShiftId = it.id })
            2 -> ReminderScreen(Modifier.padding(padding), state.reminderSettings, onSave = vm::saveReminder)
            3 -> StatsScreen(Modifier.padding(padding), state.data, month, onMonth = { monthText = it.toString() },
                onExportCsv = { csvLauncher.launch("MySchedule-${month}.csv") })
            else -> ProfileScreen(
                Modifier.padding(padding),
                onExport = { exportLauncher.launch("MySchedule-backup-${LocalDate.now()}.json") },
                onImport = { importLauncher.launch(arrayOf("application/json", "text/*")) },
                dateFontSize = dateFontSize, lunarFontSize = lunarFontSize, shiftFontSize = shiftFontSize,
                onDateFontSize = { vm.setDateFontSize(it) }, onLunarFontSize = { vm.setLunarFontSize(it) }, onShiftFontSize = { vm.setShiftFontSize(it) },
                themeMode = state.displaySettings.themeMode, compactCalendar = state.displaySettings.compactCalendar,
                onThemeMode = vm::setThemeMode, onCompactCalendar = vm::setCompactCalendar
            )
        }
    }

    if (showCycle) CycleDialog(state.data, selected, onDismiss = { showCycle = false }, onSave = { cycle, days, anchor ->
        vm.saveCycle(cycle, days, anchor); showCycle = false
    })
    if (showEdit) DayAdjustDialog(state.data, selected, onDismiss = { showEdit = false }, onSelect = { id ->
        vm.setOverride(selected, id); showEdit = false
    })
    editingShiftId?.let { id -> ShiftEditorDialog(state.data.shifts.firstOrNull { it.id == id }, onDismiss = { editingShiftId = null },
        onSave = { shift -> vm.saveShift(shift, id); editingShiftId = null }) }
    if (showAddShift) ShiftEditorDialog(null, onDismiss = { showAddShift = false }, onSave = { shift ->
        vm.addShift(shift); showAddShift = false
    })
    deletingShiftId?.let { id ->
        val shift = state.data.shifts.firstOrNull { it.id == id }
        if (shift != null) DeleteShiftDialog(state.data, shift, onDismiss = { deletingShiftId = null }, onConfirm = { replacement ->
            vm.deleteShift(id, replacement); deletingShiftId = null
        })
    }
    pendingImport?.let { json ->
        ImportConfirmDialog(onDismiss = { pendingImport = null }, onConfirm = { vm.importBackup(json); pendingImport = null })
    }
    }
}
