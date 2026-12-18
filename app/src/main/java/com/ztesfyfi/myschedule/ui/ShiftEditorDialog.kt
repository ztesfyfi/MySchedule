package com.ztesfyfi.myschedule.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalTime
import java.time.Duration
import java.util.Locale
import androidx.compose.material3.Icon
import androidx.compose.ui.platform.LocalContext
import com.ztesfyfi.myschedule.data.Shift

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ShiftEditorDialog(shift: Shift?, onDismiss: () -> Unit, onSave: (Shift) -> Unit) {
    val context = LocalContext.current
    var name by rememberSaveable(shift?.id) { mutableStateOf(shift?.name.orEmpty()) }
    var start by rememberSaveable(shift?.id) { mutableStateOf(shift?.start.orEmpty()) }
    var end by rememberSaveable(shift?.id) { mutableStateOf(shift?.end.orEmpty()) }
    var color by rememberSaveable(shift?.id) { mutableLongStateOf(shift?.color ?: palette.first()) }
    var error by rememberSaveable(shift?.id) { mutableStateOf("") }

    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f

    fun chooseTime(initial: String, onPicked: (String) -> Unit) {
        val parsed = runCatching { LocalTime.parse(initial) }.getOrDefault(LocalTime.of(7, 0))
        val dialogTheme = if (isDarkTheme) {
            android.R.style.Theme_Material_Dialog_Alert
        } else {
            android.R.style.Theme_Material_Light_Dialog_Alert
        }
        TimePickerDialog(
            context,
            dialogTheme,
            { _, hour, minute -> onPicked(String.format(Locale.ROOT, "%02d:%02d", hour, minute)) },
            parsed.hour,
            parsed.minute,
            true
        ).show()
    }

    val parsedStart = runCatching { LocalTime.parse(start) }.getOrNull()
    val parsedEnd = runCatching { LocalTime.parse(end) }.getOrNull()
    val duration = if (parsedStart != null && parsedEnd != null) {
        val raw = Duration.between(parsedStart, parsedEnd).toMinutes()
        if (raw <= 0) raw + 1440 else raw
    } else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (shift == null) "新增班次" else "编辑班次") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = "" },
                    label = { Text("班次名称") },
                    singleLine = true,
                    supportingText = { Text("1–20 个字符，不能包含逗号或换行") }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = start,
                        onValueChange = {},
                        readOnly = true,
                        modifier = Modifier.weight(1f).clickable { chooseTime(start) { start = it; error = "" } },
                        label = { Text("开始时间") },
                        placeholder = { Text("不设置") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = end,
                        onValueChange = {},
                        readOnly = true,
                        modifier = Modifier.weight(1f).clickable { chooseTime(end) { end = it; error = "" } },
                        label = { Text("结束时间") },
                        placeholder = { Text("不设置") },
                        singleLine = true
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { start = ""; end = ""; error = "" }) { Text("清除时间") }
                }
                when {
                    start.isBlank() && end.isBlank() ->
                        Text("不设置时间：此班次不参与工时统计。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    start.isBlank() || end.isBlank() ->
                        Text("开始和结束时间必须同时设置。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    parsedStart != null && parsedEnd != null && duration != null -> {
                        val overnight = parsedEnd <= parsedStart
                        val hours = duration / 60
                        val minutes = duration % 60
                        Text(
                            (if (overnight) "跨夜班次 · 次日结束 · " else "当日结束 · ") +
                                "时长 ${hours}小时${minutes}分钟",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (overnight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> Text("时间无效，请重新选择。", color = MaterialTheme.colorScheme.error)
                }
                Text("选择颜色（128 色，覆盖赤橙黄绿青蓝紫）", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    palette.forEach { candidate ->
                        Box(Modifier.size(28.dp).padding(1.dp)) {
                            Box(
                                Modifier.size(26.dp)
                                    .background(Color(candidate.toInt()), CircleShape)
                                    .clickable { color = candidate }
                            ) {
                                if (color == candidate) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "已选颜色",
                                        modifier = Modifier.align(Alignment.Center).size(15.dp),
                                        tint = shiftContentColor(Color(candidate.toInt()))
                                    )
                                }
                            }
                        }
                    }
                }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val clean = name.trim()
                when {
                    clean.isBlank() || clean.length > 20 || ',' in clean || '\n' in clean -> error = "请输入有效班次名称"
                    (start.isBlank() != end.isBlank()) -> error = "开始和结束时间必须同时设置"
                    start.isNotBlank() && (parsedStart == null || parsedEnd == null) -> error = "请选择有效的开始和结束时间"
                    else -> onSave(Shift(shift?.id ?: "", clean, start, end, color))
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
