package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.OffsetDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Another way on (or another destination) is taken on board: the vehicle is the same, and so is
 * what the position says of its arrival. Before, the fix and the estimate belonged to the id of
 * the plan left: "ca. 16', ~11:36" fell back to the lagging "19', 11:40", and the change to "too late".
 */
class CarriedFixTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T${clock}:00+01:00")
    private fun millis(clock: String) = at(clock).toInstant().toEpochMilli()
    private fun stop(name: String, east: Double) = Stop(name, "Example $name", 52.0, 13.0 + east, null)

    private val a = stop("A", 0.0)
    private val m = stop("M", 0.6)
    private val b = stop("B", 0.8)

    private fun train(to: Stop, arrives: String, stops: List<Pair<Stop, String>>, live: Boolean = true) = Leg(
        "FLX30", "express", false, a.name, to.name, at("10:12"), at("10:12"), at(arrives), at(arrives).minusMinutes(6), null, null, null, false,
        realtime = live, fromPlace = a, toPlace = to, tripId = "flx30",
        path = listOf(a.position!!, to.position!!),
        stopovers = stops.map { (stop, clock) -> Stopover(stop.name, at(clock), at(clock), stop) },
    )

    private fun bus(line: String, from: Stop, leaves: String) = Leg(
        line, "bus", false, from.name, "Example Z", at(leaves), at(leaves), at(leaves).plusMinutes(15), at(leaves).plusMinutes(15), null, null, null, false,
        fromPlace = from, toPlace = stop("Z", 0.9), tripId = "$line@$leaves",
    )

    private val toB = train(b, "11:40", listOf(a to "10:12", m to "11:25", b to "11:40"))
    private val plan = Journey(listOf(toB, bus("100", b, "11:49")))
    private val other = Journey(listOf(toB, bus("200", b, "11:42")))

    // At 11:20 the train is past the place its live times expect it at: 4 minutes ahead of them.
    private val now = at("11:20")
    private val fix = PositionFix(plan.id, 0, FixKind.OnRide, 41_000.0, 13_700.0, 1, millis("11:20"), speed = 25f, ride = fixRideOf(toB))
    private val eta = RideEta(plan.id, 0, at("11:36"), 25.0, standing = false, realtimeDiscarded = false, atMillis = millis("11:20"), liveLagSeconds = -240)

    @After
    fun clear() {
        CompanionPosition.clear()
        RideTracker.clear()
    }

    @Test
    fun theEstimateOfTheRideStaysWhenAnotherWayOnIsTaken() {
        CompanionPosition.fix.value = fix
        RideTracker.eta.value = eta
        fun state(journey: Journey) = rideState(journey, now, CompanionPosition.fixFor(journey, millis("11:20")), RideTracker.etaFor(journey, millis("11:20"))).shown()
        val before = state(plan)
        assertEquals(at("11:36"), before.time)
        assertEquals(OwnEtaReason.AheadOfLive, before.ownReason)
        val after = state(other)
        assertEquals(other.id, after.journeyId)
        assertTrue(after.byPosition)
        assertEquals(before.time, after.time)
        assertEquals(before.estimated, after.estimated)
        assertEquals(before.ownReason, after.ownReason)
        // The change at 11:42 is not "too late" for a train there at 11:36 (its live time said 11:40).
        val ridden = other.plausible().byRide(after, now)
        assertEquals(6L, changeGapMinutes(ridden.legs[0], ridden.legs[1]))
    }

    @Test
    fun leftAtAnotherStopTheSamePositionGivesTheArrivalThere() {
        val sooner = Journey(listOf(train(m, "11:25", listOf(a to "10:12", m to "11:25")), bus("300", m, "11:30")))
        val carried = carriedFix(fix, sooner)!!
        assertEquals(sooner.id, carried.journeyId)
        assertEquals(1, carried.nextStop)
        assertTrue(carried.metersToEnd < 1_000.0)
        val made = carriedEta(eta, fix, sooner)!!
        assertEquals(sooner.id, made.journeyId)
        // Two minutes at most for the last few hundred metres, not the arrival at the stop beyond.
        assertTrue(Duration.between(now, made.arrival).toMinutes() <= 2)
    }

    @Test
    fun aPlanWithoutTheRideGetsNoPosition() {
        val without = Journey(listOf(bus("100", b, "11:49")))
        assertNull(carriedFix(fix, without))
        assertNull(carriedEta(eta, fix, without))
        // Nor a fix that says nothing of a ride, or one near none.
        assertNull(carriedFix(fix.copy(ride = null), other))
        assertNull(carriedFix(fix.copy(kind = FixKind.Off), other))
        assertNotNull(carriedFix(fix, plan))
    }

    @Test
    fun whatOnlyTheRowOfPositionsKnowsGoesAlong() {
        val carried = carriedFix(fix.copy(aheadOfLive = true, diversion = DiversionState(0, 100.0, 1L, diverted = true)), other)!!
        assertTrue(carried.aheadOfLive)
        assertTrue(carried.diverted)
    }
}
