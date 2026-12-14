package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Departures the user saw stay on the live board for a while after they left (see SeenDepartures.kt). */
class SeenDeparturesTest {
    private val at = OffsetDateTime.parse("2026-11-14T10:00:00+01:00")

    private fun departure(line: String, minutes: Long, trip: String? = "trip-$line-$minutes", cancelled: Boolean = false) = Departure(
        line = line, product = "bus", direction = "Somewhere",
        time = if (cancelled) null else at.plusMinutes(minutes), plannedTime = at.plusMinutes(minutes),
        delaySeconds = 0, platform = null, cancelled = cancelled, tripId = trip,
    )

    private fun seenOf(vararg departures: Departure) = departures.associateBy { seenDepartureKey(it) }

    @Test
    fun departedFromTheFirstWholeMinuteOn() {
        val bus = departure("100", 0)
        assertFalse(hasDeparted(bus, at))
        assertFalse(hasDeparted(bus, at.plusSeconds(59)))
        assertTrue(hasDeparted(bus, at.plusSeconds(60)))
        // A cancelled run goes by its planned time; one without any time never leaves.
        assertTrue(hasDeparted(departure("200", 0, cancelled = true), at.plusMinutes(2)))
        assertFalse(hasDeparted(departure("300", 0).copy(time = null, plannedTime = null), at.plusMinutes(2)))
    }

    @Test
    fun aSeenDepartedRowStaysAboveTheNextOnes() {
        val gone = departure("100", 0)
        val next = departure("200", 3)
        val later = departure("300", 8)
        val now = at.plusMinutes(2)
        // The refresh no longer sends the bus that left.
        val result = withSeenDeparted(listOf(next, later), seenOf(gone, next), now)
        assertEquals(listOf("100", "200", "300"), result.map { it.line })
        assertEquals(1, firstUpcomingIndex(result, now))
    }

    @Test
    fun onlySeenOnesStay() {
        val board = listOf(departure("200", 3))
        assertEquals(board, withSeenDeparted(board, emptyMap(), at.plusMinutes(2)))
        // A seen row that has not left yet but is missing (the provider dropped it) does not come back.
        val missing = departure("100", 5)
        assertEquals(board, withSeenDeparted(board, seenOf(missing), at.plusMinutes(2)))
    }

    @Test
    fun theyGoTenMinutesAfterTheyLeft() {
        val gone = departure("100", 0)
        val board = listOf(departure("200", 15))
        assertEquals(2, withSeenDeparted(board, seenOf(gone), at.plusMinutes(9)).size)
        assertEquals(board, withSeenDeparted(board, seenOf(gone), at.plusMinutes(10)))
        // Nor are they remembered longer.
        assertTrue(updateSeenDepartures(seenOf(gone), board, emptySet(), at.plusMinutes(10)).isEmpty())
    }

    @Test
    fun aRowStillOnTheBoardIsNotDoubled() {
        val gone = departure("100", 0)
        val board = listOf(gone, departure("200", 3))
        assertEquals(board, withSeenDeparted(board, seenOf(gone), at.plusMinutes(2)))
    }

    @Test
    fun keptRowsTakeTheirPlaceByTimeAndTheBoardKeepsItsOrder() {
        val first = departure("100", 0)
        val second = departure("150", 2)
        // The provider still sends a run that left a minute ago.
        val board = listOf(departure("120", 1), departure("200", 6))
        val result = withSeenDeparted(board, seenOf(second, first), at.plusMinutes(4))
        assertEquals(listOf("100", "120", "150", "200"), result.map { it.line })
        assertEquals(3, firstUpcomingIndex(result, at.plusMinutes(4)))
    }

    @Test
    fun seenRowsAreTheVisibleOnesInTheirLatestVersion() {
        val bus = departure("100", 0)
        val tram = departure("200", 5)
        val first = updateSeenDepartures(emptyMap(), listOf(bus, tram), setOf(seenDepartureKey(bus)), at)
        assertEquals(setOf(seenDepartureKey(bus)), first.keys)
        // The next refresh brings the bus with a delay: the seen one follows (same run, same planned time).
        val late = bus.copy(time = at.plusMinutes(2), delaySeconds = 120)
        val second = updateSeenDepartures(first, listOf(late, tram), emptySet(), at.plusMinutes(1))
        assertEquals(late, second[seenDepartureKey(bus)])
        assertFalse(seenDepartureKey(tram) in second)
    }

    @Test
    fun allLeftGivesNoUpcomingRow() {
        assertEquals(-1, firstUpcomingIndex(listOf(departure("100", 0)), at.plusMinutes(3)))
        assertEquals(-1, firstUpcomingIndex(emptyList(), at))
    }
}
