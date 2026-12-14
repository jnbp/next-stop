package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A refresh round loads each handle once; a journey is not refreshed again too soon. Made-up stops only. */
class RefreshRoundTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T10:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String) = Stop("90000000$id", "Stop $id", 52.0, 13.0, null)
    private fun ride(line: String, from: String, to: String, leaves: Long, arrives: Long) = Leg(
        line, "subway", false, "Stop $from", "Stop $to", at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = stop(from), toPlace = stop(to), tripId = "$line-$leaves",
    )

    @Test
    fun eachKeyIsLoadedOnce() = runBlocking {
        val round = RefreshRound<String>()
        var calls = 0
        assertEquals("a", round.get("x") { calls++; "a" })
        assertEquals("a", round.get("x") { calls++; "b" })
        assertNull(round.get("y") { calls++; null })
        assertNull(round.get("y") { calls++; "late" })
        assertEquals(2, calls)
        assertEquals(2, round.loaded)
    }

    @Test
    fun journeysMadeFromOneShareItsLoad() = runBlocking {
        val base = Journey(listOf(ride("U1", "A", "B", 0, 10), ride("U2", "B", "C", 15, 25)), refreshToken = "base")
        val other = Journey(listOf(ride("U3", "B", "C", 12, 20)), refreshToken = "other")
        // Two journeys made in the app from the base: the same first part, each another rest.
        val made1 = spliceJourney(base, 1, other)
        val made2 = spliceJourney(base, 1, other.copy(refreshToken = "other2"))
        val asked = ArrayList<String>()
        val source = HandleSource { token ->
            asked += token
            when (token) {
                "base" -> base
                "other" -> other
                else -> other.copy(refreshToken = token)
            }
        }
        val round = RefreshRound<Journey>()
        for (journey in listOf(base, made1, made2)) source.refreshed(journey, stopovers = false, polylines = false, round = round)
        assertEquals(listOf("base", "other", "other2"), asked)
        // Without a round every journey asks for itself.
        asked.clear()
        for (journey in listOf(base, made1)) source.refreshed(journey, stopovers = false, polylines = false)
        assertEquals(listOf("base", "base", "other"), asked)
    }

    @Test
    fun notAgainTooSoon() {
        assertTrue(refreshDue(null, 1_000, 15_000))
        assertFalse(refreshDue(10_000, 20_000, 15_000))
        assertTrue(refreshDue(10_000, 25_000, 15_000))
        // A clock that went back.
        assertTrue(refreshDue(30_000, 20_000, 15_000))
    }

    // A source that only refreshes journeys by their handle.
    private class HandleSource(private val answer: (String) -> Journey?) : TransitSource {
        override suspend fun refreshJourney(refreshToken: String, stopovers: Boolean, polylines: Boolean): Journey? = answer(refreshToken)
        override suspend fun departures(stopId: String, results: Int, products: Set<String>, time: OffsetDateTime?): List<Departure> = TODO()
        override suspend fun tripCourse(tripId: String): TripCourse = TODO()
        override suspend fun journeys(from: Stop, to: Stop, options: SearchOptions, results: Int, departure: OffsetDateTime?, arrival: OffsetDateTime?): JourneyPage = TODO()
        override suspend fun nearbyStops(latitude: Double, longitude: Double, results: Int): List<Stop> = TODO()
        override suspend fun nearestPlace(latitude: Double, longitude: Double): Stop? = TODO()
        override suspend fun searchStops(query: String, results: Int): List<Stop> = TODO()
        override suspend fun vehicles(north: Double, west: Double, south: Double, east: Double, results: Int, products: Set<String>?): List<Vehicle> = TODO()
        override suspend fun tripPath(tripId: String): List<Pair<Double, Double>> = TODO()
        override suspend fun tripStopovers(tripId: String): List<Stopover> = TODO()
        override suspend fun arrivals(stopId: String, products: Set<String>, time: OffsetDateTime, durationMinutes: Int): List<Arrival> = TODO()
        override suspend fun earlierJourneys(from: Stop, to: Stop, options: SearchOptions, earlierRef: String, results: Int): JourneyPage = TODO()
        override suspend fun laterJourneys(from: Stop, to: Stop, options: SearchOptions, laterRef: String, results: Int): JourneyPage = TODO()
    }
}
