package com.ztesfyfi.myschedule.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import com.ztesfyfi.myschedule.data.ScheduleData
import com.ztesfyfi.myschedule.data.Shift
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class CalendarAccessibilityTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun compactCalendarKeepsDayDetailsAccessibleAndHidesSecondaryPanels() {
        val data = ScheduleData(
            shifts = listOf(Shift("early", "早班", "07:00", "15:00")),
            cycle = listOf("early"),
            anchor = LocalDate.of(2026, 12, 1),
            durationDays = 31
        )
        var selectedDate: LocalDate? = null

        composeRule.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                CalendarScreen(
                    modifier = Modifier,
                    data = data,
                    month = YearMonth.of(2026, 12),
                    selected = LocalDate.of(2026, 12, 1),
                    lunarDates = mapOf("2026-12-01" to "廿三"),
                    syncing = false,
                    onSelect = { selectedDate = it },
                    onMonth = {},
                    onEdit = {},
                    onLongPress = {},
                    dateFontSize = 14f,
                    lunarFontSize = 9f,
                    shiftFontSize = 9f,
                    compactCalendar = true
                )
            }
        }

        composeRule.onNodeWithContentDescription("2026年12月1日", substring = true).assertExists()
        composeRule.onNodeWithText("早班 31").assertDoesNotExist()
        composeRule.onNodeWithText("上个月").assertExists()
        composeRule.onNodeWithContentDescription("2026年12月1日", substring = true).performClick()
        composeRule.runOnIdle { assertEquals(LocalDate.of(2026, 12, 1), selectedDate) }
    }
    @Test
    fun smallWidthAndLargeFontKeepScrollableLegendAndSelectedDateVisible() {
        val shifts = (1..8).map { index ->
            Shift("shift$index", "班次$index", color = (0xFF000000L + index * 0x00111111L))
        }
        val data = ScheduleData(
            shifts = shifts,
            cycle = shifts.map { it.id },
            anchor = LocalDate.of(2026, 12, 1),
            durationDays = shifts.size
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 1.5f)) {
                MaterialTheme(colorScheme = lightColorScheme()) {
                    Box(Modifier.width(320.dp).height(700.dp)) {
                        CalendarScreen(
                            modifier = Modifier.fillMaxSize(),
                            data = data,
                            month = YearMonth.of(2026, 12),
                            selected = LocalDate.of(2026, 12, 1),
                            lunarDates = emptyMap(),
                            syncing = false,
                            onSelect = {},
                            onMonth = {},
                            onEdit = {},
                            onLongPress = {},
                            dateFontSize = 25f,
                            lunarFontSize = 10f,
                            shiftFontSize = 10f
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithContentDescription("班次统计，可横向滚动").assertExists()
        composeRule.onNodeWithContentDescription("2026年12月1日", substring = true).assertIsSelected()
        composeRule.onNodeWithText("班次8 4").assertExists()
    }

}
