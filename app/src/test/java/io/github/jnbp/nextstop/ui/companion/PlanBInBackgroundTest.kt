package io.github.jnbp.nextstop.ui.companion

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.WaysSearch
import io.github.jnbp.nextstop.wear.WatchPlanBFeed
import io.github.jnbp.nextstop.wear.watchPlanBJson
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** rr144 review: Plan B of the change ahead for the watch while the phone's Live-Fahrt is not on screen. Made-up stops only. */
class PlanBInBackgroundTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T21:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(name: String) = Stop("id$name", "Stop $name", 52.0, 13.0, null)

    private fun ride(line: String, from: String, to: String, leaves: Long, arrives: Long) =
        Leg(
            line, "suburban", false, "Stop $from", "Stop $to", at(leaves), at(leaves), at(arrives), at(arrives),
            null, null, null, false, fromPlace = stop(from), toPlace = stop(to), tripId = "t$line$leaves", realtime = true,
        )

    // S1 from A to the change C (there 21:10), S2 from C at 21:15 to Z, there at 21:30.
    private val followed = Journey(listOf(ride("S1", "A", "C", 0, 10), ride("S2", "C", "Z", 15, 30)))

    @Test
    fun theWaysAreSearchedOncePerChangeAndAgainOnlyLongAfterAFailure() {
        assertTrue(planBBackgroundSearch(appInFront = false, extreme = false, search = WaysSearch.None, lastTry = null, clock = 0L))
        // The block of the Live-Fahrt searches itself while the app is in front; never at "Extrem".
        assertFalse(planBBackgroundSearch(appInFront = true, extreme = false, search = WaysSearch.None, lastTry = null, clock = 0L))
        assertFalse(planBBackgroundSearch(appInFront = false, extreme = true, search = WaysSearch.None, lastTry = null, clock = 0L))
        // Found or under way: no new search, each refresh judges what was found anew.
        assertFalse(planBBackgroundSearch(false, false, WaysSearch.Done, 0L, 10_000_000L))
        assertFalse(planBBackgroundSearch(false, false, WaysSearch.Loading, 0L, 10_000_000L))
        // Failed: again two minutes after the last try, not before.
        assertFalse(planBBackgroundSearch(false, false, WaysSearch.Failed, 1_000L, 1_000L + PLAN_B_BACKGROUND_RETRY_MILLIS - 1))
        assertTrue(planBBackgroundSearch(false, false, WaysSearch.Failed, 1_000L, 1_000L + PLAN_B_BACKGROUND_RETRY_MILLIS))
        assertTrue(planBBackgroundSearch(false, false, WaysSearch.Failed, null, 0L))
    }

    @Test
    fun aSoonerWayFoundGoesToTheWatchAsTheFoldedBlockWouldShowIt() {
        val sooner = Journey(listOf(ride("S9", "C", "Z", 13, 26)))
        val options = planBForWatch(followed, 1, listOf(sooner), transferChoice = false, comfort = null)
        assertEquals(listOf("S9"), options.map { it.rest.rides.first().line })
        assertEquals(-4L, options.single().deltaMinutes)
        // Through the feed into the trip state of the watch.
        WatchPlanBFeed.clear()
        WatchPlanBFeed.offer(followed, 1, options, 5_000L, false)
        val planB = watchPlanBJson(followed, WatchPlanBFeed.current(followed)!!, at(5), color = { 0 }, stopName = { it.from })
        assertNotNull(planB)
        assertEquals(1, planB!!.getJSONArray("ways").length())
        assertEquals(1, planB.getInt("ride"))
        WatchPlanBFeed.clear()
    }

    @Test
    fun nothingWithoutAWayOrWithoutAChange() {
        assertTrue(planBForWatch(followed, 1, emptyList(), transferChoice = false, comfort = null).isEmpty())
        val sooner = Journey(listOf(ride("S9", "C", "Z", 13, 26)))
        assertTrue(planBForWatch(followed, 0, listOf(sooner), transferChoice = false, comfort = null).isEmpty())
        // The plan itself found again is no way of Plan B.
        assertTrue(planBForWatch(followed, 1, listOf(Journey(followed.legs.drop(1))), transferChoice = false, comfort = null).isEmpty())
    }
}
