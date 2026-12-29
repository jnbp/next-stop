package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Before a journey that starts on foot the next step is leaving, at the start of the walk, not
 * the departure of the first ride. Made-up places: a 9 min walk to a bus at 05:16.
 */
class LeaveStepTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T${clock}:00+01:00")

    private fun walk(from: String, to: String, leaves: String, arrives: String) =
        Leg(null, "walking", true, from, to, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false)

    private fun ride(line: String, from: String, to: String, leaves: String, arrives: String) =
        Leg(line, "bus", false, from, to, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false, tripId = "$line@$leaves")

    private val bus = ride("M46", "Stop A", "Stop B", "05:16", "05:40")
    private val byFoot = Journey(listOf(walk("Home", "Stop A", "05:07", "05:16"), bus, walk("Stop B", "Office", "05:40", "05:45")))

    @Test
    fun beforeTheWalkTheStepIsLeaving() {
        val step = tripStep(byFoot, at("04:50"))
        assertEquals(StepKind.Board, step.kind)
        assertTrue(step.leave)
        assertEquals(at("05:07"), step.time)
        assertEquals("M46", step.leg?.line)
    }

    @Test
    fun onceTheLeaveTimeHasPassedTheStepIsTheRide() {
        val step = tripStep(byFoot, at("05:07"))
        assertEquals(StepKind.Board, step.kind)
        assertFalse(step.leave)
        assertEquals(at("05:16"), step.time)
    }

    @Test
    fun aJourneyStartingWithTheRideHasNoLeaveStep() {
        val direct = Journey(listOf(bus))
        val step = tripStep(direct, at("05:00"))
        assertFalse(step.leave)
        assertEquals(at("05:16"), step.time)
        assertNull(leaveTime(direct.legs, 0))
    }

    @Test
    fun aWalkAtAChangeIsNoLeaveStep() {
        val first = ride("100", "Stop C", "Stop D", "04:50", "05:05")
        val changing = Journey(listOf(walk("Home", "Stop C", "04:45", "04:50"), first, walk("Stop D", "Stop A", "05:05", "05:12"), bus))
        val step = tripStep(changing, at("05:06"))
        assertFalse(step.leave)
        assertEquals("M46", step.leg?.line)
        assertEquals(at("05:16"), step.time)
        // Before the very start the first ride's walk counts.
        assertTrue(tripStep(changing, at("04:30")).leave)
    }

    @Test
    fun aWalkWithoutTimeOfItsOwnIsNoLeaveStep() {
        val instant = Journey(listOf(walk("Home", "Stop A", "05:16", "05:16"), bus))
        assertNull(leaveTime(instant.legs, 1))
        assertFalse(tripStep(instant, at("05:00")).leave)
    }

    @Test
    fun aWalkOfNoDistanceIsNoLeaveStep() {
        val inside = walk("Stop A entrance", "Stop A", "05:07", "05:16").copy(walkMeters = 0)
        val station = Journey(listOf(inside, bus))
        assertNull(leaveTime(station.legs, 1))
        assertFalse(tripStep(station, at("04:50")).leave)
        assertEquals(at("05:16"), tripStep(station, at("04:50")).time)
        // An unknown distance is a real walk.
        assertTrue(tripStep(Journey(listOf(inside.copy(walkMeters = null), bus)), at("04:50")).leave)
    }

    @Test
    fun aLateFirstRideMovesTheTimeToLeaveAndItsDelayShows() {
        // The bus leaves 42 minutes late: set off 42 minutes later, and that time is late by 42.
        val late = bus.copy(departure = at("05:58"), arrival = at("06:22"), realtime = true)
        val journey = Journey(listOf(walk("Home", "Stop A", "05:07", "05:16"), late, walk("Stop B", "Office", "05:40", "05:45")))
        val step = tripStep(journey, at("04:50"))
        assertTrue(step.leave)
        assertEquals(at("05:49"), step.time)
        assertEquals(42L, stepDelay(step))
        assertEquals(at("05:07"), stepPlannedTime(step))
        // Past the moved time to leave the step is the ride.
        assertFalse(tripStep(journey, at("05:50")).leave)
    }

    // The walk of 9 min re-routed from where the traveller is: 16 min now, straight north to the stop.
    private val start = 52.0 to 13.0
    private val end = 52.0 + 1_190.0 / 111_320.0 to 13.0
    private val rerouted = WalkDetour(legIndex = 0, minutes = 16, arrival = at("05:06"), late = false, way = listOf(start, end))

    @Test
    fun aReroutedWalkMovesTheTimeToLeave() {
        // Not "05:07" with 16 minutes still to walk to the bus at 05:16.
        val step = tripStep(byFoot, at("04:50"), null, rerouted)
        assertTrue(step.leave)
        assertEquals(at("05:00"), step.time)
        // Past that the step is the ride; without a detour nothing changes.
        assertFalse(tripStep(byFoot, at("05:01"), null, rerouted).leave)
        assertEquals(at("05:07"), tripStep(byFoot, at("04:50"), null, null).time)
        // A shorter new way: later.
        assertEquals(at("05:10"), tripStep(byFoot, at("04:50"), null, rerouted.copy(minutes = 6)).time)
    }

    @Test
    fun theTimeKeptBeforeTheRideStaysWithAReroutedWalk() {
        // The plan is at the stop 3 min before the bus: so is the new way.
        val early = Journey(listOf(walk("Home", "Stop A", "05:04", "05:13"), bus))
        assertEquals(at("04:57"), tripStep(early, at("04:50"), null, rerouted).time)
        // A late bus moves it along, as it moves the planned walk.
        val late = Journey(listOf(walk("Home", "Stop A", "05:04", "05:13"), bus.copy(departure = at("05:26"), arrival = at("05:50"), realtime = true)))
        val step = tripStep(late, at("04:50"), null, rerouted)
        assertEquals(at("05:07"), step.time)
        assertEquals(10L, stepDelay(step))
        // The detour of a walk at a later change moves no time to set off.
        assertEquals(at("05:07"), tripStep(byFoot, at("04:50"), null, rerouted.copy(legIndex = 2)).time)
    }

    @Test
    fun everyPlaceOfTheTripReadsTheReroutedWalkAndItGoesOnWithThePosition() {
        LiveWalkDetour.publish(byFoot.id, rerouted)
        try {
            // What the notification, the widgets and the watch ask (no detour passed).
            assertEquals(at("05:00"), tripStep(byFoot, at("04:50")).time)
            // Half the way walked with the page closed: 8 minutes left.
            LiveWalkDetour.moved(byFoot, 52.0 + 595.0 / 111_320.0 to 13.0, at("04:58"))
            assertEquals(8L, LiveWalkDetour.of(byFoot.id)?.minutes)
            assertEquals(at("05:08"), tripStep(byFoot, at("04:58")).time)
            // A position far off the way says nothing of it; on the ride the walk is over.
            LiveWalkDetour.moved(byFoot, 52.0 to 13.1, at("04:59"))
            assertEquals(8L, LiveWalkDetour.of(byFoot.id)?.minutes)
            LiveWalkDetour.moved(byFoot, end, at("05:20"))
            assertNull(LiveWalkDetour.of(byFoot.id))
        } finally {
            LiveWalkDetour.clear()
        }
    }
}
