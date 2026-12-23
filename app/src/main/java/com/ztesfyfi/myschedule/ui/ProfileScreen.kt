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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
internal fun ProfileScreen(
    modifier: Modifier, onExport: () -> Unit, onImport: () -> Unit,
    dateFontSize: Float, lunarFontSize: Float, shiftFontSize: Float,
    onDateFontSize: (Float) -> Unit, onLunarFontSize: (Float) -> Unit, onShiftFontSize: (Float) -> Unit,
    themeMode: String, compactCalendar: Boolean,
    onThemeMode: (String) -> Unit, onCompactCalendar: (Boolean) -> Unit
) = Column(
    modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(ScheduleDimens.screenPadding), verticalArrangement = Arrangement.spacedBy(12.dp)
) {
    Text("我的", style = MaterialTheme.typography.headlineSmall)
    Text("显示设置", style = MaterialTheme.typography.titleMedium)
    FontSizeSetting("公历日期字体", dateFontSize, 12f, 28f, onDateFontSize)
    FontSizeSetting("农历字体", lunarFontSize, 8f, 18f, onLunarFontSize)
    FontSizeSetting("班次字体", shiftFontSize, 8f, 18f, onShiftFontSize)
    Text("主题模式", style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (mode, label) ->
            androidx.compose.material3.FilterChip(selected = themeMode == mode, onClick = { onThemeMode(mode) }, label = { Text(label) })
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)) {
            Text("月历简洁模式", style = MaterialTheme.typography.titleSmall)
            Text("隐藏班次统计图例和选中日期详情，保留公历、农历与班次。", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        androidx.compose.material3.Switch(checked = compactCalendar, onCheckedChange = onCompactCalendar, modifier = Modifier.semantics { contentDescription = "月历简洁模式" })
    }
    Text("我的排班 · ${BuildConfig.VERSION_NAME}\n排班数据保存在本机，无需注册账号。", color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text("数据备份", style = MaterialTheme.typography.titleMedium)
    Text("导出包含班次、循环、起点、持续天数、单日调整，以及每个班次的上班/下班提醒时间、声音和震动偏好。恢复备份会替换当前排班与班次提醒配置。", color = MaterialTheme.colorScheme.onSurfaceVariant)
    androidx.compose.material3.Button(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text("导出 JSON 备份") }
    androidx.compose.material3.OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("从备份恢复") }
    Text("农历数据：内置本年度至两年后；显示月份会按需与香港天文台同步，成功同步后 30 天内不重复请求。离线时使用最近缓存。", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}


@Composable
private fun FontSizeSetting(label: String, value: Float, min: Float, max: Float, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label)
            Text("${value.toInt()} sp", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.material3.Slider(value = value, onValueChange = onChange, valueRange = min..max, steps = (max - min).toInt() - 1, modifier = Modifier.semantics { contentDescription = "$label 字号" })
    }
}
