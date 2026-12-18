package com.ztesfyfi.myschedule.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.ztesfyfi.myschedule.data.ScheduleCodec
import com.ztesfyfi.myschedule.data.ScheduleData

object ScheduleWidgetUpdater {
    suspend fun update(context: Context, data: ScheduleData) {
        context.getSharedPreferences("schedule_widget", Context.MODE_PRIVATE).edit()
            .putString("schedule_json", ScheduleCodec.encode(data)).apply()
        ScheduleWidget().updateAll(context)
    }
}
