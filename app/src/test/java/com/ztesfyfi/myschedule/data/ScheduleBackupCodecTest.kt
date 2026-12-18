package com.ztesfyfi.myschedule.data

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleBackupCodecTest {
    private fun sample() = ScheduleData(
        shifts = listOf(Shift("night", "夜班", "22:00", "07:00")),
        cycle = listOf("night"),
        anchor = LocalDate.of(2026, 12, 1),
        durationDays = 365
    )

    @Test
    fun currentVersionBackupRoundTripsWithoutChangingShiftFields() {
        val original = sample()
        val encoded = ScheduleBackupCodec.encode(original)
        val root = JSONObject(encoded)
        assertEquals("myschedule", root.getString("format"))
        assertEquals(2, root.getInt("version"))
        assertEquals(original, ScheduleBackupCodec.decode(encoded))
    }

    @Test
    fun versionOneLegacyJsonBackupRemainsImportable() {
        val original = sample()
        val oldEnvelope = JSONObject()
            .put("format", "myschedule")
            .put("version", 1)
            .put("data", JSONObject(ScheduleCodec.encode(original)))
            .toString()
        assertEquals(original, ScheduleBackupCodec.decode(oldEnvelope))
    }

    @Test
    fun versionTwoLegacyJsonBackupRemainsImportable() {
        val original = sample()
        val oldEnvelope = JSONObject()
            .put("format", "myschedule")
            .put("version", 2)
            .put("data", JSONObject(ScheduleCodec.encode(original)))
            .toString()
        assertEquals(original, ScheduleBackupCodec.decode(oldEnvelope))
    }
}
