package com.ztesfyfi.myschedule.widget

import android.content.Context
import androidx.glance.appwidget.updateAll

object ScheduleWidgetUpdater {
    suspend fun update(context: Context) {
        ScheduleWidget().updateAll(context)
    }
}
