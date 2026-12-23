package com.ztesfyfi.myschedule.reminder

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderStatePolicyTest {
    @Test
    fun pruneFiredKeepsRecentValidDatesAndDropsExpiredOrMalformedKeys() {
        val cutoff = LocalDate.of(2026, 12, 21)
        val keys = setOf(
            "2026-12-18|old|start|30",
            "2026-12-19|recent|start|30",
            "2026-12-23|future|end|0",
            "not-a-date|broken|start|10",
            "2026-12-22"
        )

        assertEquals(
            setOf("2026-12-19|recent|start|30", "2026-12-23|future|end|0", "2026-12-22"),
            ReminderStatePolicy.pruneFired(keys, cutoff)
        )
    }

    @Test
    fun pruneClaimsKeepsOnlyPositiveUnexpiredLeases() {
        val claims = mapOf(
            "active" to 9_500L,
            "expired" to 1_000L,
            "clock-rollback" to 11_000L,
            "zero" to 0L,
            "negative" to -1L
        )

        assertEquals(
            mapOf("active" to 9_500L),
            ReminderStatePolicy.pruneClaims(claims, nowMillis = 10_000L, leaseMillis = 2_000L)
        )
    }

    @Test
    fun pruneClaimsDropsAllLeasesAfterTheirExpiry() {
        assertEquals(
            emptyMap<String, Long>(),
            ReminderStatePolicy.pruneClaims(mapOf("old" to 1_000L), nowMillis = 3_000L, leaseMillis = 2_000L)
        )
    }
}
