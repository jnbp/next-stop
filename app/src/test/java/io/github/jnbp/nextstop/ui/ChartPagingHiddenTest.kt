package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.MissInputs
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.journeyComfort
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv72, bug B of Play 0.3.0: early in the morning the chart said "Nur ausgeblendete
 * Verbindungen. Für mehr erneut ziehen." and nothing more came. The situation: a first page
 * of many journeys the level hides (Sprint changes at Normal), one with a big delay, and a later
 * page with journeys the level shows. The session shows the later page's journeys at the later
 * edge at once; what said "only hidden" was the chart judging the page by the columns it showed
 * before the selection with the page was worked out (off the main thread, up to a second later).
 * Made-up stops and lines; times in minutes after 04:00.
 */
class ChartPagingHiddenTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-12-08T04:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String, lat: Double) = Stop("90000031$id", "Halt $id", lat, 13.0, null)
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
    private fun walk(from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        null, "walk", true, from.name, to.name, at(leaves), null, at(arrives), null, null, null, null, false, fromPlace = from, toPlace = to,
    )

    // On foot to the S-Bahn at [s], a change of [gap] to the U-Bahn; [late] on the S-Bahn and the U-Bahn after it.
    private fun walkS(s: Long, line: String, gap: Long, late: Long = 0) = Journey(
        listOf(walk(home, sStation, s - 10 + late, s + late), ride(line, "suburban", sStation, uChange, s, s + 11, late), ride("U$line", "subway", uChange, uEnd, s + 11 + gap, s + 17 + gap, late), walk(uEnd, dest, s + 17 + gap + late, s + 25 + gap + late)),
    )

    // A bus and a train of their own lines with a change of 2': Sprint.
    private fun own(k: Int, leaves: Long) = Journey(
        listOf(walk(home, busStop, leaves, leaves + 2), ride("N$k", "bus", busStop, sStation, leaves + 2, leaves + 10), ride("T$k", "suburban", sStation, uEnd, leaves + 12, leaves + 32), walk(uEnd, dest, leaves + 32, leaves + 36)),
    )

    private val first = (1..8).map { own(it, 40L + 7 * it) } + walkS(50, "SA", gap = 5, late = 40)
    private val page = listOf(walkS(110, "SB", gap = 5), walkS(130, "SC", gap = 5), own(9, 120))

    private fun request(list: List<Journey>) =
        SelectionRequest(list, TransferComfort.Normal, emptySet(), 0, at(38), false, MissInputs.EMPTY, true, false, search = "early")

    @Test
    fun theLaterPageShowsAtTheLaterEdgeOnceTheSelectionHasIt() {
        assertTrue(first.take(8).all { journeyComfort(it) == TransferComfort.VeryRisky })
        val session = SelectionSession()
        val one = session.select(request(first), 0L).selection.shown.orEmpty()
        // Most of the first page is hidden at Normal.
        assertTrue(one.size < first.size)
        val before = one.map { it.id }.toSet()
        val edge = one.last().id
        val added = addedCount(first.map { it.id }, (first + page).map { it.id })
        assertEquals(3, added)
        val outcome = pageOutcome(found = 1, failed = 0, added = added, before = mapOf(1 to "a"), after = mapOf(1 to "b"))
        assertEquals(PageOutcome.Added, outcome)
        // The selection with the page: its journeys of the level show at the later edge at once.
        val two = session.select(request(first + page), 1_000L).selection.shown.orEmpty()
        assertTrue(two.any { it.id == page[0].id } && two.any { it.id == page[1].id })
        assertTrue(newAtEdge(before, edge, two.map { it.id }, later = true))
        assertEquals(EdgeFollowUp(false, null), edgeFollowUp(outcome, newShown = true, pulled = true, chained = 0))
        // Judged by the columns of before (the selection with the page not there yet), the same page
        // looks like hidden journeys only: three pages in a row, then the note of 0.3.0.
        assertFalse(newAtEdge(before, edge, one.map { it.id }, later = true))
        assertEquals(EdgeFollowUp(true, null), edgeFollowUp(outcome, newShown = false, pulled = true, chained = 0))
        assertEquals(EdgeFollowUp(false, EdgeNote.Hidden), edgeFollowUp(outcome, newShown = false, pulled = true, chained = EDGE_CHAIN_PAGES))
        // Hence the edge waits for the selection after a page that added journeys and showed none yet.
        assertTrue(edgeWaitsForSelection(outcome, newShownNow = false))
        assertFalse(edgeWaitsForSelection(outcome, newShownNow = true))
        assertFalse(edgeWaitsForSelection(PageOutcome.Nothing, newShownNow = false))
        assertFalse(edgeWaitsForSelection(PageOutcome.End, newShownNow = false))
        assertTrue(EDGE_SELECTION_WAIT_MILLIS > SELECTION_PACE_MILLIS)
    }

    @Test
    fun aPageOfOnlyHiddenJourneysStillAsksOnAndAPullAfterTheNoteLoadsAgain() {
        // Pages whose journeys the level really hides: the chain goes on by itself, then says so.
        val pages = (0 until EDGE_CHAIN_PAGES).map { edgeFollowUp(PageOutcome.Added, newShown = false, pulled = true, chained = it) }
        assertTrue(pages.all { it.again })
        assertEquals(EdgeNote.Hidden, edgeFollowUp(PageOutcome.Added, false, true, EDGE_CHAIN_PAGES).note)
        // A new pull at the edge is a new ask (chained 0 again) and loads the next page.
        val trigger = EdgeTrigger(onlyWhileScrolling = false)
        assertTrue(trigger.pull(scrolling = true))
        trigger.edge(at = true, scrolling = false, edgeId = "x")
        assertTrue(trigger.pull(scrolling = true))
        assertTrue(edgeFollowUp(PageOutcome.Added, newShown = false, pulled = true, chained = 0).again)
    }
}
