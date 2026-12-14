package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv96 (the owner): Plan B does not only change at the planned stop. It also stays on the ride beyond
 * the change and changes at a later stop of it ("Weiterfahren bis X, dort umsteigen"), and before
 * the trip it offers getting off earlier too. Made-up stops only.
 */
class PlanBLaterTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T10:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(name: String) = Stop("id$name", "Stop $name", 52.0 + name.length * 0.001 + name.hashCode() % 7 * 0.01, 13.0, null)
    private fun stopover(name: String, minutes: Long) = Stopover("Stop $name", at(minutes), at(minutes), stop(name), 60)

    private fun ride(line: String, from: String, to: String, leaves: Long, arrives: Long, trip: String, stops: List<Stopover> = emptyList()) =
        Leg(
            line, "subway", false, "Stop $from", "Stop $to", at(leaves), at(leaves), at(arrives), at(arrives),
            null, null, null, false, fromPlace = stop(from), toPlace = stop(to), tripId = trip, stopovers = stops, realtime = true,
        )

    private fun walk(from: String, to: String, leaves: Long, arrives: Long) =
        Leg(null, "walking", true, "Stop $from", "Stop $to", at(leaves), null, at(arrives), null, null, null, null, false, fromPlace = stop(from), toPlace = stop(to))

    // The U1 from A over B and C to D (the change), the S1 from D to Z (10:15 → 10:30).
    private val u1 = ride("U1", "A", "D", 0, 10, "t1", listOf(stopover("A", 0), stopover("B", 3), stopover("C", 6), stopover("D", 10)))
    private val plan = Journey(listOf(walk("H", "A", -5, 0), u1, ride("S1", "D", "Z", 15, 30, "t2")))

    // The run of the U1 goes on beyond D: E, F, G, H2 and K.
    private val run = TripCourse(
        "t1", "U1", "subway", null,
        listOf(stopover("A", 0), stopover("B", 3), stopover("C", 6), stopover("D", 10), stopover("E", 12), stopover("F", 14), stopover("G", 16), stopover("H2", 18), stopover("K", 20)),
        emptyList(),
    )

    @Test
    fun laterPointsAreTheNextStopsOfTheRunAfterTheChange() {
        val points = planBLaterPoints(plan, keepLegs = 2, course = run, now = at(-10))
        assertEquals(listOf("Stop E", "Stop F", "Stop G"), points.map { it.place.name })
        // The ride is kept on to that stop: same vehicle, getting off there.
        val e = points.first()
        assertEquals("Stop E", e.kept.last().to)
        assertEquals(at(12), e.kept.last().arrival)
        assertEquals("t1", e.kept.last().tripId)
        assertEquals(at(12), e.time)
        assertTrue(e.cut)
        // At most [max]; none without the run beyond the change; stops passed already are none.
        assertEquals(4, planBLaterPoints(plan, 2, run, at(-10), max = 4).size)
        assertTrue(planBLaterPoints(plan, 2, null, at(-10)).isEmpty())
        assertEquals(listOf("Stop G", "Stop H2", "Stop K"), planBLaterPoints(plan, 2, run, at(15)).map { it.place.name })
        // The searches are kept by their own keys, apart from the early exits.
        assertFalse(planBExitKey(e) in planBExitPoints(plan, 2, at(1)).map { planBExitKey(it) })
    }

    @Test
    fun stayingOnAndChangingLaterBecomesAnOption() {
        val points = planBLaterPoints(plan, 2, run, at(-10))
        // From F the S9 gets to Z at 10:26, four minutes sooner; from E only the U1 itself (staying seated): nothing.
        val s9 = Journey(listOf(walk("F", "F2", 14, 16), ride("S9", "F2", "Z", 18, 26, "t9")))
        val seated = Journey(listOf(ride("U1", "E", "Z", 12, 40, "t1")))
        val found = planBOptions(plan, 2, emptyList(), emptyList(), emptyList(), laters = listOf(points[0] to listOf(seated), points[1] to listOf(s9)))
        val option = found.single()
        assertEquals(PlanBSource.LaterExit, option.source)
        assertTrue(option.staysOn)
        assertEquals("Stop F", option.exitName)
        assertEquals(-4L, option.deltaMinutes)
        // The whole way: the walk, the U1 on to F, the walk, the S9.
        assertEquals(listOf(null, "U1", null, "S9"), option.whole.legs.map { it.line })
        assertEquals("Stop F", option.whole.legs[1].to)
    }

    @Test
    fun laterWaysThatAddNothingAreNotShown() {
        val points = planBLaterPoints(plan, 2, run, at(-10))
        // From E an S1 two minutes later on the plan's route with a tighter change: nothing new.
        val sameS1 = Journey(listOf(ride("S1", "E", "Z", 13, 32, "t2b")))
        val found = planBOptions(plan, 2, emptyList(), listOf(Journey(listOf(ride("S7", "D", "Z", 16, 29, "t7")))), emptyList(), laters = listOf(points[0] to listOf(sameS1)))
        val shown = planBShown(found, planBPlanRoute(plan, 2), planBPlanLevel(plan, 2))
        assertEquals(listOf("S7"), shown.map { it.rest.rides.first().line })
        // The same later, but with a far more relaxed change there: that adds something.
        val relaxed = Journey(listOf(ride("S1", "E", "Z", 22, 34, "t2c")))
        val more = planBOptions(plan, 2, emptyList(), listOf(Journey(listOf(ride("S7", "D", "Z", 16, 29, "t7")))), emptyList(), laters = listOf(points[0] to listOf(relaxed)))
        assertEquals(listOf("S7", "S1"), planBShown(more, planBPlanRoute(plan, 2), planBPlanLevel(plan, 2)).map { it.rest.rides.first().line })
    }

    @Test
    fun beforeTheTripEarlyExitsAreOfferedFromTheStopsOfTheRide() {
        // Not on board yet: the Live-Fahrt offers none, the detail before the trip does.
        assertTrue(planBExitPoints(plan, 2, at(-10)).isEmpty())
        val points = planBExitPoints(plan, 2, at(-10), anyTime = true)
        assertEquals(listOf("Stop B", "Stop C"), points.map { it.place.name })
    }

    @Test
    fun theDetailTakesAnExitAsTheWholeWay() {
        val points = planBLaterPoints(plan, 2, run, at(-10))
        val s9 = Journey(listOf(walk("F", "F2", 14, 16), ride("S9", "F2", "Z", 18, 26, "t9")))
        val option = planBOptions(plan, 2, emptyList(), emptyList(), emptyList(), laters = listOf(points[1] to listOf(s9))).single()
        val take = planBDetailTake(option)!!
        assertEquals(ALT_CHANGE_SWITCH, take.first)
        assertEquals(option.whole, take.second)
        // A way on from the change stays the change and its rest.
        val s7 = Journey(listOf(ride("S7", "D", "Z", 16, 29, "t7")))
        val plain = planBOptions(plan, 2, listOf(s7), emptyList(), emptyList()).single()
        assertEquals(2 to plain.rest, planBDetailTake(plain))
        assertNull(plain.exitName)
        assertFalse(plain.staysOn)
    }

    @Test
    fun aWayOntoThePlansOwnRunsAddsSomethingOnlyWithAnEasierChange() {
        // rv96 review: the S1 of the plan (t2) calls at E as well (shared tracks): staying on to E
        // and boarding that very S1 there arrives as the plan does, with a change as tight.
        val points = planBLaterPoints(plan, 2, run, at(-10))
        val sameRun = Journey(listOf(ride("S1", "E", "Z", 17, 30, "t2")))
        assertTrue(planBOptions(plan, 2, emptyList(), emptyList(), emptyList(), laters = listOf(points[0] to listOf(sameRun))).isEmpty())
        // Getting off earlier onto it is nothing new either.
        val exits = planBExitPoints(plan, 2, at(-10), anyTime = true)
        val fromC = Journey(listOf(ride("S1", "C", "Z", 11, 30, "t2")))
        assertTrue(planBOptions(plan, 2, emptyList(), emptyList(), listOf(exits[1] to listOf(fromC))).isEmpty())
        // The same run with a far more relaxed change at E: that is kept.
        val relaxed = Journey(listOf(ride("S1", "E", "Z", 24, 30, "t2")))
        val kept = planBOptions(plan, 2, emptyList(), emptyList(), emptyList(), laters = listOf(points[0] to listOf(relaxed)))
        assertEquals(listOf(PlanBSource.LaterExit), kept.map { it.source })
    }
}
