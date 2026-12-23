package com.ztesfyfi.myschedule.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DisplaySettingsTest {
    @Test
    fun `font sizes are clamped to supported ranges`() {
        val settings = DisplaySettings(
            dateFontSize = 80f,
            lunarFontSize = 2f,
            shiftFontSize = 40f
        ).normalized()
        assertEquals(28f, settings.dateFontSize)
        assertEquals(8f, settings.lunarFontSize)
        assertEquals(18f, settings.shiftFontSize)
    }

    @Test
    fun `non finite font sizes use stable defaults`() {
        val settings = DisplaySettings(
            dateFontSize = Float.NaN,
            lunarFontSize = Float.POSITIVE_INFINITY,
            shiftFontSize = Float.NEGATIVE_INFINITY
        ).normalized()
        assertEquals(25f, settings.dateFontSize)
        assertEquals(10f, settings.lunarFontSize)
        assertEquals(10f, settings.shiftFontSize)
    }

    @Test
    fun `unknown theme mode falls back to system`() {
        assertEquals(THEME_SYSTEM, DisplaySettings(themeMode = "unknown").normalized().themeMode)
    }
}
