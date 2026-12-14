package com.ztesfyfi.myschedule.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ztesfyfi.myschedule.data.ScheduleCalculator
import com.ztesfyfi.myschedule.data.ScheduleData
import com.ztesfyfi.myschedule.data.Shift
import com.ztesfyfi.myschedule.data.UNASSIGNED_SHIFT_ID
import java.time.LocalDate

internal val palette: List<Long> = List(128) { index ->
    android.graphics.Color.HSVToColor(floatArrayOf(index * 360f / 128f, 0.78f, 0.92f)).toLong() and 0xFFFFFFFFL
}

@Composable
internal fun shiftColor(shift: Shift): Color = Color(shift.color.toInt())

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CycleDialog(data: ScheduleData, selected: LocalDate, onDismiss: () -> Unit, onSave: (List<String>, Int, LocalDate?) -> Unit) {
    var draft by rememberSaveable(data.cycle) { mutableStateOf(data.cycle.joinToString(",")) }
    var duration by rememberSaveable(data.durationDays) { mutableStateOf(data.durationDays.toString()) }
    var resetAnchor by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf("") }
    val chosen = draft.split(",").filter { it.isNotBlank() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置循环班表") },
        text = {
            Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("点击候选班次追加到循环末尾；点击循环中的班次可移除。", style = MaterialTheme.typography.bodySmall)
                Text("候选班次", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    data.shifts.forEach { shift ->
                        AssistChip(onClick = { draft = (chosen + shift.id).joinToString(",") }, label = { Text("+ ${shift.name}") })
                    }
                }
                Text("循环顺序", fontWeight = FontWeight.SemiBold)
                if (chosen.isEmpty()) Text("尚未添加班次", color = MaterialTheme.colorScheme.error)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    chosen.forEachIndexed { index, id ->
                        val shift = data.shiftById(id) ?: return@forEachIndexed
                        Row(Modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            AssistChip(onClick = { draft = chosen.filterIndexed { i, _ -> i != index }.joinToString(",") },
                                label = { Text("${index + 1}. ${shift.name}") },
                                trailingIcon = { Icon(Icons.Default.Close, contentDescription = "移除 ${shift.name}", modifier = Modifier.size(16.dp)) })
                        }
                    }
                }
                OutlinedTextField(duration, { duration = it.filter(Char::isDigit).take(4) }, label = { Text("排班持续天数") },
                    supportingText = { Text("1–3650 天；仅修改天数不会重置循环起点") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(resetAnchor, { resetAnchor = it })
                    Text("同时以选中日期 $selected 为新起点")
                }
                if (resetAnchor) Text("注意：保存后，从该日期开始的基础循环将重新计算。", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Text("当前循环起点：${data.anchor}；天数修改默认保留原起点。", style = MaterialTheme.typography.bodySmall)
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = {
            val days = duration.toIntOrNull()
            when {
                chosen.isEmpty() -> error = "循环班表不能为空"
                days == null || days !in 1..3650 -> error = "持续天数应在 1–3650 天之间"
                else -> onSave(chosen, days, selected.takeIf { resetAnchor })
            }
        }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DayAdjustDialog(data: ScheduleData, selected: LocalDate, onDismiss: () -> Unit, onSelect: (String?) -> Unit) {
    val current = ScheduleCalculator.shiftFor(data, selected)
    AlertDialog(onDismissRequest = onDismiss, title = { Text("$selected · 调整班次") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("单日调整只影响当天，不会改变后续循环相位。", style = MaterialTheme.typography.bodySmall)
                data.shifts.forEach { shift ->
                    AssistChip(onClick = { onSelect(shift.id) }, label = { Text(shift.name) },
                        trailingIcon = { if (current == shift.id) Text("当前") })
                }
                AssistChip(onClick = { onSelect(UNASSIGNED_SHIFT_ID) }, label = { Text("未排班") },
                    trailingIcon = { if (current == UNASSIGNED_SHIFT_ID) Text("当前") })
                TextButton(onClick = { onSelect(null) }) { Text("恢复循环自动排班") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ShiftEditorDialog(shift: Shift?, onDismiss: () -> Unit, onSave: (Shift) -> Unit) {
    var name by rememberSaveable(shift?.id) { mutableStateOf(shift?.name.orEmpty()) }
    var start by rememberSaveable(shift?.id) { mutableStateOf(shift?.start.orEmpty()) }
    var end by rememberSaveable(shift?.id) { mutableStateOf(shift?.end.orEmpty()) }
    var color by rememberSaveable(shift?.id) { mutableLongStateOf(shift?.color ?: palette.first()) }
    var error by rememberSaveable { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (shift == null) "新增班次" else "编辑班次") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("班次名称") }, singleLine = true,
                    supportingText = { Text("1–20 个字符，不能包含逗号或换行") })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(start, { start = it.take(5) }, modifier = Modifier.weight(1f), label = { Text("开始时间") }, placeholder = { Text("07:00") }, singleLine = true)
                    OutlinedTextField(end, { end = it.take(5) }, modifier = Modifier.weight(1f), label = { Text("结束时间") }, placeholder = { Text("15:00") }, singleLine = true)
                }
                Text("结束时间早于开始时间时按跨夜处理。", style = MaterialTheme.typography.bodySmall)
                Text("选择颜色（128 色，覆盖赤橙黄绿青蓝紫）", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    palette.forEach { candidate ->
                        Box(Modifier.size(28.dp).padding(1.dp)) {
                            Box(Modifier.fillMaxWidth().size(26.dp).background(Color(candidate.toInt()), androidx.compose.foundation.shape.CircleShape)
                                .clickable { color = candidate }) {
                                if (color == candidate) Icon(Icons.Default.Close, null, modifier = Modifier.align(Alignment.Center).size(15.dp), tint = Color.White)
                            }
                        }
                    }
                }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = {
            val clean = name.trim()
            if (clean.isBlank() || clean.length > 20 || ',' in clean || '\n' in clean) error = "请输入有效班次名称"
            else if (!validTime(start) || !validTime(end)) error = "时间格式应为 HH:mm"
            else onSave(Shift(shift?.id ?: "", clean, start, end, color))
        }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}

private fun validTime(value: String): Boolean = value.isEmpty() || Regex("(?:[01]\\d|2[0-3]):[0-5]\\d").matches(value)

@Composable
internal fun DeleteShiftDialog(data: ScheduleData, shift: Shift, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val others = data.shifts.filterNot { it.id == shift.id }
    var replacement by rememberSaveable(shift.id) { mutableStateOf(others.first().id) }
    var expanded by remember { mutableStateOf(false) }
    val cycleCount = data.cycle.count { it == shift.id }
    val overrideCount = data.overrides.values.count { it == shift.id }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("删除“${shift.name}”？") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("该班次出现在 $cycleCount 个循环位置和 $overrideCount 条单日调整中。删除后这些记录将替换为下方班次，不会直接丢失。")
            Box {
                OutlinedButton({ expanded = true }) { Text("替代班次：${data.shiftById(replacement)?.name.orEmpty()}") }
                DropdownMenu(expanded, { expanded = false }) {
                    others.forEach { option -> DropdownMenuItem({ Text(option.name) }, { replacement = option.id; expanded = false }) }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = { onConfirm(replacement) }) { Text("删除并替换", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}

@Composable
internal fun ImportConfirmDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, title = { Text("恢复备份？") },
    text = { Text("当前排班数据将被备份内容完全替换。建议先导出当前数据。") },
    confirmButton = { TextButton(onClick = onConfirm) { Text("确认恢复") } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
)
