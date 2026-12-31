package com.ztesfyfi.myschedule.ui

import android.widget.NumberPicker
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ztesfyfi.myschedule.data.Shift
import java.time.Duration
import java.time.LocalTime
import java.util.Locale

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ShiftEditorDialog(shift: Shift?, onDismiss: () -> Unit, onSave: (Shift) -> Unit) {
    var name by rememberSaveable(shift?.id) { mutableStateOf(shift?.name.orEmpty()) }
    var start by rememberSaveable(shift?.id) { mutableStateOf(shift?.start.orEmpty()) }
    var end by rememberSaveable(shift?.id) { mutableStateOf(shift?.end.orEmpty()) }
    var color by rememberSaveable(shift?.id) { mutableLongStateOf(shift?.color ?: palette.first()) }
    var error by rememberSaveable(shift?.id) { mutableStateOf("") }
    var editingTime by rememberSaveable(shift?.id) { mutableStateOf("start") }

    val parsedStart = runCatching { LocalTime.parse(start) }.getOrNull()
    val parsedEnd = runCatching { LocalTime.parse(end) }.getOrNull()
    val selectedTime = if (editingTime == "start") parsedStart else parsedEnd
    val pickerTime = selectedTime ?: LocalTime.of(7, 0)
    val duration = if (parsedStart != null && parsedEnd != null && parsedStart != parsedEnd) {
        val raw = Duration.between(parsedStart, parsedEnd).toMinutes()
        if (raw < 0) raw + 1440 else raw
    } else null

    fun updateSelectedTime(hour: Int, minute: Int) {
        val value = String.format(Locale.ROOT, "%02d:%02d", hour, minute)
        if (editingTime == "start") start = value else end = value
        error = ""
    }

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
                    Box(
                        Modifier.weight(1f)
                            .border(
                                2.dp,
                                if (editingTime == "start") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(4.dp)
                            )
                            .clickable { editingTime = "start" }
                    ) {
                        OutlinedTextField(
                            value = start,
                            onValueChange = {},
                            readOnly = true,
                            enabled = false,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("开始时间") },
                            placeholder = { Text("点击选择") },
                            singleLine = true
                        )
                    }
                    Box(
                        Modifier.weight(1f)
                            .border(
                                2.dp,
                                if (editingTime == "end") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(4.dp)
                            )
                            .clickable {
                                editingTime = "end"
                                if (end.isBlank()) {
                                    end = start.ifBlank { "15:00" }.let { value ->
                                        runCatching { LocalTime.parse(value).plusHours(8) }
                                            .getOrElse { LocalTime.of(15, 0) }
                                            .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))
                                    }
                                }
                            }
                    ) {
                        OutlinedTextField(
                            value = end,
                            onValueChange = {},
                            readOnly = true,
                            enabled = false,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("结束时间") },
                            placeholder = { Text("点击选择") },
                            singleLine = true
                        )
                    }
                }
                Text(
                    if (editingTime == "start") "滑动选择开始时间" else "滑动选择结束时间",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    Modifier.fillMaxWidth().height(148.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NumberWheelPicker(
                        value = pickerTime.hour,
                        range = 0..23,
                        description = "班次时间小时",
                        modifier = Modifier.weight(1f),
                        onValueChange = { updateSelectedTime(it, pickerTime.minute) }
                    )
                    Text(":", style = MaterialTheme.typography.headlineMedium)
                    NumberWheelPicker(
                        value = pickerTime.minute,
                        range = 0..59,
                        description = "班次时间分钟",
                        modifier = Modifier.weight(1f),
                        onValueChange = { updateSelectedTime(pickerTime.hour, it) }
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
                    parsedStart != null && parsedEnd != null && parsedStart == parsedEnd ->
                        Text("开始和结束时间不能相同。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    parsedStart != null && parsedEnd != null && duration != null -> {
                        val overnight = parsedEnd < parsedStart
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
                Text(
                    "当前颜色：#${color.toString(16).takeLast(6).uppercase(Locale.ROOT)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    palette.forEachIndexed { index, candidate ->
                        val selectedColor = Color(candidate.toInt())
                        val selected = color == candidate
                        Box(
                            Modifier.size(40.dp)
                                .semantics { contentDescription = "第${index + 1}种颜色" }
                                .clickable(onClickLabel = "选择第${index + 1}种颜色") { color = candidate },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier.size(24.dp)
                                    .background(selectedColor, CircleShape)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        shape = CircleShape
                                    )
                            ) {
                                if (selected) {
                                    androidx.compose.material3.Icon(
                                        Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.align(Alignment.Center).size(14.dp),
                                        tint = shiftContentColor(selectedColor)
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
                    parsedStart != null && parsedEnd != null && parsedStart == parsedEnd -> error = "开始和结束时间不能相同，请调整其中一个时间"
                    else -> onSave(Shift(shift?.id ?: "", clean, start, end, color))
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun NumberWheelPicker(
    value: Int,
    range: IntRange,
    description: String,
    modifier: Modifier = Modifier,
    onValueChange: (Int) -> Unit
) {
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    AndroidView(
        modifier = modifier.height(148.dp),
        factory = { context ->
            NumberPicker(context).apply {
                minValue = range.first
                maxValue = range.last
                wrapSelectorWheel = true
                displayedValues = range.map { String.format(Locale.ROOT, "%02d", it) }.toTypedArray()
                descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
                contentDescription = description
            }
        },
        update = { picker ->
            // Detach the old listener before syncing Compose state into the native view.
            // Programmatic value changes must never be interpreted as user input.
            picker.setOnValueChangedListener(null)
            val safeValue = value.coerceIn(range)
            if (picker.value != safeValue) picker.value = safeValue
            picker.setOnValueChangedListener { _, _, newValue ->
                latestOnValueChange(newValue)
            }
        }
    )
}
