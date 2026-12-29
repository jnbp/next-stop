package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv76: the options of Plan B at a change of the followed trip, the early exit included. Made-up stops only. */
class PlanBTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T10:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(name: String) = Stop("id$name", "Stop $name", 52.0 + name.length * 0.001 + name.hashCode() % 7 * 0.01, 13.0, null)
    private fun stopover(name: String, minutes: Long) = Stopover("Stop $name", at(minutes), at(minutes), stop(name), 60)

    private fun ride(line: String, from: String, to: String, leaves: Long, arrives: Long, trip: String, stops: List<Stopover> = emptyList(), late: Long = 0) =
        Leg(
            line, "subway", false, "Stop $from", "Stop $to", at(leaves), at(leaves), at(arrives + late), at(arrives),
            null, null, null, false, fromPlace = stop(from), toPlace = stop(to), tripId = trip, stopovers = stops, realtime = true,
        )

    private fun walk(from: String, to: String, leaves: Long, arrives: Long) =
        Leg(
            null, "walking", true, "Stop $from", "Stop $to", at(leaves), null, at(arrives), null,
            null, null, null, false, fromPlace = stop(from), toPlace = stop(to),
        )

    // Walk to A, the U1 from A over B and C to D (the change), the S1 from D to Z.
    private val u1 = ride("U1", "A", "D", 0, 10, "t1", listOf(stopover("A", 0), stopover("B", 3), stopover("C", 6), stopover("D", 10)))
    private fun followed(sLate: Long = 0) = Journey(listOf(walk("H", "A", -5, 0), u1, ride("S1", "D", "Z", 15, 30, "t2", late = sLate)))

    private fun options(
        journey: Journey = followed(),
        connections: List<Journey> = emptyList(),
        ways: List<Journey> = emptyList(),
        exits: List<Pair<ReplanPoint, List<Journey>>> = emptyList(),
    ) = planBOptions(journey, keepLegs = 2, connections = connections, ways = ways, exits = exits)

    @Test
    fun exitPointsAreTheNextStopsNotYetPassedOfTheRideOnBoard() {
        val points = planBExitPoints(followed(), keepLegs = 2, now = at(1))
        assertEquals(listOf("Stop B", "Stop C"), points.map { it.place.name })
        assertTrue(points.all { it.cut })
        assertEquals("Stop B", points.first().kept.last().to)
        // Passed (or within half a minute) stops are gone; the change itself is never an early exit.
        assertEquals(listOf("Stop C"), planBExitPoints(followed(), 2, at(4)).map { it.place.name })
        assertTrue(planBExitPoints(followed(), 2, at(8)).isEmpty())
        // Not yet on board: nothing to leave early.
        assertTrue(planBExitPoints(followed(), 2, at(-3)).isEmpty())
        // At most [max].
        assertEquals(1, planBExitPoints(followed(), 2, at(1), max = 1).size)
    }

    @Test
    fun withoutStopsOfItsOwnTheRunOfTheVehicleGivesTheExits() {
        // The ride knows only its ends; the run of the vehicle (loaded for the Live-Fahrt) has every stop, and goes on beyond D.
        val bare = u1.copy(stopovers = emptyList())
        val journey = Journey(listOf(walk("H", "A", -5, 0), bare, ride("S1", "D", "Z", 15, 30, "t2")))
        val run = TripCourse("t1", "U1", "subway", null, listOf(stopover("A", 0), stopover("B", 3), stopover("C", 6), stopover("D", 10), stopover("E", 13)), emptyList())
        assertTrue(planBExitPoints(journey, 2, at(1)).isEmpty())
        val points = planBExitPoints(journey, 2, at(1), course = run)
        assertEquals(listOf("Stop B", "Stop C"), points.map { it.place.name })
        assertEquals(at(3), points.first().kept.last().arrival)
    }

    @Test
    fun anEarlyExitBecomesAnOptionThatLeavesTheRideThere() {
        val point = planBExitPoints(followed(), 2, at(1)).first()
        val s41 = Journey(listOf(walk("B", "B2", 3, 5), ride("S41", "B2", "Z", 7, 25, "t3")))
        val option = options(exits = listOf(point to listOf(s41))).single()
        assertEquals(PlanBSource.EarlyExit, option.source)
        assertEquals("Stop B", option.exitName)
        assertEquals(-5L, option.deltaMinutes)
        assertEquals(listOf("walking", "subway", "walking", "subway"), option.whole.legs.map { it.product })
        assertEquals("Stop B", option.whole.legs[1].to)
        // Staying in the same vehicle is no early exit, and a ride gone before the traveller is there is none either.
        val seated = Journey(listOf(ride("U1", "B", "Z", 3, 40, "t1")))
        val gone = Journey(listOf(ride("S9", "B", "Z", 1, 20, "t9")))
        assertTrue(options(exits = listOf(point to listOf(seated, gone))).isEmpty())
    }

    @Test
    fun theDeltaIsAgainstTheCurrentExpectedArrivalNotThePlan() {
        // The S1 runs 6 minutes late: the plan said 10:30, now it is 10:36.
        val journey = followed(sLate = 6)
        val later = Journey(listOf(ride("S2", "D", "Z", 18, 39, "t4")))
        val sooner = Journey(listOf(ride("RE", "D", "Z", 16, 32, "t5")))
        val found = options(journey, connections = listOf(later, sooner))
        assertEquals(listOf(-4L, 3L), found.map { it.deltaMinutes })
        assertEquals(-4L, planBSummary(found)!!.bestDeltaMinutes)
        assertEquals(2, planBSummary(found)!!.count)
        assertNull(planBSummary(emptyList()))
        assertEquals(1L, planBDeltaMinutes(at(31).plusSeconds(20), at(30)))
        assertEquals(-1L, planBDeltaMinutes(at(29).minusSeconds(10), at(30)))
    }

    @Test
    fun sameWaysAreOneOptionAndThePlanItselfIsNone() {
        val plan = Journey(listOf(ride("S1", "D", "Z", 15, 30, "t2")))
        val other = Journey(listOf(ride("S2", "D", "Z", 18, 33, "t4")))
        val otherAgain = Journey(listOf(ride("S2", "D", "Z", 18, 33, "t4-other-provider")))
        val found = options(connections = listOf(plan, other), ways = listOf(otherAgain))
        assertEquals(1, found.size)
        assertEquals(PlanBSource.Connection, found.single().source)
    }

    @Test
    fun theSameRunsLoadedAtAnotherLiveMinuteAreOneOptionAndThePlanStaysOut() {
        // The departures were loaded while the S1 still showed 10:16; the plan has it at 10:15 now.
        val planEarlier = Journey(listOf(ride("S1", "D", "Z", 16, 31, "t2")))
        val other = Journey(listOf(ride("S2", "D", "Z", 18, 33, "t4")))
        val otherLater = Journey(listOf(ride("S2", "D", "Z", 19, 34, "t4")))
        val found = options(connections = listOf(planEarlier, other), ways = listOf(otherLater))
        assertEquals(listOf("S2"), found.map { it.rest.rides.first().line })
        assertEquals(PlanBSource.Connection, found.single().source)
    }

    @Test
    fun theNextOfTheSameLineIsMarkedAndAChangeThatCannotBeMadeIsNoOption() {
        val nextS1 = Journey(listOf(ride("S1", "D", "Z", 25, 40, "t6")))
        val tooEarly = Journey(listOf(ride("S7", "D", "Z", 9, 20, "t7")))
        val found = options(connections = listOf(nextS1, tooEarly))
        assertEquals(listOf(PlanBSource.SameLine), found.map { it.source })
        assertEquals(10L, found.single().deltaMinutes)
    }

    @Test
    fun aBrokenChangeMarksItsRepair() {
        // The U1 arrives 8 minutes late at D: the S1 at 10:15 is gone.
        val late = Journey(listOf(walk("H", "A", -5, 0), u1.copy(arrival = at(18)), ride("S1", "D", "Z", 15, 30, "t2")))
        val nextS1 = Journey(listOf(ride("S1", "D", "Z", 25, 40, "t6")))
        val s2 = Journey(listOf(ride("S2", "D", "Z", 28, 45, "t4")))
        val found = options(late, ways = listOf(s2, nextS1))
        assertEquals(listOf("S1", "S2"), found.map { it.rest.rides.first().line })
        assertEquals(PlanBSource.Repair, found.first().source)
    }

    @Test
    fun sortedByArrivalAndAtMostSixInline() {
        val many = (0 until 9).map { Journey(listOf(ride("X$it", "D", "Z", 16L + it, 50L - it, "x$it"))) }
        val found = options(connections = many)
        assertEquals(found.sortedBy { it.whole.arrival }.map { it.key }, found.map { it.key })
        assertEquals(PLAN_B_INLINE, planBInline(found).size)
        assertEquals(6, PLAN_B_INLINE)
    }

    @Test
    fun theFormFollowsTheSettingAndOnlyOnRequestTheViewOfTheConnections() {
        // rv148: the list unless changed, whatever the connections show.
        assertEquals(PlanBForm.Cards, planBForm(PlanBView.List, connectionsList = false))
        assertEquals(PlanBForm.Cards, planBForm(PlanBView.List, connectionsList = true))
        assertEquals(PlanBForm.Columns, planBForm(PlanBView.Chart, connectionsList = true))
        assertEquals(PlanBForm.Columns, planBForm(PlanBView.Chart, connectionsList = false))
        // "Wie Übersicht": as the connections are set.
        assertEquals(PlanBForm.Cards, planBForm(PlanBView.AsConnections, connectionsList = true))
        assertEquals(PlanBForm.Columns, planBForm(PlanBView.AsConnections, connectionsList = false))
    }

    @Test
    fun theListIsTheDefaultViewAndTheChoiceIsKeptByName() {
        // The stored names must stay (AppPrefs keeps the enum's name); the list comes first as the default.
        assertEquals(listOf("List", "Chart", "AsConnections"), PlanBView.entries.map { it.name })
    }

    @Test
    fun earlyExitSearchesAreCappedPerWindowAndCached() {
        val points = planBExitPoints(followed(), 2, at(1))
        val keys = points.map { planBExitKey(it) }
        assertEquals(2, keys.toSet().size)
        // A grown delay at the stop asks again.
        val late = Journey(listOf(walk("H", "A", -5, 0), u1.copy(stopovers = listOf(stopover("A", 0), stopover("B", 5), stopover("C", 6), stopover("D", 10))), followed().legs[2]))
        assertFalse(planBExitKey(planBExitPoints(late, 2, at(1)).first()) in keys)
        assertEquals(points.drop(1), planBExitAsks(points, asked = setOf(keys[0]), sentAt = emptyList(), nowMillis = 0L))
        // At most three a window: two sent a minute ago leave one.
        val sent = listOf(-60_000L, -50_000L)
        assertEquals(1, planBExitAsks(points, emptySet(), sent, 0L).size)
        assertEquals(2, planBExitAsks(points, emptySet(), sent, PLAN_B_EXIT_WINDOW_MILLIS).size)
        assertEquals(3, PLAN_B_EXIT_CAP)
    }

    @Test
    fun aFoldedBlockAsksEachStopOnceWhateverItsLiveMinute() {
        val points = planBExitPoints(followed(), 2, at(1))
        val late = Journey(listOf(walk("H", "A", -5, 0), u1.copy(stopovers = listOf(stopover("A", 0), stopover("B", 5), stopover("C", 6), stopover("D", 10))), followed().legs[2]))
        val moved = planBExitPoints(late, 2, at(1))
        val asked = points.map { planBExitKey(it) }.toSet()
        val stops = points.map { planBExitStopKey(it) }.toSet()
        assertEquals(planBExitStopKey(points.first()), planBExitStopKey(moved.first()))
        // Unfolded, B at its new minute is asked again; folded, not.
        assertEquals(listOf("Stop B"), planBExitAsks(moved, asked, emptyList(), 0L).map { it.place.name })
        assertTrue(planBExitAsks(moved, asked, emptyList(), 0L, fresh = false, askedStops = stops).isEmpty())
        // A stop never asked is asked folded too.
        assertEquals(2, planBExitAsks(points, emptySet(), emptyList(), 0L, fresh = false, askedStops = emptySet()).size)
    }

    @Test
    fun barsLieOnOneAxisFromNow() {
        val now = at(5)
        val journey = followed()
        val axis = planBAxis(now, listOf(journey))
        assertEquals(now, axis.first)
        assertEquals(at(30), axis.second)
        val parts = planBSegments(journey, axis.first, axis.second)
        // The walk before is over; the U1 runs from now (0) to 10:10, the S1 from 10:15 to the end.
        assertEquals(2, parts.size)
        assertEquals(0f, parts[0].from, 0.001f)
        assertEquals(0.2f, parts[0].to, 0.001f)
        assertEquals(0.4f, parts[1].from, 0.001f)
        assertEquals(1f, parts[1].to, 0.001f)
        // The journey for the small chart starts now.
        val shown = planBShownJourney(journey, now)
        assertEquals(2, shown.legs.size)
        assertEquals(now, shown.departure)
    }

    @Test
    fun oneTrainFromTwoFeedsIsOneOption() {
        // The very same train under another name of its stops, each copy with its own live times (+7 and +8).
        val one = Journey(listOf(ride("RJ 177", "D", "Z", 18, 33, "tr:20260101_10:18_de-DELFI_1", late = 7)))
        val leg = ride("RJ 177", "D", "Z", 18, 33, "tr:20260101_10:18_cz-CIS_1", late = 8)
        val two = Journey(listOf(leg.copy(from = "Station D", to = "Station Z", fromPlace = leg.fromPlace!!.copy(id = "cz-d", name = "Station D"), toPlace = leg.toPlace!!.copy(id = "cz-z", name = "Station Z"))))
        val found = options(connections = listOf(one), ways = listOf(two))
        assertEquals(listOf("RJ 177"), found.map { it.rest.rides.single().line })
        assertEquals(PlanBSource.Connection, found.single().source)
        // Another train of the same minutes stays a way of its own.
        val other = Journey(listOf(leg.copy(line = "RE 5")))
        assertEquals(2, options(connections = listOf(one, other)).size)
    }
}
