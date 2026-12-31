package com.ztesfyfi.myschedule

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Card
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.ztesfyfi.myschedule.reminder.ReminderScheduler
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
    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) {
            ReminderScheduler.scheduleNext(applicationContext)
        }
    }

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
                    val reminderConfigs = state.data.shifts.associate { it.id to state.reminderSettings.forShift(it.id) }
                    val text = vm.export(state.data, reminderConfigs)
                    withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(target)?.use { it.write(text.toByteArray()) } }
                }.onFailure { vm.reportMessage("导出失败：${it.message}") }.onSuccess { vm.reportMessage("备份导出成功") }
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
                }.onFailure { vm.reportMessage("CSV 导出失败：${it.message}") }.onSuccess { vm.reportMessage("CSV 导出成功") }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { source ->
            scope.launch {
                runCatching {
                    val text = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(source)?.bufferedReader()?.use { it.readText() } }
                    if (text.isNullOrBlank()) error("备份文件为空") else vm.setPendingImport(text)
                }.onFailure { vm.reportMessage("读取失败：${it.message}") }
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
                ScheduleTopBar(
                    tab,
                    onCycle = { if (state.scheduleReadOnlyWarning == null) vm.showDialog(ScheduleDialog.CYCLE) },
                    onEdit = { if (state.scheduleReadOnlyWarning == null) vm.showDialog(ScheduleDialog.DAY_ADJUST) }
                )
                state.scheduleReadOnlyWarning?.let { warning ->
                    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Text(
                            warning,
                            modifier = Modifier.padding(12.dp),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        bottomBar = {
            ScheduleNavigationBar(tab) { tab = it }
        }
    ) { padding ->
        when (tab) {
            0 -> CalendarScreen(
                Modifier.padding(padding), state.data, month, selected, state.lunarDates, state.syncingLunar,
                onSelect = { selectedDay = it.toEpochDay(); monthText = YearMonth.from(it).toString() },
                onMonth = { monthText = it.toString(); selectedDay = it.atDay(1).toEpochDay() },
                onEdit = { vm.showDialog(ScheduleDialog.DAY_ADJUST) }, onLongPress = { selectedDay = it.toEpochDay(); vm.showDialog(ScheduleDialog.DAY_ADJUST) },
                dateFontSize = dateFontSize, lunarFontSize = lunarFontSize, shiftFontSize = shiftFontSize,
                compactCalendar = state.displaySettings.compactCalendar
            )
            1 -> ShiftScreen(Modifier.padding(padding), state.data.shifts,
                onAdd = { vm.showDialog(ScheduleDialog.ADD_SHIFT) }, onEdit = { vm.showDialog(ScheduleDialog.EDIT_SHIFT, it.id) }, onDelete = { vm.showDialog(ScheduleDialog.DELETE_SHIFT, it.id) })
            2 -> ReminderScreen(Modifier.padding(padding), state.data.shifts, state.reminderSettings, onSave = vm::saveReminder)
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

    if (state.dialog == ScheduleDialog.CYCLE) CycleDialog(state.data, selected, onDismiss = vm::dismissDialog, onSave = { cycle, days, anchor ->
        vm.saveCycle(cycle, days, anchor); vm.dismissDialog()
    })
    if (state.dialog == ScheduleDialog.DAY_ADJUST) DayAdjustDialog(state.data, selected, onDismiss = vm::dismissDialog, onSelect = { id ->
        vm.setOverride(selected, id); vm.dismissDialog()
    })
    if (state.dialog == ScheduleDialog.EDIT_SHIFT) {
        val id = state.dialogShiftId
        val shift = id?.let { target -> state.data.shifts.firstOrNull { it.id == target } }
        if (shift != null) ShiftEditorDialog(shift, onDismiss = vm::dismissDialog, onSave = { edited ->
            vm.saveShift(edited, shift.id); vm.dismissDialog()
        })
    }
    if (state.dialog == ScheduleDialog.ADD_SHIFT) ShiftEditorDialog(null, onDismiss = vm::dismissDialog, onSave = { shift ->
        vm.addShift(shift); vm.dismissDialog()
    })
    if (state.dialog == ScheduleDialog.DELETE_SHIFT) {
        val id = state.dialogShiftId
        val shift = id?.let { target -> state.data.shifts.firstOrNull { it.id == target } }
        if (shift != null) DeleteShiftDialog(state.data, shift, onDismiss = vm::dismissDialog, onConfirm = { replacement ->
            vm.deleteShift(shift.id, replacement); vm.dismissDialog()
        })
    }
    if (state.dialog == ScheduleDialog.IMPORT_CONFIRM) {
        val json = state.pendingImport
        if (json != null) ImportConfirmDialog(onDismiss = vm::dismissDialog, onConfirm = {
            vm.importBackup(json); vm.dismissDialog()
        })
    }
}
}
