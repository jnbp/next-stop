package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv90: Plan B in the journey detail before the trip: the folded row, the lazy search, "Übernehmen". Made-up stops only. */
class PlanBDetailTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T10:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(name: String) = Stop("id$name", "Stop $name", 52.0 + name.length * 0.001 + name.hashCode() % 7 * 0.01, 13.0, null)

    private fun ride(line: String, from: String, to: String, leaves: Long, arrives: Long, trip: String) =
        Leg(
            line, "subway", false, "Stop $from", "Stop $to", at(leaves), at(leaves), at(arrives), at(arrives),
            null, null, null, false, fromPlace = stop(from), toPlace = stop(to), tripId = trip, realtime = true,
        )

    private fun walk(from: String, to: String, leaves: Long, arrives: Long) =
        Leg(
            null, "walking", true, "Stop $from", "Stop $to", at(leaves), null, at(arrives), null,
            null, null, null, false, fromPlace = stop(from), toPlace = stop(to),
        )

    // A journey looked at an hour ahead: walk to A, the U1 from A to D (the change), the S1 from D to Z.
    private val plan = Journey(listOf(walk("H", "A", 55, 60), ride("U1", "A", "D", 60, 70, "t1"), ride("S1", "D", "Z", 75, 90, "t2")))
    private val now = at(0)

    private fun options(vararg connections: Journey) = planBOptions(plan, keepLegs = 2, connections = connections.toList(), ways = emptyList(), exits = emptyList())

    @Test
    fun theFoldedRowSaysTheWaysAndTheBestDelta() {
        val sooner = Journey(listOf(ride("RE", "D", "Z", 74, 86, "t5")))
        val later = Journey(listOf(ride("S2", "D", "Z", 78, 97, "t4")))
        val words = planBHeadWords(options(later, sooner), searching = true, search = WaysSearch.None)
        // The ways found show at once, also while more are searched.
        assertEquals(PlanBHeadWords.Ways(PlanBSummary(count = 2, bestDeltaMinutes = -4)), words)
        assertEquals(PlanBGoal.Earlier, planBGoal(-4))
        assertEquals(PlanBGoal.Later, planBGoal(7))
        assertEquals(PlanBGoal.Same, planBGoal(0))
        // Only later ways: the best is the least later one.
        val onlyLater = planBHeadWords(options(later), searching = false, search = WaysSearch.Done)
        assertEquals(PlanBHeadWords.Ways(PlanBSummary(1, 7)), onlyLater)
    }

    @Test
    fun withoutWaysTheFoldedRowSaysSearchingNoneOrNothing() {
        assertEquals(PlanBHeadWords.Searching, planBHeadWords(emptyList(), searching = true, search = WaysSearch.Loading))
        assertEquals(PlanBHeadWords.None, planBHeadWords(emptyList(), searching = false, search = WaysSearch.Done))
        // Not searched yet (folded in the detail): only "Plan B", no "keine".
        assertEquals(PlanBHeadWords.Blank, planBHeadWords(emptyList(), searching = false, search = WaysSearch.None))
        assertEquals(PlanBHeadWords.Blank, planBHeadWords(emptyList(), searching = false, search = WaysSearch.Failed))
    }

    @Test
    fun theDetailSearchesTheOtherWaysOnlyOnceUnfoldedOnScreen() {
        // Folded: no search, not even for the first change on screen.
        assertFalse(planBSearchWaysNow(onScreen = true, active = false, expanded = false, search = WaysSearch.None, lazy = true))
        assertFalse(planBSearchWaysNow(onScreen = true, active = true, expanded = false, search = WaysSearch.None, lazy = true))
        // Unfolded on screen: once.
        assertTrue(planBSearchWaysNow(onScreen = true, active = false, expanded = true, search = WaysSearch.None, lazy = true))
        // Not again while one runs or is done (or failed: that waits for the retry), and never off screen.
        assertFalse(planBSearchWaysNow(onScreen = true, active = false, expanded = true, search = WaysSearch.Loading, lazy = true))
        assertFalse(planBSearchWaysNow(onScreen = true, active = false, expanded = true, search = WaysSearch.Done, lazy = true))
        assertFalse(planBSearchWaysNow(onScreen = true, active = false, expanded = true, search = WaysSearch.Failed, lazy = true))
        assertFalse(planBSearchWaysNow(onScreen = false, active = false, expanded = true, search = WaysSearch.None, lazy = true))
    }

    @Test
    fun theLiveTripStillSearchesForTheChangeAheadFolded() {
        assertTrue(planBSearchWaysNow(onScreen = true, active = true, expanded = false, search = WaysSearch.None, lazy = false))
        assertFalse(planBSearchWaysNow(onScreen = true, active = false, expanded = false, search = WaysSearch.None, lazy = false))
        assertTrue(planBSearchWaysNow(onScreen = true, active = false, expanded = true, search = WaysSearch.None, lazy = false))
        assertFalse(planBSearchWaysNow(onScreen = false, active = true, expanded = true, search = WaysSearch.None, lazy = false))
    }

    @Test
    fun takeReplacesTheRestOfTheJourneyOnThePage() {
        val sooner = Journey(listOf(ride("RE", "D", "Z", 74, 86, "t5")))
        val option = options(sooner).single()
        val (keepLegs, rest) = planBDetailTake(option)!!
        assertEquals(2, keepLegs)
        assertEquals(listOf("RE"), rest.rides.map { it.line })
        // What the page shows then (adaptJourney splices the same way): the walk and the U1 kept, the RE instead of the S1.
        val taken = spliceJourney(plan, keepLegs, rest).copy(userSwap = true)
        assertEquals(listOf(null, "U1", "RE"), taken.legs.map { it.line })
        assertEquals(at(86), taken.arrival)
        assertEquals(option.whole.legs.map { it.line }, taken.legs.map { it.line })
        assertNotEquals(plan.id, taken.id)
        assertTrue(taken.userSwap)
    }

    @Test
    fun anEarlyExitIsTakenAsTheWholeWayInTheDetail() {
        // rv96: before the trip getting off earlier is offered too; taking it switches to the whole way.
        val point = ReplanPoint(stop("B"), at(65), listOf(plan.legs[0], plan.legs[1].copy(to = "Stop B", toPlace = stop("B"), arrival = at(65))), cut = true, stage = "ride1@1")
        val option = PlanBOption("k", plan, Journey(listOf(ride("S9", "B", "Z", 67, 80, "t9"))), 2, point, PlanBSource.EarlyExit, -10, TransferComfort.Normal)
        assertEquals(ALT_CHANGE_SWITCH to plan, planBDetailTake(option))
        // The Live-Fahrt's own early exits stay for the ride on board.
        assertTrue(planBExitPoints(plan, keepLegs = 2, now = now).isEmpty())
    }

    @Test
    fun theBarsStartAtTheRideIntoTheChangeBeforeTheTrip() {
        assertEquals(at(60), planBAxisStart(plan, keepLegs = 2, now = now))
        // Once that ride has left, at now (as the Live-Fahrt).
        assertEquals(at(63), planBAxisStart(plan, keepLegs = 2, now = at(63)))
    }

    @Test
    fun theSmallChartAndTheSheetStartAtTheRideIntoTheChangeBeforeTheTrip() {
        // rv92: the columns (F) and the sheet (G) are drawn from planBAxisStart as the bars are:
        // the walk before the U1 is the same for every way and left out, the U1 itself untouched.
        val sooner = Journey(listOf(ride("RE", "D", "Z", 74, 86, "t5")))
        val option = options(sooner).single()
        val from = planBAxisStart(plan, keepLegs = 2, now = now)
        val column = planBShownJourney(option.whole, from)
        assertEquals(listOf("U1", "RE"), column.legs.map { it.line })
        assertEquals(at(60), column.departure)
        assertEquals(at(60), column.legs.first().plannedDeparture)
        assertEquals(listOf("U1", "S1"), planBShownJourney(plan, from).legs.map { it.line })
        // From now (as the Live-Fahrt) the whole journey an hour ahead would show, walk included.
        assertEquals(3, planBShownJourney(option.whole, now).legs.size)
    }
}
