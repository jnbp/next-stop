package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A seam of 0 minutes between two rides is one of two things: the same vehicle going on (no
 * change at all, whatever the minutes) or a real connection without any time (a change, rated
 * Sprint). Made-up stops.
 */
class StaysOnBoardTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-11-13T$clock:00+01:00")
    private val start = Stop("s1", "Nordtor", 50.10, 8.10, null)
    private val hub = Stop("s2", "Marktbrunnen", 50.11, 8.11, null)
    private val end = Stop("s3", "Seeufer", 50.12, 8.12, null)

    private fun ride(line: String, from: Stop, to: Stop, leaves: String, arrives: String, trip: String?, platformFrom: String? = null, platformTo: String? = null) = Leg(
        line, "subway", false, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives),
        platformFrom, platformTo, to.name, false, realtime = true,
        fromPlace = from, toPlace = to, tripId = trip,
    )

    @Test
    fun theSameHandleOrTheProvidersWordIsTheSameVehicle() {
        val first = ride("U1", start, hub, "10:00", "10:10", "run-a")
        assertTrue(staysOnBoard(first, ride("U1", hub, end, "10:10", "10:20", "run-a")))
        // Another line name and another handle, but the provider says the vehicle goes on.
        assertTrue(staysOnBoard(first, ride("U2", hub, end, "10:12", "10:20", "run-b").copy(stayOnBoard = true)))
        // A ride joined before: the handle of its last part counts.
        val joined = first.copy(throughRuns = listOf(ThroughRun("run-c", "U1", hub.name, hub, at("10:05"), lineChanges = false)))
        assertTrue(staysOnBoard(joined, ride("U1", hub, end, "10:10", "10:20", "run-c")))
        assertFalse(staysOnBoard(joined, ride("U1", hub, end, "10:10", "10:20", "run-a")))
    }

    @Test
    fun anotherVehicleAtTheSameMinuteIsAChange() {
        val first = ride("U1", start, hub, "10:00", "10:10", "run-a")
        assertFalse(staysOnBoard(first, ride("U2", hub, end, "10:10", "10:20", "run-b")))
        assertFalse(staysOnBoard(first, ride("U2", hub, end, "10:10", "10:20", null)))
        assertFalse(staysOnBoard(first.copy(tripId = null), ride("U2", hub, end, "10:10", "10:20", null)))
    }

    @Test
    fun stayingOnBoardIsNoChangeOfTheJourneyAlsoWhereTheRidesCameUnjoined() {
        val first = ride("U1", start, hub, "10:00", "10:10", "run-a")
        val on = ride("U2", hub, end, "10:12", "10:20", "run-b").copy(stayOnBoard = true)
        assertEquals(0, journeyChangesOf(Journey(listOf(first, on))).size)
    }

    @Test
    fun aRealChangeOfZeroMinutesIsRatedSprint() {
        // Across the platform by the timetable: arrival and departure in the same minute.
        val first = ride("U1", start, hub, "10:00", "10:10", "run-a", platformTo = "1")
        val next = ride("U2", hub, end, "10:10", "10:20", "run-b", platformFrom = "1")
        val changes = journeyChangesOf(Journey(listOf(first, next)))
        assertEquals(1, changes.size)
        assertEquals(0L, changeGapMinutes(first, next))
        assertEquals(Tightness.VeryRisky, changes.single().tightness)
        // One minute as well.
        val later = ride("U2", hub, end, "10:11", "10:20", "run-b", platformFrom = "1")
        assertEquals(Tightness.VeryRisky, journeyChangesOf(Journey(listOf(first, later))).single().tightness)
    }
}
