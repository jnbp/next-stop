package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv112: the age on the freshness line of Plan B and the guard for reloading it by a tap. Made-up stops only. */
class PlanBFreshnessTest {
    private fun seconds(n: Long) = PlanBAge(n, PlanBAgeUnit.Seconds)
    private fun minutes(n: Long) = PlanBAge(n, PlanBAgeUnit.Minutes)

    private val now = PlanBAge(0, PlanBAgeUnit.Now)

    @Test
    fun ageNowBelowFiveSecondsThenFiveSecondStepsThenWholeMinutes() {
        assertEquals(now, planBAge(0))
        assertEquals(now, planBAge(999))
        assertEquals(now, planBAge(4_900))
        assertEquals(now, planBAge(4_999))
        assertEquals(seconds(5), planBAge(5_000))
        assertEquals(seconds(5), planBAge(9_999))
        assertEquals(seconds(40), planBAge(40_400))
        assertEquals(seconds(55), planBAge(59_000))
        assertEquals(seconds(55), planBAge(59_999))
        assertEquals(minutes(1), planBAge(60_000))
        assertEquals(minutes(1), planBAge(119_999))
        assertEquals(minutes(3), planBAge(3 * 60_000L + 30_000L))
        assertEquals(minutes(75), planBAge(75 * 60_000L))
    }

    @Test
    fun ageFromAClockAheadIsNow() {
        assertEquals(now, planBAge(-5_000))
    }

    @Test
    fun nextTickOnTheFiveSecondGridThenEachMinute() {
        assertEquals(5_000L, planBAgeNextTickMillis(0))
        assertEquals(100L, planBAgeNextTickMillis(4_900))
        assertEquals(5_000L, planBAgeNextTickMillis(5_000))
        assertEquals(4_600L, planBAgeNextTickMillis(40_400))
        assertEquals(1_000L, planBAgeNextTickMillis(59_000))
        assertEquals(1L, planBAgeNextTickMillis(59_999))
        assertEquals(60_000L, planBAgeNextTickMillis(60_000))
        assertEquals(30_000L, planBAgeNextTickMillis(90_000))
        assertEquals(5_000L, planBAgeNextTickMillis(-3))
    }

    @Test
    fun theLabelChangesExactlyAtEachTick() {
        // Waking at each tick, the label moves one step each time and never waits on the same one.
        var age = 0L
        val seen = mutableListOf(planBAge(age))
        while (age < 180_000L) {
            age += planBAgeNextTickMillis(age)
            val label = planBAge(age)
            assertTrue(label != seen.last())
            seen += label
        }
        assertEquals(listOf(now) + (5L..55L step 5).map { seconds(it) } + listOf(minutes(1), minutes(2), minutes(3)), seen)
    }

    @Test
    fun autoReloadOnlyForTheFollowedTripInFrontAndInView() {
        assertTrue(planBAutoReloadRuns(followed = true, appInFront = true, pageInFront = true, inView = true))
        assertFalse(planBAutoReloadRuns(followed = false, appInFront = true, pageInFront = true, inView = true))
        assertFalse(planBAutoReloadRuns(followed = true, appInFront = false, pageInFront = true, inView = true))
        assertFalse(planBAutoReloadRuns(followed = true, appInFront = true, pageInFront = false, inView = true))
        assertFalse(planBAutoReloadRuns(followed = true, appInFront = true, pageInFront = true, inView = false))
    }

    @Test
    fun autoReloadOnceTheDataIsAMinuteOld() {
        val t = 10_000_000L
        assertEquals(60_000L, planBAutoReloadDelayMillis(t, standAt = t, lastAuto = null))
        assertEquals(20_000L, planBAutoReloadDelayMillis(t, standAt = t - 40_000L, lastAuto = null))
        assertEquals(0L, planBAutoReloadDelayMillis(t, standAt = t - 60_000L, lastAuto = null))
        assertEquals(0L, planBAutoReloadDelayMillis(t, standAt = t - 300_000L, lastAuto = null))
    }

    @Test
    fun autoReloadNeverSoonerThanAMinuteAfterTheLastOne() {
        val t = 10_000_000L
        // A part that stays old (its search failed) is not asked again at once.
        assertEquals(50_000L, planBAutoReloadDelayMillis(t, standAt = t - 300_000L, lastAuto = t - 10_000L))
        assertEquals(0L, planBAutoReloadDelayMillis(t, standAt = t - 300_000L, lastAuto = t - 60_000L))
    }

    @Test
    fun autoReloadWaitsAMinuteWhileNothingIsInYet() {
        val t = 10_000_000L
        assertEquals(60_000L, planBAutoReloadDelayMillis(t, standAt = null, lastAuto = null))
        assertEquals(60_000L, planBAutoReloadDelayMillis(t, standAt = null, lastAuto = t - 30_000L))
    }

    @Test
    fun autoReloadWithAClockThatWentBackWaitsTheFullMinute() {
        val t = 10_000_000L
        assertEquals(60_000L, planBAutoReloadDelayMillis(t, standAt = t + 5_000L, lastAuto = null))
        assertEquals(60_000L, planBAutoReloadDelayMillis(t, standAt = t - 120_000L, lastAuto = t + 5_000L))
    }

    @Test
    fun standIsTheOldestPart() {
        assertNull(planBStandAt(null, null))
        assertEquals(3L, planBStandAt(null, 5L, 3L))
        assertEquals(9L, planBStandAt(9L, null))
    }

    @Test
    fun onePartFreshAnotherOldShowsTheOldAge() {
        // Connections answered 4 min ago, a stop search just now: the block is 4 min old, not 1 s.
        val now = 10_000_000L
        val stand = planBStandAt(now - 240_000L, null, now - 500L)!!
        assertEquals(PlanBAge(4, PlanBAgeUnit.Minutes), planBAge(now - stand))
    }

    @Test
    fun firstTapReloadsAndMayBypassTheCap() {
        assertEquals(PlanBTap(accepted = true, bypassCap = true), planBTap(1_000_000, null, null))
    }

    @Test
    fun tapsWithinFiveSecondsAreIgnored() {
        val t = 1_000_000L
        assertEquals(PlanBTap(accepted = false, bypassCap = false), planBTap(t + 1, t, t))
        assertEquals(PlanBTap(accepted = false, bypassCap = false), planBTap(t + 4_999, t, t))
        assertTrue(planBTap(t + 5_000, t, t).accepted)
    }

    @Test
    fun bypassAtMostOncePerTenSeconds() {
        val t = 1_000_000L
        assertEquals(PlanBTap(accepted = true, bypassCap = false), planBTap(t + 6_000, t, t))
        // The next accepted tap (5 s after the last), 10 s after the last bypass: it may bypass again.
        assertEquals(PlanBTap(accepted = true, bypassCap = true), planBTap(t + 11_000, t + 6_000, t))
        assertEquals(PlanBTap(accepted = true, bypassCap = false), planBTap(t + 11_000, t + 6_000, t + 2_000))
    }

    @Test
    fun aClockThatWentBackCountsAsNoTapBefore() {
        assertEquals(PlanBTap(accepted = true, bypassCap = true), planBTap(500, 1_000_000, 1_000_000))
    }

    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T10:00:00+01:00")
    private fun point(name: String, minute: Long = 0) = ReplanPoint(
        place = Stop("id$name", "Stop $name", 52.0, 13.0, null),
        time = start.plusMinutes(minute),
        kept = emptyList(),
        cut = false,
        stage = "test",
    )

    @Test
    fun manualAsksWithinTheWindowCap() {
        val points = listOf(point("A"), point("B"), point("C"), point("D"))
        val now = 1_000_000L
        // Two sent within the window: one more is allowed.
        assertEquals(listOf(point("A")), planBManualAsks(points, emptySet(), listOf(now - 1_000, now - 2_000), now, bypassCap = false))
        // The cap reached: none, unless the tap may bypass it (then up to the cap).
        val full = listOf(now - 1_000, now - 2_000, now - 3_000)
        assertTrue(planBManualAsks(points, emptySet(), full, now, bypassCap = false).isEmpty())
        assertEquals(PLAN_B_EXIT_CAP, planBManualAsks(points, emptySet(), full, now, bypassCap = true).size)
        // Sent before the window: counted no more.
        assertEquals(PLAN_B_EXIT_CAP, planBManualAsks(points, emptySet(), listOf(now - PLAN_B_EXIT_WINDOW_MILLIS), now, bypassCap = false).size)
    }

    @Test
    fun manualAsksSkipSearchesUnderWayAndTwins() {
        val points = listOf(point("A"), point("A"), point("B"))
        val asks = planBManualAsks(points, setOf(planBExitKey(point("B"))), emptyList(), 1_000_000L, bypassCap = false)
        assertEquals(listOf(point("A")), asks)
        assertFalse(asks.contains(point("B")))
    }
}
