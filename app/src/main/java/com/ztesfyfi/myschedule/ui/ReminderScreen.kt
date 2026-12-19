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
import androidx.compose.foundation.layout.weight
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
internal fun ReminderScreen(
    modifier: Modifier,
    settings: com.ztesfyfi.myschedule.data.ReminderSettings,
    onSave: (com.ztesfyfi.myschedule.data.ReminderSettings) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var minutesText by androidx.compose.runtime.saveable.rememberSaveable(settings.minutesBefore) {
        androidx.compose.runtime.mutableStateOf(settings.minutesBefore.toString())
    }
    val minutes = minutesText.toIntOrNull()?.coerceIn(0, 1440) ?: settings.minutesBefore
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onSave(settings.copy(enabled = true, minutesBefore = minutes))
        else android.widget.Toast.makeText(context, "未授予通知权限，提醒无法显示", android.widget.Toast.LENGTH_LONG).show()
    }

    Column(
        modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("排班提醒", style = MaterialTheme.typography.headlineSmall)
        Text(
            "根据排班表中下一班次的开始时间自动提醒，不再按每天固定时刻提醒。",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text("上班前提醒", style = MaterialTheme.typography.titleMedium)
                Text(if (settings.enabled) "已开启" else "已关闭", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.Switch(
                checked = settings.enabled,
                onCheckedChange = { enabled ->
                    if (!enabled) onSave(settings.copy(enabled = false))
                    else if (android.os.Build.VERSION.SDK_INT >= 33) {
                        permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else onSave(settings.copy(enabled = true, minutesBefore = minutes))
                }
            )
        }
        androidx.compose.material3.OutlinedTextField(
            value = minutesText,
            onValueChange = { value ->
                if (value.length <= 4 && value.all(Char::isDigit)) minutesText = value
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("提前分钟数 N") },
            suffix = { Text("分钟") },
            singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
            ),
            supportingText = { Text("范围 0–1440；0 表示上班开始时提醒。") },
            isError = minutesText.toIntOrNull()?.let { it !in 0..1440 } ?: true
        )
        androidx.compose.material3.Button(
            onClick = { onSave(settings.copy(minutesBefore = minutes)) },
            enabled = minutesText.toIntOrNull()?.let { it in 0..1440 } == true,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("保存提醒设置")
        }
        Text(
            "只对设置了开始时间的班次生效；休息或未设置时间的班次会自动跳过。修改排班、循环或单日调整后，会自动重新计算下一次提醒。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
    }
}
