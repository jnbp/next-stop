package io.github.jnbp.nextstop.data

import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv119: which connection of a search stands for an imported trip. Made-up rides between main stations. */
class TripImportMatchTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val day = LocalDate.of(2026, 12, 16)
    private fun at(h: Int, m: Int): OffsetDateTime = day.atTime(h, m).atZone(zone).toOffsetDateTime()

    private fun ride(line: String, product: String, from: String, to: String, leaves: OffsetDateTime, arrives: OffsetDateTime, number: String? = null, cancelled: Boolean = false) = Leg(
        line, product, false, from, to, leaves, leaves, arrives, arrives, null, null, null, cancelled, trainNumber = number,
    )

    private val trip = ImportedTrip(
        from = "Berlin Hbf",
        to = "München Hbf",
        date = day,
        departure = LocalTime.of(8, 15),
        arrival = LocalTime.of(12, 20),
        lines = listOf("ICE 1001"),
    )

    // The very train, a quicker-looking one a little earlier, and one with a change right at the time.
    private val same = Journey(listOf(ride("ICE 1001", "express", "Berlin Hbf", "München Hbf", at(8, 15), at(12, 20))))
    private val earlier = Journey(listOf(ride("ICE 1003", "express", "Berlin Hbf", "München Hbf", at(8, 12), at(12, 10))))
    private val withChange = Journey(
        listOf(
            ride("ICE 1505", "express", "Berlin Hbf", "Erfurt Hbf", at(8, 15), at(10, 2)),
            ride("ICE 1507", "express", "Erfurt Hbf", "München Hbf", at(10, 10), at(12, 20)),
        ),
    )

    @Test
    fun theSameTrainWinsOverACloserTime() {
        val pick = bestImportMatch(trip, listOf(earlier, withChange, same), at(8, 15), at(12, 20))!!
        assertEquals(same, pick.journey)
        assertEquals(ImportMatch.SameTrains, pick.match)
    }

    @Test
    fun withoutTrainsTheClosestWithTheSameChanges() {
        val noTrains = trip.copy(lines = emptyList(), changes = listOf("Erfurt Hbf"))
        val pick = bestImportMatch(noTrains, listOf(same, earlier, withChange), at(8, 15), at(12, 20))!!
        assertEquals(withChange, pick.journey)
        assertEquals(ImportMatch.Closest, pick.match)
        // Without changes named: the closest departure and arrival.
        assertEquals(same, bestImportMatch(trip.copy(lines = emptyList()), listOf(earlier, same), at(8, 15), at(12, 20))!!.journey)
    }

    @Test
    fun someTrainsOfTwo() {
        val two = trip.copy(lines = listOf("ICE 1505", "ICE 9999"))
        val pick = bestImportMatch(two, listOf(same, withChange), at(8, 15), null)!!
        assertEquals(withChange, pick.journey)
        assertEquals(ImportMatch.SomeTrains, pick.match)
    }

    @Test
    fun aCancelledTrainFallsBehind() {
        val cancelled = Journey(listOf(ride("ICE 1001", "express", "Berlin Hbf", "München Hbf", at(8, 15), at(12, 20), cancelled = true)))
        assertEquals(earlier, bestImportMatch(trip, listOf(cancelled, earlier), at(8, 15), at(12, 20))!!.journey)
    }

    @Test
    fun nothingToPickFrom() {
        assertNull(bestImportMatch(trip, emptyList(), at(8, 15), null))
    }

    @Test
    fun ridesByNameOrNumber() {
        val ice = ride("ICE", "express", "a", "b", at(8, 0), at(9, 0), number = "1001")
        assertTrue(rideMatches("ICE 1001", ice))
        assertTrue(rideMatches("ICE 1001", ride("ICE1001", "express", "a", "b", at(8, 0), at(9, 0))))
        assertTrue(rideMatches("RE 1", ride("RE1", "regional", "a", "b", at(8, 0), at(9, 0), number = "3911")))
        assertTrue(rideMatches("RE 3911", ride("RE1", "regional", "a", "b", at(8, 0), at(9, 0), number = "3911")))
        assertTrue(rideMatches("S 5", ride("S5", "suburban", "a", "b", at(8, 0), at(9, 0))))
        assertFalse(rideMatches("S 5", ride("S51", "suburban", "a", "b", at(8, 0), at(9, 0))))
        assertFalse(rideMatches("ICE 1001", ride("ICE 1003", "express", "a", "b", at(8, 0), at(9, 0))))
        assertFalse(rideMatches("U 2", Leg(null, "foot", true, "a", "b", at(8, 0), null, at(8, 5), null, null, null, null, false)))
    }

    @Test
    fun stationNames() {
        assertEquals(100, stationNameScore("München Hbf", "München Hauptbahnhof"))
        assertEquals(100, stationNameScore("Muenchen Hbf", "München Hbf"))
        assertEquals(100, stationNameScore("Frankfurt(Main)Hbf", "Frankfurt (Main) Hbf"))
        assertTrue(stationNameScore("Berlin Hbf", "Berlin Ostbahnhof") < 70)
        assertTrue(stationNameScore("Leipzig Hbf", "Leipzig Hbf (tief)") >= 50)
        assertEquals(0, stationNameScore("", "Dresden Hbf"))
    }

    @Test
    fun searchTimeAndLiveOffer() {
        val now = at(7, 0)
        assertEquals(at(8, 12), importSearchTime(trip, now, zone))
        assertEquals(now, importSearchTime(trip.copy(departure = null, date = null), now, zone))
        assertEquals(day.plusDays(2).atTime(6, 0).atZone(zone).toOffsetDateTime(), importSearchTime(trip.copy(departure = null, date = day.plusDays(2)), now, zone))
        assertEquals(at(12, 20), importArrival(trip, day, zone))
        assertEquals(at(12, 20).plusDays(1), importArrival(trip.copy(arrivalDays = 1), day, zone))
        assertFalse(importLiveNow(at(8, 15), at(12, 20), at(7, 40)))
        assertTrue(importLiveNow(at(8, 15), at(12, 20), at(7, 50)))
        assertTrue(importLiveNow(at(8, 15), at(12, 20), at(10, 0)))
        assertFalse(importLiveNow(at(8, 15), at(12, 20), at(12, 30)))
    }
}
