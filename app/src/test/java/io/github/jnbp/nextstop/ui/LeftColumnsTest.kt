package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.firstRideLeft
import io.github.jnbp.nextstop.data.journeyComfort
import io.github.jnbp.nextstop.data.leftBeforeShown
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv99 (UI walkthrough of 10.12.): after a tap on Relaxed a journey whose train had left became
 * the chart's first column with the now line through it, and back at Normal the columns were not
 * those of the first Normal. Now a journey that has left comes in as no new column (at the first
 * result of a search from now, or after another level), a column on screen that leaves stays,
 * and one level shows the same columns however it was reached. And (item 5) the hint of an
 * earlier start still shows wherever that start is still to leave. Made-up stops and lines as in
 * EarlierStartFoldTest: times in minutes after 14:00.
 */
class LeftColumnsTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-05T14:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String, lat: Double) = Stop("90000013$id", "Halt $id", lat, 13.0, null)
    private val door = stop("0", 52.00)
    private val first = stop("1", 52.002)
    private val change = stop("2", 52.03)
    private val last = stop("4", 52.08)
    private val dest = stop("5", 52.082)

    private fun ride(line: String, product: String, from: Stop, to: Stop, leaves: Long, arrives: Long, trip: String = "$line-$leaves") = Leg(
        line, product, false, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = from, toPlace = to, tripId = trip, realtime = true,
    )
    private fun walk(from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        null, "walk", true, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false, fromPlace = from, toPlace = to,
    )
    private fun way(u: Long, tram: Long = 55) = Journey(
        listOf(walk(door, first, u - 2, u), ride("UA", "subway", first, change, u, u + 16), ride("MA", "tram", change, last, tram, tram + 20), walk(last, dest, tram + 20, tram + 22)),
    )
    private val relaxed = way(30)
    private val normal = way(34)
    private val later = way(44, tram = 65)
    private val list = listOf(relaxed, normal, later)
    private val search = "search"

    private fun request(level: TransferComfort, now: Long, drop: Boolean = true, journeys: List<Journey> = list) =
        SelectionRequest(journeys, level, now = at(now), search = search, dropLeft = drop)
    private fun ids(result: SessionResult) = result.selection.shown.orEmpty().map { it.id }

    @Test
    fun theFixtures() {
        assertEquals(TransferComfort.Relaxed, journeyComfort(relaxed))
        assertEquals(TransferComfort.Normal, journeyComfort(normal))
        assertTrue(firstRideLeft(relaxed, at(32)))
        assertFalse(firstRideLeft(relaxed, at(29)))
        // The walk to the first ride may have begun: it is still to catch.
        assertFalse(firstRideLeft(normal, at(33)))
        assertEquals(setOf(relaxed.id), leftBeforeShown(list, at(32), emptySet(), emptySet()))
        assertTrue(leftBeforeShown(list, at(32), setOf(relaxed.id), emptySet()).isEmpty())
        assertTrue(leftBeforeShown(list, at(32), emptySet(), setOf(relaxed.id)).isEmpty())
    }

    @Test
    fun aJourneyThatLeftIsNoNewColumnAfterAnotherLevel() {
        val session = SelectionSession()
        val atNormal = session.select(request(TransferComfort.Normal, 32), 0L)
        assertFalse(relaxed.id in ids(atNormal))
        // Relaxed: the one that left does not come in as the first column.
        val atRelaxed = session.select(request(TransferComfort.Relaxed, 32), 1_000L)
        assertFalse(relaxed.id in ids(atRelaxed))
        // Nor a minute later at the same level (it stays out over the refreshes).
        val minuteLater = session.select(request(TransferComfort.Relaxed, 33), 61_000L)
        assertFalse(relaxed.id in ids(minuteLater))
        // Back at Normal: the columns of the first Normal.
        val again = session.select(request(TransferComfort.Normal, 33), 62_000L)
        assertEquals(ids(atNormal), ids(again))
    }

    @Test
    fun withoutTheRuleOrAtAPickedTimeItShowsAsBefore() {
        val session = SelectionSession()
        val atRelaxed = session.select(request(TransferComfort.Relaxed, 32, drop = false), 0L)
        assertEquals(relaxed.id, ids(atRelaxed).first())
    }

    @Test
    fun aColumnOnScreenThatLeavesStays() {
        val session = SelectionSession()
        val before = session.select(request(TransferComfort.Relaxed, 25), 0L)
        assertEquals(relaxed.id, ids(before).first())
        val left = session.select(request(TransferComfort.Relaxed, 32), 60_000L)
        assertEquals(relaxed.id, ids(left).first())
        // Kept (picked, open, followed): never taken away.
        val kept = SelectionSession().select(SelectionRequest(list, TransferComfort.Relaxed, keep = setOf(relaxed.id), now = at(32), search = search, dropLeft = true), 0L)
        assertTrue(relaxed.id in ids(kept))
    }

    @Test
    fun anEarlierPageTheUserAsksForBringsWhatLeftBack() {
        val session = SelectionSession()
        session.select(request(TransferComfort.Relaxed, 32), 0L)
        // A page with a journey that left long ago, loaded by itself: still no column.
        val earlier = way(10, tram = 35)
        val pages = listOf(earlier) + list
        val quiet = session.select(request(TransferComfort.Relaxed, 32, journeys = pages), 5_000L)
        assertFalse(earlier.id in ids(quiet))
        assertFalse(relaxed.id in ids(quiet))
        // rv103: the user scrolled the chart back (dropLeft false): what left shows, at once.
        val asked = session.select(request(TransferComfort.Relaxed, 32, drop = false, journeys = pages), 6_000L)
        assertTrue(relaxed.id in ids(asked))
        assertTrue(earlier.id in ids(asked))
    }

    @Test
    fun theHintOfAnEarlierStartShowsWhileThatStartIsStillToLeave() {
        // Item 5: at Normal the relaxed start is folded into the later column and named there.
        val toLeave = SelectionSession().select(request(TransferComfort.Normal, 20), 0L).selection
        assertEquals(listOf(normal.id, later.id), toLeave.shown.orEmpty().map { it.id })
        assertEquals(relaxed.id, toLeave.earlierStarts[normal.id]?.id)
        assertEquals(relaxed.departure, toLeave.missView.earlierStart(normal.id)?.departure)
        // Once it has left there is nothing to take earlier: no hint (the walkthrough's chart of 10.12.).
        val gone = SelectionSession().select(request(TransferComfort.Normal, 32), 0L).selection
        assertTrue(gone.earlierStarts.isEmpty())
    }
}
