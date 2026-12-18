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


@Composable
internal fun ShiftScreen(modifier: Modifier, shifts: List<Shift>, onAdd: () -> Unit, onEdit: (Shift) -> Unit, onDelete: (Shift) -> Unit) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(ScheduleDimens.screenPadding)) {
        Text("我的班次", style = MaterialTheme.typography.headlineSmall)
        Text("建立班次后，可将它们编入循环班表。", Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        shifts.forEach { shift ->
            Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).background(shiftColor(shift), androidx.compose.foundation.shape.CircleShape))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(shift.name, fontWeight = FontWeight.Medium)
                        if (shift.start.isNotBlank() && shift.end.isNotBlank()) Text("${shift.start} – ${shift.end}", color = Color.Gray, fontSize = 12.sp)
                    }
                    TextButton({ onEdit(shift) }) { Text("编辑") }
                    TextButton({ onDelete(shift) }, enabled = shifts.size > 1) { Text("删除", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        androidx.compose.material3.Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("新增班次") }
    }
}
