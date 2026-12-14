package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.ChangeCapMemory
import io.github.jnbp.nextstop.data.HideRule
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransferComfort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r66 review: what repairs the chart does not wait as a journey new to the screen
 * (SELECTION_APPEAR_MILLIS, see selectionRepairs): a column of the hole guard, and a column an
 * earlier start is folded into. The selection check of the UI walkthrough found both on recorded
 * searches (a hole of 28 minutes, and a column with neither its earlier start nor the hint, each
 * for 20 seconds). Also: a replay of a capture leaves the memory of the caps as it was. Made-up
 * stops and lines; times in minutes after 01:00.
 */
class SelectionRepairsTest {
    private val start = java.time.OffsetDateTime.parse("2026-01-06T01:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String, lat: Double) = Stop("90000016$id", "Halt $id", lat, 13.0, null)
    private val home = stop("0", 52.00)
    private val busStop = stop("1", 52.002)
    private val hub = stop("2", 52.01)
    private val end = stop("7", 52.06)
    private val dest = stop("9", 52.07)

    private fun ride(line: String, from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        line, if (line.startsWith("N")) "bus" else "suburban", false, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = from, toPlace = to, tripId = "$line-$leaves", realtime = true,
    )
    private fun walk(from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        null, "walk", true, from.name, to.name, at(leaves), null, at(arrives), null, null, null, null, false, fromPlace = from, toPlace = to,
    )

    // A night bus at [leaves] + 2 (8 minutes), then the train of [trainLeaves] (20 minutes), 4 minutes on foot.
    private fun night(k: Int, leaves: Long, trainLeaves: Long = leaves + 20) = Journey(
        listOf(walk(home, busStop, leaves, leaves + 2), ride("N$k", busStop, hub, leaves + 2, leaves + 10), ride("T", hub, end, trainLeaves, trainLeaves + 20), walk(end, dest, trainLeaves + 20, trainLeaves + 24)),
    )

    // A direct bus at [leaves] + 2, [minutes] long.
    private fun direct(k: Int, leaves: Long, minutes: Long) = Journey(listOf(walk(home, busStop, leaves, leaves + 2), ride("N$k", busStop, dest, leaves + 2, leaves + 2 + minutes)))

    private val first = night(1, 30)
    // Only the train of [last]: hidden while there is no gap around it.
    private val middle = night(2, 40, trainLeaves = 90)
    private val last = night(3, 70)
    private val slowBus = direct(4, 45, 70)

    private fun request(list: List<Journey>) = SelectionRequest(list, TransferComfort.Risky, now = at(0))

    @Test
    fun aColumnOfTheHoleGuardShowsAtOnce() {
        val session = SelectionSession()
        val before = session.select(request(listOf(first, middle, slowBus, last)), 0L)
        assertEquals(listOf(first, slowBus, last).map { it.id }, before.selection.shown.orEmpty().map { it.id })
        // The slow bus is gone from the list: 40 minutes between the two columns left, and the hole
        // guard shows the one hidden inside. It was in the list before and is not on screen, yet it
        // does not wait: waiting, the gap would stay empty for 20 seconds.
        val after = session.select(request(listOf(first, middle, last)), 1_000L)
        assertEquals(setOf(middle.id), after.selection.filled)
        assertEquals(listOf(first, middle, last).map { it.id }, after.selection.shown.orEmpty().map { it.id })
        assertTrue(after.selection.waiting.isEmpty())
        assertTrue(middle.id !in after.args.exclude)
        assertNull(after.wakeMillis)
        assertEquals(2, after.runs)
        // The capture of it replays to the same columns.
        val text = selectionCaptureJson(listOf(first, middle, last), after.args, "A", "B")
        assertEquals(after.selection.shown.orEmpty().map { it.id }, selectionCaptureReplay(text)!!.first.shown.orEmpty().map { it.id })
    }

    @Test
    fun theSelectionCheckCallsAGuardColumnThatWaitsAViolation() {
        // As the session made it before (the guard's column among those that wait).
        val list = listOf(first, middle, last)
        val text = selectionCaptureJson(list, SelectionCaptureArgs(TransferComfort.Risky, now = at(0), exclude = setOf(middle.id)), "A", "B")
        val findings = SelectionCheck.checkCapture(SelectionCaptureFile("sel-test-risky-2.nsgz", text), onReplay = false)
        assertTrue(findings.any { it.kind == "hole" && it.violation })
        // rv127: judged on this build's replay (the session shows the guard's column at once) it is the phone's alone: a note.
        val replayed = SelectionCheck.checkCapture(SelectionCaptureFile("sel-test-risky-2.nsgz", text))
        assertTrue(replayed.none { it.violation })
        assertTrue(replayed.any { it.kind == "hole" && !it.violation })
        // ...and the selection as the session makes it now has none.
        val now = selectionCaptureJson(list, SelectionCaptureArgs(TransferComfort.Risky, now = at(0)), "A", "B")
        assertTrue(SelectionCheck.checkCapture(SelectionCaptureFile("sel-test-risky-2.nsgz", now)).none { it.violation })
    }

    private fun waitingFold(held: Set<String> = emptySet()) = JourneySelection(
        shown = listOf(last), filtered = emptyList(), filteredLevels = emptySet(), nextLevel = null, nextCount = 0,
        hiders = mapOf(first.id to middle.id), hideRules = mapOf(first.id to HideRule.EarlierStart), held = held, waiting = setOf(middle.id),
    )

    @Test
    fun aColumnAnEarlierStartIsFoldedIntoDoesNotWaitWhileTheStartIsNotOnScreen() {
        // The start is still to leave and not on screen: neither it nor its column would show.
        assertEquals(setOf(middle.id), selectionRepairs(waitingFold(), listOf(first, middle, last), at(0)))
        // The start is on screen (held): it stands in while its column waits as any new one.
        assertTrue(selectionRepairs(waitingFold(held = setOf(first.id)), listOf(first, middle, last), at(0)).isEmpty())
        // The start has left: nothing to repair.
        assertTrue(selectionRepairs(waitingFold(), listOf(first, middle, last), at(31)).isEmpty())
        // Nothing waits: nothing to do.
        val none = JourneySelection(shown = listOf(last), filtered = emptyList(), filteredLevels = emptySet(), nextLevel = null, nextCount = 0, filled = setOf(last.id))
        assertTrue(selectionRepairs(none, listOf(last), at(0)).isEmpty())
    }

    @Test
    fun aReplayNeitherDependsOnNorChangesTheMemoryOfTheCaps() {
        val list = listOf(first, middle, last)
        val text = selectionCaptureJson(list, SelectionCaptureArgs(TransferComfort.Risky, now = at(0)), "A", "B")
        ChangeCapMemory.clear()
        val clean = selectionCaptureReplay(text)!!
        assertEquals(0, ChangeCapMemory.size)
        ChangeCapMemory.note("some other journey", true)
        ChangeCapMemory.note("and another", true)
        val saved = ChangeCapMemory.snapshot()
        val dirty = selectionCaptureReplay(text)!!
        assertEquals(saved, ChangeCapMemory.snapshot())
        assertEquals(clean.first.shown.orEmpty().map { it.id }, dirty.first.shown.orEmpty().map { it.id })
        assertEquals(clean.second, dirty.second)
        ChangeCapMemory.clear()
    }
}
