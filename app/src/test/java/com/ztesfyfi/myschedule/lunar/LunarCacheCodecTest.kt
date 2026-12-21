package com.ztesfyfi.myschedule.lunar

import org.junit.Assert.assertEquals
import org.junit.Test

class LunarCacheCodecTest {
    @Test
    fun `date cache serialization round trip preserves all labels`() {
        val dates = mapOf(
            "2026-12-17" to "冬月初九",
            "2027-02-06" to "正月初一",
            "2027-07-25" to "六月廿二"
        )
        assertEquals(dates, LunarCacheCodec.decodeDates(LunarCacheCodec.encodeDates(dates)))
    }

    @Test
    fun `legacy JSONObject date cache remains readable`() {
        val legacy = """{"2026-12-17":"冬月初九","2027-02-06":"正月初一"}"""
        assertEquals(
            mapOf("2026-12-17" to "冬月初九", "2027-02-06" to "正月初一"),
            LunarCacheCodec.decodeDates(legacy)
        )
    }

    @Test
    fun `sync day cache round trip and legacy format remain readable`() {
        val values = mapOf("2026-12" to 20709L, "2027-01" to 20740L)
        assertEquals(values, LunarCacheCodec.decodeSyncDays(LunarCacheCodec.encodeSyncDays(values)))
        assertEquals(values, LunarCacheCodec.decodeSyncDays("""{"2026-12":20709,"2027-01":20740}"""))
    }
}
