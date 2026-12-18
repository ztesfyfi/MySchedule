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
