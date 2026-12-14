package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.HideRule
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.JourneySplit
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.MissInputs
import io.github.jnbp.nextstop.data.NextRun
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.Stopover
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.boardCovers
import io.github.jnbp.nextstop.data.journeyComfort
import io.github.jnbp.nextstop.data.missBoardRequests
import io.github.jnbp.nextstop.data.missChanges
import io.github.jnbp.nextstop.data.ChangeFallback
import io.github.jnbp.nextstop.data.Tightness
import io.github.jnbp.nextstop.data.journeyChangeRatings
import io.github.jnbp.nextstop.data.missColumnTail
import io.github.jnbp.nextstop.data.tightChangeLegs
import io.github.jnbp.nextstop.data.tightFallbacks
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r50: a chart of a developer capture at "Knapp" (made-up stops, lines, trips and termini; the
 * times and the structure are those of the capture, minutes after 20:00). The app had spliced a
 * journey with a change of 3 minutes from a suburban train to an underground line; beside it
 * stood the journey of the search on the same train with the next run of that line, five
 * minutes later: its very miss journey. Rule 3 did not fold them, for two reasons:
 *
 * - The board of the change holds both directions of the line, and in the evening its runs end
 *   at several termini in turn. The run after B's has another terminus than B's, its course was
 *   not loaded (few are per search), so no run counted as the next one.
 * - Boards are asked for per change and capped per search: the later changes at the same station
 *   had none, though the board of an earlier change held their runs.
 */
class JourneySelectionR50Test {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-05T20:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String, lat: Double) = Stop("90000020$id", "Halt $id", lat, 13.0, null)
    private val home = stop("0", 52.00)
    private val sStation = stop("1", 52.01)
    private val uChange = stop("2", 52.05)
    private val uEnd = stop("3", 52.07)
    private val dest = stop("4", 52.075)
    private val busStop = stop("5", 52.002)
    private val busChange = stop("6", 52.03)
    private val u2End = stop("7", 52.06)

    private fun ride(line: String, product: String, from: Stop, to: Stop, leaves: Long, arrives: Long, trip: String, direction: String? = null) = Leg(
        line, product, false, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, direction, false, fromPlace = from, toPlace = to, tripId = trip, realtime = true,
    )
    private fun walk(from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        null, "walk", true, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false, fromPlace = from, toPlace = to,
    )

    // The underground line U1 at the change, toward the destination: every five minutes, with
    // four termini in turn; the other direction (two termini) at the same minutes.
    private val northTermini = mapOf(57L to "Nordend", 62L to "Westpark", 67L to "Mittelring", 72L to "Westpark", 77L to "Mittelring", 81L to "Westpark", 86L to "Kurzwende", 91L to "Westpark", 96L to "Kurzwende", 101L to "Westpark", 111L to "Westpark")
    private val southRuns = listOf(57L to "Suedtor", 62L to "Suedhafen", 67L to "Suedtor", 72L to "Suedhafen", 77L to "Suedtor", 82L to "Suedhafen", 87L to "Suedtor", 92L to "Suedhafen", 97L to "Suedtor", 107L to "Suedtor")
    private fun u1(leaves: Long) = ride("U1", "subway", uChange, uEnd, leaves, leaves + 4, "u1-n-$leaves", northTermini.getValue(leaves))
    private fun boardRun(line: String, product: String, from: Stop, leaves: Long, trip: String, terminus: String) =
        NextRun(Leg(line, product, false, from.name, terminus, at(leaves), at(leaves), at(leaves), null, null, null, terminus, false, fromPlace = from, tripId = trip), null)

    /** The departures of U1 at the change from [from] on, as the board of the provider: both directions, no courses. */
    private fun u1Board(from: Long) = (northTermini.map { (leaves, terminus) -> boardRun("U1", "subway", uChange, leaves, "u1-n-$leaves", terminus) } + southRuns.map { (leaves, terminus) -> boardRun("U1", "subway", uChange, leaves, "u1-s-$leaves", terminus) })
        .filter { !it.leg.departure.isBefore(at(from)) }.sortedBy { it.leg.departure }

    // On foot to the suburban train [line] at [s], 12 minutes to the change, U1 at [u], 8 minutes on foot.
    private fun viaS(line: String, s: Long, u: Long, appMade: Boolean = false) = Journey(
        listOf(walk(home, sStation, s - 11, s), ride(line, "suburban", sStation, uChange, s, s + 12, "$line-$s", "Nordkreuz"), u1(u), walk(uEnd, dest, u + 4, u + 12)),
        split = if (appMade) JourneySplit(2, null, null) else null,
    )

    // The bus at [b] (15 minutes), the underground line U2 at [u] (7 minutes), 8 minutes on foot.
    private fun viaBus(b: Long, u: Long, appMade: Boolean = false) = Journey(
        listOf(walk(home, busStop, b - 5, b), ride("B1", "bus", busStop, busChange, b, b + 15, "b1-$b", "Waldrand"), ride("U2", "subway", busChange, u2End, u, u + 7, "u2-n-$u", if (u % 10 == 3L) "Hafen" else "Messe"), walk(u2End, dest, u + 7, u + 15)),
        split = if (appMade) JourneySplit(2, null, null) else null,
    )
    private fun u2Board(from: Long) = (from..from + 60).filter { it % 10 == 3L || it % 10 == 8L }.flatMap { leaves ->
        listOf(boardRun("U2", "subway", busChange, leaves, "u2-n-$leaves", if (leaves % 10 == 3L) "Hafen" else "Messe"), boardRun("U2", "subway", busChange, leaves, "u2-s-$leaves", "Suedkreuz"))
    }

    // 20:31 > S6 20:42-20:54 > U1 20:57 (the app's, Knapp) and > U1 21:02 (the search's); the same at 20:41 (S5) and 20:51 (S6).
    private val b31 = viaS("S6", 42, 57, appMade = true)
    private val a31 = viaS("S6", 42, 62)
    private val b41 = viaS("S5", 52, 67, appMade = true)
    private val a41 = viaS("S5", 52, 72)
    private val b51 = viaS("S6", 62, 77, appMade = true)
    private val a51 = viaS("S6", 62, 81)
    // 21:40 > bus 21:45-22:00 > U2 22:03 (the app's; 22:02 in the capture, rated Knapp there by the walk data) and > U2 22:13.
    private val bBus = viaBus(105, 123, appMade = true)
    private val aBus = viaBus(105, 133)
    private val all = listOf(b31, a31, b41, a41, b51, a51, bBus, aBus)

    private fun key(journey: Journey) = missChanges(journey).single().key
    private fun ids(list: List<Journey>?) = list.orEmpty().map { it.id }.toSet()

    // As on the phone: a board for the first change at each station (asked from the arrival there), none for the later ones.
    private val inputs = MissInputs(mapOf(key(b31) to u1Board(54), key(viaBus(85, 103)) to u2Board(100)))

    @Test
    fun theFixtureHasTheLevelsOfTheCapture() {
        for (b in listOf(b31, b41, b51, bBus)) assertEquals(TransferComfort.Risky, journeyComfort(b))
        for (a in listOf(a31, a41, a51, aBus)) assertTrue(journeyComfort(a).ordinal < TransferComfort.Risky.ordinal)
        assertEquals(at(69), b31.arrival)
        assertEquals(at(74), a31.arrival)
        // B's own run is the first after its train gets there; the run after it has another terminus.
        assertEquals("Nordend", b31.legs[2].direction)
        assertEquals("Westpark", a31.legs[2].direction)
    }

    @Test
    fun theMissJourneyOfAnAppMadeJourneyIsFoldedThoughTheNextRunEndsElsewhere() {
        val sel = journeySelection(all, TransferComfort.Risky, now = at(1), missInputs = inputs)
        assertEquals(ids(listOf(b31, b41, b51, bBus)), ids(sel.shown))
        for ((a, b) in listOf(a31 to b31, a41 to b41, a51 to b51, aBus to bBus)) {
            assertEquals(HideRule.MissJourney, sel.hideRules[a.id])
            assertEquals(b.id, sel.hiders[a.id])
            // "sonst": the arrival of the miss journey.
            assertEquals(a.arrival, sel.tails[b.id])
        }
        // The next run is the one after B's own, not the first after the train gets there (that is B's).
        assertEquals(at(62), sel.fallbacks.getValue(b31.id).single().run?.departure)
        assertEquals("Westpark", sel.fallbacks.getValue(b31.id).single().run?.direction)
    }

    // r51, the owner: "sonst 20:42" under a relaxed journey with a change of ten minutes is
    // pointless. Only a change rated Knapp or Sprint by itself says what happens when it does not work.
    @Test
    fun onlyATightChangeSaysWhenTheJourneyGetsThereOtherwise() {
        // The train ten minutes later with the U1 of 21:17 (13 minutes at the change) and its miss journey (21:21).
        val relaxed = viaS("S5", 52, 77)
        val relaxedMiss = viaS("S5", 52, 81)
        assertTrue(journeyComfort(relaxed).ordinal < TransferComfort.Risky.ordinal)
        assertTrue(tightChangeLegs(relaxed).isEmpty())
        assertEquals(setOf(2), tightChangeLegs(b31))
        val sel = journeySelection(listOf(b31, a31, relaxed, relaxedMiss), TransferComfort.Risky, now = at(1), missInputs = inputs)
        // Neither miss journey is a column, as before, and both fallbacks are known. (The relaxed
        // one is not folded by rule 3: its miss journey is already gone before the pass.)
        assertEquals(ids(listOf(b31, relaxed)), ids(sel.shown))
        assertEquals(HideRule.MissJourney, sel.hideRules[a31.id])
        assertEquals(relaxedMiss.arrival, sel.fallbacks.getValue(relaxed.id).single().tail)
        // The chart and the list: "sonst" only under the journey with the tight change.
        assertEquals(mapOf(b31.id to a31.arrival), sel.tails)
        // The details: the sentence only at the tight change.
        assertEquals(a31.arrival, sel.missView.fallbackArrival(b31, 2))
        assertNull(sel.missView.fallbackArrival(relaxed, 2))
        // The line is kept in every column while one column has it, and not otherwise.
        assertNull(sel.foldLegs[relaxed.id])
        assertTrue(sel.missView.elseLine)
        assertFalse(journeySelection(listOf(relaxed, relaxedMiss), TransferComfort.Risky, now = at(1), missInputs = inputs).missView.elseLine)
    }

    @Test
    fun theOtherwiseTimeIsTheLatestOverTheTightChangesOnly() {
        // 13 minutes at the first change (relaxed), one minute at the second (tight).
        val journey = Journey(listOf(walk(home, sStation, 31, 42), ride("S6", "suburban", sStation, uChange, 42, 54, "S6-42", "Nordkreuz"), u1(67), ride("U3", "subway", uEnd, dest, 72, 80, "u3-72", "Ostend")))
        val ratings = journeyChangeRatings(journey)
        assertEquals(2, ratings.size)
        assertTrue(ratings[0].ordinal < Tightness.Risky.ordinal)
        assertTrue(ratings[1].ordinal >= Tightness.Risky.ordinal)
        assertEquals(setOf(3), tightChangeLegs(journey))
        fun fallback(change: Int, keepLegs: Int, tail: Long?) = ChangeFallback(change, keepLegs, "Halt", "U", 1, at(60), tail?.let { journey.legs[2] }, tail?.let { at(it) }, tail?.let { at(it) })
        // The relaxed change would get there at 22:00, the tight one at 21:35: the tight one counts.
        val both = listOf(fallback(0, 2, 120), fallback(1, 3, 95))
        assertEquals(at(95), missColumnTail(journey, both))
        assertEquals(listOf(both[1]), tightFallbacks(journey, both))
        // What is not known at a relaxed change does not matter; at the tight one it does (fail safe: no time).
        assertEquals(at(95), missColumnTail(journey, listOf(fallback(0, 2, null), fallback(1, 3, 95))))
        assertNull(missColumnTail(journey, listOf(fallback(0, 2, 120), fallback(1, 3, null))))
        assertNull(missColumnTail(journey, emptyList()))
        // A journey of relaxed and normal changes has none, whatever is known.
        val calm = viaS("S6", 42, 67)
        assertNull(missColumnTail(calm, listOf(fallback(0, 2, 120))))
        // Unless a miss journey was folded into its column at that change: that one must leave a trace.
        assertEquals(at(120), missColumnTail(calm, listOf(fallback(0, 2, 120)), folded = setOf(2)))
        assertEquals(at(120), missColumnTail(journey, both, folded = setOf(2)))
    }

    @Test
    fun aFoldedJourneyStillHidesWhatItHidAsAColumn() {
        // 20:44 by bus to the same train and the U1 of the miss journey: two changes, three
        // minutes later for the same arrival. The miss journey (one change) hid it as a column;
        // folded into B it still does, in B's name (in the capture it came back once A was folded).
        val bus = Journey(
            listOf(walk(home, busStop, 44, 46), ride("B7", "bus", busStop, sStation, 46, 48, "b7-46", "Waldrand"), ride("S5", "suburban", sStation, uChange, 52, 64, "S5-52", "Nordkreuz"), u1(72), walk(uEnd, dest, 76, 84)),
        )
        assertTrue(journeyComfort(bus).ordinal <= TransferComfort.Risky.ordinal)
        val sel = journeySelection(listOf(b41, a41, bus), TransferComfort.Risky, now = at(1), missInputs = inputs)
        assertEquals(setOf(b41.id), ids(sel.shown))
        assertEquals(HideRule.MissJourney, sel.hideRules[a41.id])
        assertEquals(HideRule.Simpler, sel.hideRules[bus.id])
        assertEquals(b41.id, sel.hiders[bus.id])
        // B alone (tighter than the bus journey) does not hide it: only what A would hide goes.
        assertTrue(bus.id in ids(journeySelection(listOf(b41, bus), TransferComfort.Risky, now = at(1), missInputs = inputs).shown))
    }

    @Test
    fun aRunOfAnotherTerminusCountsOnlyWhereAJourneyOrItsCourseShowsWhereItGoes() {
        // Without the miss journey in the search nothing says where the run of 21:02 goes: the
        // next run known is the one of B's own terminus, if any; here none, so no fallback (fail safe).
        val alone = journeySelection(listOf(b31), TransferComfort.Risky, now = at(1), missInputs = inputs)
        assertNull(alone.tails[b31.id])
        assertFalse(alone.fallbacks.getValue(b31.id).single().known)
        // With its course the run counts as before.
        val course = MissInputs(inputs.boards.mapValues { (_, runs) -> runs.map { if (it.leg.tripId == "u1-n-62") it.copy(stopsAfter = listOf(Stopover(uEnd.name, at(66), at(66), uEnd))) else it } })
        val known = journeySelection(listOf(b31), TransferComfort.Risky, now = at(1), missInputs = course)
        assertEquals(at(74), known.tails[b31.id])
        // A run of the other direction at the same minute is never the next run: the journey that
        // shows the way must ride that very run from the stop to where B gets off.
        val elsewhere = Journey(listOf(walk(home, uChange, 50, 60), ride("U1", "subway", uChange, sStation, 62, 70, "u1-s-62", "Suedhafen")))
        val wrongWay = journeySelection(listOf(b31, elsewhere), TransferComfort.Risky, now = at(1), missInputs = inputs)
        assertNull(wrongWay.tails[b31.id])
    }

    @Test
    fun aJourneyWithMoreChangesThanNeededIsNormalAtBestInTheSelection() {
        // 20:10 on foot, a train, U1 with ten minutes at the change (relaxed); 24 minutes later a way
        // with two changes of ten minutes each: relaxed change by change, "Normal" as a journey.
        val one = Journey(listOf(walk(home, sStation, 10, 20), ride("S6", "suburban", sStation, uChange, 20, 32, "S6-20"), ride("U1", "subway", uChange, uEnd, 42, 46, "u1-x-42"), walk(uEnd, dest, 46, 54)))
        val two = Journey(
            listOf(walk(home, busStop, 34, 36), ride("B1", "bus", busStop, busChange, 36, 46, "b1-36"), ride("U2", "subway", busChange, u2End, 56, 63, "u2-x-56"), ride("B9", "bus", u2End, uEnd, 73, 78, "b9-73"), walk(uEnd, dest, 78, 86)),
        )
        val relaxedOnly = journeySelection(listOf(one, two), TransferComfort.Relaxed, now = at(1))
        assertEquals(TransferComfort.Relaxed, journeyComfort(one))
        assertEquals(TransferComfort.Normal, journeyComfort(two))
        assertEquals(setOf(one.id), ids(relaxedOnly.shown))
        assertEquals(setOf(two.id), ids(relaxedOnly.filtered))
        assertEquals(TransferComfort.Normal, relaxedOnly.nextLevel)
        assertEquals(setOf(one.id, two.id), ids(journeySelection(listOf(one, two), TransferComfort.Normal, now = at(1)).shown))
        // Alone in its search the way with two changes is what is needed: relaxed.
        assertTrue(two.id in ids(journeySelection(listOf(two, aBus), TransferComfort.Relaxed, now = at(1)).shown))
    }

    @Test
    fun theSelectedJourneyStaysBesideATwinWithMoreRoomAndAtAnotherLevel() {
        // The same train and line, the underground run a minute later to the same arrival: a twin with
        // more room makes the other one pointless (withoutDominated), unless it is the one selected.
        val tight = viaS("S6", 42, 57)
        val roomy = Journey(listOf(walk(home, sStation, 31, 42), ride("S6", "suburban", sStation, uChange, 42, 54, "S6-42", "Nordkreuz"), ride("U1", "subway", uChange, uEnd, 58, 61, "u1-x-58", "Nordend"), walk(uEnd, dest, 61, 69)))
        val plain = journeySelection(listOf(tight, roomy), TransferComfort.Risky, now = at(1))
        assertFalse(tight.id in ids(plain.shown))
        val picked = journeySelection(listOf(tight, roomy), TransferComfort.Risky, keep = setOf(tight.id), now = at(1))
        assertTrue(tight.id in ids(picked.shown))
        // The level filter: a Knapp column selected stays at "Normal" and "Relaxed", and is none of the "+N".
        assertEquals(TransferComfort.Risky, journeyComfort(b31))
        val relaxedLevel = journeySelection(listOf(b31, a31, a41), TransferComfort.Relaxed, keep = setOf(b31.id), now = at(1))
        assertTrue(b31.id in ids(relaxedLevel.shown))
        assertFalse(b31.id in ids(relaxedLevel.filtered))
        assertFalse(b31.id in ids(journeySelection(listOf(b31, a31, a41), TransferComfort.Relaxed, now = at(1)).shown))
    }

    @Test
    fun aColumnTheHoleGuardShowsKeepsItsPlaceInTheMemory() {
        // Journeys at 20:10, 20:40 and 21:10 (one change each); the one of 20:40 only gets the
        // U1 of the one of 21:10, so the outrun rule hides it, and the hole guard shows it (an
        // hour between two columns). The memory still says what hid it: the hysteresis of the
        // rule goes on while the guard shows the column (review: it was forgotten).
        fun via(s: Long, u: Long, onFoot: Long = 11) = Journey(listOf(walk(home, sStation, s - onFoot, s), ride("S6", "suburban", sStation, uChange, s, s + 12, "S6-$s", "Nordkreuz"), u1(u), walk(uEnd, dest, u + 4, u + 12)))
        val first = via(21, 57)
        val middle = via(51, 101)
        // Five minutes more on foot: not "beaten in every way" (a step before the rules), so the outrun rule decides.
        val last = via(81, 101, onFoot = 16)
        val sel = journeySelection(listOf(first, middle, last), TransferComfort.Risky, now = at(1))
        assertEquals(setOf(first.id, middle.id, last.id), ids(sel.shown))
        assertEquals(setOf(middle.id), sel.filled)
        // Shown: no rule and no hider for the views.
        assertNull(sel.hideRules[middle.id])
        assertNull(sel.hiders[middle.id])
        // Remembered: hidden by the last one.
        assertTrue(sel.remembered.any { it.contains(middle.id) && it.contains(last.id) })
        // Without the first column there is no hole: hidden, with the same memory.
        val hidden = journeySelection(listOf(middle, last), TransferComfort.Risky, now = at(1))
        assertEquals(HideRule.Outrun, hidden.hideRules[middle.id])
        assertEquals(hidden.remembered, sel.remembered)
    }

    @Test
    fun aBoardOfAnEarlierChangeAtTheStopServesTheLaterOnes() {
        // b41 and b51 have no board of their own (see inputs): the one asked for b31 holds their runs.
        assertFalse(key(b41) in inputs.boards)
        assertEquals(inputs.boards.getValue(key(b31)), inputs.boardFor(missChanges(b41).single()))
        // Not where the board does not reach the ride: one that begins after it, or ends with it.
        val late = MissInputs(mapOf(key(b51) to u1Board(74)))
        assertNull(late.boardFor(missChanges(b31).single()))
        assertFalse(boardCovers(u1Board(54).filter { !it.leg.departure.isAfter(at(67)) }, b41.legs[2]))
        // Nor the board of another line or stop.
        assertNull(MissInputs(mapOf(key(b31) to u1Board(54))).boardFor(missChanges(bBus).single()))
        // A board that covers a change is not asked for again; the others are.
        val requests = missBoardRequests(all, emptySet(), 30, inputs).map { it.key }
        assertEquals(emptyList<String>(), requests)
        assertEquals(setOf(key(b31), key(b41), key(b51), key(bBus)), missBoardRequests(all, emptySet(), 30).map { it.key }.toSet())
        // One whose board would end soon after the ride is asked for (20 minutes of runs after it).
        val short = MissInputs(mapOf(key(b31) to u1Board(54).filter { !it.leg.departure.isAfter(at(82)) }))
        assertEquals(listOf(key(b41), key(b51)), missBoardRequests(listOf(b31, b41, b51), emptySet(), 30, short).map { it.key })
    }
}
