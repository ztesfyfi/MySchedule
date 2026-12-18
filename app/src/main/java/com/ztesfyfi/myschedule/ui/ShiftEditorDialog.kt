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
                                if (color == candidate) Icon(Icons.Default.Close, null, modifier = Modifier.align(Alignment.Center).size(15.dp), tint = shiftContentColor(Color(candidate.toInt())))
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
private fun validTime(value: String): Boolean = value.isEmpty() || Regex("(?:[01]\\d|2[0-3]):[0-5]\\d").matches(value)
