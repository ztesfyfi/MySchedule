package com.ztesfyfi.myschedule.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

private val Context.displayDataStore by preferencesDataStore(name = "display_settings_v2")

data class DisplaySettings(
    val dateFontSize: Float = 25f,
    val lunarFontSize: Float = 10f,
    val shiftFontSize: Float = 10f
)

class DisplaySettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val store = context.displayDataStore

    val settings: Flow<DisplaySettings> = store.data.onStart {
        store.edit { values ->
            val legacy = context.getSharedPreferences("display_settings", Context.MODE_PRIVATE)
            if (DATE_FONT !in values && legacy.contains("date_font_size")) values[DATE_FONT] = legacy.getFloat("date_font_size", 25f)
            if (LUNAR_FONT !in values && legacy.contains("lunar_font_size")) values[LUNAR_FONT] = legacy.getFloat("lunar_font_size", 10f)
            if (SHIFT_FONT !in values && legacy.contains("shift_font_size")) values[SHIFT_FONT] = legacy.getFloat("shift_font_size", 10f)
        }
    }.map { values ->
        DisplaySettings(
            dateFontSize = values[DATE_FONT] ?: 25f,
            lunarFontSize = values[LUNAR_FONT] ?: 10f,
            shiftFontSize = values[SHIFT_FONT] ?: 10f
        )
    }

    suspend fun setDateFontSize(value: Float) = store.edit {
        it[DATE_FONT] = value.coerceIn(12f, 28f)
    }

    suspend fun setLunarFontSize(value: Float) = store.edit {
        it[LUNAR_FONT] = value.coerceIn(8f, 18f)
    }

    suspend fun setShiftFontSize(value: Float) = store.edit {
        it[SHIFT_FONT] = value.coerceIn(8f, 22f)
    }

    companion object {
        private val DATE_FONT = floatPreferencesKey("date_font_size")
        private val LUNAR_FONT = floatPreferencesKey("lunar_font_size")
        private val SHIFT_FONT = floatPreferencesKey("shift_font_size")
    }
}
