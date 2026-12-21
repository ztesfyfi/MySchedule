package com.ztesfyfi.myschedule.reminder

import java.time.LocalDate

internal object NotificationIdRegistry {
    fun prune(entries: Map<String, Int>, cutoff: LocalDate): Map<String, Int> {
        val usedIds = mutableSetOf<Int>()
        return buildMap {
            entries.toSortedMap().forEach { (key, id) ->
                val date = runCatching { LocalDate.parse(key.substringBefore("|")) }.getOrNull()
                if (date != null && !date.isBefore(cutoff) && id > 0 && usedIds.add(id)) {
                    put(key, id)
                }
            }
        }
    }

    fun allocate(
        entries: Map<String, Int>,
        key: String,
        cutoff: LocalDate
    ): Pair<Map<String, Int>, Int> {
        val kept = prune(entries, cutoff)
        val existing = kept[key]
        if (existing != null) return kept to existing

        val used = kept.values.toSet()
        var candidate = 1
        while (candidate in used) candidate++
        return (kept + (key to candidate)) to candidate
    }
}

internal object ReminderClaimPolicy {
    fun canClaim(
        isFired: Boolean,
        claimedAtMillis: Long?,
        nowMillis: Long,
        leaseMillis: Long
    ): Boolean {
        if (isFired) return false
        if (claimedAtMillis == null || claimedAtMillis <= 0L) return true
        // A clock rollback must not leave a claim locked indefinitely.
        return nowMillis < claimedAtMillis || nowMillis - claimedAtMillis >= leaseMillis
    }

    fun deferUntilLeaseExpires(
        plannedAtMillis: Long,
        claimedAtMillis: Long?,
        nowMillis: Long,
        leaseMillis: Long
    ): Long {
        if (claimedAtMillis == null || claimedAtMillis <= 0L) return plannedAtMillis
        val expiresAt = if (claimedAtMillis > Long.MAX_VALUE - leaseMillis) Long.MAX_VALUE
            else claimedAtMillis + leaseMillis
        val leaseActive = nowMillis >= claimedAtMillis && nowMillis - claimedAtMillis < leaseMillis
        return if (leaseActive) maxOf(plannedAtMillis, expiresAt) else plannedAtMillis
    }
}
