package io.github.jnbp.nextstop.data

import java.io.IOException
import java.time.OffsetDateTime
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * rv82: the timing harness of the flows that wait on the network, with fake sources (delays as a
 * phone on the move sees them; a "hang" stands for a stalled read, 4 s here, 12 to 35 s on a
 * phone). Each case measures the flow as it was before (the old code's shape: every answer
 * awaited) and as it is now, and holds the policy: a source that hangs, or one that does not
 * cover the place, never delays the covered result beyond a short grace (see SourcePolicy).
 * The lines starting with MEASURE are the table of the report.
 */
class SpeedHarnessTest {
    private val hang = 4_000L

    private fun <T> timed(block: suspend () -> T): Pair<T, Long> = runBlocking {
        val started = System.nanoTime()
        val result = block()
        result to (System.nanoTime() - started) / 1_000_000
    }

    private fun stop(id: String, name: String = "Teststation $id") = Stop(id, name, 52.0, 13.0, null, setOf("tram"))

    private fun departure(line: String, minutes: Long, trip: String, at: Stop? = null): Departure {
        val time = OffsetDateTime.parse("2026-12-09T12:00:00+01:00").plusMinutes(minutes)
        return Departure(line, "tram", "Ziel", time, time, 0, null, false, tripId = trip, stop = at)
    }

    /** A fake provider: departures of each stop id after its delay, or a failure. */
    private class FakeSource(private val delays: Map<String, Long>, private val failing: Set<String> = emptySet()) : TransitSource {
        val asked = AtomicInteger()

        override suspend fun departures(stopId: String, results: Int, products: Set<String>, time: OffsetDateTime?): List<Departure> {
            asked.incrementAndGet()
            delay(delays[stopId] ?: 100L)
            if (stopId in failing) throw IOException("$stopId down")
            val at = OffsetDateTime.parse("2026-12-09T12:00:00+01:00")
            return listOf(Departure("M" + stopId.takeLast(3), "tram", "Ziel", at.plusMinutes(5), at.plusMinutes(5), 0, null, false, tripId = "run-$stopId"))
        }

        override suspend fun refreshJourney(refreshToken: String, stopovers: Boolean, polylines: Boolean): Journey? {
            delay(delays[refreshToken] ?: 100L)
            return null
        }

        override suspend fun nearbyStops(latitude: Double, longitude: Double, results: Int): List<Stop> = emptyList()
        override suspend fun nearestPlace(latitude: Double, longitude: Double): Stop? = null
        override suspend fun searchStops(query: String, results: Int): List<Stop> = emptyList()
        override suspend fun vehicles(north: Double, west: Double, south: Double, east: Double, results: Int, products: Set<String>?): List<Vehicle> = emptyList()
        override suspend fun tripPath(tripId: String): List<Pair<Double, Double>> = emptyList()
        override suspend fun tripStopovers(tripId: String): List<Stopover> = emptyList()
        override suspend fun tripCourse(tripId: String): TripCourse = throw IOException("no course")
        override suspend fun arrivals(stopId: String, products: Set<String>, time: OffsetDateTime, durationMinutes: Int): List<Arrival> = emptyList()
        override suspend fun journeys(from: Stop, to: Stop, options: SearchOptions, results: Int, departure: OffsetDateTime?, arrival: OffsetDateTime?): JourneyPage =
            JourneyPage(emptyList(), null, null)
        override suspend fun earlierJourneys(from: Stop, to: Stop, options: SearchOptions, earlierRef: String, results: Int): JourneyPage = JourneyPage(emptyList(), null, null)
        override suspend fun laterJourneys(from: Stop, to: Stop, options: SearchOptions, laterRef: String, results: Int): JourneyPage = JourneyPage(emptyList(), null, null)
    }

    // ---- Departures board of a station complex (RoutingSource.departures) ----

    private fun routing(bvg: FakeSource, transitous: FakeSource) =
        RoutingSource({ SourceChoice() }, "NextStopTest/0", clients = { if (it == DataSource.Bvg) bvg else transitous })

    @Test
    fun aHangingMemberOfAnotherProviderNoLongerHoldsTheStationBoard() {
        // The station and a stop of it at the same provider answer quickly; the same station at
        // Transitous (another provider, joined on the map) hangs.
        val bvg = FakeSource(mapOf("900000001" to 300L, "900000002" to 500L))
        val transitous = FakeSource(mapOf("twin-1" to hang))
        val source = routing(bvg, transitous)
        source.joinComplex("900000001", listOf("900000002", "tr:twin-1"))
        // Before (the old code): every stop of the complex awaited to its end.
        val (_, beforeMillis) = timed {
            coroutineScope { listOf(300L, 500L, hang).map { millis -> async { delay(millis) } }.awaitAll() }
        }
        val (board, afterMillis) = timed { source.departures("900000001", 8, PRODUCT_KEYS.toSet(), null) }
        println("MEASURE station board, a member at another provider hangs: before $beforeMillis ms, after $afterMillis ms (${board.size} rows)")
        assertTrue("before waited for the hanging member: $beforeMillis", beforeMillis >= hang - 100)
        assertTrue("after: the own stops plus the grace only: $afterMillis", afterMillis < 500 + SourcePolicy.BOARD_EXTRA_GRACE_MILLIS + 500)
        assertEquals("both own stops on the board", 2, board.size)
    }

    @Test
    fun aLateExtraShowsItsAnswerOfTheRoundBeforeInTheNextRound() {
        val bvg = FakeSource(mapOf("900000041" to 100L))
        val transitous = FakeSource(mapOf("twin-4" to 1_200L))
        val source = routing(bvg, transitous)
        source.joinComplex("900000041", listOf("tr:twin-4"))
        val first = runBlocking { source.departures("900000041", 8, PRODUCT_KEYS.toSet(), null) }
        // The late answer comes in after the board stood; the next round (30 s later in the app) shows it at once.
        Thread.sleep(1_500)
        val (second, millis) = timed { source.departures("900000041", 8, PRODUCT_KEYS.toSet(), null) }
        println("MEASURE station board, the round after a late extra: ${second.size} rows in $millis ms (first round ${first.size})")
        assertEquals(1, first.size)
        assertEquals(2, second.size)
        assertTrue(millis < 100 + SourcePolicy.BOARD_EXTRA_GRACE_MILLIS + 400)
    }

    @Test
    fun withNothingAnsweringNowTheBoardIsAnErrorNotTheExtrasOfTheRoundBefore() {
        // rv82 review: offline (every request fails) the board of a complex showed the answer of
        // its extra from the round before as a current board for up to 90 s, without an error (#196).
        val down = mutableSetOf<String>()
        val bvg = FakeSource(mapOf("900000051" to 100L), failing = down)
        val transitous = FakeSource(mapOf("twin-5" to 100L), failing = down)
        val source = routing(bvg, transitous)
        source.joinComplex("900000051", listOf("tr:twin-5"))
        val first = runBlocking { source.departures("900000051", 8, PRODUCT_KEYS.toSet(), null) }
        assertEquals(2, first.size)
        down.addAll(listOf("900000051", "twin-5"))
        try {
            val second = runBlocking { source.departures("900000051", 8, PRODUCT_KEYS.toSet(), null) }
            fail("nothing answered: an error, not ${second.size} old rows")
        } catch (e: IOException) {
            // The error of the board.
        }
    }

    @Test
    fun anExtraThatFailsBesideAFreshAnswerStillShowsItsRoundBefore() {
        val down = mutableSetOf<String>()
        val bvg = FakeSource(mapOf("900000061" to 100L))
        val transitous = FakeSource(mapOf("twin-6" to 100L), failing = down)
        val source = routing(bvg, transitous)
        source.joinComplex("900000061", listOf("tr:twin-6"))
        assertEquals(2, runBlocking { source.departures("900000061", 8, PRODUCT_KEYS.toSet(), null) }.size)
        down.add("twin-6")
        assertEquals(2, runBlocking { source.departures("900000061", 8, PRODUCT_KEYS.toSet(), null) }.size)
    }

    @Test
    fun aMemberOfTheSameProviderIsWaitedFor() {
        val bvg = FakeSource(mapOf("900000011" to 200L, "900000012" to 2_500L))
        val source = routing(bvg, FakeSource(emptyMap()))
        source.joinComplex("900000011", listOf("900000012"))
        val (board, millis) = timed { source.departures("900000011", 8, PRODUCT_KEYS.toSet(), null) }
        println("MEASURE station board, a slow stop of the own provider: $millis ms (${board.size} rows, waited for)")
        assertEquals(2, board.size)
    }

    @Test
    fun theStationFailingLeavesTheAnswersOfItsMembers() {
        val bvg = FakeSource(mapOf("900000021" to 100L, "900000022" to 200L), failing = setOf("900000021"))
        val source = routing(bvg, FakeSource(emptyMap()))
        source.joinComplex("900000021", listOf("900000022"))
        val board = runBlocking { source.departures("900000021", 8, PRODUCT_KEYS.toSet(), null) }
        assertEquals(1, board.size)
    }

    // ---- The "nearby" board (nearbyBoard) ----

    @Test
    fun aHangingStopNoLongerHoldsTheNearbyBoard() {
        val stops = (1..5).map { stop("n$it") }
        val delays = listOf(300L, 350L, 400L, 450L, hang)
        val load: suspend (Stop) -> List<Departure> = { at ->
            val index = stops.indexOf(at)
            delay(delays[index])
            listOf(departure("L$index", index.toLong(), "run-$index", at))
        }
        // Before (the old code): all stops awaited, then one list.
        val (_, beforeMillis) = timed { coroutineScope { stops.map { async { load(it) } }.awaitAll() } }
        var firstShown = -1L
        var firstRows = 0
        val started = System.nanoTime()
        val (board, doneMillis) = timed {
            nearbyBoard(stops, load) { shown ->
                if (firstShown < 0) {
                    firstShown = (System.nanoTime() - started) / 1_000_000
                    firstRows = shown.size
                }
            }
        }
        println("MEASURE nearby board, 1 of 5 stops hangs: before first rows at $beforeMillis ms; after first rows at $firstShown ms ($firstRows rows), all at $doneMillis ms")
        assertTrue(beforeMillis >= hang - 100)
        assertTrue("first rows early: $firstShown", firstShown in 0..1_200)
        assertTrue("the four quick stops at once: $firstRows", firstRows >= 4)
        assertEquals(5, board.size)
    }

    @Test
    fun aRefreshRoundKeepsTheRowsOfStopsNotAnsweredYet() {
        val stops = listOf(stop("k1"), stop("k2"))
        val kept = listOf(departure("A", 1, "old-1", stops[0]), departure("B", 2, "old-2", stops[1]))
        val shown = mutableListOf<List<Departure>>()
        runBlocking {
            nearbyBoard(stops, { at ->
                delay(if (at.id == "k1") 100L else 1_000L)
                listOf(departure(at.id, 3, "new-${at.id}", at))
            }, kept = kept) { shown.add(it) }
        }
        assertTrue(shown.isNotEmpty())
        // The first stop answered: its new row, and the second one's old row until it answers.
        assertEquals(setOf("new-k1", "old-2"), shown.first().map { it.tripId }.toSet())
    }

    @Test
    fun aNearbyBoardOfOnlyFailuresIsAnErrorNotAnEmptyBoard() {
        val stops = listOf(stop("f1"), stop("f2"))
        var shownCalls = 0
        try {
            runBlocking { nearbyBoard(stops, { throw IOException("down") }) { shownCalls++ } }
            fail("every stop failed: an error")
        } catch (e: IOException) {
            assertEquals(0, shownCalls)
        }
    }

    // ---- Stops added to a board (addedStopBoards) ----

    @Test
    fun anAddedStopThatHangsDoesNotHoldTheOthers() {
        val stops = listOf(stop("a1"), stop("a2"), stop("a3"))
        val kept = mapOf("a3" to listOf(departure("K", 1, "kept-a3")))
        var firstShown = -1L
        var firstBoards: Map<String, List<Departure>> = emptyMap()
        val started = System.nanoTime()
        val (boards, doneMillis) = timed {
            addedStopBoards(stops, kept, load = { at ->
                delay(if (at.id == "a3") hang else 300L)
                listOf(departure(at.id, 2, "run-${at.id}", at))
            }) { partial ->
                if (firstShown < 0) {
                    firstShown = (System.nanoTime() - started) / 1_000_000
                    firstBoards = partial
                }
            }
        }
        println("MEASURE added stops, 1 of 3 hangs: before ${hang} ms (modelled: all awaited); after first at $firstShown ms, all at $doneMillis ms")
        assertTrue(firstShown in 0..1_000)
        assertEquals(setOf("a1", "a2", "a3"), firstBoards.keys)
        assertEquals("kept-a3", firstBoards.getValue("a3").single().tripId)
        assertEquals("run-a3", boards.getValue("a3").single().tripId)
    }

    // ---- A backend asked alone (a ride, a refresh, a further page): CappedSource / FamilySource ----

    @Test
    fun aHangingSoleSourceEndsAtItsCap() {
        val stalled = FakeSource(mapOf("token" to hang))
        val (_, beforeMillis) = timed { stalled.refreshJourney("token", true, false) }
        val capped = CappedSource(stalled, capMillis = 500L, journeyCapMillis = 500L)
        val (outcome, afterMillis) = timed { runCatching { capped.refreshJourney("token", true, false) } }
        println("MEASURE ride/refresh/page at a backend asked alone that hangs: before $beforeMillis ms (its read timeout), after $afterMillis ms (cap; 15 s in the app)")
        assertTrue(outcome.exceptionOrNull() is LateAnswerException)
        assertTrue("ended at the cap: $afterMillis", afterMillis < 900)
    }

    @Test
    fun theFamilyHoldsABackendAskedAloneToTheCapToo() {
        // FamilySource.at: a request about something one backend made goes to that one alone,
        // since rv82 within SourcePolicy.SOLE_SOURCE_CAP_MILLIS (a cut, not its connection's timeouts).
        val quick = FakeSource(mapOf("t" to 200L))
        val family = FamilySource(DataSource.Bvg, { listOf(Backend.Bvg to quick) }, SourceChain(SourceHealth()))
        val (_, millis) = timed { family.refreshJourney("t", true, false) }
        assertTrue(millis < 1_000)
    }

    @Test
    fun aFurtherPageOfJourneysGetsTheCapOfAJourneySearch() {
        // rv82 review: a further page is a journey search (read timeout 25 s); the cap of a ride
        // (15 s) cut it while the server was still within its time.
        val slow = object : TransitSource by FakeSource(emptyMap()) {
            override suspend fun laterJourneys(from: Stop, to: Stop, options: SearchOptions, laterRef: String, results: Int): JourneyPage {
                delay(600)
                return JourneyPage(emptyList(), null, null)
            }

            override suspend fun refreshJourney(refreshToken: String, stopovers: Boolean, polylines: Boolean): Journey? {
                delay(600)
                return null
            }
        }
        val family = FamilySource(DataSource.Bvg, { listOf(Backend.Bvg to slow) }, SourceChain(SourceHealth()), soleCapMillis = 300L, pageCapMillis = 1_000L)
        val page = runBlocking { family.laterJourneys(stop("p1"), stop("p2"), SearchOptions(), "ref", 4) }
        assertTrue(page.journeys.isEmpty())
        val refresh = runBlocking { runCatching { family.refreshJourney("t", true, false) } }
        assertTrue("a ride or refresh keeps the shorter cap", refresh.isFailure)
        assertTrue(SourcePolicy.JOURNEY_CAP_MILLIS > SourcePolicy.JOURNEY_READ_MILLIS)
    }

    // ---- The same request asked twice at once (InFlight) ----

    @Test
    fun theSameRequestAskedAtOnceIsSentOnce() {
        val flight = InFlight<String>()
        val sent = AtomicInteger()
        val pool = Executors.newFixedThreadPool(5)
        val started = System.nanoTime()
        val answers = (1..5).map {
            pool.submit<String> {
                flight.get("/stops/900000031/departures") {
                    sent.incrementAndGet()
                    Thread.sleep(300)
                    "answer"
                }
            }
        }.map { it.get(5, TimeUnit.SECONDS) }
        val millis = (System.nanoTime() - started) / 1_000_000
        pool.shutdown()
        println("MEASURE same departures asked by 5 screens at once: before 5 requests, after ${sent.get()} request(s) in $millis ms")
        assertEquals(List(5) { "answer" }, answers)
        assertEquals(1, sent.get())
        assertEquals(0, flight.size)
    }

    @Test
    fun aFailureReachesEveryoneWhoWaitedAndIsNotKept() {
        val flight = InFlight<String>()
        val pool = Executors.newFixedThreadPool(3)
        val outcomes = (1..3).map {
            pool.submit<String> {
                try {
                    flight.get("k") {
                        Thread.sleep(200)
                        throw IOException("down")
                    }
                } catch (e: IOException) {
                    "failed"
                }
            }
        }.map { it.get(5, TimeUnit.SECONDS) }
        pool.shutdown()
        assertEquals(List(3) { "failed" }, outcomes)
        // Asked again later: sent again.
        assertEquals("fresh", flight.get("k") { "fresh" })
    }

    // ---- gatherAsTheyCome ----

    @Test
    fun answersCloseTogetherComeTogetherAndLateOnesAreMarked() {
        val tasks = listOf(
            GatherTask("a", true) { delay(100); 1 },
            GatherTask("b", true) { delay(200); 2 },
            GatherTask("c", true) { delay(3_000); 3 },
        )
        val published = mutableListOf<Set<String>>()
        val answers = runBlocking { gatherAsTheyCome(tasks, capMillis = 1_000L, settleMillis = 300L) { published.add(it.keys) } }
        assertEquals(listOf(setOf("a", "b")), published)
        assertTrue(answers.getValue("c").exceptionOrNull() is LateAnswerException)
    }

    @Test
    fun timingCountsToTheFirstResult() {
        var now = 0L
        val timing = FlowTiming("test") { now }
        now = 250_000_000L
        timing.first(3)
        now = 900_000_000L
        assertEquals(900L, timing.done(5))
        assertEquals(250L, timing.toFirst)
    }
}
