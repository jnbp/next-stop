package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv99 (UI walkthrough of 10.12.): Plan B folded said "1 Weg", unfolded "6 Wege · gleiche
 * Ankunft", and every one of the six got off the own ride a stop early, rode a parallel line to
 * the change stop and took the plan's own train there. A way that gets on the plan's runs again
 * arrives as the plan does: it is no way of its own unless its changes are easier. Made-up stops.
 */
class PlanBRejoinTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T10:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(name: String) = Stop("id$name", "Stop $name", 52.0 + name.length * 0.001 + name.hashCode() % 7 * 0.01, 13.0, null)
    private fun stopover(name: String, minutes: Long) = Stopover("Stop $name", at(minutes), at(minutes), stop(name), 60)

    private fun ride(line: String, from: String, to: String, leaves: Long, arrives: Long, trip: String, stops: List<Stopover> = emptyList()) =
        Leg(
            line, "suburban", false, "Stop $from", "Stop $to", at(leaves), at(leaves), at(arrives), at(arrives),
            null, null, null, false, fromPlace = stop(from), toPlace = stop(to), tripId = trip, stopovers = stops, realtime = true,
        )

    private fun walk(from: String, to: String, leaves: Long, arrives: Long) =
        Leg(null, "walking", true, "Stop $from", "Stop $to", at(leaves), null, at(arrives), null, null, null, null, false, fromPlace = stop(from), toPlace = stop(to))

    // The S25 from A over B and C to D (the change), the S8 from D to Z (10:15 → 10:30).
    private val own = ride("S25", "A", "D", 0, 10, "t25", listOf(stopover("A", 0), stopover("B", 3), stopover("C", 6), stopover("D", 10)))
    private val plan = Journey(listOf(walk("H", "A", -5, 0), own, ride("S8", "D", "Z", 15, 30, "t8")))

    @Test
    fun anEarlyExitBackOntoThePlansTrainIsNoWayOfItsOwn() {
        val exits = planBExitPoints(plan, 2, at(-10), anyTime = true)
        assertEquals("Stop B", exits[0].place.name)
        // Off at B, the S1 alongside to D, then the plan's own S8 (t8): the same arrival.
        val detour = Journey(listOf(ride("S1", "B", "D", 5, 8, "t1"), ride("S8", "D", "Z", 15, 30, "t8")))
        assertTrue(planBRejoinsPlanRuns(detour, planBRejoinRuns(plan, 2)))
        assertTrue(planBOptions(plan, 2, emptyList(), emptyList(), listOf(exits[0] to listOf(detour))).isEmpty())
    }

    @Test
    fun anEarlyExitThatChangesElsewhereStays() {
        val exits = planBExitPoints(plan, 2, at(-10), anyTime = true)
        // Off at B, the S1 to Y, the S5 from there: another vehicle to the destination, sooner.
        val other = Journey(listOf(ride("S1", "B", "Y", 5, 9, "t1"), ride("S5", "Y", "Z", 12, 26, "t5")))
        assertFalse(planBRejoinsPlanRuns(other, planBRejoinRuns(plan, 2)))
        val options = planBOptions(plan, 2, emptyList(), emptyList(), listOf(exits[0] to listOf(other)))
        assertEquals(listOf("S5"), options.map { it.rest.rides.last().line })
        assertEquals(-4L, options.single().deltaMinutes)
    }

    @Test
    fun aWayFromTheChangeStopBackOntoThePlansTrainIsNoneEither() {
        // From D the R1 to E and the plan's S8 (t8) boarded there: the plan's arrival, two changes.
        val back = Journey(listOf(ride("R1", "D", "E", 11, 13, "tr1"), ride("S8", "E", "Z", 18, 30, "t8")))
        val direct = Journey(listOf(ride("S9", "D", "Z", 12, 28, "t9")))
        val options = planBOptions(plan, 2, emptyList(), listOf(back, direct), emptyList())
        assertEquals(listOf("S9"), options.map { it.rest.rides.first().line })
        // Folded and unfolded count the same list (planBShown → planBHeadWords).
        val shown = planBShown(options, planBPlanRoute(plan, 2), planBPlanLevel(plan, 2))
        val words = planBHeadWords(shown, searching = false, search = WaysSearch.Done) as PlanBHeadWords.Ways
        assertEquals(shown.size, words.summary.count)
    }

    @Test
    fun withoutTripIdsNothingIsKnown() {
        assertFalse(planBRejoinsPlanRuns(Journey(listOf(ride("S8", "D", "Z", 15, 30, "t8"))), null))
        val noId = Journey(listOf(ride("S1", "B", "D", 5, 8, "").copy(tripId = null), ride("S8", "D", "Z", 15, 30, "t8")))
        assertFalse(planBRejoinsPlanRuns(noId, "t8|Stop Z"))
    }

    private fun option(key: String, level: TransferComfort) =
        PlanBOption(key, plan, plan, 2, null, PlanBSource.OtherWay, 0L, level)

    @Test
    fun planBFollowsTheLevelChosenForTheConnections() {
        // Item 2: the level of the connections, Normal without the setting; never Sprint by itself.
        assertEquals(TransferComfort.Normal, planBStartLevel(true, TransferComfort.Normal))
        assertEquals(TransferComfort.Risky, planBStartLevel(true, TransferComfort.Risky))
        assertEquals(TransferComfort.Normal, planBStartLevel(false, TransferComfort.VeryRisky))
        val options = listOf(option("a", TransferComfort.Relaxed), option("b", TransferComfort.Normal), option("c", TransferComfort.VeryRisky))
        assertEquals(TransferComfort.Normal to listOf("a", "b"), planBAtLevel(options, TransferComfort.Normal).let { it.first to it.second.map { o -> o.key } })
        // Nothing at the level: the next tighter level that has some stands in (a repair may be tight).
        val tight = listOf(option("c", TransferComfort.VeryRisky))
        assertEquals(TransferComfort.VeryRisky, planBAtLevel(tight, TransferComfort.Normal).first)
        assertEquals(listOf("c"), planBAtLevel(tight, TransferComfort.Normal).second.map { it.key })
        assertTrue(planBAtLevel(emptyList(), TransferComfort.Normal).second.isEmpty())
    }

    // rv99 review: the plan's change broken (its S25 reaches D at 10:16, the S8 leaves at 10:15).
    private val late = plan.legs[1].copy(arrival = at(16), stopovers = listOf(stopover("A", 0), stopover("B", 3), stopover("C", 6), stopover("D", 16)))
    private val broken = Journey(listOf(plan.legs[0], late, plan.legs[2]))

    @Test
    fun whereThePlansChangeIsBrokenAWayOntoItsTrainIsTheRepair() {
        assertEquals(2, brokenChange(broken)?.keepLegs)
        assertEquals(null, planBRejoinRuns(broken, 2))
        val exits = planBExitPoints(broken, 2, at(-10), anyTime = true)
        val b = exits.first { it.place.name == "Stop B" }
        // Off at B, the S1 alongside to D in time for the plan's S8: the only way to arrive as planned.
        val detour = Journey(listOf(ride("S1", "B", "D", 5, 8, "t1"), ride("S8", "D", "Z", 15, 30, "t8")))
        val options = planBOptions(broken, 2, emptyList(), emptyList(), listOf(b to listOf(detour)))
        assertEquals(listOf("S1"), options.map { it.rest.rides.first().line })
        // From D, the R1 ahead to E, where the S8 (t8) is caught further on: the repair too.
        val ahead = Journey(listOf(ride("R1", "D", "E", 17, 19, "tr1"), ride("S8", "E", "Z", 21, 30, "t8")))
        assertEquals(listOf("R1"), planBOptions(broken, 2, emptyList(), listOf(ahead), emptyList()).map { it.rest.rides.first().line })
    }

    @Test
    fun aWayThatLeavesThePlansTrainElsewhereStays() {
        val exits = planBExitPoints(plan, 2, at(-10), anyTime = true)
        // Off at B, the S1 to D, the plan's S8 (t8) but off at Y before Z and on foot: sooner.
        val off = Journey(listOf(ride("S1", "B", "D", 5, 8, "t1"), ride("S8", "D", "Y", 15, 24, "t8"), walk("Y", "Z", 24, 27)))
        assertFalse(planBRejoinsPlanRuns(off, planBRejoinRuns(plan, 2)))
        val options = planBOptions(plan, 2, emptyList(), emptyList(), listOf(exits[0] to listOf(off)))
        assertEquals(1, options.size)
        assertTrue(options.single().deltaMinutes < 0)
    }

    @Test
    fun theBlockStartsAtTheChosenLevelAndSaysWhereATighterOneStandsIn() {
        val options = listOf(option("a", TransferComfort.Normal), option("c", TransferComfort.VeryRisky))
        val start = planBLevelView(options, TransferComfort.Normal, null)
        assertEquals(TransferComfort.Normal, start.level)
        assertFalse(start.standIn)
        assertEquals(listOf("a"), start.options.map { it.key })
        // Nothing at Relaxed: Normal stands in, and the block says so.
        val standIn = planBLevelView(options, TransferComfort.Relaxed, null)
        assertEquals(TransferComfort.Normal, standIn.level)
        assertTrue(standIn.standIn)
        // A level the user picks is taken as it is, also with no way at it (the bar does not jump back).
        val picked = planBLevelView(options, TransferComfort.Normal, TransferComfort.Relaxed)
        assertEquals(TransferComfort.Relaxed, picked.level)
        assertTrue(picked.options.isEmpty())
        assertFalse(picked.standIn)
        assertEquals(listOf("a", "c"), planBLevelView(options, TransferComfort.Normal, TransferComfort.VeryRisky).options.map { it.key })
    }
}
