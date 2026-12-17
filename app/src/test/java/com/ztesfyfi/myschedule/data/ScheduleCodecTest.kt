package com.ztesfyfi.myschedule.data

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleCodecTest {
    @Test fun `round trip preserves shifts times colors overrides and anchor`() {
        val original = ScheduleData(
            shifts = listOf(Shift("a", "早班", "07:00", "15:00", 0xFFF47D35)),
            cycle = listOf("a"), anchor = LocalDate.of(2026, 12, 11), durationDays = 400,
            overrides = mapOf("2026-12-12" to UNASSIGNED_SHIFT_ID)
        )
        assertEquals(original, ScheduleRepository.decode(JSONObject(ScheduleRepository.encode(original))))
    }

    @Test fun `stale override references are discarded on load`() {
        val original = ScheduleData(shifts = listOf(Shift("a", "早班")), cycle = listOf("a"),
            overrides = mapOf("2026-12-12" to "deleted", "2026-12-13" to "a"))
        val decoded = ScheduleRepository.decode(JSONObject(ScheduleRepository.encode(original)))
        assertEquals(mapOf("2026-12-13" to "a"), decoded.overrides)
    }
    @Test fun `version one backups remain import compatible`() {
        val original = ScheduleData(
            shifts = listOf(Shift("a", "早班", "07:00", "15:00")),
            cycle = listOf("a"), anchor = LocalDate.of(2026, 12, 11), durationDays = 400
        )
        val legacyBackup = JSONObject()
            .put("format", "myschedule")
            .put("version", 1)
            .put("data", JSONObject(ScheduleRepository.encode(original)))
        assertEquals(original, ScheduleRepository.decode(legacyBackup.getJSONObject("data")))
    }


}
