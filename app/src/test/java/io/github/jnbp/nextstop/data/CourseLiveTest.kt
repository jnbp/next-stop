package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * A "Linienverlauf" shows the live times known for its run, as the connection did, where the
 * provider of the course sent none (see [withKnownCourseLive]). Made-up stops only.
 */
class CourseLiveTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T08:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun place(n: Int) = Stop("s$n", "Stop $n", 52.0 + n * 0.05, 13.0, null)
    private fun stop(n: Int, minutes: Long) = Stopover("Stop $n", at(minutes), at(minutes), place(n))
    private val plain = TripCourse("t:RJ1", "RJ 1", "express", "Stop 4", listOf(stop(1, 0), stop(2, 20), stop(3, 40), stop(4, 60)), emptyList())

    // HAFAS knows the run live at one board: stop 2 leaves 42 minutes late.
    private val board = RunLive(
        listOf(LiveStop(place(2).position, "Stop 2", null, null, at(20), at(62))),
        wholeRun = false,
        atMillis = 0L,
    )

    @Test
    fun aDelayKnownAtOneStopShowsThereAndAfter() {
        val shown = withKnownCourseLive(plain) { journey -> withRunLives(journey) { board } }
        assertEquals(listOf(at(0), at(62), at(82), at(102)), shown.stops.map { it.departure })
        assertEquals(listOf(null, 2520, 2520, 2520), shown.stops.map { it.delaySeconds })
        // The timetable stays in the planned times.
        assertEquals(at(40), shown.stops[2].plannedDeparture)
        assertNull(shown.stops[0].plannedDeparture)
    }

    @Test
    fun theVehicleIsPlacedByThem() {
        val shown = withKnownCourseLive(plain) { journey -> withRunLives(journey) { board } }
        // At 08:50 by the timetable between stops 3 and 4; live it has not yet left stop 2.
        val clock = io.github.jnbp.nextstop.ui.StopClock(shown.plausible().stops)
        val progress = clock.progress(at(50).toInstant().toEpochMilli())
        assert(progress < 2f) { "progress $progress" }
    }

    @Test
    fun nothingKnownChangesNothing() {
        assertSame(plain, withKnownCourseLive(plain) { it })
        assertSame(plain, withKnownCourseLive(plain) { journey -> withRunLives(journey) { null } })
    }

    @Test
    fun carriedDelaysStartAtTheFirstLiveStop() {
        val stops = listOf(stop(1, 0), stop(2, 20).copy(delaySeconds = 60, departure = at(21), plannedDeparture = at(20)), stop(3, 40))
        val carried = delayCarriedOn(stops)
        assertSame(stops[0], carried[0])
        assertEquals(at(41), carried[2].departure)
        assertEquals(60, carried[2].delaySeconds)
    }
}
