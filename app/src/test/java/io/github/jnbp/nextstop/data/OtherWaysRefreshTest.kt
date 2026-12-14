package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2A: "Andere Wege" searches again by itself only while really on screen, and shows the age of its result. */
class OtherWaysRefreshTest {
    @Test
    fun theTimerRunsOnlyWhileTheListIsReallyOnScreen() {
        assertTrue(waysRefreshRuns(listOpen = true, appInFront = true, pageInFront = true, inView = true, previewOpen = false))
        assertFalse(waysRefreshRuns(listOpen = false, appInFront = true, pageInFront = true, inView = true, previewOpen = false))
        // The battery rule: never in the background.
        assertFalse(waysRefreshRuns(listOpen = true, appInFront = false, pageInFront = true, inView = true, previewOpen = false))
        // Covered by another page or the walk view.
        assertFalse(waysRefreshRuns(listOpen = true, appInFront = true, pageInFront = false, inView = true, previewOpen = false))
        // Scrolled out of view.
        assertFalse(waysRefreshRuns(listOpen = true, appInFront = true, pageInFront = true, inView = false, previewOpen = false))
        // The preview of a way lies over it.
        assertFalse(waysRefreshRuns(listOpen = true, appInFront = true, pageInFront = true, inView = true, previewOpen = true))
    }

    @Test
    fun everyMinuteAndNeverTwoAtOnce() {
        assertEquals(70_000L, waysNextSearchAt(lastStart = 10_000L, realtimeAt = null, inFlight = false))
        assertNull(waysNextSearchAt(lastStart = 10_000L, realtimeAt = 50_000L, inFlight = true))
        // A change of the realtime data before the last search began asks nothing new.
        assertEquals(70_000L, waysNextSearchAt(lastStart = 10_000L, realtimeAt = 5_000L, inFlight = false))
    }

    @Test
    fun newRealtimeDataSearchesSoonButNotWithin20Seconds() {
        // 25 s after the last start: at once.
        assertEquals(35_000L, waysNextSearchAt(lastStart = 10_000L, realtimeAt = 35_000L, inFlight = false))
        // 5 s after the last start: waits until 20 s have passed.
        assertEquals(30_000L, waysNextSearchAt(lastStart = 10_000L, realtimeAt = 15_000L, inFlight = false))
    }

    @Test
    fun backAfterMoreThanAMinuteSearchesAtOnce() {
        // The due time lies in the past: the waiting is 0.
        val due = waysNextSearchAt(lastStart = 0L, realtimeAt = null, inFlight = false)!!
        assertTrue(due <= 95_000L)
    }

    @Test
    fun theAgeCountsInStepsOfFiveSecondsThenMinutes() {
        assertEquals(WaysAge(0, minutes = false), waysAge(0L))
        assertEquals(WaysAge(0, minutes = false), waysAge(4_999L))
        assertEquals(WaysAge(5, minutes = false), waysAge(5_000L))
        assertEquals(WaysAge(40, minutes = false), waysAge(44_900L))
        assertEquals(WaysAge(55, minutes = false), waysAge(59_999L))
        assertEquals(WaysAge(1, minutes = true), waysAge(60_000L))
        assertEquals(WaysAge(2, minutes = true), waysAge(179_000L))
        assertEquals(WaysAge(0, minutes = false), waysAge(-3_000L))
    }

    @Test
    fun theAgeWakesExactlyWhenItsTextChanges() {
        assertEquals(5_000L, waysAgeNextChange(0L))
        assertEquals(1_000L, waysAgeNextChange(44_000L))
        assertEquals(1L, waysAgeNextChange(59_999L))
        assertEquals(60_000L, waysAgeNextChange(60_000L))
        assertEquals(20_000L, waysAgeNextChange(100_000L))
    }

    @Test
    fun theStampFollowsTheRestOfTheJourney() {
        fun at(clock: String) = OffsetDateTime.parse("2026-11-20T$clock:00+01:00")
        fun ride(line: String, dep: String, arr: String, platform: String? = "1") =
            Leg(line, "regional", false, "Example A", "Example B", at(dep), at(dep), at(arr), at(arr), platform, null, null, false)
        val legs = listOf(ride("S7", "10:00", "10:20"), ride("RE1", "10:25", "10:50"), ride("X10", "10:55", "11:10"))
        val stamp = waysRealtimeStamp(legs, keepLegs = 2)
        // A delay on the ride arriving at the change counts.
        assertNotEquals(stamp, waysRealtimeStamp(listOf(legs[0], ride("RE1", "10:25", "10:53"), legs[2]), keepLegs = 2))
        // A new platform after it too.
        assertNotEquals(stamp, waysRealtimeStamp(listOf(legs[0], legs[1], ride("X10", "10:55", "11:10", platform = "2")), keepLegs = 2))
        // The ride before it, long over, does not.
        assertEquals(stamp, waysRealtimeStamp(listOf(ride("S7", "10:01", "10:20"), legs[1], legs[2]), keepLegs = 2))
    }

    @Test
    fun aGoneRowStaysAtItsPlaceWhileItFadesOut() {
        assertEquals(
            listOf("a" to false, "b" to true, "c" to false, "d" to false),
            rowsWithLeaving(listOf("a", "b", "c"), listOf("a", "c", "d")),
        )
        assertEquals(listOf("a" to true, "b" to true, "x" to false), rowsWithLeaving(listOf("a", "b"), listOf("x")))
        assertEquals(listOf("a" to false), rowsWithLeaving(emptyList(), listOf("a")))
    }

    @Test
    fun theFoldStartsAfterTheFirstRowsThatStay() {
        assertEquals(3, foldedFrom(listOf(false, false, false, false), shown = 3))
        assertEquals(4, foldedFrom(listOf(false, true, false, false, false), shown = 3))
        assertEquals(2, foldedFrom(listOf(false, false), shown = 3))
        assertEquals(0, foldedFrom(listOf(false), shown = 0))
    }

    @Test
    fun repeatedTapsWithinTwoSecondsOfTheLastReloadAskNothing() {
        assertTrue(offerReloadAccepts(now = 10_000L, lastStart = null))
        assertFalse(offerReloadAccepts(now = 10_500L, lastStart = 10_000L))
        assertFalse(offerReloadAccepts(now = 11_999L, lastStart = 10_000L))
        assertTrue(offerReloadAccepts(now = 12_000L, lastStart = 10_000L))
        // A clock that went back (a restarted process cannot, but never stuck): asks.
        assertTrue(offerReloadAccepts(now = 5_000L, lastStart = 10_000L))
    }
}
