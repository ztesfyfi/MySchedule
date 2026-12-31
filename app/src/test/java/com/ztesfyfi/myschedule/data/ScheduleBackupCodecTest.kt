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

    private fun reminders() = mapOf(
        "night" to ShiftReminderConfig(
            startEnabled = true,
            endEnabled = true,
            startMinutesBefore = listOf(60, 15),
            endMinutesBefore = listOf(30),
            soundEnabled = false,
            vibrationEnabled = true
        )
    )

    @Test
    fun currentVersionBackupRoundTripsScheduleAndPerShiftReminders() {
        val original = sample()
        val originalReminders = reminders()
        val encoded = ScheduleBackupCodec.encode(original, originalReminders)
        val root = JSONObject(encoded)
        assertEquals("myschedule", root.getString("format"))
        assertEquals(2, root.getInt("version"))
        val decoded = ScheduleBackupCodec.decode(encoded)
        assertEquals(original, decoded.schedule)
        assertEquals(originalReminders, decoded.reminders)
    }

    @Test
    fun versionOneLegacyJsonBackupRemainsImportableWithoutReminderSettings() {
        val original = sample()
        val oldEnvelope = JSONObject()
            .put("format", "myschedule")
            .put("version", 1)
            .put("data", JSONObject(ScheduleCodec.encode(original)))
            .toString()
        val decoded = ScheduleBackupCodec.decode(oldEnvelope)
        assertEquals(original, decoded.schedule)
        assertEquals(emptyMap<String, ShiftReminderConfig>(), decoded.reminders)
    }

    @Test
    fun versionTwoHarmonyBackupImportsPerShiftReminderSettings() {
        val original = sample()
        val oldEnvelope = JSONObject()
            .put("format", "myschedule")
            .put("version", 2)
            .put("data", JSONObject(ScheduleCodec.encode(original)).put(
                "reminders",
                JSONObject(ReminderConfigCodec.encode(reminders()))
            ))
            .toString()
        val decoded = ScheduleBackupCodec.decode(oldEnvelope)
        assertEquals(original, decoded.schedule)
        assertEquals(reminders(), decoded.reminders)
    }
    @Test(expected = IllegalArgumentException::class)
    fun futureBackupVersionIsRejected() {
        val unsupported = JSONObject()
            .put("format", "myschedule")
            .put("version", 3)
            .put("data", JSONObject(ScheduleCodec.encode(sample())))
            .toString()
        ScheduleBackupCodec.decode(unsupported)
    }

    @Test(expected = IllegalArgumentException::class)
    fun missingBackupVersionIsRejected() {
        val missingVersion = JSONObject()
            .put("format", "myschedule")
            .put("data", JSONObject(ScheduleCodec.encode(sample())))
            .toString()
        ScheduleBackupCodec.decode(missingVersion)
    }

    @Test(expected = IllegalArgumentException::class)
    fun fractionalBackupVersionIsRejected() {
        val invalidVersion = JSONObject()
            .put("format", "myschedule")
            .put("version", 2.5)
            .put("data", JSONObject(ScheduleCodec.encode(sample())))
            .toString()
        ScheduleBackupCodec.decode(invalidVersion)
    }

    @Test(expected = IllegalArgumentException::class)
    fun malformedReminderSectionIsRejected() {
        val invalidReminderData = JSONObject(ScheduleCodec.encode(sample()))
            .put("reminders", "not-an-object")
        val invalidBackup = JSONObject()
            .put("format", "myschedule")
            .put("version", 2)
            .put("data", invalidReminderData)
            .toString()
        ScheduleBackupCodec.decode(invalidBackup)
    }

}
