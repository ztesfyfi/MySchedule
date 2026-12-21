package com.ztesfyfi.myschedule.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ztesfyfi.myschedule.data.ScheduleCalculator
import com.ztesfyfi.myschedule.data.ScheduleData
import com.ztesfyfi.myschedule.data.UNASSIGNED_SHIFT_ID
import java.time.LocalDate

@Composable
internal fun DayAdjustDialog(data: ScheduleData, selected: LocalDate, onDismiss: () -> Unit, onSelect: (String?) -> Unit) {
    val current = ScheduleCalculator.shiftFor(data, selected)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$selected · 调整班次") },
        text = {
            Column(
                Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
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
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } }
    )
}