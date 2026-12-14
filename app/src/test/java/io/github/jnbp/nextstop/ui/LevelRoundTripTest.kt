package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.firstRideLeft
import io.github.jnbp.nextstop.data.journeyBegun
import io.github.jnbp.nextstop.data.journeyComfort
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv103 (UI walkthrough of 10.12., 15:13): the earlier page the chart asks for up front came in
 * after the first result and brought a journey whose S-Bahn had left 15 minutes before and one
 * whose walk had begun before the search. Both became columns: the one that had left after a tap
 * on Relaxed (the time axis stretched back), the begun one beat the columns still to catch, so
 * back at Normal the set was another one. Made-up stops and lines as in LeftColumnsTest: times in
 * minutes after 14:00.
 */
class LevelRoundTripTest {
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

    // The first result (asked at 14:27:30): a relaxed, a normal and a later one.
    private val relaxed = way(30)
    private val normal = way(34)
    private val later = way(44, tram = 65)
    private val firstList = listOf(relaxed, normal, later)
    // The earlier page up front: one that left long ago, and one whose walk began at 14:26
    // (its ride is still to leave), faster than all of the first result.
    private val departed = way(10, tram = 35)
    private val begun = way(28, tram = 49)
    private val withPage = listOf(departed, begun) + firstList
    private val now = at(27).plusSeconds(30)
    private val search = "search"

    private fun request(level: TransferComfort, journeys: List<Journey>, drop: Boolean = true, keep: Set<String> = emptySet()) =
        SelectionRequest(journeys, level, keep = keep, now = now, search = search, dropLeft = drop)
    private fun ids(result: SessionResult) = result.selection.shown.orEmpty().map { it.id }

    @Test
    fun theFixtures() {
        assertEquals(TransferComfort.Normal, journeyComfort(begun))
        assertFalse(firstRideLeft(begun, now))
        assertTrue(journeyBegun(begun, now))
        assertTrue(journeyBegun(departed, now))
        assertFalse(journeyBegun(relaxed, now))
        // A walk timed from the moment of the search, answered seconds later, has not begun.
        assertFalse(journeyBegun(way(29), at(27).plusSeconds(50)))
    }

    @Test
    fun aPageLoadedByItselfBringsNoColumnThatHasBegun() {
        val session = SelectionSession()
        val atFirst = session.select(request(TransferComfort.Normal, firstList), 0L)
        val afterPage = session.select(request(TransferComfort.Normal, withPage), 4_000L)
        assertFalse(departed.id in ids(afterPage))
        assertFalse(begun.id in ids(afterPage))
        assertEquals(ids(atFirst), ids(afterPage))
        // Long after (no hold or wait left): still the same set.
        val settled = session.select(request(TransferComfort.Normal, withPage), 120_000L)
        assertEquals(ids(atFirst), ids(settled))
    }

    @Test
    fun aLevelRoundTripGivesTheSameSetAndNoColumnThatLeft() {
        val session = SelectionSession()
        val atFirst = session.select(request(TransferComfort.Normal, firstList), 0L)
        session.select(request(TransferComfort.Normal, withPage), 4_000L)
        val atRelaxed = session.select(request(TransferComfort.Relaxed, withPage), 8_000L)
        assertFalse(departed.id in ids(atRelaxed))
        assertFalse(begun.id in ids(atRelaxed))
        // Nothing before the first result's earliest start: the time axis does not stretch back.
        assertTrue(atRelaxed.selection.shown.orEmpty().none { it.departure.isBefore(relaxed.departure) })
        val back = session.select(request(TransferComfort.Normal, withPage), 10_000L)
        assertEquals(ids(atFirst), ids(back))
        val tight = session.select(request(TransferComfort.Risky, withPage), 12_000L)
        assertFalse(departed.id in ids(tight))
        assertFalse(begun.id in ids(tight))
    }

    @Test
    fun aTighterLevelAddsItsJourneysAfterARoundTrip() {
        // A tight one beside the first result: a change of a minute.
        val tightOne = way(38, tram = 55)
        val list = firstList + tightOne
        val tightLevel = journeyComfort(tightOne)
        assertTrue(tightLevel.ordinal > TransferComfort.Normal.ordinal)
        val session = SelectionSession()
        val atNormal = session.select(request(TransferComfort.Normal, list), 0L)
        assertFalse(tightOne.id in ids(atNormal))
        session.select(request(TransferComfort.Relaxed, list), 2_000L)
        session.select(request(TransferComfort.Normal, list), 4_000L)
        val atTight = session.select(request(tightLevel, list), 6_000L)
        assertTrue(tightOne.id in ids(atTight))
    }

    @Test
    fun aColumnPickedStaysAlsoWhenItBegan() {
        val session = SelectionSession()
        val kept = session.select(request(TransferComfort.Normal, withPage, keep = setOf(begun.id)), 0L)
        assertTrue(begun.id in ids(kept))
    }
}
