package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The notices of rides at the EFA servers: read from the library's messages, matched to the ride, shown once. */
class EfaNoticesTest {
    private fun at(time: String): OffsetDateTime = OffsetDateTime.parse("2026-11-20T$time:00+01:00")
    private val now = at("10:00").toInstant().toEpochMilli()
    private val hbf = Stop("tr:de-DELFI_de:08111:6118", "Stuttgart Hbf", 48.7840, 9.1820, null)
    private val vaihingen = Stop("tr:de-DELFI_de:08111:6002", "Stuttgart-Vaihingen", 48.7270, 9.1060, null)

    private fun ride(line: String, planned: String, tripId: String? = "tr:20261120_10:05_de-DELFI_4711", warnings: List<Warning> = emptyList()) = Leg(
        line = line, product = "suburban", walking = false, from = hbf.name, to = vaihingen.name,
        departure = at(planned), plannedDeparture = at(planned), arrival = at("10:20"), plannedArrival = at("10:20"),
        departurePlatform = "101", arrivalPlatform = null, direction = "Herrenberg", cancelled = false, realtime = true,
        fromPlace = hbf, toPlace = vaihingen, tripId = tripId, warnings = warnings,
    )

    @Test
    fun aMessageBecomesANoticeWithItsHeadlineAndText() {
        val notice = efaNotice("Bauarbeiten Stammstrecke\nZwischen Hbf und Vaihingen fahren Busse.\n", "efa-vvs")
        assertNotNull(notice)
        assertEquals("Bauarbeiten Stammstrecke", notice!!.summary)
        assertEquals("Zwischen Hbf und Vaihingen fahren Busse.", notice.text)
        // The same text on another ride: the same id, so it is shown once.
        assertEquals(notice.id, efaNotice("Bauarbeiten Stammstrecke\nZwischen Hbf und Vaihingen fahren Busse.", "efa-vvs")!!.id)
        assertEquals("Aufzug Gleis 2 defekt", efaNotice("Aufzug Gleis 2 defekt", "pte")!!.summary)
        assertEquals("", efaNotice("Aufzug Gleis 2 defekt", "pte")!!.text)
    }

    @Test
    fun noMessageAndCallAheadHintsAreNoNotices() {
        assertNull(efaNotice(null, "pte"))
        assertNull(efaNotice("  \n ", "pte"))
        assertNull(efaNotice("Rufbus: Bitte 60 Minuten vorher anmelden", "pte"))
        assertNull(efaNotice("Anruf-Sammel-Taxi, Tel. 0711 000000", "pte"))
    }

    @Test
    fun theNoticesOfTheSameRideAreFoundInTheServersJourneys() {
        val works = Warning("Bauarbeiten", "Busse statt Bahnen")
        val other = Warning("Andere Linie", "")
        val answer = listOf(
            Journey(legs = listOf(ride("S 2", "10:05", warnings = listOf(other)))),
            Journey(legs = listOf(ride("S1", "10:06", warnings = listOf(works)))),
            Journey(legs = listOf(ride("S1", "10:36", warnings = listOf(other)))),
        )
        assertEquals(listOf(works), efaRideNotices(answer, "S 1", at("10:05")))
        // Another line or a ride far off in time: none.
        assertEquals(emptyList<Warning>(), efaRideNotices(answer, "U5", at("10:05")))
        assertEquals(emptyList<Warning>(), efaRideNotices(answer, "S1", at("11:30")))
        assertNull(efaRideNotices(answer, "S1", null))
    }

    @Test
    fun knownNoticesComeOnTheRideOnceWithoutARequest() {
        RealtimeOverlays.clear()
        RealtimeOverlays.allowed = { false }
        RealtimeOverlays.disabled = emptySet()
        val leg = ride("S1", "10:05", warnings = listOf(Warning("Bauarbeiten Stammstrecke", "Busse statt Bahnen")))
        val works = efaNotice("Bauarbeiten Stammstrecke\nBusse statt Bahnen", "efa-vvs")!!
        val lift = efaNotice("Aufzug Gleis 101 defekt", "efa-vvs")!!
        RealtimeOverlays.putRideNotices(leg, listOf(works, lift), now)
        val shown = RealtimeOverlays.journey(Journey(legs = listOf(leg)), fetched = true, now = now).legs.single()
        // The copy of the notice the provider already has is left out; the new one comes.
        assertEquals(listOf("Bauarbeiten Stammstrecke", "Aufzug Gleis 101 defekt"), shown.warnings.map { it.summary })
        // Shown again: not twice.
        val again = RealtimeOverlays.journey(Journey(legs = listOf(shown)), fetched = false, now = now + 1_000).legs.single()
        assertEquals(2, again.warnings.size)
        // A list of connections gets them too, without asking.
        val listed = RealtimeOverlays.journeys(listOf(Journey(legs = listOf(leg))), fetched = true, now = now).single().legs.single()
        assertEquals(2, listed.warnings.size)
        // Too old: no longer shown.
        val late = RealtimeOverlays.journey(Journey(legs = listOf(leg)), fetched = false, now = now + 31 * 60_000L).legs.single()
        assertEquals(1, late.warnings.size)
        RealtimeOverlays.clear()
    }

    @Test
    fun switchedOffOrNotAllowedNothingIsAskedNorShown() {
        RealtimeOverlays.clear()
        RealtimeOverlays.allowed = { false }
        val leg = ride("S1", "10:05")
        RealtimeOverlays.disabled = emptySet()
        RealtimeOverlays.putRideNotices(leg, listOf(Warning("Bauarbeiten", "")), now)
        RealtimeOverlays.disabled = OverlaySource.entries.filter { it.kind == OverlayKind.Efa }.map { it.key }.toSet()
        val journey = Journey(legs = listOf(leg))
        assertSame(journey, RealtimeOverlays.journey(journey, fetched = true, now = now))
        // A saved way's check while the app may not ask: the journey as it is, at once.
        RealtimeOverlays.disabled = emptySet()
        val checked = runBlocking { RealtimeOverlays.withRideNotices(Journey(legs = listOf(ride("S1", "10:05", tripId = "1|bvg"))), now) }
        assertTrue(checked.legs.single().warnings.isEmpty())
        RealtimeOverlays.clear()
    }

    @Test
    fun aServerTooSlowToAnswerIsNotAskedAgainAtOnce() {
        RealtimeOverlays.clear()
        RealtimeOverlays.allowed = { true }
        RealtimeOverlays.disabled = emptySet()
        val slow = SlowServer()
        val client = RealtimeOverlays.efaClient
        val lookup = RealtimeOverlays.noticeLookupMillis
        RealtimeOverlays.efaClient = { slow }
        RealtimeOverlays.noticeLookupMillis = 50L
        try {
            val journey = Journey(legs = listOf(ride("S1", "10:05")))
            val first = runBlocking { RealtimeOverlays.withRideNotices(journey, now) }
            assertTrue(first.legs.single().warnings.isEmpty())
            assertEquals(1, slow.asked)
            // The next refresh a minute later does not ask the slow server again.
            runBlocking { RealtimeOverlays.withRideNotices(journey, now + 60_000L) }
            assertEquals(1, slow.asked)
        } finally {
            RealtimeOverlays.efaClient = client
            RealtimeOverlays.noticeLookupMillis = lookup
            RealtimeOverlays.allowed = { false }
            RealtimeOverlays.clear()
        }
    }

    // An EFA server that finds the stations at once and never answers the trip search in time.
    private class SlowServer : TransitSource {
        var asked = 0

        override suspend fun nearbyStops(latitude: Double, longitude: Double, results: Int): List<Stop> {
            asked++
            kotlinx.coroutines.delay(10_000L)
            return emptyList()
        }

        override suspend fun journeys(
            from: Stop,
            to: Stop,
            options: SearchOptions,
            results: Int,
            departure: OffsetDateTime?,
            arrival: OffsetDateTime?,
        ): JourneyPage = TODO()
        override suspend fun departures(stopId: String, results: Int, products: Set<String>, time: OffsetDateTime?): List<Departure> = TODO()
        override suspend fun tripCourse(tripId: String): TripCourse = TODO()
        override suspend fun nearestPlace(latitude: Double, longitude: Double): Stop? = TODO()
        override suspend fun searchStops(query: String, results: Int): List<Stop> = TODO()
        override suspend fun vehicles(
            north: Double,
            west: Double,
            south: Double,
            east: Double,
            results: Int,
            products: Set<String>?,
        ): List<Vehicle> = TODO()
        override suspend fun tripPath(tripId: String): List<Pair<Double, Double>> = TODO()
        override suspend fun tripStopovers(tripId: String): List<Stopover> = TODO()
        override suspend fun arrivals(stopId: String, products: Set<String>, time: OffsetDateTime, durationMinutes: Int): List<Arrival> = TODO()
        override suspend fun refreshJourney(refreshToken: String, stopovers: Boolean, polylines: Boolean): Journey? = TODO()
        override suspend fun earlierJourneys(from: Stop, to: Stop, options: SearchOptions, earlierRef: String, results: Int): JourneyPage = TODO()
        override suspend fun laterJourneys(from: Stop, to: Stop, options: SearchOptions, laterRef: String, results: Int): JourneyPage = TODO()
    }
}
