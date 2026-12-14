package io.github.jnbp.nextstop.data

import java.io.IOException
import java.time.OffsetDateTime
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv138: the breaker of the provider families (states, timing, recovery) and how RoutingSource uses it. */
class ProviderBreakerTest {
    private var now = 1_000_000L
    private val breaker = ProviderBreaker(clock = { now })
    private val bvg = DataSource.Bvg

    @Test
    fun closedUntilTwoFailuresInARow() {
        assertEquals(ProviderBreaker.State.Closed, breaker.state(bvg))
        breaker.failed(bvg)
        assertEquals(ProviderBreaker.State.Closed, breaker.state(bvg))
        now += 20_000
        breaker.failed(bvg)
        assertEquals(ProviderBreaker.State.Open, breaker.state(bvg))
        assertTrue(breaker.open(bvg))
        // The other family is not touched.
        assertEquals(ProviderBreaker.State.Closed, breaker.state(DataSource.Transitous))
    }

    @Test
    fun failuresFurtherApartThanTheWindowDoNotOpen() {
        breaker.failed(bvg)
        now += 61_000
        breaker.failed(bvg)
        assertEquals(ProviderBreaker.State.Closed, breaker.state(bvg))
        // ... but this one and the next within the window do.
        now += 59_000
        breaker.failed(bvg)
        assertEquals(ProviderBreaker.State.Open, breaker.state(bvg))
    }

    @Test
    fun anAnswerBetweenTwoFailuresStartsAgain() {
        breaker.failed(bvg)
        breaker.succeeded(bvg)
        breaker.failed(bvg)
        assertEquals(ProviderBreaker.State.Closed, breaker.state(bvg))
    }

    @Test
    fun openForAMinuteThenProbationThenClosedByAnAnswer() {
        breaker.failed(bvg)
        breaker.failed(bvg)
        now += 59_000
        assertEquals(ProviderBreaker.State.Open, breaker.state(bvg))
        // Short waits that fail while open do not stretch the open time.
        breaker.failed(bvg)
        now += 1_000
        assertEquals(ProviderBreaker.State.Probation, breaker.state(bvg))
        assertFalse("waited for in full again", breaker.open(bvg))
        breaker.succeeded(bvg)
        assertEquals(ProviderBreaker.State.Closed, breaker.state(bvg))
        // Closed means two failures again before it opens.
        breaker.failed(bvg)
        assertEquals(ProviderBreaker.State.Closed, breaker.state(bvg))
    }

    @Test
    fun aFailureOnProbationOpensItAgainAtOnce() {
        breaker.failed(bvg)
        breaker.failed(bvg)
        now += 60_000
        assertEquals(ProviderBreaker.State.Probation, breaker.state(bvg))
        breaker.failed(bvg)
        assertEquals(ProviderBreaker.State.Open, breaker.state(bvg))
        now += 59_999
        assertEquals(ProviderBreaker.State.Open, breaker.state(bvg))
        now += 1
        assertEquals(ProviderBreaker.State.Probation, breaker.state(bvg))
    }

    @Test
    fun anAnswerWhileOpenClosesIt() {
        breaker.failed(bvg)
        breaker.failed(bvg)
        breaker.succeeded(bvg)
        assertEquals(ProviderBreaker.State.Closed, breaker.state(bvg))
    }

    @Test
    fun resetForgetsEverything() {
        breaker.failed(bvg)
        breaker.failed(bvg)
        breaker.reset()
        assertEquals(ProviderBreaker.State.Closed, breaker.state(bvg))
    }

    @Test
    fun whatCountsAsAFailure() {
        val tried = listOf(Backend.Bvg)
        assertTrue(ProviderBreaker.counts(HttpStatusException(503)))
        assertTrue(ProviderBreaker.counts(HttpStatusException(500)))
        assertTrue(ProviderBreaker.counts(SourceTimeoutException(Backend.Bvg, 10_000)))
        assertTrue(ProviderBreaker.counts(LateAnswerException("bvg", 3_000)))
        assertTrue(ProviderBreaker.counts(java.net.SocketTimeoutException("read")))
        assertTrue(ProviderBreaker.counts(SourceUnreachableException(bvg, HttpStatusException(502), tried)))
        assertTrue(ProviderBreaker.counts(SourceUnreachableException(bvg, IOException("no route"), tried)))
        // Not a failure of the provider: nothing found, a refused request, nothing set up, an unreadable answer.
        assertFalse(ProviderBreaker.counts(HttpStatusException(404)))
        assertFalse(ProviderBreaker.counts(HttpStatusException(429)))
        assertFalse(ProviderBreaker.counts(HttpStatusException(400)))
        assertFalse(ProviderBreaker.counts(SourceUnreachableException(bvg, NotConfiguredException(Backend.Vbb), emptyList())))
        assertFalse(ProviderBreaker.counts(SourceUnreachableException(bvg, NotConfiguredException(Backend.Vbb), tried)))
        assertFalse(ProviderBreaker.counts(SourceUnreachableException(bvg, IOException("x"), emptyList())))
        assertFalse(ProviderBreaker.counts(IllegalStateException("bad json")))
        assertFalse(ProviderBreaker.counts(VbbApiException(400, "API_AUTH", null)))
        assertTrue(ProviderBreaker.counts(VbbApiException(503, null, null)))
    }

    @Test
    fun aRequestCutByTheBriefWaitIsNoNewFailure() {
        // rv138 review: cut after the short wait, a slow provider is not counted as failing ...
        assertFalse(ProviderBreaker.counts(BriefWaitException("bvg", ProviderBreaker.QUICK_MILLIS)))
        assertFalse(ProviderBreaker.counts(SourceUnreachableException(bvg, BriefWaitException("bvg", 3_000), listOf(Backend.Bvg))))
        // ... and a cut that ends just after the open time does not open it again before a request waited in full.
        breaker.failed(bvg)
        breaker.failed(bvg)
        now += 59_000
        // A short wait starts within the open minute and is cut 3 s later, after it.
        now += 3_000
        breaker.failed(bvg, BriefWaitException("bvg", ProviderBreaker.QUICK_MILLIS))
        assertEquals(ProviderBreaker.State.Probation, breaker.state(bvg))
        // A real failure of the request waited in full does.
        breaker.failed(bvg, HttpStatusException(503))
        assertEquals(ProviderBreaker.State.Open, breaker.state(bvg))
    }

    // ---- RoutingSource: the BVG's HAFAS down, Transitous standing in ----

    private class FakeJourneys(var delayMillis: Long, var fails: Boolean) : TransitSource {
        val asked = AtomicInteger()

        override suspend fun journeys(from: Stop, to: Stop, options: SearchOptions, results: Int, departure: OffsetDateTime?, arrival: OffsetDateTime?): JourneyPage {
            asked.incrementAndGet()
            delay(delayMillis)
            if (fails) throw HttpStatusException(503)
            return JourneyPage(emptyList(), null, null)
        }

        override suspend fun departures(stopId: String, results: Int, products: Set<String>, time: OffsetDateTime?): List<Departure> = emptyList()
        override suspend fun refreshJourney(refreshToken: String, stopovers: Boolean, polylines: Boolean): Journey? = null
        override suspend fun nearbyStops(latitude: Double, longitude: Double, results: Int): List<Stop> = emptyList()
        override suspend fun nearestPlace(latitude: Double, longitude: Double): Stop? = null
        val searched = AtomicInteger()

        override suspend fun searchStops(query: String, results: Int): List<Stop> {
            searched.incrementAndGet()
            delay(delayMillis)
            if (fails) throw HttpStatusException(503)
            return emptyList()
        }
        override suspend fun vehicles(north: Double, west: Double, south: Double, east: Double, results: Int, products: Set<String>?): List<Vehicle> = emptyList()
        override suspend fun tripPath(tripId: String): List<Pair<Double, Double>> = emptyList()
        override suspend fun tripStopovers(tripId: String): List<Stopover> = emptyList()
        override suspend fun tripCourse(tripId: String): TripCourse = throw IOException("no course")
        override suspend fun arrivals(stopId: String, products: Set<String>, time: OffsetDateTime, durationMinutes: Int): List<Arrival> = emptyList()
        override suspend fun earlierJourneys(from: Stop, to: Stop, options: SearchOptions, earlierRef: String, results: Int): JourneyPage = JourneyPage(emptyList(), null, null)
        override suspend fun laterJourneys(from: Stop, to: Stop, options: SearchOptions, laterRef: String, results: Int): JourneyPage = JourneyPage(emptyList(), null, null)
    }

    // Two stations in Berlin (made-up names; positions inside the VBB area, which Transitous covers too).
    private val from = Stop("900000101", "Teststation Nord", 52.53, 13.38, null, setOf("suburban"))
    private val to = Stop("900000102", "Teststation Ost", 52.51, 13.45, null, setOf("suburban"))

    private fun millisOf(block: () -> Unit): Long {
        val started = System.nanoTime()
        block()
        return (System.nanoTime() - started) / 1_000_000
    }

    @Test
    fun anOpenBreakerCutsTheWaitForHafasAndTransitousStandsIn() {
        val hafas = FakeJourneys(delayMillis = 300, fails = true)
        val transitous = FakeJourneys(delayMillis = 100, fails = false)
        val source = RoutingSource({ SourceChoice() }, "NextStopTest/0", clients = { if (it == DataSource.Bvg) hafas else transitous }, breaker = breaker)
        fun search() = runBlocking { source.journeys(from, to, SearchOptions(), 5, null, null) }
        // Two failures in a row: each answered by the stand-in, then the breaker is open.
        search()
        now += 10_000
        search()
        assertEquals(ProviderBreaker.State.Open, breaker.state(DataSource.Bvg))
        assertEquals(2, transitous.asked.get())
        // HAFAS now hangs (a stalled read of 10 s): it is still asked, once, but waited for only briefly.
        hafas.delayMillis = 10_000
        val cut = millisOf { search() }
        assertTrue("waited about ${ProviderBreaker.QUICK_MILLIS} ms, not 10 s: $cut", cut in ProviderBreaker.QUICK_MILLIS..ProviderBreaker.QUICK_MILLIS + 1_500)
        assertEquals("every search asks HAFAS once, nothing more", 3, hafas.asked.get())
        assertEquals(3, transitous.asked.get())
        // After the open minute HAFAS is back: waited for in full (it takes longer than the short wait) and it closes the breaker.
        now += 60_000
        assertEquals(ProviderBreaker.State.Probation, breaker.state(DataSource.Bvg))
        hafas.delayMillis = ProviderBreaker.QUICK_MILLIS + 500
        hafas.fails = false
        search()
        assertEquals(ProviderBreaker.State.Closed, breaker.state(DataSource.Bvg))
        assertEquals("answered by HAFAS itself", 3, transitous.asked.get())
        assertEquals(4, hafas.asked.get())
    }

    @Test
    fun withoutAStandInTheFailingProviderIsWaitedForInFull() {
        val hafas = FakeJourneys(delayMillis = 100, fails = true)
        val transitous = FakeJourneys(delayMillis = 100, fails = false)
        // Only the BVG in use: nobody can stand in, so a slow answer is still better than none.
        val choice = SourceChoice(enabled = setOf(Backend.Bvg))
        val source = RoutingSource({ choice }, "NextStopTest/0", clients = { if (it == DataSource.Bvg) hafas else transitous }, breaker = breaker)
        repeat(2) {
            try {
                runBlocking { source.journeys(from, to, SearchOptions(), 5, null, null) }
            } catch (e: SourceUnreachableException) {
                // The search fails: nothing stands in.
            }
        }
        assertTrue(breaker.open(DataSource.Bvg))
        hafas.delayMillis = ProviderBreaker.QUICK_MILLIS + 700
        hafas.fails = false
        val waited = millisOf { runBlocking { source.journeys(from, to, SearchOptions(), 5, null, null) } }
        assertTrue("waited for the answer: $waited", waited >= ProviderBreaker.QUICK_MILLIS + 700)
        assertEquals(0, transitous.asked.get())
        assertEquals(ProviderBreaker.State.Closed, breaker.state(DataSource.Bvg))
    }

    @Test
    fun aPlaceSearchSharedByTwoCountsItsFailureOnce() {
        // rv138 review: two who ask the same words at once share one request (sharedHits); its failure is one.
        val hafas = FakeJourneys(delayMillis = 300, fails = true)
        val transitous = FakeJourneys(delayMillis = 50, fails = false)
        val source = RoutingSource({ SourceChoice() }, "NextStopTest/0", clients = { if (it == DataSource.Bvg) hafas else transitous }, breaker = breaker)
        runBlocking {
            kotlinx.coroutines.coroutineScope {
                val a = async { runCatching { source.searchStops("Teststation", 5) } }
                val b = async { runCatching { source.searchStops("Teststation", 5) } }
                a.await()
                b.await()
            }
        }
        assertEquals("one request sent", 1, hafas.searched.get())
        assertEquals("one failure, not two", ProviderBreaker.State.Closed, breaker.state(DataSource.Bvg))
        // The next one within the minute is the second failure in a row.
        runBlocking { runCatching { source.searchStops("Teststation Nord", 5) } }
        assertEquals(ProviderBreaker.State.Open, breaker.state(DataSource.Bvg))
    }
}
