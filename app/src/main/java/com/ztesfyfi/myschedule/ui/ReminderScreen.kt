package com.ztesfyfi.myschedule.ui

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.ztesfyfi.myschedule.data.ReminderSettings
import com.ztesfyfi.myschedule.data.Shift
import com.ztesfyfi.myschedule.data.ShiftReminderConfig
import com.ztesfyfi.myschedule.reminder.ReminderScheduler

@Composable
internal fun ReminderScreen(
    modifier: Modifier,
    shifts: List<Shift>,
    settings: ReminderSettings,
    onSave: (String, ShiftReminderConfig) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var permissionRefresh by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissionRefresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notificationGranted = remember(permissionRefresh) {
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val exactAlarmGranted = remember(permissionRefresh) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || ReminderScheduler.canUseExactAlarms(context)
    }
    var pendingSave by remember { mutableStateOf<Pair<String, ShiftReminderConfig>?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pendingSave?.let { (id, config) ->
            if (granted) onSave(id, config)
            else Toast.makeText(context, "未授予通知权限，提醒无法显示", Toast.LENGTH_LONG).show()
        }
        pendingSave = null
    }

    var editorShiftId by remember { mutableStateOf<String?>(null) }
    var editorIsStart by remember { mutableStateOf(true) }
    var editorIndex by remember { mutableStateOf(-1) }
    var minutesText by remember { mutableStateOf("") }

    fun saveConfig(id: String, config: ShiftReminderConfig) {
        if ((config.startEnabled || config.endEnabled) && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingSave = id to config
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else onSave(id, config)
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("排班提醒", style = MaterialTheme.typography.headlineSmall)
        if (Build.VERSION.SDK_INT >= 33) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (notificationGranted) "通知权限已开启" else "通知权限未开启",
                        fontWeight = FontWeight.SemiBold,
                        color = if (notificationGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                    Text(
                        if (notificationGranted) "系统允许显示排班提醒通知。"
                        else "未授权时，即使提醒已到时间，系统也不会显示通知。请授予通知权限。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!notificationGranted) {
                        Button(onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                            Text("授予通知权限")
                        }
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (exactAlarmGranted) "精确闹钟权限已开启" else "精确闹钟权限未开启",
                        fontWeight = FontWeight.SemiBold,
                        color = if (exactAlarmGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                    Text(
                        if (exactAlarmGranted) "系统可按设定时间安排精确提醒。"
                        else "未授权时将使用系统后台任务，提醒可能延迟；开启后可提高触发准时性。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!exactAlarmGranted) {
                        Button(onClick = {
                            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                            runCatching { context.startActivity(intent) }
                        }) { Text("开启精确闹钟权限") }
                    }
                }
            }
        }
        Text(
            "每个班次独立设置。上班和下班提醒分别控制，提前时间可自由添加、修改或删除。",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        shifts.forEach { shift ->
            val config = settings.forShift(shift.id)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(shift.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (shift.startTime == null || shift.endTime == null) {
                        Text(
                            "此班次未设置上下班时间，无法设置上班或下班提醒。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("上班提醒")
                            Text("按班次开始时间触发", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = config.startEnabled, enabled = shift.startTime != null && shift.endTime != null, onCheckedChange = { saveConfig(shift.id, config.copy(startEnabled = it)) })
                    }
                    config.startMinutesBefore.forEachIndexed { index, minutes ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(if (minutes == 0) "上班时提醒" else "上班前 $minutes 分钟")
                            Row {
                                TextButton(enabled = shift.startTime != null && shift.endTime != null, onClick = {
                                    editorShiftId = shift.id; editorIsStart = true; editorIndex = index; minutesText = minutes.toString()
                                }) { Text("修改") }
                                TextButton(enabled = shift.startTime != null && shift.endTime != null, onClick = {
                                    saveConfig(shift.id, config.copy(startMinutesBefore = config.startMinutesBefore.toMutableList().also { it.removeAt(index) }))
                                }) { Text("删除") }
                            }
                        }
                    }
                    TextButton(enabled = shift.startTime != null && shift.endTime != null, onClick = {
                        editorShiftId = shift.id; editorIsStart = true; editorIndex = -1; minutesText = ""
                    }) { Text("＋ 添加上班提醒时间") }

                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("下班提醒")
                            Text("自动处理跨夜班次", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = config.endEnabled, enabled = shift.startTime != null && shift.endTime != null, onCheckedChange = { saveConfig(shift.id, config.copy(endEnabled = it)) })
                    }
                    config.endMinutesBefore.forEachIndexed { index, minutes ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(if (minutes == 0) "下班时提醒" else "下班前 $minutes 分钟")
                            Row {
                                TextButton(enabled = shift.startTime != null && shift.endTime != null, onClick = {
                                    editorShiftId = shift.id; editorIsStart = false; editorIndex = index; minutesText = minutes.toString()
                                }) { Text("修改") }
                                TextButton(enabled = shift.startTime != null && shift.endTime != null, onClick = {
                                    saveConfig(shift.id, config.copy(endMinutesBefore = config.endMinutesBefore.toMutableList().also { it.removeAt(index) }))
                                }) { Text("删除") }
                            }
                        }
                    }
                    TextButton(enabled = shift.startTime != null && shift.endTime != null, onClick = {
                        editorShiftId = shift.id; editorIsStart = false; editorIndex = -1; minutesText = ""
                    }) { Text("＋ 添加下班提醒时间") }

                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("提醒声音")
                        Switch(checked = config.soundEnabled, onCheckedChange = { saveConfig(shift.id, config.copy(soundEnabled = it)) })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("震动")
                        Switch(checked = config.vibrationEnabled, onCheckedChange = { saveConfig(shift.id, config.copy(vibrationEnabled = it)) })
                    }
                    Text(
                        "提前时间可设置 0–1440 分钟；不添加时间或关闭对应开关即可不提醒。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Text(
            "提醒按照实际排班执行：循环班表和单日特殊调整决定当天班次；节假日若实际安排上班则照常提醒，调整为休息则不提醒。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    val targetShiftId = editorShiftId
    if (targetShiftId != null) {
        val valid = minutesText.toIntOrNull()?.let { it in 0..1440 } == true
        AlertDialog(
            onDismissRequest = { editorShiftId = null },
            title = { Text(if (editorIndex < 0) "添加提醒时间" else "修改提醒时间") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (editorIsStart) "上班前提前多少分钟提醒？" else "下班前提前多少分钟提醒？")
                    OutlinedTextField(
                        value = minutesText,
                        onValueChange = { value -> if (value.length <= 4 && value.all(Char::isDigit)) minutesText = value },
                        label = { Text("提前分钟数") },
                        suffix = { Text("分钟") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = minutesText.isNotEmpty() && !valid
                    )
                    Text("填写 0 表示到达上下班时间时提醒；最大 1440 分钟。", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(enabled = valid && shifts.any { it.id == targetShiftId && it.startTime != null && it.endTime != null }, onClick = {
                    val minutes = minutesText.toInt()
                    val current = settings.forShift(targetShiftId)
                    if (editorIsStart) {
                        val values = current.startMinutesBefore.toMutableList()
                        if (editorIndex >= 0 && editorIndex < values.size) values[editorIndex] = minutes else values.add(minutes)
                        saveConfig(targetShiftId, current.copy(startMinutesBefore = values.distinct().sortedDescending()))
                    } else {
                        val values = current.endMinutesBefore.toMutableList()
                        if (editorIndex >= 0 && editorIndex < values.size) values[editorIndex] = minutes else values.add(minutes)
                        saveConfig(targetShiftId, current.copy(endMinutesBefore = values.distinct().sortedDescending()))
                    }
                    editorShiftId = null
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editorShiftId = null }) { Text("取消") } }
        )
    }
}
