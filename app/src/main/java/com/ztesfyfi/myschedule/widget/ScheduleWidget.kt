package com.ztesfyfi.myschedule.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.clickable
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.glance.unit.FontWeight
import androidx.glance.unit.dp
import androidx.glance.unit.sp
import androidx.glance.color.ColorProvider
import androidx.glance.GlanceTheme
import com.ztesfyfi.myschedule.MainActivity
import com.ztesfyfi.myschedule.data.ScheduleCalculator
import com.ztesfyfi.myschedule.data.ScheduleCodec
import java.time.LocalDate
import org.json.JSONObject
import android.graphics.Color

class ScheduleWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val raw = context.getSharedPreferences("schedule_widget", Context.MODE_PRIVATE)
            .getString("schedule_json", null)
        val data = raw?.let { runCatching { ScheduleCodec.decode(it) }.getOrNull() }
        val today = LocalDate.now()
        val entries = listOf(today, today.plusDays(1)).map { date ->
            val shift = data?.let { schedule ->
                schedule.shiftById(ScheduleCalculator.shiftFor(schedule, date))
            }
            Triple(date, shift?.name ?: "暂无排班", shift?.let { it.start to it.end })
        }
        provideContent {
            Column(
                modifier = GlanceModifier.fillMaxSize()
                    .background(GlanceTheme.colors.surface)
                    .clickable(actionStartActivity<MainActivity>())
                    .padding(12.dp),
                verticalAlignment = Alignment.Vertical.CenterVertically
            ) {
                Text("我的排班", style = TextStyle(fontWeight = FontWeight.Bold, color = GlanceTheme.colors.primary, fontSize = 15.sp))
                Spacer(GlanceModifier.size(6.dp))
                entries.forEachIndexed { index, entry ->
                    Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                        Column(modifier = GlanceModifier.defaultWeight()) {
                            Text(if (index == 0) "今天 · ${entry.first.monthValue}/${entry.first.dayOfMonth}" else "明天 · ${entry.first.monthValue}/${entry.first.dayOfMonth}",
                                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 12.sp))
                            Text(entry.second, style = TextStyle(color = GlanceTheme.colors.primary, fontWeight = FontWeight.Bold, fontSize = 18.sp))
                        }
                        val time = entry.third?.let { (start, end) ->
                            if (start.isBlank() || end.isBlank()) "未设置时间" else "$start – $end"
                        } ?: "休息 / 未排班"
                        Text(time, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp))
                    }
                    if (index == 0) Spacer(GlanceModifier.size(10.dp))
                }
            }
        }
    }
}

class ScheduleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ScheduleWidget()
}
