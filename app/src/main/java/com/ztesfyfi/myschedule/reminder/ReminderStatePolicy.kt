package com.ztesfyfi.myschedule.reminder

import java.time.LocalDate

/** Pure retention rules for persisted reminder delivery state. */
internal object ReminderStatePolicy {
    fun pruneFired(keys: Set<String>, cutoff: LocalDate): Set<String> =
        keys.filterTo(mutableSetOf()) { key ->
            val parts = key.split("|")
            if (parts.size != 4 || parts[1].isBlank() || parts[2] !in setOf("start", "end")) {
                false
            } else {
                val date = runCatching { LocalDate.parse(parts[0]) }.getOrNull()
                val minutes = parts[3].toIntOrNull()
                date != null && !date.isBefore(cutoff) && minutes != null && minutes in 0..1440
            }
        }

    fun pruneClaims(
        claims: Map<String, Long>,
        nowMillis: Long,
        leaseMillis: Long
    ): Map<String, Long> = claims.filter { (_, timestamp) ->
        timestamp > 0L && !ReminderClaimPolicy.canClaim(false, timestamp, nowMillis, leaseMillis)
    }
}
