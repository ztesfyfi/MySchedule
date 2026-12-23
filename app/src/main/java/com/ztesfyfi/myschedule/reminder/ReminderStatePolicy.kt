package com.ztesfyfi.myschedule.reminder

import java.time.LocalDate

/** Pure retention rules for persisted reminder delivery state. */
internal object ReminderStatePolicy {
    fun pruneFired(keys: Set<String>, cutoff: LocalDate): Set<String> =
        keys.filterTo(mutableSetOf()) { key ->
            val date = runCatching { LocalDate.parse(key.substringBefore("|")) }.getOrNull()
            date != null && !date.isBefore(cutoff)
        }

    fun pruneClaims(
        claims: Map<String, Long>,
        nowMillis: Long,
        leaseMillis: Long
    ): Map<String, Long> = claims.filter { (_, timestamp) ->
        timestamp > 0L && !ReminderClaimPolicy.canClaim(false, timestamp, nowMillis, leaseMillis)
    }
}
