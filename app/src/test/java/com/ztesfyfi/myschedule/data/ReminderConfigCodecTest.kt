package com.ztesfyfi.myschedule.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderConfigCodecTest {
    @Test
    fun `round trip preserves independent start and end reminders`() {
        val expected = mapOf(
            "early" to ShiftReminderConfig(
                startEnabled = true,
                endEnabled = true,
                startMinutesBefore = listOf(60, 15, 0),
                endMinutesBefore = listOf(30, 5),
                soundEnabled = false,
                vibrationEnabled = true
            ),
            "night" to ShiftReminderConfig(
                startEnabled = true,
                startMinutesBefore = listOf(45),
                soundEnabled = true,
                vibrationEnabled = false
            )
        )
        assertEquals(expected, ReminderConfigCodec.decode(ReminderConfigCodec.encode(expected)))
    }

    @Test
    fun `historical JSONObject format remains readable`() {
        val legacy = """{"early":{"startEnabled":true,"endEnabled":false,"startMinutesBefore":[30,0],"endMinutesBefore":[],"soundEnabled":true,"vibrationEnabled":false}}"""
        val decoded = ReminderConfigCodec.decode(legacy)
        assertEquals(listOf(30, 0), decoded.getValue("early").startMinutesBefore)
        assertTrue(decoded.getValue("early").startEnabled)
        assertFalse(decoded.getValue("early").endEnabled)
        assertFalse(decoded.getValue("early").vibrationEnabled)
    }

    @Test
    fun `invalid lead times are filtered and duplicates removed`() {
        val legacy = """{"early":{"startEnabled":true,"startMinutesBefore":[-5,30,30,1441,0,90]}}"""
        assertEquals(
            listOf(90, 30, 0),
            ReminderConfigCodec.decode(legacy).getValue("early").startMinutesBefore
        )
    }

    @Test
    fun `one malformed shift config does not erase other valid configs`() {
        val payload = """{"valid":{"startEnabled":true,"startMinutesBefore":[30,0],"soundEnabled":false},"broken":{"startEnabled":true,"startMinutesBefore":"thirty"}}"""
        val decoded = ReminderConfigCodec.decode(payload)
        assertEquals(setOf("valid"), decoded.keys)
        assertEquals(listOf(30, 0), decoded.getValue("valid").startMinutesBefore)
        assertFalse(decoded.getValue("valid").soundEnabled)
    }

    @Test
    fun `malformed payload safely falls back to empty settings`() {
        assertTrue(ReminderConfigCodec.decode("{not-json").isEmpty())
        assertTrue(ReminderConfigCodec.decode(null).isEmpty())
    }
}
