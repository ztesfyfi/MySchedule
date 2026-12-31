package com.ztesfyfi.myschedule.data

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test fun `round trip preserves overnight time strings without changing backup fields`() {
        val original = ScheduleData(
            shifts = listOf(Shift("night", "夜班", "22:00", "07:00")),
            cycle = listOf("night"), anchor = LocalDate.of(2026, 12, 1), durationDays = 365
        )
        val encoded = ScheduleCodec.encode(original)
        assertTrue(encoded.contains("\"start\":\"22:00\""))
        assertTrue(encoded.contains("\"end\":\"07:00\""))
        assertEquals(original, ScheduleCodec.decode(encoded))
    }

    @Test fun `stale override references are discarded on load`() {
        val original = ScheduleData(shifts = listOf(Shift("a", "早班")), cycle = listOf("a"),
            anchor = LocalDate.of(2026, 12, 11), durationDays = 30,
            overrides = mapOf("2026-12-12" to "deleted", "2026-12-13" to "a"))
        val decoded = ScheduleRepository.decode(JSONObject(ScheduleRepository.encode(original)))
        assertEquals(mapOf("2026-12-13" to "a"), decoded.overrides)
    }
    @Test fun `out of range and malformed overrides are removed on load`() {
        val payload = """{"shifts":[{"id":"a","name":"早班"}],"cycle":["a"],"anchor":"2026-12-11","durationDays":3,"overrides":{"2026-12-10":"a","2026-12-12":"a","2026-12-14":"a","bad-date":"a"}}"""
        assertEquals(mapOf("2026-12-12" to "a"), ScheduleCodec.decode(payload).overrides)
    }

    @Test fun `stale cycle references are removed on load`() {
        val payload = """{"shifts":[{"id":"a","name":"早班"}],"cycle":["deleted","a"],"anchor":"2026-12-11","durationDays":10}"""
        assertEquals(listOf("a"), ScheduleCodec.decode(payload).cycle)
    }

    @Test fun `legacy overrides preserve date keys and map shift names to stable ids`() {
        val names = listOf("休息", "早班", "夜班")
        val migrated = legacyOverridesForNames(
            names,
            mapOf("2026-12-12" to "早班", "2026-12-13" to "夜班", "2026-12-14" to "已删除班次")
        )
        assertEquals(
            mapOf(
                "2026-12-12" to ScheduleCodec.stableId("早班"),
                "2026-12-13" to ScheduleCodec.stableId("夜班")
            ),
            migrated
        )
        assertEquals(null, legacyShiftIdForName(names, "已删除班次"))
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

    @Test fun `legacy JSONObject payload remains readable after serialization migration`() {
        val legacy = JSONObject(
            """{"anchor":"2026-12-11","durationDays":400,"cycle":["a"],"overrides":{"2026-12-12":"a"},"shifts":[{"id":"a","name":"早班","start":"07:00","end":"15:00","color":4281437493}]}"""
        )
        val decoded = ScheduleCodec.decode(legacy)
        assertEquals(LocalDate.of(2026, 12, 11), decoded.anchor)
        assertEquals(400, decoded.durationDays)
        assertEquals("早班", decoded.shifts.single().name)
        assertEquals(mapOf("2026-12-12" to "a"), decoded.overrides)
    }

    @Test fun `empty or fully invalid cycle falls back to a valid single shift`() {
        val emptyCycle = """{"shifts":[{"id":"a","name":"自定义班次"}],"cycle":[],"anchor":"2026-12-11","durationDays":30}"""
        val invalidCycle = """{"shifts":[{"id":"a","name":"自定义班次"}],"cycle":["deleted"],"anchor":"2026-12-11","durationDays":30}"""
        assertEquals(listOf("a"), ScheduleCodec.decode(emptyCycle).cycle)
        assertEquals(listOf("a"), ScheduleCodec.decode(invalidCycle).cycle)
    }

    @Test fun `malformed payload is rejected instead of becoming an empty schedule`() {
        val error = runCatching { ScheduleCodec.decode("{not-json") }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test fun `payload without valid shifts is rejected`() {
        val payload = """{"shifts":[],"cycle":[],"anchor":"2026-12-11","durationDays":30}"""
        val error = runCatching { ScheduleCodec.decode(payload) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test fun `invalid anchor is rejected instead of replaced with today`() {
        val payload = """{"shifts":[{"id":"a","name":"早班"}],"cycle":["a"],"anchor":"bad-date","durationDays":30}"""
        val error = runCatching { ScheduleCodec.decode(payload) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

}
