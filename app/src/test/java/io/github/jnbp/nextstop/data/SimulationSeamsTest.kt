package io.github.jnbp.nextstop.data

import java.io.IOException
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * rv116 review: the seams of the simulated live trip in the real code paths. Without a
 * simulation every request of a real stop or run goes to the provider exactly as before; a
 * request of a simulated id never reaches a provider; a simulated trip is never kept for a page
 * restored after the end of the process.
 */
class SimulationSeamsTest {
    /** A provider that counts what it is asked. */
    private class CountingSource : TransitSource {
        val asked = ConcurrentHashMap<String, AtomicInteger>()
        private fun ask(what: String) = asked.getOrPut(what) { AtomicInteger() }.incrementAndGet()
        fun count(what: String): Int = asked[what]?.get() ?: 0
        val total: Int get() = asked.values.sumOf { it.get() }

        override suspend fun departures(stopId: String, results: Int, products: Set<String>, time: OffsetDateTime?): List<Departure> {
            ask("departures")
            return emptyList()
        }
        override suspend fun refreshJourney(refreshToken: String, stopovers: Boolean, polylines: Boolean): Journey? {
            ask("refresh")
            return null
        }
        override suspend fun nearbyStops(latitude: Double, longitude: Double, results: Int): List<Stop> = emptyList()
        override suspend fun nearestPlace(latitude: Double, longitude: Double): Stop? = null
        override suspend fun searchStops(query: String, results: Int): List<Stop> = emptyList()
        override suspend fun vehicles(north: Double, west: Double, south: Double, east: Double, results: Int, products: Set<String>?): List<Vehicle> = emptyList()
        override suspend fun tripPath(tripId: String): List<Pair<Double, Double>> {
            ask("path")
            return listOf(52.5 to 13.4)
        }
        override suspend fun tripStopovers(tripId: String): List<Stopover> {
            ask("stopovers")
            return emptyList()
        }
        override suspend fun tripCourse(tripId: String): TripCourse {
            ask("course")
            return TripCourse(tripId, "S5", "suburban", "Ziel", emptyList(), emptyList())
        }
        override suspend fun arrivals(stopId: String, products: Set<String>, time: OffsetDateTime, durationMinutes: Int): List<Arrival> = emptyList()
        override suspend fun journeys(from: Stop, to: Stop, options: SearchOptions, results: Int, departure: OffsetDateTime?, arrival: OffsetDateTime?): JourneyPage {
            ask("journeys")
            return JourneyPage(emptyList(), null, null)
        }
        override suspend fun earlierJourneys(from: Stop, to: Stop, options: SearchOptions, earlierRef: String, results: Int): JourneyPage {
            ask("earlier")
            return JourneyPage(emptyList(), null, null)
        }
        override suspend fun laterJourneys(from: Stop, to: Stop, options: SearchOptions, laterRef: String, results: Int): JourneyPage {
            ask("later")
            return JourneyPage(emptyList(), null, null)
        }
    }

    private fun routing(client: CountingSource) = RoutingSource({ SourceChoice() }, "NextStopTest/0", clients = { client })

    private val real1 = Stop("900100003", "Teststation A", 52.52, 13.41, null, setOf("suburban"))
    private val real2 = Stop("900120003", "Teststation B", 52.50, 13.47, null, setOf("suburban"))
    private val sim1 = Stop(SIM_PREFIX + "a", "Teststation A", 52.52, 13.41, null, setOf("suburban"))

    @Test
    fun withoutASimulationRealRequestsGoToTheProviderAsBefore() = runBlocking {
        assertNull(SimulatedSource.answers)
        val client = CountingSource()
        val source = routing(client)
        source.tripCourse("run-1")
        source.tripStopovers("run-1")
        source.tripPath("run-1")
        source.refreshJourney("token-1", true, true)
        source.journeys(real1, real2, SearchOptions(), 6, null, null)
        source.departures(real1.id, 8, PRODUCT_KEYS.toSet(), null)
        assertEquals(1, client.count("course"))
        assertEquals(1, client.count("stopovers"))
        assertEquals(1, client.count("path"))
        assertEquals(1, client.count("refresh"))
        assertTrue("the search is asked", client.count("journeys") >= 1)
        assertTrue("the board is asked", client.count("departures") >= 1)
    }

    @Test
    fun aSimulatedIdNeverReachesAProviderEvenWithoutASimulation() = runBlocking {
        assertNull(SimulatedSource.answers)
        val client = CountingSource()
        val source = routing(client)
        assertTrue(source.journeys(sim1, real2, SearchOptions(), 6, null, null).journeys.isEmpty())
        assertTrue(source.journeys(real1, sim1, SearchOptions(), 6, null, null).journeys.isEmpty())
        assertTrue(source.earlierJourneys(sim1, real2, SearchOptions(), "ref", 6).journeys.isEmpty())
        assertTrue(source.laterJourneys(real1, sim1, SearchOptions(), "ref", 6).journeys.isEmpty())
        assertTrue(source.departures(sim1.id, 8, PRODUCT_KEYS.toSet(), null).isEmpty())
        assertNull(source.refreshJourney(SIM_PREFIX + "x", true, true))
        try {
            source.tripCourse(SIM_PREFIX + "punctual:s3")
            fail("a run of no simulation has no course")
        } catch (e: IOException) {
            // As a provider that has no such run.
        }
        assertEquals("nothing was asked: ${client.asked}", 0, client.total)
    }

    @Test
    fun onlyASimulatedJourneyCountsAsSimulated() {
        val sim = SimEngine(SimScenarios.punctual).journey(0)
        assertTrue(simulatedJourney(sim))
        assertFalse(simulatedJourney(null))
        val leg = sim.legs.first { !it.walking }
        val real = Journey(listOf(leg.copy(tripId = "run-1", fromPlace = real1, toPlace = real2)))
        assertFalse(simulatedJourney(real))
        assertFalse(simId("900100003"))
        assertFalse(simId(null))
        assertTrue(simId(SIM_PREFIX))
    }

    @Test
    fun aRestoredPageNeverBringsBackASimulatedTrip() {
        val sim = SimEngine(SimScenarios.punctual).journey(0)
        val page = KeptPage(
            savedAt = 1L, tab = "Route", tripOpen = true, followed = sim, origin = real1, destination = real2,
            via = null, time = null, timeArrival = false, journeys = null, selectedId = null, detailPage = false, planning = false,
        )
        val kept = withoutSimulation(page)!!
        assertNull(kept.followed)
        assertFalse(kept.tripOpen)
        assertEquals(real1, kept.origin)
        // A real trip's page is kept as it is.
        val leg = sim.legs.first { !it.walking }
        val realPage = page.copy(followed = Journey(listOf(leg.copy(tripId = "run-1", fromPlace = real1, toPlace = real2))))
        assertSame(realPage, withoutSimulation(realPage))
        assertNull(withoutSimulation(null))
    }
}
