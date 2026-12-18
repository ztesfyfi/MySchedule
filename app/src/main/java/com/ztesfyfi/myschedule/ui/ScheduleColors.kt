package com.ztesfyfi.myschedule.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.ztesfyfi.myschedule.data.Shift

internal val palette: List<Long> = List(128) { index ->
    android.graphics.Color.HSVToColor(floatArrayOf(index * 360f / 128f, 0.78f, 0.92f)).toLong() and 0xFFFFFFFFL
}

internal fun shiftColor(shift: Shift): Color = Color(shift.color.toInt())

/** Keeps labels readable on both pale yellow and deep shift backgrounds. */
internal fun shiftContentColor(background: Color): Color =
    if (background.luminance() >= 0.52f) Color(0xFF171717) else Color.White

internal object ScheduleDimens {
    val screenPadding = 16.dp
    val compactPadding = 8.dp
    val itemSpacing = 8.dp
    val sectionSpacing = 16.dp
    val cardRadius = 12.dp
    val chipRadius = 6.dp
}
