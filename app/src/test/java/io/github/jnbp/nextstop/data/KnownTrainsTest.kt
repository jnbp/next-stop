package io.github.jnbp.nextstop.data

import java.io.IOException
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * RJ 383 Berlin Hbf - Dresden Hbf, planned 13:28, stood on the station's board for 14:40 at 14:22;
 * the app had it as gone since 13:28. A known delay stays with the train, whichever copy of it
 * comes, and a search from now on offers it until it leaves.
 */
class KnownTrainsTest {
    private fun at(time: String): OffsetDateTime = OffsetDateTime.parse("2026-12-22T$time:00+01:00")
    private fun millis(time: String) = at(time).toInstant().toEpochMilli()
    private val berlin = Stop("tr:hbf", "Berlin Hbf", 52.5251, 13.3694, null, products = setOf("express"))
    private val dresden = Stop("tr:dd", "Dresden Hbf", 51.0404, 13.7320, null)

    private fun ride(dep: String = "13:28", arr: String = "15:07", late: Long? = null, line: String = "RJ 383", tripId: String = "tr:383a") = Leg(
        line = line, product = "express", walking = false, from = berlin.name, to = dresden.name,
        departure = at(dep).plusMinutes(late ?: 0), plannedDeparture = at(dep), arrival = at(arr).plusMinutes(late ?: 0), plannedArrival = at(arr),
        departurePlatform = "3", arrivalPlatform = null, direction = "Praha hl.n.", cancelled = false, realtime = late != null,
        fromPlace = berlin, toPlace = dresden, tripId = tripId,
    )

    private fun walk(from: String, to: String) = Leg(
        line = null, product = "", walking = true, from = "", to = "", departure = at(from), plannedDeparture = at(from), arrival = at(to), plannedArrival = at(to),
        departurePlatform = null, arrivalPlatform = null, direction = null, cancelled = false,
    )

    @Before
    @After
    fun clear() {
        KnownTrains.clear()
        RideKindFixes.clear()
        RealtimeOverlays.clear()
    }

    @Test
    fun aDelayKnownFromAnotherCopyStaysWithTheTrain() {
        KnownTrains.noteJourneys(listOf(Journey(listOf(ride(late = 57, tripId = "tr:383b")))), hafas = false, atMillis = millis("14:00"))
        // Another feed's copy without live times; its walks move with it.
        val plain = Journey(listOf(walk("13:20", "13:28"), ride(), walk("15:07", "15:17")))
        val shown = withKnownRuns(plain, millis("14:22"))
        assertEquals(at("14:25"), shown.legs[1].departure)
        assertEquals(at("16:04"), shown.legs[1].arrival)
        assertTrue(shown.legs[1].realtime)
        assertFalse("not HAFAS's own", shown.legs[1].hafasLive)
        assertEquals(at("14:17"), shown.departure)
        assertEquals(at("16:14"), shown.arrival)
        assertEquals(plain.id, shown.id)
        // Taken in again: the same.
        assertEquals(at("16:14"), withKnownRuns(shown, millis("14:22")).arrival)
        // Forgotten after an hour; another train or another day never takes it.
        assertSame(plain, withKnownRuns(plain, millis("15:01")))
        assertNull(KnownTrains.of(ride(line = "RJ 385"), millis("14:01")))
        assertNull(KnownTrains.of(ride(dep = "13:40"), millis("14:01")))
    }

    @Test
    fun onTimeLongAgoSaysNothing() {
        KnownTrains.noteJourneys(listOf(Journey(listOf(ride(late = 0)))), hafas = false, atMillis = millis("13:00"))
        assertEquals(false, KnownTrains.of(ride(), millis("13:05"))?.old)
        assertNull(KnownTrains.of(ride(), millis("13:20")))
        KnownTrains.noteJourneys(listOf(Journey(listOf(ride(late = 20)))), hafas = false, atMillis = millis("13:20"))
        assertEquals(true, KnownTrains.of(ride(), millis("13:45"))?.old)
        // A newer answer replaces the older one.
        KnownTrains.noteJourneys(listOf(Journey(listOf(ride(late = 2)))), hafas = false, atMillis = millis("13:46"))
        assertNull(KnownTrains.of(ride(), millis("14:10")))
    }

    @Test
    fun aLateTrainIsLookedForUntilItLeaves() {
        KnownTrains.noteJourneys(listOf(Journey(listOf(ride(late = 72)))), hafas = true, atMillis = millis("14:20"))
        val hbf = 52.5252 to 13.3690
        assertEquals(listOf(KnownTrains.LateRun("383", at("13:28"), at("14:40"))), KnownTrains.lateAt(hbf, at("14:22"), millis("14:22")))
        assertTrue("not left as planned yet", KnownTrains.lateAt(hbf, at("13:20"), millis("14:22")).isEmpty())
        assertTrue("gone", KnownTrains.lateAt(hbf, at("14:41"), millis("14:41")).isEmpty())
        assertTrue("elsewhere", KnownTrains.lateAt(52.4753 to 13.3655, at("14:22"), millis("14:22")).isEmpty())
    }

    @Test
    fun trainsPlannedCloseTogetherShareASearch() {
        fun run(planned: String) = KnownTrains.LateRun("1", at(planned), at("14:40"))
        assertEquals(listOf(at("13:28"), at("13:52")), lateSearchStarts(listOf(run("13:28"), run("13:31"), run("13:52"))))
        assertEquals(MAX_LATE_SEARCHES, lateSearchStarts(listOf("12:30", "13:00", "13:28", "13:52").map { run(it) }).size)
    }

    @Test
    fun onlyLateJourneysThatCanBeMadeAreTaken() {
        val late = listOf(KnownTrains.LateRun("383", at("13:28"), at("14:40")))
        val direct = Journey(listOf(ride(late = 72)))
        val plain = Journey(listOf(ride()))
        val missed = Journey(listOf(ride(late = 72), ride("15:20", "16:00", late = 0, line = "RE 50")))
        val other = Journey(listOf(ride("13:29", "15:20", late = 72, line = "IC 99")))
        assertEquals(listOf(direct), lateTrainJourneys(listOf(direct, plain, missed, other), late, at("14:22")))
        assertTrue(lateTrainJourneys(listOf(direct), late, at("14:45")).isEmpty())
        // One the search found itself is not added again, whichever copy of the train it has.
        val page = JourneyPage(listOf(Journey(listOf(ride(late = 70, tripId = "tr:383b")))), null, null)
        assertSame(page, withLateJourneys(page, listOf(direct)))
        assertEquals(2, withLateJourneys(page.copy(journeys = listOf(other)), listOf(direct)).journeys.size)
    }

    @Test
    fun aTrainWithoutLiveTimesIsAskedForAfterItsPlannedArrival() {
        assertTrue(worthRefreshing(Journey(listOf(ride())), at("15:30")))
        assertFalse(worthRefreshing(Journey(listOf(ride())), at("17:10")))
        assertFalse("live times said it is there", worthRefreshing(Journey(listOf(ride(late = 0))), at("15:30")))
        assertTrue(liveWorthAsking(ride(), at("14:22")))
        assertFalse(liveWorthAsking(ride(), at("09:00")))
    }

    @Test
    fun liveIsSaidOfTheRideAtHand() {
        val feeder = ride("12:50", "13:10", late = 0, line = "S 5", tripId = "tr:s5").copy(product = "suburban")
        val journey = Journey(listOf(feeder, ride()))
        val recent = { _: Leg -> true }
        assertTrue(rideAtHandLive(journey, at("13:00"), recent))
        assertFalse("the train itself has the timetable only", rideAtHandLive(journey, at("13:15"), recent))
        assertTrue(rideAtHandLive(Journey(listOf(feeder, ride(late = 5))), at("13:15"), recent))
        assertFalse("a time from long ago", rideAtHandLive(Journey(listOf(ride(late = 57))), at("14:00")) { false })
    }

    // ---- A whole search from the station (RoutingSource) ----

    private open class Fake : TransitSource {
        override suspend fun nearbyStops(latitude: Double, longitude: Double, results: Int): List<Stop> = emptyList()
        override suspend fun nearestPlace(latitude: Double, longitude: Double): Stop? = null
        override suspend fun searchStops(query: String, results: Int): List<Stop> = emptyList()
        override suspend fun vehicles(north: Double, west: Double, south: Double, east: Double, results: Int, products: Set<String>?): List<Vehicle> = emptyList()
        override suspend fun tripPath(tripId: String): List<Pair<Double, Double>> = emptyList()
        override suspend fun tripStopovers(tripId: String): List<Stopover> = emptyList()
        override suspend fun tripCourse(tripId: String): TripCourse = throw IOException("no course")
        override suspend fun departures(stopId: String, results: Int, products: Set<String>, time: OffsetDateTime?): List<Departure> = emptyList()
        override suspend fun arrivals(stopId: String, products: Set<String>, time: OffsetDateTime, durationMinutes: Int): List<Arrival> = emptyList()
        override suspend fun journeys(from: Stop, to: Stop, options: SearchOptions, results: Int, departure: OffsetDateTime?, arrival: OffsetDateTime?): JourneyPage = JourneyPage(emptyList(), null, null)
        override suspend fun refreshJourney(refreshToken: String, stopovers: Boolean, polylines: Boolean): Journey? = null
        override suspend fun earlierJourneys(from: Stop, to: Stop, options: SearchOptions, earlierRef: String, results: Int): JourneyPage = JourneyPage(emptyList(), null, null)
        override suspend fun laterJourneys(from: Stop, to: Stop, options: SearchOptions, laterRef: String, results: Int): JourneyPage = JourneyPage(emptyList(), null, null)
    }

    @Test
    fun aSearchFromTheStationOffersTheTrainStillStandingThere() {
        val now = OffsetDateTime.now().truncatedTo(ChronoUnit.MINUTES)
        val planned = now.minusMinutes(54)
        val leaves = now.plusMinutes(18)
        val hafas = object : Fake() {
            override suspend fun nearbyStops(latitude: Double, longitude: Double, results: Int) =
                listOf(Stop("900003201", "S+U Berlin Hauptbahnhof", latitude, longitude, 20, products = setOf("express")))

            // As the board of the BVG: the hour from [time] on, by the timetable.
            override suspend fun departures(stopId: String, results: Int, products: Set<String>, time: OffsetDateTime?): List<Departure> =
                if (planned.isBefore(time) || planned.isAfter(time!!.plusMinutes(60))) emptyList() else listOf(
                    Departure("RJ 383", "express", "Praha hl.n.", leaves, planned, 72 * 60, "3", false, tripId = "1|383", at = 52.5251 to 13.3694),
                )
        }
        val transitous = object : Fake() {
            // By the timetable alone: a search from after 13:28 does not know the train.
            override suspend fun journeys(from: Stop, to: Stop, options: SearchOptions, results: Int, departure: OffsetDateTime?, arrival: OffsetDateTime?): JourneyPage {
                fun train(line: String, dep: OffsetDateTime) = Journey(
                    listOf(ride(line = line, tripId = line).copy(fromPlace = from, toPlace = to, departure = dep, plannedDeparture = dep, arrival = dep.plusMinutes(99), plannedArrival = dep.plusMinutes(99))),
                    refreshToken = line,
                )
                return JourneyPage(listOf(train("RJ 383", planned), train("IC 2179", now.plusMinutes(4))).filter { !it.departure.isBefore(departure ?: now) }, null, null)
            }
        }
        val source = RoutingSource({ SourceChoice() }, "NextStopTest/0", clients = { if (it == DataSource.Bvg) hafas else transitous })
        val found = runBlocking { source.journeys(berlin, dresden, SearchOptions(), 6, null, null) }.journeys
        val late = found.firstOrNull { it.rides.first().line?.endsWith("383") == true }
        assertEquals(leaves.toInstant(), late?.departure?.toInstant())
        assertEquals(leaves.plusMinutes(99).toInstant(), late?.arrival?.toInstant())
        assertEquals(2, found.size)
        // For a search later than the train leaves it is gone.
        val later = runBlocking { source.journeys(berlin, dresden, SearchOptions(), 6, now.plusMinutes(30), null) }.journeys
        assertTrue(later.none { it.rides.first().line?.endsWith("383") == true })
    }

    @Test
    fun aDelayOnlyCarriedOnComesAfterAFreshPrognosis() {
        val own = LiveStop(berlin.position, berlin.name, null, null, at("13:28"), at("14:03"))
        KnownTrains.note("RJ 383", RunLive(listOf(own), false, millis("13:20")), hafas = false)
        KnownTrains.note("RJ 383", RunLive(listOf(own.copy(departure = at("13:33"), carried = true)), true, millis("13:21")), hafas = true)
        val known = KnownTrains.of(ride(), millis("13:22"))
        assertEquals(at("14:03"), known?.run?.stops?.single()?.departure)
        assertEquals(listOf(at("14:03")), KnownTrains.lateAt(berlin.position!!, at("13:29"), millis("13:29")).map { it.departure })
    }

    @Test
    fun aDelayFromAWhileAgoIsMarkedUntilTheTrainLeaves() {
        KnownTrains.noteJourneys(listOf(Journey(listOf(ride(late = 72, tripId = "tr:383b")))), hafas = false, atMillis = millis("14:00"))
        fun shownAt(time: String) = withKnownRuns(Journey(listOf(ride())), millis(time)).legs.single()
        fun oldAt(time: String) = liveIsOld(shownAt(time), at(time)) { liveIsRecent(it, millis(time)) }
        // Known for five minutes: as good as live. For half an hour: still the best known, but marked.
        assertFalse(oldAt("14:05"))
        assertEquals(at("14:40"), shownAt("14:30").departure)
        assertTrue(oldAt("14:30"))
        // Nor does a page left open turn it red again once the answer is forgotten.
        val kept = shownAt("14:30")
        assertTrue(liveIsOld(kept, at("14:39")) { liveIsRecent(it, millis("15:30")) })
        // Gone, or never live: nothing to mark.
        assertFalse(oldAt("14:45"))
        assertFalse(liveIsOld(ride(), at("13:00")) { false })
        assertFalse(liveIsOld(null, at("13:00")) { false })
    }
}
