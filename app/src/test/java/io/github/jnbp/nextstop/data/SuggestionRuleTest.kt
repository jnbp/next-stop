package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv81: the one rule of suggestions (SuggestionRule.kt). Made-up stops: Hafen, Am Markt, Südpark, Birkenweg on the S 9. */
class SuggestionRuleTest {
    private val base: OffsetDateTime = OffsetDateTime.parse("2026-11-20T17:00:00+01:00")
    private fun at(minutes: Long) = base.plusMinutes(minutes)
    private fun stop(name: String) = Stop("id-$name", name, 51.3 + name.length * 0.01, 9.4, null)
    private fun call(name: String, minutes: Long) = Stopover(name, at(minutes), at(minutes), stop(name), 0, at(minutes), at(minutes))

    private fun ride(
        line: String,
        from: String,
        to: String,
        leaves: Long,
        arrives: Long,
        trip: String?,
        towards: String?,
        late: Long = 0,
        live: Boolean = true,
        stops: List<Stopover> = emptyList(),
        arrivalPlatform: String? = null,
        departurePlatform: String? = null,
        product: String = "suburban",
    ) = Leg(
        line, product, false, from, to, at(leaves), at(leaves - late), at(arrives), at(arrives - late),
        departurePlatform, arrivalPlatform, towards, false, realtime = live, fromPlace = stop(from), toPlace = stop(to), tripId = trip, stopovers = stops,
    )

    private val toSuedpark = ride("S9", "Hafen", "Südpark", 20, 30, "w2", "S Waldsee", stops = listOf(call("Hafen", 20), call("Am Markt", 24), call("Südpark", 30)))
    private val shortRun = ride("S9", "Südpark", "Birkenweg", 34, 37, "l7", "S Lindenhof", stops = listOf(call("Südpark", 34), call("Birkenweg", 37)))

    @Test
    fun aShortRunBehindAFullRunIsASplitThoughItsEndHasAnotherName() {
        assertTrue(sameLineSplit(toSuedpark, shortRun))
        assertEquals(listOf("S9@südpark"), sameLineSplits(listOf(toSuedpark, shortRun)))
    }

    @Test
    fun aVehicleThatEndsAtTheChangeMakesItARealChange() {
        assertFalse(sameLineSplit(toSuedpark.copy(direction = "S Südpark"), shortRun))
        // Without a direction nothing is known: no split.
        assertFalse(sameLineSplit(toSuedpark.copy(direction = null), shortRun))
    }

    @Test
    fun goingBackIsNoSplit() {
        val back = ride("S9", "Südpark", "Am Markt", 34, 38, "b1", "S Hafen", stops = listOf(call("Südpark", 34), call("Am Markt", 38)))
        assertFalse(sameLineSplit(toSuedpark, back))
        // By the next stop alone, where the end is somewhere else.
        assertFalse(sameLineSplit(toSuedpark, back.copy(direction = "Flughafen")))
    }

    @Test
    fun anotherPlatformMayBeAnotherBranch() {
        assertFalse(sameLineSplit(toSuedpark.copy(arrivalPlatform = "1"), shortRun.copy(departurePlatform = "3")))
        assertTrue(sameLineSplit(toSuedpark.copy(arrivalPlatform = "Gl. 1"), shortRun.copy(departurePlatform = "1")))
    }

    @Test
    fun anotherLineOrTheSameVehicleIsNoSplit() {
        assertFalse(sameLineSplit(toSuedpark, shortRun.copy(line = "S8")))
        assertFalse(sameLineSplit(toSuedpark, shortRun.copy(product = "subway", line = "9")))
        // The same run under another handle (the planned times at the change agree).
        val same = ride("S9", "Südpark", "Birkenweg", 30, 36, "w2-b", "S Waldsee", stops = listOf(call("Südpark", 30), call("Birkenweg", 36)))
        assertFalse(sameLineSplit(toSuedpark, same))
    }

    @Test
    fun aSplitThePlanMakesItselfIsNoNewSplit() {
        val legs = listOf(toSuedpark, shortRun)
        assertFalse(addsSameLineSplit(legs, legs))
        assertTrue(addsSameLineSplit(listOf(toSuedpark.copy(to = "Birkenweg", toPlace = stop("Birkenweg"))), legs))
    }

    @Test
    fun aTimetableRunOfALateLineIsTakenAsLate() {
        val plan = listOf(ride("S9", "Hafen", "Birkenweg", 20, 40, "w2", "S Waldsee", late = 3))
        val other = ride("S9", "Hafen", "Birkenweg", 21, 37, "w3", "S Waldsee", live = false)
        val walk = Leg(null, "walking", true, "Birkenweg", "Ziel", at(37), null, at(41), null, null, null, null, false)
        val moved = onPlanBasis(plan, Journey(listOf(other, walk)))
        assertEquals(at(21), moved.legs[0].departure)
        assertEquals(at(40), moved.legs[0].arrival)
        assertEquals(at(44), moved.arrival)
        // A live run, or a run of another line, stays as it is.
        val live = Journey(listOf(other.copy(realtime = true)))
        assertSame(live, onPlanBasis(plan, live))
        val u4 = Journey(listOf(other.copy(line = "U4", product = "subway")))
        assertSame(u4, onPlanBasis(plan, u4))
    }

    @Test
    fun theOwnVehicleIsNotMadeLateTwiceAndALaterRideKeepsItsTimes() {
        // The plan rides the S 9 three minutes late. A search with timetable times only finds the
        // same S 9 (on the own basis already as late as the plan: arrives 17:30), then the bus 110
        // at 17:34. The S 9 is not taken as late a second time, and the bus leaves when it leaves.
        val plan = listOf(ride("S9", "Hafen", "Birkenweg", 20, 40, "w2", "S Waldsee", late = 3))
        val own = ride("S9", "Hafen", "Südpark", 17, 30, "w2", "S Waldsee", live = false)
        val bus = ride("110", "Südpark", "Birkenweg", 34, 42, "b110", "Waldfriedhof", live = false, product = "bus")
        val option = Journey(listOf(own, bus))
        val moved = onPlanBasis(plan, option)
        assertEquals(at(30), moved.legs[0].arrival)
        assertEquals(at(34), moved.legs[1].departure)
        assertEquals(at(42), moved.arrival)
        // A timetable run of the late line, then that bus: the run arrives late, the bus keeps its
        // times (a change that no longer works is left to the check of the changes).
        val other = ride("S9", "Hafen", "Südpark", 21, 31, "w3", "S Waldsee", live = false)
        val later = onPlanBasis(plan, Journey(listOf(other, bus)))
        assertEquals(at(34), later.legs[0].arrival)
        assertEquals(at(34), later.legs[1].departure)
        assertEquals(at(42), later.arrival)
    }

    // The plan rides the S 9 on from Südpark to Birkenweg (towards S Waldsee): what its own run does there is known.
    private fun planThrough(late: Long = 0) = listOf(
        ride(
            "S9", "Hafen", "Birkenweg", 20, 40, "w2", "S Waldsee", late = late,
            stops = listOf(call("Hafen", 20), call("Am Markt", 24), call("Südpark", 30), call("Birkenweg", 40)),
        ),
    )

    @Test
    fun anExpressOfTheSameLineThatOvertakesIsARealChange() {
        // At Südpark an express of the S 9 leaves at 17:33 and is at Birkenweg at 17:36, before
        // the own run (17:40): the order of the runs is not kept, the change wins time.
        val express = ride("S9", "Südpark", "Birkenweg", 33, 36, "x5", "S Waldsee", stops = listOf(call("Südpark", 33), call("Birkenweg", 36)))
        assertTrue(sameLineSplit(toSuedpark, express))
        assertFalse(addsSameLineSplit(planThrough(), listOf(toSuedpark, express)))
        // The short run behind, which gets there no sooner, stays a re-split.
        val behind = shortRun.copy(arrival = at(40), plannedArrival = at(40), stopovers = listOf(call("Südpark", 34), call("Birkenweg", 40)))
        assertTrue(addsSameLineSplit(planThrough(), listOf(toSuedpark, behind)))
    }

    @Test
    fun anOvertakeOnlyByTheTimetableOfALateLineIsNoRealChange() {
        // The plan's run is 3 minutes late (Birkenweg 17:40 instead of 17:37); the express has
        // timetable times only (17:38): on one basis it gets there no sooner.
        val express = ride(
            "S9", "Südpark", "Birkenweg", 34, 38, "x5", "S Waldsee", live = false,
            stops = listOf(call("Südpark", 34), call("Birkenweg", 38)),
        )
        assertTrue(addsSameLineSplit(planThrough(late = 3), listOf(toSuedpark, express)))
    }

    @Test
    fun anotherBranchOfTheSameLineIsARealChange() {
        // From Südpark the own run goes on to Birkenweg, the other run of the S 9 to Eichenhain.
        val branch = ride("S9", "Südpark", "Eichenhain", 33, 38, "e1", "S Eichenhain", stops = listOf(call("Südpark", 33), call("Eichenhain", 38)))
        assertTrue(sameLineSplit(toSuedpark, branch))
        assertFalse(addsSameLineSplit(planThrough(), listOf(toSuedpark, branch)))
        // Where the plan does not ride the own run on, nothing is known of where it goes: a split.
        assertTrue(addsSameLineSplit(listOf(toSuedpark.copy(to = "Birkenweg", toPlace = stop("Birkenweg"))), listOf(toSuedpark, branch)))
    }

    @Test
    fun theVerdictNamesWhyASuggestionGoes() {
        val plan = listOf(toSuedpark.copy(to = "Birkenweg", toPlace = stop("Birkenweg")))
        assertEquals(SuggestionVerdict.SameLineSplit, suggestionVerdict(plan, listOf(toSuedpark, shortRun), 300, 60))
        val u4 = listOf(ride("U4", "Hafen", "Birkenweg", 22, 34, "u4", "Seeufer", product = "subway"))
        assertEquals(SuggestionVerdict.Ok, suggestionVerdict(plan, u4, 300, 180))
        assertEquals(SuggestionVerdict.NoRealGain, suggestionVerdict(plan, u4, 120, 180))
        // Never less than a minute, whatever the caller asks.
        assertEquals(SuggestionVerdict.NoRealGain, suggestionVerdict(plan, u4, 30, 0))
        // Plan B lists later ways too: no gain asked.
        assertEquals(SuggestionVerdict.Ok, suggestionVerdict(plan, u4, -300, null))
    }
}
