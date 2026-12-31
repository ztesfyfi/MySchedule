package com.ztesfyfi.myschedule.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class LegacyScheduleMigratorTest {
    @Test
    fun migratesLegacyNamesCycleTimesColorsAndOverrides() {
        val migrated = LegacyScheduleMigrator.migrate(
            shiftsCsv = "休息,早班,夜班",
            cycleCsv = "早班,夜班,早班",
            shiftColorsJson = """{"早班":-7633387,"夜班":-14671854}""",
            overridesJson = """{"2026-12-12":"夜班","2026-12-13":"不存在的班次"}""",
            anchorText = "2026-12-01",
            durationDays = 400
        )

        assertEquals(listOf("休息", "早班", "夜班"), migrated.shifts.map { it.name })
        assertEquals(listOf(ScheduleCodec.stableId("早班"), ScheduleCodec.stableId("夜班"), ScheduleCodec.stableId("早班")), migrated.cycle)
        assertEquals("07:00", migrated.shifts.first { it.name == "早班" }.start)
        assertEquals("07:00", migrated.shifts.first { it.name == "夜班" }.end)
        assertEquals(-7633387L, migrated.shifts.first { it.name == "早班" }.color)
        assertEquals(mapOf("2026-12-12" to ScheduleCodec.stableId("夜班")), migrated.overrides)
        assertEquals(LocalDate.of(2026, 12, 1), migrated.anchor)
        assertEquals(400, migrated.durationDays)
    }

    @Test
    fun fallsBackSafelyForMissingNamesAndInvalidOptionalLegacyFields() {
        val migrated = LegacyScheduleMigrator.migrate(
            shiftsCsv = "",
            cycleCsv = "",
            shiftColorsJson = "{bad-json",
            overridesJson = "{bad-json",
            anchorText = "not-a-date",
            durationDays = 9000
        )

        assertEquals(listOf("休息", "早班", "中班", "夜班", "出夜"), migrated.shifts.map { it.name })
        assertEquals(listOf(ScheduleCodec.stableId("休息")), migrated.cycle)
        assertEquals(LocalDate.now(), migrated.anchor)
        assertEquals(3650, migrated.durationDays)
        assertEquals(emptyMap<String, String>(), migrated.overrides)
    }
}
