package com.ztesfyfi.myschedule.lunar

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LunarSyncPolicyTest {
    private val now = LocalDate.of(2026, 12, 11)

    @Test fun `supported range covers complete verified lunar history`() {
        val range = LunarSyncPolicy.supportedMonths()
        assertEquals(YearMonth.of(1901, 1), range.start)
        assertEquals(YearMonth.of(2100, 12), range.endInclusive)
        assertTrue(LunarSyncPolicy.isSupported(YearMonth.of(2029, 1)))
        assertTrue(LunarSyncPolicy.isSupported(YearMonth.of(2050, 6)))
        assertTrue(LunarSyncPolicy.isSupported(YearMonth.of(2100, 12)))
        assertFalse(LunarSyncPolicy.isSupported(YearMonth.of(1900, 12)))
        assertFalse(LunarSyncPolicy.isSupported(YearMonth.of(2101, 1)))
    }

    @Test fun `successful sync is fresh for thirty days`() {
        assertTrue(LunarSyncPolicy.isFresh(now.minusDays(29).toEpochDay(), now))
        assertFalse(LunarSyncPolicy.isFresh(now.minusDays(30).toEpochDay(), now))
        assertFalse(LunarSyncPolicy.isFresh(now.plusDays(1).toEpochDay(), now))
        assertFalse(LunarSyncPolicy.isFresh(null, now))
    }

    @Test fun `normalizes traditional characters and first day`() {
        assertEquals("正月", LunarSyncPolicy.normalize("正月初一"))
        assertEquals("闰六月", LunarSyncPolicy.normalize("閏六月初一"))
        assertEquals("廿九", LunarSyncPolicy.normalize("廿九"))
        assertEquals(null, LunarSyncPolicy.normalize("null"))
        assertEquals(null, LunarSyncPolicy.normalize(""))
    }

    @Test fun `month must cover every date exactly once`() {
        val month = YearMonth.of(2027, 2)
        val complete = (1..28).associate { month.atDay(it).toString() to "正月" }
        assertTrue(LunarSyncPolicy.isValidMonth(complete, month))
        assertFalse(LunarSyncPolicy.isValidMonth(complete - "2027-02-28", month))
        assertFalse(LunarSyncPolicy.isValidMonth(complete + ("2027-02-28" to "null"), month))
    }
    @Test fun `retries rate limits and server failures with bounded exponential backoff`() {
        assertTrue(LunarSyncPolicy.shouldRetryHttp(429))
        assertTrue(LunarSyncPolicy.shouldRetryHttp(503))
        assertFalse(LunarSyncPolicy.shouldRetryHttp(404))
        assertFalse(LunarSyncPolicy.shouldRetryHttp(200))
        assertEquals(500L, LunarSyncPolicy.retryDelayMillis(0))
        assertEquals(1_000L, LunarSyncPolicy.retryDelayMillis(1))
        assertEquals(2_000L, LunarSyncPolicy.retryDelayMillis(2))
        assertEquals(4_000L, LunarSyncPolicy.retryDelayMillis(8))
    }

}
