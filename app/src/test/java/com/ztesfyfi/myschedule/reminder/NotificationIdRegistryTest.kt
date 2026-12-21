package com.ztesfyfi.myschedule.reminder

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationIdRegistryTest {
    private val cutoff = LocalDate.of(2026, 12, 1)

    @Test
    fun pruneRemovesExpiredMalformedAndInvalidIdsButKeepsRecentEntries() {
        val entries = mapOf(
            "2026-11-30|old|start|30" to 1,
            "not-a-date|broken|start|30" to 2,
            "2026-12-01|current|start|30" to 3,
            "2026-12-02|invalid-id|start|30" to 0
        )

        assertEquals(
            mapOf("2026-12-01|current|start|30" to 3),
            NotificationIdRegistry.prune(entries, cutoff)
        )
    }

    @Test
    fun allocationKeepsExistingIdAndReturnsPrunedMapForPersistence() {
        val key = "2026-12-02|current|end|0"
        val entries = mapOf(
            "2026-11-01|expired|start|30" to 1,
            key to 7
        )

        val (kept, id) = NotificationIdRegistry.allocate(entries, key, cutoff)

        assertEquals(7, id)
        assertEquals(mapOf(key to 7), kept)
        assertFalse(kept.containsKey("2026-11-01|expired|start|30"))
    }

    @Test
    fun allocationUsesAnUnusedPositiveId() {
        val key = "2026-12-02|new|start|10"
        val entries = mapOf("2026-12-01|existing|start|30" to 1)

        val (updated, id) = NotificationIdRegistry.allocate(entries, key, cutoff)

        assertEquals(2, id)
        assertEquals(2, updated[key])
        assertTrue(updated.containsKey(key))
    }

    @Test
    fun pruneKeepsOnlyOneEntryWhenPersistedIdsCollide() {
        val entries = linkedMapOf(
            "2026-12-01|first|start|10" to 4,
            "2026-12-01|second|start|10" to 4,
            "2026-12-02|third|end|0" to 5
        )

        assertEquals(
            mapOf(
                "2026-12-01|first|start|10" to 4,
                "2026-12-02|third|end|0" to 5
            ),
            NotificationIdRegistry.prune(entries, cutoff)
        )
    }
}
