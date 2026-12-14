package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv131: worldwide routing through Transitous, from the owner's screens of 11.12. (synthetic
 * answers in the shape of MOTIS's openapi; no real place of the owner): New York's night
 * connections all "Fällt aus" with a "U1", Tokyo's boards with internal run numbers as lines,
 * a FlixBus to Warsaw drawn via Munich.
 */
class WorldRoutingTest {
    private val from = Stop("address:40.8000,-73.9600", "Start", 40.8000, -73.9600, null, kind = PlaceKind.Address)
    private val to = Stop("address:38.9000,-77.0100", "Destination", 38.9000, -77.0100, null, kind = PlaceKind.Address)

    private fun place(name: String, id: String?, lat: Double, lon: Double, extra: String = ""): String =
        """{"name":"$name",${if (id != null) "\"stopId\":\"$id\"," else ""}"lat":$lat,"lon":$lon,"tz":"America/New_York"$extra}"""

    private fun ride(
        mode: String,
        route: String,
        trip: String,
        start: String,
        end: String,
        cancelled: Boolean,
        realTime: Boolean,
        fromPlace: String,
        toPlace: String,
        tripShort: String = "",
        longName: String = "",
    ): String = """{"mode":"$mode","from":$fromPlace,"to":$toPlace,"startTime":"$start","endTime":"$end",
        "scheduledStartTime":"$start","scheduledEndTime":"$end","realTime":$realTime,"scheduled":true,
        "tripId":"$trip","routeShortName":"$route","routeLongName":"$longName","tripShortName":"$tripShort","displayName":"$route",
        "agencyName":"Some Agency","cancelled":$cancelled,"intermediateStops":[]}"""

    // rv131 review: MOTIS flags walks between rides "cancelled":true (measured in the captures of 11.12.).
    private fun walk(start: String, end: String, fromPlace: String, toPlace: String, cancelled: Boolean = false): String =
        """{"mode":"WALK","from":$fromPlace,"to":$toPlace,"startTime":"$start","endTime":"$end",
        "scheduledStartTime":"$start","scheduledEndTime":"$end","realTime":false,"scheduled":false,"distance":300.0,"cancelled":$cancelled}"""

    // A night journey: on foot to 125 St, the subway "1" at 01:53 (06:53 UTC) to 34 St, a train to Washington.
    private fun nightPlan(subwayCancelled: Boolean, subwayLive: Boolean, walksCancelled: Boolean = false): String {
        val start = place("Start", null, 40.8000, -73.9600)
        val st137 = place("125 St", "us-ny-mta-subway_116", 40.8158, -73.9584)
        val st34 = place("34 St-Penn Station", "us-ny-mta-subway_128", 40.7506, -73.9910)
        val penn = place("New York Penn Station", "us-amtrak_NYP", 40.7506, -73.9935)
        val union = place("Washington Union Station", "us-amtrak_WAS", 38.8973, -77.0063)
        val end = place("Destination", null, 38.9000, -77.0100)
        val legs = listOf(
            walk("2026-12-12T06:45:00Z", "2026-12-12T06:52:00Z", start, st137),
            ride("SUBWAY", "1", "20261211_25:40_us-ny-mta-subway_A20261211WKD_1", "2026-12-12T06:53:00Z", "2026-12-12T07:18:00Z", subwayCancelled, subwayLive, st137, st34),
            walk("2026-12-12T07:18:00Z", "2026-12-12T07:25:00Z", st34, penn, cancelled = walksCancelled),
            ride("LONG_DISTANCE", "", "20261212_02:30_us-amtrak_67", "2026-12-12T07:30:00Z", "2026-12-12T11:20:00Z", false, false, penn, union, tripShort = "67", longName = "Northeast Regional"),
            walk("2026-12-12T11:20:00Z", "2026-12-12T11:28:00Z", union, end),
        )
        return """{"itineraries":[{"legs":[${legs.joinToString(",")}]}]}"""
    }

    @Test
    fun aNightPlanWhoseWalksMotisFlagsCancelledIsNotCancelled() {
        // The device case: every column "Fällt aus" under "Fahrplan". MOTIS flags the walk
        // between two rides "cancelled"; no ride is, and nothing carries live data.
        val journeys = TransitousSource("test").journeysOfPlan(nightPlan(subwayCancelled = false, subwayLive = false, walksCancelled = true), from, to)
        val journey = journeys.single()
        assertFalse("not every connection 'Fällt aus'", journey.cancelled)
        assertTrue(journey.legs.none { it.cancelled })
        assertFalse(journeysCarryRealtime(journeys))
    }

    @Test
    fun aWalkKeptCancelledNeverCancelsTheJourney() {
        // A journey kept before the fix (or from any source) with a walk flagged cancelled.
        val journey = TransitousSource("test").journeysOfPlan(nightPlan(subwayCancelled = false, subwayLive = false), from, to).single()
        val kept = journey.copy(legs = journey.legs.map { if (it.walking) it.copy(cancelled = true) else it })
        assertFalse(kept.cancelled)
    }

    @Test
    fun aRideCancelledByAFeedStaysCancelledWithOrWithoutLiveTimes() {
        // A realtime feed's cancellation of a scheduled run comes without "realTime" (nigiri cancel_run).
        for (live in listOf(false, true)) {
            val journey = TransitousSource("test").journeysOfPlan(nightPlan(subwayCancelled = true, subwayLive = live, walksCancelled = true), from, to).single()
            assertTrue(journey.cancelled)
            assertTrue(journey.rides.first().cancelled)
            assertTrue(journey.legs.filter { it.walking }.none { it.cancelled })
        }
    }

    @Test
    fun timesInNewYorkStayOnNewYorksClocks() {
        val journey = TransitousSource("test").journeysOfPlan(nightPlan(subwayCancelled = false, subwayLive = false), from, to).single()
        val subway = journey.rides.first()
        // 06:53 UTC is 01:53 at the stop (UTC-5 in December), whatever the phone's zone (Berlin).
        assertEquals(ZoneOffset.ofHours(-5), subway.departure.offset)
        assertEquals("01:53", localClock(subway.departure))
        assertTrue(subway.departure.isEqual(OffsetDateTime.parse("2026-12-12T06:53:00Z")))
        assertEquals("06:28", localClock(journey.arrival))
        assertTrue(journey.departure.isBefore(journey.arrival))
        // The arrival is not before the departure: nothing is "gone" or out of order.
        journey.legs.zipWithNext().forEach { (a, b) -> assertFalse(b.departure.isBefore(a.arrival.minusMinutes(1))) }
    }

    @Test
    fun newYorksSubwayOneIsNoU1() {
        val journey = TransitousSource("test").journeysOfPlan(nightPlan(subwayCancelled = false, subwayLive = false), from, to).single()
        assertEquals("1", journey.rides.first().line)
        assertEquals("subway", journey.rides.first().product)
        // The long-distance train by its number (rv108), not a made-up kind.
        assertEquals("67", journey.rides[1].line)
    }

    @Test
    fun rapidLettersOnlyWhereLinesAreWrittenSo() {
        assertTrue(motisRapidLetters("20261211_09:12_de-DELFI_123456", null))
        assertTrue(motisRapidLetters("20261211_09:12_at-Wiener-Linien_77", null))
        assertFalse(motisRapidLetters("20261211_25:40_us-ny-mta-subway_A1", null))
        assertFalse(motisRapidLetters("20261211_09:12_jp-odpt-tokyo-metro_X", null))
        // Without a feed tag: by where the ride runs.
        assertTrue(motisRapidLetters(null, 52.52 to 13.40))
        assertFalse(motisRapidLetters(null, 40.75 to -73.99))
        assertFalse(motisRapidLetters(null, 35.68 to 139.77))
        // Nothing known: as before.
        assertTrue(motisRapidLetters(null, null))
        assertEquals("U6", rapidLineName("6", "subway", motisRapidLetters("20261211_09:12_de-DELFI_1", null)))
        assertEquals("1", rapidLineName("1", "subway", motisRapidLetters("20261211_01:53_us-ny-mta-subway_1", null)))
        assertEquals("S1", rapidLineName("1", "suburban"))
    }

    @Test
    fun tokyoLinesGoByTheirNamesNotByInternalRunNumbers() {
        // ODPT-like feeds: no short name, the run's internal number as trip and display name.
        assertEquals("山手線", composeLineName("SUBURBAN", null, "10513664", "10513664", null, "山手線", "JR East"))
        assertEquals("山手線", composeLineName("RAIL", "", "6213480", "6213480", null, "山手線", "JR East"))
        assertEquals("Yamanote", composeLineName("RAIL", null, "10508974", null, null, "Yamanote Line", "JR East"))
        assertEquals("JY", composeLineName("RAIL", "JY", "10513664", "10513664", null, "山手線", "JR East"))
        // A named train keeps its own name.
        assertEquals("のぞみ1号", composeLineName("HIGHSPEED_RAIL", null, "のぞみ1号", "のぞみ1号", null, "東海道新幹線", "JR Central"))
        assertTrue(isInternalRunNumber("10513664"))
        assertFalse(isInternalRunNumber("021857"))
        assertFalse(isInternalRunNumber("9552"))
        assertEquals("9552", composeLineName("HIGHSPEED_RAIL", "", "9552", "9552", null, "", "SNCF"))
    }

    @Test
    fun aBoardCarriesLiveDataOnlyWithALiveRow() {
        fun row(delay: Int?, cancelled: Boolean = false) = Departure(
            line = "山手線", product = "suburban", direction = "Shinagawa", time = OffsetDateTime.parse("2026-12-11T21:00:00+09:00"),
            plannedTime = OffsetDateTime.parse("2026-12-11T21:00:00+09:00"), delaySeconds = delay, platform = null, cancelled = cancelled,
        )
        assertEquals(false, boardCarriesRealtime(listOf(row(null), row(null))))
        assertEquals(true, boardCarriesRealtime(listOf(row(null), row(0))))
        assertEquals(true, boardCarriesRealtime(listOf(row(null, cancelled = true))))
        assertNull(boardCarriesRealtime(emptyList()))
    }

    // ---- Ways along the stops (Warsaw) --------------------------------------------------------

    private val berlin = 52.5070 to 13.2790
    private val warsaw = 52.2250 to 20.9650
    private val kaunas = 54.8960 to 23.9180
    private val riga = 56.9460 to 24.1190
    private val munich = 48.1420 to 11.5600

    // A way in many points from [a] to [b].
    private fun line(a: Pair<Double, Double>, b: Pair<Double, Double>, n: Int = 40) =
        (0..n).map { i -> (a.first + (b.first - a.first) * i / n) to (a.second + (b.second - a.second) * i / n) }

    @Test
    fun aWayViaMunichBetweenBerlinAndWarsawIsDrawnAlongTheStops() {
        val detour = line(berlin, munich) + line(munich, berlin).drop(1) + line(berlin, warsaw).drop(1)
        val way = plausibleRidePath(detour, listOf(berlin, warsaw))
        assertEquals(listOf(berlin, warsaw), way)
        // The course of the whole run: the detour goes, the rest of the way stays.
        val run = detour + line(warsaw, kaunas).drop(1) + line(kaunas, riga).drop(1)
        val course = plausibleRidePath(run, listOf(berlin, warsaw, kaunas, riga), cut = false)
        assertEquals(berlin, course.first())
        assertEquals(riga, course.last())
        val far = course.maxOf { (lat, _) -> 52.6 - lat }
        assertTrue("no point down to Munich: $far", far < 1.0)
    }

    @Test
    fun aPlainWayStaysTheSameObject() {
        val plain = line(berlin, warsaw) + line(warsaw, kaunas).drop(1)
        assertSame(plain, plausibleRidePath(plain, listOf(berlin, warsaw, kaunas)))
        assertSame(plain, plausibleRidePath(plain, listOf(berlin, warsaw, kaunas), cut = false))
        // Too few stops or points: as it came.
        assertSame(plain, plausibleRidePath(plain, listOf(berlin)))
    }

    @Test
    fun aWayOfTheWholeRunIsCutToTheRide() {
        // The way starts in Munich, the ride is boarded in Berlin.
        val whole = line(munich, berlin) + line(berlin, warsaw).drop(1)
        val way = plausibleRidePath(whole, listOf(berlin, warsaw))
        assertTrue(groundDistance(way.first(), berlin) < 1_000.0)
        assertTrue(groundDistance(way.last(), warsaw) < 1_000.0)
        assertTrue(way.size > 2)
    }
}
