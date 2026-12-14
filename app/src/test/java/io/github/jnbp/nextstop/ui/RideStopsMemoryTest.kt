package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stopover
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.OffsetDateTime

/** rv64: the stops between of rides answered a short while ago (made-up stops). */
class RideStopsMemoryTest {
    private val t = OffsetDateTime.parse("2026-11-23T09:18:00+01:00")

    private fun ride(stops: Int, trip: String? = "T1", to: String = "B", minutes: Long = 13) = Leg(
        line = "S1", product = "suburban", walking = false, from = "A", to = to,
        departure = t, plannedDeparture = t, arrival = t.plusMinutes(minutes), plannedArrival = t.plusMinutes(minutes),
        departurePlatform = null, arrivalPlatform = null, direction = "C", cancelled = false,
        stopovers = (0 until stops).map { Stopover("S$it", t, t) }, tripId = trip,
    )

    @Test
    fun aJourneyOpenedAgainWithinMinutesTakesTheStopsWithoutARequest() {
        val memory = RideStopsMemory(ttlMillis = 600_000L)
        memory.keep(listOf(ride(7)), now = 0L)
        assertEquals(7, memory.filled(Journey(listOf(ride(0))), now = 599_000L)!!.legs[0].stopovers.size)
        // After ten minutes they are asked for again.
        assertNull(memory.filled(Journey(listOf(ride(0))), now = 600_000L))
    }

    @Test
    fun onlyTheSameRunBoardedAndLeftAtTheSameStopsTakesThem() {
        val memory = RideStopsMemory()
        memory.keep(listOf(ride(7)), now = 0L)
        assertNull(memory.filled(Journey(listOf(ride(0, trip = "T2"))), now = 1L))
        // The same run left earlier in another journey: other stops between.
        assertNull(memory.filled(Journey(listOf(ride(0, to = "X", minutes = 6))), now = 1L))
        // No handle of the run: nothing is kept or taken.
        memory.keep(listOf(ride(5, trip = null)), now = 0L)
        assertNull(memory.filled(Journey(listOf(ride(0, trip = null))), now = 1L))
    }

    @Test
    fun stopsTakenFromMemoryDoNotLiveLongerByBeingOpenedAgain() {
        val memory = RideStopsMemory(ttlMillis = 600_000L)
        memory.keep(listOf(ride(7)), now = 0L)
        val filled = memory.filled(Journey(listOf(ride(0))), now = 500_000L)!!
        memory.keep(filled.legs, now = 500_000L)
        assertNull(memory.filled(Journey(listOf(ride(0))), now = 600_000L))
    }

    @Test
    fun theMemoryStaysSmall() {
        val memory = RideStopsMemory(max = 2)
        (1..3).forEach { memory.keep(listOf(ride(4, trip = "T$it")), now = 0L) }
        assertNull(memory.filled(Journey(listOf(ride(0, trip = "T1"))), now = 1L))
        assertEquals(4, memory.filled(Journey(listOf(ride(0, trip = "T3"))), now = 1L)!!.legs[0].stopovers.size)
    }
}
