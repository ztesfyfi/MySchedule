package com.ztesfyfi.myschedule.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.ztesfyfi.myschedule.data.ScheduleCodec
import com.ztesfyfi.myschedule.data.ScheduleData

object ScheduleWidgetUpdater {
    suspend fun update(context: Context, data: ScheduleData) {
        val payload = ScheduleCodec.encode(data)
        val preferences = context.getSharedPreferences("schedule_widget", Context.MODE_PRIVATE)
        if (preferences.getString("schedule_json", null) == payload) return

        // SharedPreferences updates its in-memory view synchronously; Glance then reads
        // the new snapshot when updateAll requests a widget refresh.
        preferences.edit().putString("schedule_json", payload).apply()
        ScheduleWidget().updateAll(context)
    }
}
