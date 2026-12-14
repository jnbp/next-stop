package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A journey that another one beats in every way goes, whatever lines either takes; anything in
 * doubt stays. Made-up stops only.
 */
class ClearlyWorseTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T16:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String) = Stop("90000000$id", "Stop $id", 52.0 + id.length * 0.001, 13.0, null)
    private fun ride(line: String, from: String, to: String, leaves: Long, arrives: Long, features: Set<RideFeature> = emptySet()) = Leg(
        line, "subway", false, "Stop $from", "Stop $to", at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = stop(from), toPlace = stop(to), tripId = "$line-$from-$leaves", features = features,
    )
    private fun walk(from: String, to: String, leaves: Long, arrives: Long) = Leg(
        null, "walking", true, "Stop $from", "Stop $to", at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = stop(from), toPlace = stop(to),
    )

    // Two rides with a roomy change (10 minutes): one way, leaving at [leaves], arriving at [arrives].
    private fun twoRides(first: String, second: String, leaves: Long, arrives: Long, features: Set<RideFeature> = emptySet()) = Journey(
        listOf(
            walk("A", "B", leaves, leaves + 5),
            ride(first, "B", "C", leaves + 5, leaves + 20, features),
            ride(second, "C", "Z", leaves + 30, arrives, features),
        ),
    )

    @Test
    fun aLaterStartAndAnEarlierArrivalOnOtherLinesWins() {
        val slow = twoRides("U1", "U2", 3, 69)
        val quick = twoRides("U3", "U4", 4, 59)
        assertTrue(clearlyBetter(quick, slow))
        assertFalse(clearlyBetter(slow, quick))
        assertEquals(listOf(quick), withoutClearlyWorse(listOf(slow, quick)))
    }

    @Test
    fun theSameTimesAreNoReason() {
        val one = twoRides("U1", "U2", 3, 69)
        val other = twoRides("U3", "U4", 3, 69)
        assertFalse(clearlyBetter(one, other))
        assertEquals(2, withoutClearlyWorse(listOf(one, other)).size)
    }

    @Test
    fun anEarlierStartIsAChoiceOfItsOwn() {
        val early = twoRides("U1", "U2", 0, 50)
        val late = twoRides("U3", "U4", 10, 55)
        assertFalse(clearlyBetter(late, early))
        assertFalse(clearlyBetter(early, late))
    }

    @Test
    fun moreChangesStay() {
        val two = twoRides("U1", "U2", 3, 69)
        val three = Journey(
            listOf(
                walk("A", "B", 4, 9),
                ride("U3", "B", "C", 9, 20),
                ride("U4", "C", "D", 30, 40),
                ride("U5", "D", "Z", 50, 59),
            ),
        )
        assertFalse(clearlyBetter(three, two))
    }

    @Test
    fun aTighterChangeStays() {
        val roomy = twoRides("U1", "U2", 3, 69)
        // A change of no minutes: tighter than the roomy one.
        val tight = Journey(listOf(walk("A", "B", 4, 9), ride("U3", "B", "C", 9, 20), ride("U4", "C", "Z", 20, 59)))
        assertTrue(journeyComfort(tight).ordinal > journeyComfort(roomy).ordinal)
        assertFalse(clearlyBetter(tight, roomy))
    }

    @Test
    fun muchMoreWalkingStays() {
        val rides = twoRides("U1", "U2", 3, 69)
        // Leaves a minute later, but walks 15 minutes instead of 5.
        val walker = Journey(listOf(walk("A", "C", 4, 19), ride("U3", "C", "Z", 25, 60)))
        assertFalse(clearlyBetter(walker, rides))
        // A minute more on foot is within the tolerance.
        val bit = Journey(listOf(walk("A", "C", 4, 10), ride("U3", "C", "Z", 25, 60)))
        assertTrue(clearlyBetter(bit, rides))
    }

    @Test
    fun aRideWithoutStepFreeAccessNeverBeatsOneWith() {
        val stepFree = twoRides("U1", "U2", 3, 69, setOf(RideFeature.StepFree))
        val quick = twoRides("U3", "U4", 4, 59)
        assertFalse(clearlyBetter(quick, stepFree))
        assertEquals(2, withoutClearlyWorse(listOf(stepFree, quick)).size)
    }

    @Test
    fun cancelledFollowedAndSwappedJourneysStay() {
        val slow = twoRides("U1", "U2", 3, 69)
        val quick = twoRides("U3", "U4", 4, 59)
        // A cancelled journey never decides.
        val cancelled = quick.copy(legs = quick.legs.mapIndexed { i, leg -> if (i == 1) leg.copy(cancelled = true) else leg })
        assertEquals(2, withoutClearlyWorse(listOf(slow, cancelled)).size)
        // The followed trip stays.
        assertEquals(2, withoutClearlyWorse(listOf(slow, quick), keep = setOf(slow.id)).size)
        // A journey the user swapped stays.
        val swapped = slow.copy(split = JourneySplit(headLegs = 1, headToken = null, tailToken = null), userSwap = true)
        assertEquals(2, withoutClearlyWorse(listOf(swapped, quick)).size)
        // r44: one the app put together (split alone) goes like any other (spec 2.1, test 8).
        val made = slow.copy(split = JourneySplit(headLegs = 1, headToken = null, tailToken = null))
        assertEquals(listOf(quick), withoutClearlyWorse(listOf(made, quick)))
    }

    @Test
    fun theFourColumnsOfTheReport() {
        // From one start to one destination: A 16:03-17:09 normal, B 16:03-17:10 relaxed,
        // C 16:04-16:59 normal, D 16:04-17:05 relaxed. A goes for C, B for D.
        fun normal(leaves: Long, arrives: Long, line: String) =
            Journey(listOf(walk("A", "B", leaves, leaves + 5), ride(line, "B", "C", leaves + 5, leaves + 20), ride(line + "x", "C", "Z", leaves + 26, arrives)))
        fun relaxed(leaves: Long, arrives: Long, line: String) =
            Journey(listOf(walk("A", "B", leaves, leaves + 5), ride(line, "B", "C", leaves + 5, leaves + 20), ride(line + "x", "C", "Z", leaves + 35, arrives)))
        val a = normal(3, 69, "U1")
        val b = relaxed(3, 70, "U2")
        val c = normal(4, 59, "U3")
        val d = relaxed(4, 65, "U4")
        assertEquals(TransferComfort.Normal, journeyComfort(a))
        assertEquals(TransferComfort.Relaxed, journeyComfort(b))
        assertEquals(listOf(c, d), withoutClearlyWorse(listOf(a, b, c, d)))
        // A unchanged list is the same list.
        val alone = listOf(c, d)
        assertTrue(withoutClearlyWorse(alone) === alone)
    }

    @Test
    fun anotherLastBusIsLeftToTheGrouping() {
        // The same train, then one of two short last buses: grouped as alternatives, not dropped.
        fun withBus(line: String, arrives: Long) = Journey(
            listOf(
                ride("U1", "B", "C", 5, 20),
                Leg(
                    line, "bus", false, "Stop C", "Stop Z", at(arrives - 6), at(arrives - 6), at(arrives), at(arrives),
                    null, null, null, false, fromPlace = stop("C"), toPlace = stop("Z"), tripId = "$line-$arrives",
                ),
            ),
        )
        val sooner = withBus("M1", 40)
        val later = withBus("M2", 44)
        assertFalse(clearlyBetter(sooner, later))
        assertEquals(2, withoutClearlyWorse(listOf(sooner, later)).size)
    }

    // Two rides with a roomy change after a first walk of [walkMinutes].
    private fun walkFirst(first: String, second: String, leaves: Long, walkMinutes: Long, arrives: Long) = Journey(
        listOf(
            walk("A", "B", leaves, leaves + walkMinutes),
            ride(first, "B", "C", leaves + walkMinutes, leaves + walkMinutes + 15),
            ride(second, "C", "Z", leaves + walkMinutes + 25, arrives),
        ),
    )

    @Test
    fun onlyAShownJourneyMakesAnotherOnePointless() {
        // Each walks two minutes more than the next: within the tolerance one by one, not across both.
        val most = walkFirst("U1", "U2", 2, 9, 68)
        val middle = walkFirst("U3", "U4", 1, 7, 69)
        val least = walkFirst("U5", "U6", 0, 5, 70)
        assertTrue(clearlyBetter(most, middle))
        assertTrue(clearlyBetter(middle, least))
        assertFalse(clearlyBetter(most, least))
        assertEquals(listOf(most, least), withoutClearlyWorse(listOf(least, middle, most)).sortedByDescending { it.departure })
    }
}
