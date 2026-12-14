package io.github.jnbp.nextstop.data

import java.io.IOException
import java.time.OffsetDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * rv79 review: the appointment tile kept a place search that failed (no network) as "place not
 * found" and never asked again; resolvePlace now tells a failed request apart from nothing found.
 */
class ResolvePlaceFailureTest {
    @Test
    fun aFailedRequestIsToldApartFromNothingFound() = runBlocking {
        var failures = 0
        assertNull(PlaceSource(down = true).resolvePlace("Messe, Hauptstraße 1, 01067 Dresden", onFailure = { failures++ }))
        assertEquals(true, failures > 0)
        failures = 0
        assertNull(PlaceSource(down = false).resolvePlace("Messe, Hauptstraße 1, 01067 Dresden", onFailure = { failures++ }))
        assertEquals(0, failures)
    }

    /** A provider that finds nothing, or fails while [down]. */
    private class PlaceSource(private val down: Boolean) : TransitSource {
        override suspend fun searchStops(query: String, results: Int): List<Stop> =
            if (down) throw IOException("down") else emptyList()

        override suspend fun nearbyStops(latitude: Double, longitude: Double, results: Int): List<Stop> = TODO()
        override suspend fun nearestPlace(latitude: Double, longitude: Double): Stop? = TODO()
        override suspend fun departures(stopId: String, results: Int, products: Set<String>, time: OffsetDateTime?): List<Departure> = TODO()
        override suspend fun tripCourse(tripId: String): TripCourse = TODO()
        override suspend fun journeys(from: Stop, to: Stop, options: SearchOptions, results: Int, departure: OffsetDateTime?, arrival: OffsetDateTime?): JourneyPage = TODO()
        override suspend fun vehicles(north: Double, west: Double, south: Double, east: Double, results: Int, products: Set<String>?): List<Vehicle> = TODO()
        override suspend fun tripPath(tripId: String): List<Pair<Double, Double>> = TODO()
        override suspend fun tripStopovers(tripId: String): List<Stopover> = TODO()
        override suspend fun arrivals(stopId: String, products: Set<String>, time: OffsetDateTime, durationMinutes: Int): List<Arrival> = TODO()
        override suspend fun refreshJourney(refreshToken: String, stopovers: Boolean, polylines: Boolean): Journey? = TODO()
        override suspend fun earlierJourneys(from: Stop, to: Stop, options: SearchOptions, earlierRef: String, results: Int): JourneyPage = TODO()
        override suspend fun laterJourneys(from: Stop, to: Stop, options: SearchOptions, laterRef: String, results: Int): JourneyPage = TODO()
    }
}
