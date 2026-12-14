package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.HideRule
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.MissInputs
import io.github.jnbp.nextstop.data.NextRun
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.Stopover
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.journeyComfort
import io.github.jnbp.nextstop.data.journeyReachable
import io.github.jnbp.nextstop.data.journeyStableKey
import io.github.jnbp.nextstop.data.missChanges
import java.time.OffsetDateTime
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The chart selection over the refreshes of one search (see SelectionSession): the columns stay
 * where they are. Made-up stops and lines; times in minutes after 17:00, a change of 2' is
 * Sprint, 3' Knapp, 4' to 7' Normal.
 */
class SelectionSessionTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-05T17:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String, lat: Double) = Stop("90000011$id", "Halt $id", lat, 13.0, null)
    private val home = stop("0", 52.00)
    private val busStop = stop("1", 52.002)
    private val sStation = stop("2", 52.01)
    private val uChange = stop("3", 52.03)
    private val uEnd = stop("7", 52.06)
    private val dest = stop("9", 52.07)

    private fun ride(line: String, product: String, from: Stop, to: Stop, leaves: Long, arrives: Long, late: Long = 0, trip: String = "$line-$leaves") = Leg(
        line, product, false, from.name, to.name, at(leaves + late), at(leaves), at(arrives + late), at(arrives),
        null, null, null, false, fromPlace = from, toPlace = to, tripId = trip, realtime = true,
    )
    // A walk has no planned times, as the providers send it: its live times are in the id of the journey.
    private fun walk(from: Stop, to: Stop, leaves: Long, arrives: Long, seconds: Long = 0) = Leg(
        null, "walk", true, from.name, to.name, at(leaves).plusSeconds(seconds), null, at(arrives), null, null, null, null, false, fromPlace = from, toPlace = to,
    )

    // 10' on foot to the S-Bahn at [s], 11' ride, a change of [gap] minutes to the U-Bahn (6'), 8' on foot.
    private fun walkS(s: Long, line: String = "SA", late: Long = 0, gap: Long = 3, seconds: Long = 0) = Journey(
        listOf(walk(home, sStation, s - 10, s, seconds), ride(line, "suburban", sStation, uChange, s, s + 11, late), ride("UA", "subway", uChange, uEnd, s + 11 + gap, s + 17 + gap), walk(uEnd, dest, s + 17 + gap, s + 25 + gap)),
    )

    // A bus and a train of their own lines with a change of [gap] minutes: nobody's twin.
    private fun own(k: Int, leaves: Long, gap: Long = 2, late: Long = 0) = Journey(
        listOf(walk(home, busStop, leaves, leaves + 2), ride("B$k", "bus", busStop, sStation, leaves + 2, leaves + 10, late), ride("T$k", "suburban", sStation, uEnd, leaves + 10 + gap, leaves + 30 + gap), walk(uEnd, dest, leaves + 30 + gap, leaves + 34 + gap)),
    )

    private fun ids(list: List<Journey>?) = list.orEmpty().map { it.id }.toSet()
    private fun keys(list: List<Journey>?) = list.orEmpty().map { journeyStableKey(it) }.toSet()
    private fun request(list: List<Journey>?, level: TransferComfort, minute: Long, keep: Set<String> = emptySet(), inputs: MissInputs = MissInputs.EMPTY, loading: Boolean = false, buffer: Int = 0, search: Any? = null, refresh: Int = 0) =
        SelectionRequest(list, level, keep, buffer, at(minute), false, inputs, true, loading, search = search, refresh = refresh)

    @Test
    fun aRefreshThatTimesTheWalkAnewKeepsTheJourneyItsMemoryAndThePick() {
        val first = listOf(walkS(31), walkS(41, "SB"))
        // The same rides, the walk from the door timed 20 seconds later: another id.
        val second = listOf(walkS(31, seconds = 20), walkS(41, "SB", seconds = 20))
        assertNotEquals(first[0].id, second[0].id)
        assertEquals(journeyStableKey(first[0]), journeyStableKey(second[0]))
        val session = SelectionSession()
        val one = session.select(request(first, TransferComfort.Risky, 13, keep = setOf(first[0].id)), 0L)
        assertTrue(one.moved.isEmpty())
        val two = session.select(request(second, TransferComfort.Risky, 14, keep = setOf(first[0].id)), 1_000L)
        assertEquals(mapOf(first[0].id to second[0].id, first[1].id to second[1].id), two.moved)
        // The kept (picked) column is kept under its new id.
        assertTrue(second[0].id in two.args.keep)
        assertEquals(ids(second), ids(two.selection.shown))
        // The memory of the selection speaks of the new ids.
        val memory = setOf(first[0].id + "\u0000" + first[1].id, "\u0002" + first[1].id + "\u0000" + first[0].id + "\u00002\u00000\u000017")
        assertEquals(
            setOf(second[0].id + "\u0000" + second[1].id, "\u0002" + second[1].id + "\u0000" + second[0].id + "\u00002\u00000\u000017"),
            movedMemory(memory, two.moved),
        )
        // The pick goes with its journey.
        val state = ConnectionsStateIds(first[0].id).moved(two.moved)
        assertEquals(second[0].id, state)
        // The chart keeps its place by the rides too.
        assertSame(second[1], levelAnchor(first[1], second))
    }

    private class ConnectionsStateIds(val selected: String) {
        fun moved(moved: Map<String, String>) = moved[selected] ?: selected
    }

    @Test
    fun aJourneyThatADelayMakesASprintOneDoesNotPushALaterSprintColumnOut() {
        // Six Sprint journeys of their own lines within the hour (the cap of the extras), and a
        // normal one before them whose bus runs 2' late at the refresh: a seventh Sprint journey.
        val sprint = (1..6).map { own(it, 20L + 8 * it) }
        fun list(late: Long) = listOf(own(0, 20, gap = 4, late = late)) + sprint
        assertEquals(TransferComfort.Normal, journeyComfort(list(0)[0]))
        assertEquals(TransferComfort.VeryRisky, journeyComfort(list(2)[0]))
        assertTrue(sprint.all { journeyComfort(it) == TransferComfort.VeryRisky })
        // Without the session: the last Sprint column goes.
        val plain = journeySelection(list(2), TransferComfort.VeryRisky, now = at(10))
        assertFalse(sprint.last().id in ids(plain.shown))
        val session = SelectionSession()
        val one = session.select(request(list(0), TransferComfort.VeryRisky, 10), 0L)
        assertEquals(keys(list(0)), keys(one.selection.shown))
        val two = session.select(request(list(2), TransferComfort.VeryRisky, 11), 60_000L)
        assertEquals(keys(list(2)), keys(two.selection.shown))
        assertEquals(0, two.left)
        // A new search (other journeys) starts afresh: the cap holds for what is new.
        val other = (1..8).map { own(10 + it, 20L + 6 * it) }
        val fresh = session.select(request(other, TransferComfort.VeryRisky, 12), 120_000L)
        assertEquals(6, fresh.selection.shown!!.size)
    }

    // B leaves after A (walkS(31): 17:21 to 17:59) and gets there at [arrives], walking more: it outruns A where that is earlier.
    private fun later(arrives: Long, late: Long = 0) = Journey(
        listOf(walk(home, busStop, 22, 30), ride("B9", "bus", busStop, sStation, 30, 33), ride("T9", "suburban", sStation, uEnd, 36, arrives - 14, late), walk(uEnd, dest, arrives - 14 + late, arrives + late)),
    )

    // A and a journey that outruns it (fast) or gets there too late for that (slow).
    private val a = walkS(31)
    private val slow = listOf(a, later(55, late = 9))
    private val fast = listOf(a, later(55))

    // A session at Knapp, asked [millis] after its start (the clock of the list goes with it).
    private class Run(val test: SelectionSessionTest, val level: TransferComfort = TransferComfort.Risky) {
        val session = SelectionSession()
        fun at(millis: Long, list: List<Journey>, level: TransferComfort = this.level, search: Any? = null, refresh: Int = 0) =
            session.select(test.request(list, level, 10 + millis / 60_000L, search = search, refresh = refresh), millis)
    }

    @Test
    fun aColumnARuleHidesStaysForTheHoldHoweverManyResultsCome() {
        assertEquals(HideRule.Outrun, journeySelection(fast, TransferComfort.Risky, now = at(10)).hideRules[a.id])
        assertEquals(keys(slow), keys(journeySelection(slow, TransferComfort.Risky, now = at(10)).shown))
        val run = Run(this)
        assertEquals(keys(slow), keys(run.at(0, slow).selection.shown))
        // Hidden by the outrun rule: it stays, and the session says when to ask again.
        val held = run.at(1_000, fast)
        assertEquals(keys(fast), keys(held.selection.shown))
        assertEquals(setOf(a.id), held.selection.held)
        assertEquals(HideRule.Outrun, held.selection.hideRules[a.id])
        assertEquals(SELECTION_HOLD_MILLIS, held.wakeMillis)
        assertEquals(1, held.runs)
        assertEquals(0, held.left)
        // A round of refreshes: a new list per journey, 400 ms apart (the first hysteresis let it go at the second).
        for (millis in 1_400L..9_000L step 400L) assertEquals(keys(fast), keys(run.at(millis, fast.map { it.copy() }).selection.shown))
        val late = run.at(45_999, fast)
        assertEquals(keys(fast), keys(late.selection.shown))
        assertEquals(1L, late.wakeMillis)
        // 45 seconds after the first result that hid it: gone, and nothing to wait for.
        val gone = run.at(46_000, fast)
        assertEquals(setOf(journeyStableKey(fast[1])), keys(gone.selection.shown))
        assertEquals(1, gone.left)
        assertNull(gone.wakeMillis)
        assertTrue(gone.selection.held.isEmpty())
    }

    @Test
    fun aColumnHiddenForLessThanTheHoldNeverLeavesAndTheHoldStartsAnew() {
        val run = Run(this)
        run.at(0, slow)
        assertEquals(keys(fast), keys(run.at(1_000, fast).selection.shown))
        // Shown by the rules again after half a minute: nothing happened on screen.
        val back = run.at(31_000, slow)
        assertEquals(keys(slow), keys(back.selection.shown))
        assertTrue(back.selection.held.isEmpty())
        assertEquals(0, back.left + back.came)
        assertNull(back.wakeMillis)
        // Hidden again: the hold counts from this result.
        assertEquals(SELECTION_HOLD_MILLIS, run.at(32_000, fast).wakeMillis)
        assertEquals(keys(fast), keys(run.at(76_999, fast).selection.shown))
        assertEquals(setOf(journeyStableKey(fast[1])), keys(run.at(77_000, fast).selection.shown))
    }

    @Test
    fun aHiddenJourneyShowsOnceTheRulesHaveShownItForTwentySeconds() {
        val run = Run(this)
        // The first result of the search: as the rules say, at once.
        val first = run.at(0, fast)
        assertEquals(setOf(journeyStableKey(fast[1])), keys(first.selection.shown))
        assertNull(first.wakeMillis)
        // The rules show A again: it waits (the column that hid it stands).
        val waits = run.at(1_000, slow)
        assertEquals(setOf(journeyStableKey(slow[1])), keys(waits.selection.shown))
        assertEquals(setOf(a.id), waits.selection.waiting)
        assertTrue(a.id in waits.args.exclude)
        assertEquals(SELECTION_APPEAR_MILLIS, waits.wakeMillis)
        assertEquals(1, waits.runs)
        // Hidden again meanwhile: the wait starts anew with the next time it shows.
        assertTrue(run.at(10_000, fast).selection.waiting.isEmpty())
        assertEquals(SELECTION_APPEAR_MILLIS, run.at(15_000, slow).wakeMillis)
        assertEquals(setOf(journeyStableKey(slow[1])), keys(run.at(34_999, slow.map { it.copy() }).selection.shown))
        val back = run.at(35_000, slow)
        assertEquals(keys(slow), keys(back.selection.shown))
        assertEquals(1, back.came)
        assertNull(back.wakeMillis)
    }

    @Test
    fun anotherLevelARefreshOfTheUserAndANewPageApplyAtOnce() {
        // Another level: what it hides goes with this very result, what it shows comes with it.
        val level = Run(this)
        assertEquals(keys(slow), keys(level.at(0, slow).selection.shown))
        val sprint = level.at(1_000, fast, TransferComfort.VeryRisky)
        assertEquals(setOf(journeyStableKey(fast[1])), keys(sprint.selection.shown))
        assertTrue(sprint.selection.held.isEmpty() && sprint.args.hold.isEmpty())
        assertEquals(keys(slow), keys(level.at(2_000, slow, TransferComfort.Risky).selection.shown))
        // A refresh of the user (pull, "Jetzt"): the same.
        val user = Run(this)
        user.at(0, slow)
        assertEquals(setOf(journeyStableKey(fast[1])), keys(user.at(1_000, fast, refresh = 1).selection.shown))
        assertEquals(keys(slow), keys(user.at(2_000, slow, refresh = 2).selection.shown))
        // ...and without one the same results are damped.
        assertEquals(keys(fast), keys(user.at(3_000, fast, refresh = 2).selection.shown))
        // A journey new in the list (another page) shows at once; one known before waits.
        val page = Run(this)
        page.at(0, fast)
        val more = walkS(41, "SB")
        val paged = page.at(1_000, slow + more)
        assertEquals(setOf(journeyStableKey(slow[1]), journeyStableKey(more)), keys(paged.selection.shown))
        assertEquals(setOf(a.id), paged.selection.waiting)
    }

    @Test
    fun whatCannotBeDoneGoesAtOnceAndTheJourneyItHidShowsAtOnce() {
        val b = walkS(41, "SB")
        val run = Run(this)
        assertEquals(keys(listOf(a, b)), keys(run.at(0, listOf(a, b)).selection.shown))
        // The S-Bahn of A is 5' late: the U-Bahn is gone. No hold for a missed change.
        val missed = walkS(31, late = 5)
        assertFalse(journeyReachable(missed))
        val gone = run.at(1_000, listOf(missed, b))
        assertEquals(keys(listOf(b)), keys(gone.selection.shown))
        assertTrue(gone.selection.held.isEmpty())
        // Back in time: it shows as any hidden journey does, after 20 seconds.
        assertEquals(keys(listOf(b)), keys(run.at(2_000, listOf(a, b)).selection.shown))
        assertEquals(keys(listOf(a, b)), keys(run.at(22_000, listOf(a, b)).selection.shown))
        // The column that hid A cannot be done any more: it goes at once, and A shows at once
        // (its place would be empty).
        val hid = Run(this)
        assertEquals(keys(listOf(fast[1], b)), keys(hid.at(0, fast + b).selection.shown))
        val lateBus = Journey(listOf(walk(home, busStop, 22, 30), ride("B9", "bus", busStop, sStation, 30, 33, late = 5), ride("T9", "suburban", sStation, uEnd, 36, 41), walk(uEnd, dest, 41, 55)))
        assertEquals(journeyStableKey(fast[1]), journeyStableKey(lateBus))
        assertFalse(journeyReachable(lateBus))
        val swapped = hid.at(1_000, listOf(a, lateBus, b))
        assertEquals(keys(listOf(a, b)), keys(swapped.selection.shown))
        assertEquals(2, swapped.runs)
        assertNull(swapped.wakeMillis)
        // No journeys: the session starts afresh, and there is no selection.
        assertNull(hid.session.select(request(null, TransferComfort.Risky, 12), 2_000L).selection.shown)
    }

    @Test
    fun aColumnThatBecomesTighterThanTheLevelStaysWithItsNewLevel() {
        // A (Knapp) and a Normal journey 20 minutes later. The S-Bahn of A runs a minute late: Sprint.
        val b = walkS(51, "SB", gap = 5)
        val flipped = walkS(31, late = 1)
        assertEquals(TransferComfort.Risky, journeyComfort(a))
        assertEquals(TransferComfort.VeryRisky, journeyComfort(flipped))
        assertTrue(journeyReachable(flipped))
        assertEquals(journeyStableKey(a), journeyStableKey(flipped))
        // Without the session it is gone at Knapp, one of the "+1".
        val plain = journeySelection(listOf(flipped, b), TransferComfort.Risky, now = at(10))
        assertEquals(keys(listOf(b)), keys(plain.shown))
        assertEquals(TransferComfort.VeryRisky, plain.nextLevel)
        val run = Run(this)
        assertEquals(keys(listOf(a, b)), keys(run.at(0, listOf(a, b)).selection.shown))
        val held = run.at(1_000, listOf(flipped, b))
        // In its place, with the level word of what it is now; not one of the hidden ones.
        assertEquals(listOf(flipped.id, b.id), held.selection.shown!!.map { it.id })
        assertEquals(TransferComfort.VeryRisky, journeyComfort(held.selection.shown!![0]))
        assertEquals(setOf(flipped.id), held.selection.held)
        assertTrue(held.selection.filtered.isEmpty())
        assertNull(held.selection.nextLevel)
        assertNull(held.selection.tighterShown)
        assertEquals(SELECTION_HOLD_MILLIS, held.wakeMillis)
        // After the hold it stays: no column shown replaces it.
        val stays = run.at(46_000, listOf(flipped, b))
        assertEquals(keys(listOf(a, b)), keys(stays.selection.shown))
        assertEquals(setOf(flipped.id), stays.selection.held)
        assertNull(stays.wakeMillis)
        assertEquals(keys(listOf(a, b)), keys(run.at(600_000, listOf(flipped, b)).selection.shown))
        // Knapp again: a column as any other, nothing held.
        assertTrue(run.at(601_000, listOf(a, b)).selection.held.isEmpty())
        // A column that leaves no earlier and gets there no later replaces it once the hold is over...
        val other = Run(this)
        other.at(0, slow + b)
        val beside = other.at(1_000, listOf(flipped, fast[1], b))
        assertEquals(keys(fast + b), keys(beside.selection.shown))
        assertEquals(setOf(flipped.id), beside.selection.held)
        assertEquals(keys(fast + b), keys(other.at(45_999, listOf(flipped, fast[1], b)).selection.shown))
        assertEquals(keys(listOf(fast[1], b)), keys(other.at(46_000, listOf(flipped, fast[1], b)).selection.shown))
        // ...and one that came later, at once then.
        val third = Run(this)
        third.at(0, slow + b)
        third.at(1_000, listOf(flipped, slow[1], b))
        assertEquals(keys(slow + b), keys(third.at(50_000, listOf(flipped, slow[1], b)).selection.shown))
        assertEquals(keys(listOf(fast[1], b)), keys(third.at(51_000, listOf(flipped, fast[1], b)).selection.shown))
        // A column a rule was hiding when it became tighter was on its way out: it goes with its hold.
        val out = Run(this)
        out.at(0, slow + b)
        assertEquals(setOf(a.id), out.at(1_000, fast + b).selection.held)
        assertEquals(setOf(flipped.id), out.at(20_000, listOf(flipped, slow[1], b)).selection.held)
        assertEquals(keys(slow + b), keys(out.at(45_999, listOf(flipped, slow[1], b)).selection.shown))
        assertEquals(keys(listOf(slow[1], b)), keys(out.at(46_000, listOf(flipped, slow[1], b)).selection.shown))
        // One that stayed as a tighter column and is Knapp again, hidden by a rule now: a hold of its own.
        val again = Run(this)
        again.at(0, slow + b)
        again.at(1_000, listOf(flipped, slow[1], b))
        assertEquals(keys(slow + b), keys(again.at(100_000, listOf(flipped, slow[1], b)).selection.shown))
        val ruled = again.at(101_000, fast + b)
        assertEquals(keys(fast + b), keys(ruled.selection.shown))
        assertEquals(SELECTION_HOLD_MILLIS, ruled.wakeMillis)
        assertEquals(keys(listOf(fast[1], b)), keys(again.at(146_000, fast + b).selection.shown))
        // Its change missed: gone at once, hold or not.
        val missed = Run(this)
        missed.at(0, listOf(a, b))
        missed.at(1_000, listOf(flipped, b))
        assertEquals(keys(listOf(b)), keys(missed.at(2_000, listOf(walkS(31, late = 5), b)).selection.shown))
    }

    @Test
    fun whereOnlyColumnsThatBecameTighterAreLeftTheTighterLevelStandsInWithItsNote() {
        // A (Knapp) alone at Knapp, a Sprint journey hidden. A becomes a Sprint journey: the
        // chart shows the Sprint level standing in (with its note), A in its place as a column
        // of that level, and the other Sprint journey after the wait of any hidden journey.
        val sprint = own(1, 40)
        val flipped = walkS(31, late = 1)
        val run = Run(this)
        val first = run.at(0, listOf(a, sprint))
        assertEquals(keys(listOf(a)), keys(first.selection.shown))
        assertNull(first.selection.tighterShown)
        val standsIn = run.at(1_000, listOf(flipped, sprint))
        assertEquals(TransferComfort.VeryRisky, standsIn.selection.tighterShown)
        assertEquals(TransferComfort.VeryRisky, tighterShownNote(standsIn.selection))
        assertEquals(keys(listOf(a)), keys(standsIn.selection.shown))
        assertTrue(standsIn.selection.held.isEmpty())
        assertEquals(setOf(sprint.id), standsIn.selection.waiting)
        assertEquals(keys(listOf(a, sprint)), keys(run.at(21_000, listOf(flipped, sprint)).selection.shown))
        // A journey that waits never leaves the chart empty: alone, it shows at once.
        val alone = Run(this)
        alone.at(0, fast)
        val only = alone.at(1_000, listOf(a))
        assertEquals(keys(listOf(a)), keys(only.selection.shown))
    }

    @Test
    fun anotherSearchWithTheSameRidesStartsAfresh() {
        val run = Run(this)
        run.at(0, slow, search = "A to B, 17:00")
        // The same search: held.
        assertEquals(keys(fast), keys(run.at(1_000, fast, search = "A to B, 17:00").selection.shown))
        // Another search that finds the same rides: its own first result, nothing held, no ids carried over.
        val other = run.at(2_000, fast.map { it.copy() }, search = "A to B, 17:05")
        assertEquals(setOf(journeyStableKey(fast[1])), keys(other.selection.shown))
        assertTrue(other.selection.held.isEmpty() && other.args.hold.isEmpty() && other.args.sticky.isEmpty() && other.args.hiddenBefore.isEmpty())
        assertTrue(other.moved.isEmpty())
        assertEquals(0, other.left)
        // And back: afresh again (the journey hidden there does not wait).
        assertEquals(keys(slow), keys(run.at(3_000, slow, search = "A to B, 17:00").selection.shown))
    }

    @Test
    fun theWorkerGathersResultsForASecondButNeverTheOnesThatApplyAtOnce() {
        // At once: the first of a search, another level, a refresh of the user.
        assertEquals(0L, selectionWaitMillis(atOnce = true, nowMillis = 10_000, workedMillis = 9_990))
        // A result 400 ms after the last one worked out waits for the rest of the second...
        assertEquals(600L, selectionWaitMillis(atOnce = false, nowMillis = 10_400, workedMillis = 10_000))
        // ...and one that comes after a quiet time only the short gathering of the boards.
        assertEquals(SELECTION_GATHER_MILLIS, selectionWaitMillis(atOnce = false, nowMillis = 20_000, workedMillis = 10_000))
        assertEquals(SELECTION_GATHER_MILLIS, selectionWaitMillis(atOnce = false, nowMillis = 10_950, workedMillis = 10_000))
        // Eight results of a round, 400 ms apart, each cancelling the wait of the one before: worked out
        // at most once per second (trailing), not once per result and not only after the last.
        var worked = 0L
        var runs = 0
        var due = Long.MAX_VALUE
        for (step in 0 until 8) {
            val now = 400L * step
            if (due <= now) { worked = due; runs++ }
            due = now + selectionWaitMillis(false, now, worked)
        }
        runs++
        assertTrue("runs: $runs", runs in 3..4)
    }

    @Test
    fun aResultOfTheLevelBeforeSaysSoAndLosesWhatSpeaksOfItsLevel() {
        // The chart works its selection out off the main thread: right after a tap on another
        // level the last result is still that of the level before (see JourneySelection.forLevel).
        val list = listOf(a, own(1, 40))
        val knapp = journeySelection(list, TransferComfort.Risky, now = at(10))
        assertEquals(TransferComfort.Risky, knapp.level)
        assertEquals(TransferComfort.VeryRisky, knapp.nextLevel)
        assertEquals(1, knapp.nextCount)
        assertEquals(1, knapp.filtered.size)
        assertSame(knapp, knapp.forLevel(TransferComfort.Risky))
        val stale = knapp.forLevel(TransferComfort.VeryRisky)
        // Its columns, with what belongs to them, and the level they were selected for...
        assertSame(knapp.shown, stale.shown)
        assertSame(knapp.tails, stale.tails)
        assertSame(knapp.fallbacks, stale.fallbacks)
        assertSame(knapp.hiders, stale.hiders)
        assertEquals(TransferComfort.Risky, stale.level)
        // ...but no "+N" of the level before beside the new one, no hidden journeys, no note.
        assertNull(stale.nextLevel)
        assertEquals(0, stale.nextCount)
        assertEquals(0, stale.nextRemoved)
        assertTrue(stale.filtered.isEmpty() && stale.filteredLevels.isEmpty())
        assertNull(stale.tighterShown)
        // The result of the chosen level is taken as it is; so is one that tells no level, and none.
        val sprint = journeySelection(list, TransferComfort.VeryRisky, now = at(10))
        assertEquals(TransferComfort.VeryRisky, sprint.level)
        assertSame(sprint, sprint.forLevel(TransferComfort.VeryRisky))
        val none = journeySelection(null, TransferComfort.Risky)
        assertSame(none, none.forLevel(TransferComfort.VeryRisky))
        // The session's results say their level too.
        assertEquals(TransferComfort.Risky, SelectionSession().select(request(list, TransferComfort.Risky, 10), 0L).selection.level)
    }

    @Test
    fun theBoardsOfRuleThreeAreAppliedInBatches() {
        val journeys = listOf(walkS(31), walkS(41, "SB"), walkS(51))
        val changes = journeys.map { missChanges(it).first() }
        fun board(n: Int) = MissInputs(
            changes.take(n).associate { change ->
                change.key to listOf(NextRun(change.next.copy(departure = change.next.departure.plusMinutes(10), plannedDeparture = change.next.departure.plusMinutes(10)), listOf(Stopover(uEnd.name, at(90), at(90), uEnd))))
            },
            emptyMap(),
        )
        val session = SelectionSession()
        var minute = 13L
        // The first result of the search: no board yet.
        assertTrue(session.select(request(journeys, TransferComfort.Risky, minute), 0L).args.missInputs.isEmpty)
        // Boards come in one by one: held back, with a time to ask again.
        val b1 = board(1)
        val first = session.select(request(journeys, TransferComfort.Risky, minute, inputs = b1, loading = true), 500L)
        assertTrue(first.args.missInputs.isEmpty)
        assertEquals(SELECTION_BOARDS_FIRST_MILLIS, first.wakeMillis)
        assertEquals(journeys.size, first.selection.shown!!.size)
        val b2 = board(2)
        val second = session.select(request(journeys, TransferComfort.Risky, minute, inputs = b2, loading = true), 1_500L)
        assertTrue(second.args.missInputs.isEmpty)
        assertEquals(1_000L, second.wakeMillis)
        // Two seconds after the first: the batch.
        val batch = session.select(request(journeys, TransferComfort.Risky, minute, inputs = b2, loading = true), 2_500L)
        assertSame(b2, batch.args.missInputs)
        assertNull(batch.wakeMillis)
        // The third board alone changes nothing on screen...
        val b3 = board(3)
        assertSame(b2, session.select(request(journeys, TransferComfort.Risky, minute, inputs = b3, loading = true), 3_000L).args.missInputs)
        // ...until loading has ended (or a result is due anyway: the next minute).
        assertSame(b3, session.select(request(journeys, TransferComfort.Risky, minute, inputs = b3, loading = false), 4_000L).args.missInputs)
        val s2 = SelectionSession()
        s2.select(request(journeys, TransferComfort.Risky, minute, inputs = b2, loading = false), 0L)
        assertSame(b2, s2.select(request(journeys, TransferComfort.Risky, minute, inputs = b3, loading = true), 100L).args.missInputs)
        assertEquals(3, s2.select(request(journeys, TransferComfort.Risky, minute + 1, inputs = b3, loading = true), 200L).args.missInputs.boards.size)
        // A refresh forgets the boards and asks for them again: those before stand in, each replaced as its new one is applied.
        minute += 2
        val again = journeys.map { it.copy() }.toList()
        val forgotten = s2.select(request(again, TransferComfort.Risky, minute, inputs = MissInputs.EMPTY, loading = false), 60_000L)
        assertEquals(3, forgotten.args.missInputs.boards.size)
        val n1 = board(1)
        assertEquals(3, s2.select(request(again, TransferComfort.Risky, minute, inputs = n1, loading = true), 61_000L).args.missInputs.boards.size)
        val n3 = board(3)
        assertSame(n3, s2.select(request(again, TransferComfort.Risky, minute, inputs = n3, loading = false), 65_000L).args.missInputs)
        // Below Knapp there is no rule 3: nothing is held back.
        assertSame(n1, SelectionSession().select(request(journeys, TransferComfort.Normal, minute, inputs = n1, loading = true), 0L).args.missInputs)
    }

    @Test
    fun tenRefreshesWithJitterAndBoardsComingInKeepTheColumnsWhereTheyAre() {
        // A service every 10 minutes for two hours: on foot to the S-Bahn (knapp), by bus to the
        // same S-Bahn (Sprint), and a bus and train of their own every 20 minutes (Sprint).
        // Ten refreshes a minute apart; at each some rides run 0 to 3 minutes late (fixed seed)
        // and three more boards have come in.
        val random = Random(47)
        val slots = (0 until 12).map { 31L + 10 * it }
        fun list(round: Int): List<Journey> {
            val late = HashMap<Long, Long>()
            if (round > 0) for (s in slots) if (random.nextInt(3) == 0) late[s] = random.nextInt(4).toLong()
            return (
                slots.map { s -> walkS(s, if ((s / 10) % 2 == 0L) "SA" else "SB", late[s] ?: 0, seconds = round * 7L % 30) } +
                    slots.filterIndexed { index, _ -> index % 2 == 0 }.mapIndexed { k, s -> own(k, s - 6, late = (late[s] ?: 0) / 2) }
                ).sortedBy { it.departure }
        }
        val rounds = (0 until 10).map { list(it) }
        fun boards(round: Int, journeys: List<Journey>): MissInputs {
            val changes = journeys.flatMap { missChanges(it) }.distinctBy { it.key }.take(3 * (round + 1))
            return MissInputs(changes.associate { change -> change.key to listOf(NextRun(change.next.copy(departure = change.next.departure.plusMinutes(10), plannedDeparture = change.next.departure.plusMinutes(10), tripId = "next"), null)) }, emptyMap())
        }
        fun churn(select: (Int, List<Journey>) -> List<Journey>): Triple<Int, Int, Int> {
            var changes = 0
            var most = 0
            var flaps = 0
            var before: Set<String>? = null
            val gone = HashSet<String>()
            for ((round, journeys) in rounds.withIndex()) {
                val shown = select(round, journeys)
                val now = keys(shown)
                val can = journeys.filter { journeyReachable(it) }.map { journeyStableKey(it) }.toSet()
                if (before != null) {
                    val left = before.filter { it !in now && it in can }
                    val came = now.filter { it !in before!! }
                    flaps += came.count { it in gone }
                    gone += left
                    changes += left.size + came.size
                    most = maxOf(most, left.size + came.size)
                }
                before = now
                // No hole of more than 20 minutes in a service of 10 (among the journeys still to leave).
                val leaves = shown.filter { !it.departure.isBefore(at(13L + round)) }.map { it.departure }.sorted()
                for ((one, two) in leaves.zipWithNext()) assertTrue("round $round: hole after $one", java.time.Duration.between(one, two).toMinutes() <= 20)
            }
            return Triple(changes, most, flaps)
        }
        var memory = emptySet<String>()
        val plain = churn { round, journeys ->
            journeySelection(journeys, TransferComfort.VeryRisky, relaxedBufferMinutes = 10, now = at(13L + round), hiddenBefore = memory, missInputs = boards(round, journeys))
                .also { memory = it.remembered }.shown.orEmpty()
        }
        val session = SelectionSession()
        val steady = churn { round, journeys ->
            session.select(request(journeys, TransferComfort.VeryRisky, 13L + round, inputs = boards(round, journeys), loading = round < 9, buffer = 10), 60_000L * round).selection.shown.orEmpty()
        }
        println("ten refreshes: column changes plain ${plain.first} (most ${plain.second} at one, ${plain.third} came back), with the session ${steady.first} (most ${steady.second}, ${steady.third} came back)")
        // No column that went comes back, and no more changes than without the session.
        assertEquals(0, steady.third)
        assertTrue(steady.first <= plain.first)
        assertTrue("most at one refresh: ${steady.second}", steady.second <= 4)
    }
}
