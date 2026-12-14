package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.suggestionDiff
import io.github.jnbp.nextstop.data.suggestionIsPlan
import io.github.jnbp.nextstop.data.suggestionWalkMinutes
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv99 (UI walkthrough of 10.12.): the suggestion view said "3′ früher · nimm die S8 ab X um
 * 13:13", the plan's very train, listed every leg as unchanged, and timed the walks otherwise than
 * the journey page (a change of 17′ as "Fußweg, 1′"). Made-up stops.
 */
class SuggestionSameAsPlanTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-05T12:30:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String, lat: Double) = Stop("90000077$id", "Halt $id", lat, 13.0, null)
    private val door = stop("0", 52.00)
    private val first = stop("1", 52.004)
    private val change = stop("2", 52.05)
    private val dest = stop("3", 52.10)

    private fun ride(line: String, from: Stop, to: Stop, leaves: Long, arrives: Long, trip: String) = Leg(
        line, "suburban", false, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = from, toPlace = to, tripId = trip, realtime = true,
    )
    private fun walk(from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        null, "walk", true, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false, fromPlace = from, toPlace = to,
    )

    // Walk 6′, the S25 14′, a change walk of no time and 17′ to wait, the S8 33′.
    private val plan = Journey(
        listOf(walk(door, first, 6, 12), ride("S25", first, change, 12, 26, "t25"), walk(change, change, 26, 26), ride("S8", change, dest, 43, 76, "t8")),
    )

    @Test
    fun theSameTrainsWithOtherTimesAreThePlanNotASuggestion() {
        // What the developer simulation made before: the plan's S8 arriving 3′ sooner.
        val sooner = plan.copy(legs = plan.legs.mapIndexed { i, leg -> if (i == 3) leg.copy(arrival = leg.arrival.minusMinutes(3)) else leg })
        assertTrue(suggestionIsPlan(plan, sooner))
        assertTrue(suggestionDiff(plan, sooner).let { it.added.isEmpty() && it.dropped.isEmpty() })
    }

    @Test
    fun theSimulationOffersAnEarlierRunThatIsAnotherTrain() {
        val offer = FasterWatch.simulatedOffer(plan, at(0))
        assertNotNull(offer)
        assertFalse(suggestionIsPlan(plan, offer!!.journey))
        val diff = suggestionDiff(plan, offer.journey)
        assertEquals("S8", diff.givenUp?.line)
        assertEquals("S8", diff.taken?.line)
        assertTrue(diff.taken!!.departure.isBefore(diff.givenUp!!.departure))
        assertTrue(offer.arrival.isBefore(plan.arrival))
        // The walk, the S25 and the change stay common.
        assertEquals(3, diff.common.size)
        // Too little room before the last ride for another run 3′ earlier: no made-up offer.
        val tight = Journey(listOf(walk(door, first, 6, 12), ride("S25", first, change, 12, 26, "t25"), ride("S8", change, dest, 28, 60, "t8")))
        assertNull(FasterWatch.simulatedOffer(tight, at(0)))
    }

    @Test
    fun aChangeIsTimedAsOnTheJourneyPage() {
        // The change walk of no time is "Umstieg · 17′" (the S25 arrives 12:56, the S8 leaves 13:13).
        assertEquals(true to 17L, suggestionWalkMinutes(plan.legs[2], plan.legs))
        // The walk from the door is a walk, never less than planned.
        val (change, minutes) = suggestionWalkMinutes(plan.legs[0], plan.legs)!!
        assertFalse(change)
        assertTrue(minutes >= 6)
        assertNull(suggestionWalkMinutes(plan.legs[1], plan.legs))
    }
}
