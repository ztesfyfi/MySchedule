package com.ztesfyfi.myschedule.widget

import android.content.Context
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.ztesfyfi.myschedule.MainActivity
import com.ztesfyfi.myschedule.data.ScheduleCalculator
import com.ztesfyfi.myschedule.data.ScheduleCodec
import java.time.LocalDate

private data class WidgetEntry(
    val date: LocalDate,
    val name: String,
    val times: Pair<String, String>?,
    val color: Int,
    val isOverride: Boolean
)

class ScheduleWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val raw = context.getSharedPreferences("schedule_widget", Context.MODE_PRIVATE)
            .getString("schedule_json", null)
        val data = raw?.let { runCatching { ScheduleCodec.decode(it) }.getOrNull() }
        val today = LocalDate.now()
        val entries = listOf(today, today.plusDays(1)).map { date ->
            val shift = data?.let { schedule ->
                ScheduleCalculator.shiftFor(schedule, date)?.let(schedule::shiftById)
            }
            WidgetEntry(
                date = date,
                name = shift?.name ?: "暂无排班",
                times = shift?.let { it.start to it.end },
                color = shift?.color?.toInt() ?: 0xFF777777.toInt(),
                isOverride = date.toString() in (data?.overrides ?: emptyMap())
            )
        }

        provideContent {
            Column(
                modifier = GlanceModifier.fillMaxSize()
                    .background(GlanceTheme.colors.surface)
                    .clickable(actionStartActivity<MainActivity>())
                    .padding(12.dp),
                verticalAlignment = Alignment.Vertical.CenterVertically
            ) {
                Text(
                    "我的排班",
                    style = TextStyle(
                        fontWeight = FontWeight.Bold,
                        color = GlanceTheme.colors.primary,
                        fontSize = 15.sp
                    )
                )
                Spacer(GlanceModifier.size(6.dp))
                entries.forEachIndexed { index, entry ->
                    Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                        Column {
                            val dayLabel = if (index == 0) "今天" else "明天"
                            val dateLabel = "${entry.date.monthValue}/${entry.date.dayOfMonth}"
                            Text(
                                "$dayLabel · $dateLabel${if (entry.isOverride) " · 已调整" else ""}",
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurface,
                                    fontSize = 12.sp
                                )
                            )
                            val shiftColor = ComposeColor(entry.color)
                            val textColor = if (shiftColor.luminance() >= 0.52f) {
                                ComposeColor(0xFF171717)
                            } else {
                                ComposeColor.White
                            }
                            Text(
                                entry.name,
                                modifier = GlanceModifier
                                    .background(ColorProvider(shiftColor))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                style = TextStyle(
                                    color = ColorProvider(textColor),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                            )
                        }
                        val time = entry.times?.let { (start, end) ->
                            if (start.isBlank() || end.isBlank()) "未设置时间" else "$start – $end"
                        } ?: "休息 / 未排班"
                        Text(
                            time,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = 11.sp
                            )
                        )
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
