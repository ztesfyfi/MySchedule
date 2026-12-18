package com.ztesfyfi.myschedule.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ztesfyfi.myschedule.data.ScheduleData
import com.ztesfyfi.myschedule.data.Shift

@Composable
internal fun DeleteShiftDialog(data: ScheduleData, shift: Shift, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val others = data.shifts.filterNot { it.id == shift.id }
    var replacement by rememberSaveable(shift.id) { mutableStateOf(others.first().id) }
    var expanded by remember { mutableStateOf(false) }
    val cycleCount = data.cycle.count { it == shift.id }
    val overrideCount = data.overrides.values.count { it == shift.id }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("删除“${shift.name}”？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("该班次出现在 $cycleCount 个循环位置和 $overrideCount 条单日调整中。删除后这些记录将替换为下方班次，不会直接丢失。")
                Box {
                    OutlinedButton(onClick = { expanded = true }) { Text("替代班次：${data.shiftById(replacement)?.name.orEmpty()}") }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        others.forEach { option ->
                            DropdownMenuItem(text = { Text(option.name) }, onClick = { replacement = option.id; expanded = false })
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(replacement) }) { Text("删除并替换", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}