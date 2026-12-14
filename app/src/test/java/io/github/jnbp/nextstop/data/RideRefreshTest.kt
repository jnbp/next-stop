package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Rides of a followed journey that came back without fresh data are loaded by their run (see RideRefresh.kt). Made-up stops. */
class RideRefreshTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T10:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun ride(line: String, from: String, to: String, leaves: Long, arrives: Long) = Leg(
        line, "suburban", false, from, to, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false, tripId = "$line-$leaves",
    )
    private fun stop(name: String, planned: Long, delay: Long) =
        Stopover(name, at(planned + delay), at(planned + delay), delaySeconds = (delay * 60).toInt(), plannedArrival = at(planned), plannedDeparture = at(planned))

    @Test
    fun aRideTakenInWithoutAHandleIsLoadedByItsRun() {
        val first = ride("RE1", "Stop A", "Stop B", 0, 5)
        val taken = ride("S1", "Stop B", "Stop D", 7, 20)
        val known = Journey(listOf(first, taken))
        // The first part loaded again (a new object), the second kept as it was.
        val fresh = Journey(listOf(first.copy(realtime = true), taken))
        assertEquals(listOf(1), ridesToRefresh(known, fresh, at(3)))
        // Nothing loaded: every ride still to come.
        assertEquals(listOf(0, 1), ridesToRefresh(known, known, at(3)))
        // Arrived rides do not count.
        assertEquals(listOf(1), ridesToRefresh(known, known, at(6)))
    }

    @Test
    fun theRunsLiveTimesReachTheRide() {
        val taken = ride("S1", "Stop B", "Stop D", 7, 20)
        val run = listOf(stop("Stop A", 2, 3), stop("Stop B", 7, 3), stop("Stop C", 13, 3), stop("Stop D", 20, 2), stop("Stop E", 25, 2))
        val live = taken.withRunStops(run)
        assertEquals(at(10), live.departure)
        assertEquals(at(22), live.arrival)
        assertEquals(at(7), live.plannedDeparture)
        assertEquals(3, live.departureDelayMinutes)
        assertEquals(listOf("Stop B", "Stop C", "Stop D"), live.stopovers.map { it.name })
        assertEquals(true, live.realtime)
    }

    @Test
    fun anotherRunChangesNothing() {
        val taken = ride("S1", "Stop B", "Stop D", 7, 20)
        // The run of an hour later.
        val other = listOf(stop("Stop B", 67, 0), stop("Stop D", 80, 0))
        assertSame(taken, taken.withRunStops(other))
    }
}
