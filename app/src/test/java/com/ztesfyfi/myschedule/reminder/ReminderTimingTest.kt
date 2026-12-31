package com.ztesfyfi.myschedule.reminder

import com.ztesfyfi.myschedule.data.ShiftReminderConfig
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReminderTimingTest {
    private val now = LocalDateTime.of(2026, 12, 18, 8, 0)

    @Test
    fun rejectsUnknownReminderEventTypesAndOutOfRangeLeadTimes() {
        assertEquals(false, ReminderTiming.isValidRequest("unknown", 30))
        assertEquals(false, ReminderTiming.isValidRequest("start", -1))
        assertEquals(false, ReminderTiming.isValidRequest("end", 1441))
        assertEquals(true, ReminderTiming.isValidRequest("start", 0))
        assertEquals(true, ReminderTiming.isValidRequest("end", 1440))
    }

    @Test
    fun schedulesNMinutesBeforeShiftStart() {
        val start = LocalDateTime.of(2026, 12, 18, 9, 30)
        assertEquals(LocalDateTime.of(2026, 12, 18, 9, 0), ReminderTiming.triggerAt(start, 30, now))
    }

    @Test
    fun sendsImmediatelyWhenLeadTimeHasAlreadyStarted() {
        val start = LocalDateTime.of(2026, 12, 18, 8, 20)
        assertEquals(now.plusSeconds(1), ReminderTiming.triggerAt(start, 30, now))
    }

    @Test
    fun zeroMinutesMeansAtShiftStart() {
        val start = LocalDateTime.of(2026, 12, 18, 9, 0)
        assertEquals(start, ReminderTiming.triggerAt(start, 0, now))
    }

    @Test
    fun doesNotScheduleAlreadyStartedShift() {
        assertNull(ReminderTiming.triggerAt(now, 30, now))
        assertNull(ReminderTiming.triggerAt(now.minusMinutes(1), 30, now))
    }

    @Test
    fun clampsLeadTimeToOneDay() {
        val start = LocalDateTime.of(2026, 12, 19, 9, 0)
        assertEquals(now.plusHours(1), ReminderTiming.triggerAt(start, 5000, now))
    }

    @Test
    fun fallbackDelayUsesElapsedTimeAcrossSpringDstGap() {
        val zone = ZoneId.of("America/Los_Angeles")
        val now = LocalDateTime.of(2027, 3, 14, 1, 30)
        val target = LocalDateTime.of(2027, 3, 14, 3, 30)
        assertEquals(60 * 60 * 1000L, ReminderTiming.fallbackDelayMillis(now, target, zone))
    }

    @Test
    fun fallbackDelayUsesElapsedTimeAcrossAutumnDstOverlap() {
        val zone = ZoneId.of("America/Los_Angeles")
        val now = LocalDateTime.of(2027, 11, 7, 1, 30)
        val target = LocalDateTime.of(2027, 11, 7, 2, 30)
        assertEquals(2 * 60 * 60 * 1000L, ReminderTiming.fallbackDelayMillis(now, target, zone))
    }

    @Test
    fun overnightShiftEndBelongsToFollowingDay() {
        assertEquals(
            LocalDateTime.of(2026, 12, 19, 7, 0),
            ReminderEventTime.endAt(LocalDate.of(2026, 12, 18), LocalTime.of(22, 0), LocalTime.of(7, 0))
        )
    }

    @Test
    fun daytimeShiftEndStaysOnSameDay() {
        assertEquals(
            LocalDateTime.of(2026, 12, 18, 15, 0),
            ReminderEventTime.endAt(LocalDate.of(2026, 12, 18), LocalTime.of(7, 0), LocalTime.of(15, 0))
        )
    }

    @Test
    fun customReminderTimesAreValidatedDeduplicatedAndSorted() {
        val config = ShiftReminderConfig(startEnabled = true, startMinutesBefore = listOf(30, -1, 0, 30, 1500, 90)).normalized()
        assertEquals(listOf(90, 30, 0), config.startMinutesBefore)
    }

    @Test
    fun reminderClaimPolicyBlocksFiredAndCurrentlyClaimedReminders() {
        assertEquals(false, ReminderClaimPolicy.canClaim(true, null, 10_000L, 300_000L))
        assertEquals(false, ReminderClaimPolicy.canClaim(false, 9_000L, 10_000L, 300_000L))
    }

    @Test
    fun reminderClaimPolicyAllowsExpiredOrMissingClaims() {
        assertEquals(true, ReminderClaimPolicy.canClaim(false, null, 10_000L, 300_000L))
        assertEquals(true, ReminderClaimPolicy.canClaim(false, 1L, 300_001L, 300_000L))
        assertEquals(true, ReminderClaimPolicy.canClaim(false, 20_000L, 10_000L, 300_000L))
    }

    @Test
    fun activeReminderClaimDefersRetryUntilLeaseExpires() {
        assertEquals(
            310_000L,
            ReminderClaimPolicy.deferUntilLeaseExpires(20_000L, 10_000L, 10_000L, 300_000L)
        )
    }

    @Test
    fun expiredOrMissingClaimDoesNotDelayPlannedReminder() {
        assertEquals(
            20_000L,
            ReminderClaimPolicy.deferUntilLeaseExpires(20_000L, null, 10_000L, 300_000L)
        )
        assertEquals(
            20_000L,
            ReminderClaimPolicy.deferUntilLeaseExpires(20_000L, 1L, 400_000L, 300_000L)
        )
    }

    @Test
    fun activeClaimRetryWaitsUntilLeaseExpiresEvenWhenOriginalTriggerPassed() {
        assertEquals(
            310_000L,
            ReminderClaimPolicy.deferUntilLeaseExpires(5_000L, 10_000L, 10_000L, 300_000L)
        )
    }

    @Test
    fun clockRollbackDoesNotDeferReminderForFutureDatedClaim() {
        assertEquals(
            20_000L,
            ReminderClaimPolicy.deferUntilLeaseExpires(20_000L, 20_000L, 10_000L, 300_000L)
        )
    }
    @Test
    fun reminderChannelsAreBoundedToFourSoundAndVibrationCombinations() {
        val ids = setOf(
            ReminderChannelPolicy.channelId(true, true),
            ReminderChannelPolicy.channelId(true, false),
            ReminderChannelPolicy.channelId(false, true),
            ReminderChannelPolicy.channelId(false, false)
        )
        assertEquals(4, ids.size)
        assertEquals(
            ReminderChannelPolicy.channelId(true, true),
            ReminderChannelPolicy.channelId(true, true)
        )
        assertEquals("排班提醒（静音）", ReminderChannelPolicy.channelName(false, false))
    }

    @Test
    fun reminderScheduleReadPolicyAllowsOnlyTrulyEmptyStoreOrCurrentSchema() {
        assertEquals(null, ReminderScheduleDataPolicy.payloadOrNull(null, null))
        assertEquals(null, ReminderScheduleDataPolicy.payloadOrNull(0, null))
        assertEquals("{}", ReminderScheduleDataPolicy.payloadOrNull(2, "{}"))
    }

    @Test
    fun reminderScheduleReadPolicyRejectsUnsupportedSchemaAndMissingPayload() {
        assertEquals(
            true,
            runCatching { ReminderScheduleDataPolicy.payloadOrNull(1, "{}") }.isFailure
        )
        assertEquals(
            true,
            runCatching { ReminderScheduleDataPolicy.payloadOrNull(2, null) }.isFailure
        )
        assertEquals(
            true,
            runCatching { ReminderScheduleDataPolicy.payloadOrNull(2, "  ") }.isFailure
        )
        assertEquals(
            true,
            runCatching { ReminderScheduleDataPolicy.payloadOrNull(null, "{}") }.isFailure
        )
    }

}
