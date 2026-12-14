package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv190: the stops near the watch, one place per station, by the phone's rules. */
class NearbyStationsTest {
    private val rail = listOf("suburban", "subway", "regional")

    // S+U Alexanderplatz as BVG lists it nearby: the station, a part of it under a number of its
    // own, the trams of Dircksenstraße beside it (20 m) and the bus stop in Karl-Liebknecht-Straße
    // (230 m: a sign of its own on the map, but named as a part of the station, so in the list
    // of stations near the user one of it, rv195).
    private val alex = Place(
        "900100003", "S+U Alexanderplatz Bhf (Berlin)", 52.521536, 13.412089, distanceMeters = 140,
        lines = listOf(StopLine("S5", "suburban"), StopLine("U2", "subway"), StopLine("RE1", "regional")),
        products = rail + "bus" + "tram",
    )
    private val alexU8 = Place("900100705", "S+U Alexanderplatz Bhf (Berlin) [U8]", 52.5212, 13.4127, distanceMeters = 110, lines = listOf(StopLine("U8", "subway")), products = listOf("subway"))
    private val alexTram = Place(
        "900100024", "S+U Alexanderplatz/Dircksenstr. (Berlin)", 52.521468, 13.412211, distanceMeters = 96,
        lines = listOf(StopLine("M4", "tram"), StopLine("M5", "tram"), StopLine("M6", "tram")), products = listOf("tram"),
    )
    private val alexBus = Place("900100031", "S+U Alexanderplatz (Bln) [Bus K.-Liebknecht-Str]", 52.521817, 13.408531, distanceMeters = 300, lines = listOf(StopLine("100", "bus")), products = listOf("bus"))

    @Test
    fun aBerlinStationIsOnePlaceWithAllItsProducts() {
        val stations = nearbyStationsOf(listOf(alexTram, alexU8, alex, alexBus))
        assertEquals(1, stations.size)
        val station = stations[0]
        // The station stands for it, not the nearest tram stop: its name, its id.
        assertEquals("900100003", station.place.id)
        assertEquals("S+U Alexanderplatz Bhf (Berlin)", station.place.name)
        assertEquals(setOf("900100705", "900100024", "900100031"), station.members.map { it.id }.toSet())
        // The products and lines of all, rail first; the distance of the nearest stop.
        assertEquals(listOf("suburban", "subway", "tram", "bus", "regional"), station.place.products)
        assertEquals(listOf("S5", "U2", "U8", "M4", "M5", "M6", "100", "RE1"), station.place.lines.map { it.name })
        assertEquals(96, station.place.distanceMeters)
    }

    @Test
    fun thePartsNamedAfterAStationJoinItFartherThanTheMapsSign() {
        // rv195, the store run of 14 December: the user right at the tram and bus stops of
        // Alexanderplatz in Grunerstraße, some 200 m from the station. On the map they keep a sign
        // of their own (farther than STREET_STOP_OWN_SIGN_METERS); the start card showed them alone
        // as "U Alexanderplatz · Tram" with their trams and buses.
        val tram = Place("900100005", "U Alexanderplatz [Tram] (Berlin)", 52.522600, 13.413600, distanceMeters = 96,
            lines = listOf(StopLine("M4", "tram"), StopLine("M5", "tram"), StopLine("M6", "tram")), products = listOf("tram"))
        val bus = Place("900100707", "U Alexanderplatz [Bus Grunerstr.] (Berlin)", 52.521900, 13.414300, distanceMeters = 110,
            lines = listOf(StopLine("248", "bus")), products = listOf("bus"))
        // A bus stop in the street named after no station stays a place of its own.
        val other = Place("900100040", "Rathausstr. (Berlin)", 52.520900, 13.413900, distanceMeters = 150,
            lines = listOf(StopLine("300", "bus")), products = listOf("bus"))
        val stations = nearbyStationsOf(listOf(tram, bus, other, alex.copy(distanceMeters = 260)))
        val station = stations[0]
        assertEquals("900100003", station.place.id)
        assertEquals("S+U Alexanderplatz Bhf (Berlin)", station.place.name)
        assertEquals(setOf("900100005", "900100707"), station.members.map { it.id }.toSet())
        assertEquals(listOf("suburban", "subway", "tram", "bus", "regional"), station.place.products)
        assertEquals(96, station.place.distanceMeters)
        assertEquals(listOf("900100003", "900100040"), stations.map { it.place.id })
    }

    @Test
    fun aPartNamedAfterAStationTooFarOffStaysApart() {
        // A "[Bus …]" stop of the name 600 m from the station: no part of it any more.
        val far = Place("900100777", "U Alexanderplatz [Bus Mollstr.] (Berlin)", 52.526500, 13.415000, distanceMeters = 40, products = listOf("bus"))
        val stations = nearbyStationsOf(listOf(far, alex.copy(distanceMeters = 600)))
        assertEquals(listOf("900100777", "900100003"), stations.map { it.place.id })
    }

    @Test
    fun busStopsOfOneNameAcrossTheStreetAreOnePlace() {
        // The two directions of a bus stop, 40 m apart, numbers of their own.
        val one = Place("900044101", "Kaiserin-Augusta-Str. (Berlin)", 52.466300, 13.385000, distanceMeters = 60, lines = listOf(StopLine("184", "bus")), products = listOf("bus"))
        val other = Place("900044151", "Kaiserin-Augusta-Str. (Berlin)", 52.466650, 13.385100, distanceMeters = 85, lines = listOf(StopLine("184", "bus"), StopLine("N84", "bus")), products = listOf("bus"))
        val stations = nearbyStationsOf(listOf(one, other))
        assertEquals(1, stations.size)
        assertEquals("900044101", stations.single().place.id)
        assertEquals(listOf("184", "N84"), stations.single().place.lines.map { it.name })
        assertEquals(60, stations.single().place.distanceMeters)
    }

    @Test
    fun aStationOfTransitousOutsideBerlinIsOnePlace() {
        // Leipzig Hbf from Transitous (no products named): the stop place and a platform of it.
        val station = Place("tr:de-DELFI_de:14713:8010205", "Leipzig Hbf", 51.345400, 12.381900, distanceMeters = 120)
        val platform = Place("tr:de-DELFI_de:14713:8010205:2:12", "Leipzig Hbf, Gleis 12", 51.345700, 12.382300, distanceMeters = 90)
        // A tram stop in front of it, named after it, 90 m off.
        val tram = Place("tr:de-DELFI_de:14713:1047", "Leipzig, Hauptbahnhof", 51.344700, 12.381200, distanceMeters = 150)
        val stations = nearbyStationsOf(listOf(platform, station, tram))
        // The stop place and its platform are one place (the first listed stands for it, as on the phone).
        assertEquals(setOf(station.id, platform.id), (listOf(stations[0].place) + stations[0].members).map { it.id }.toSet())
        assertEquals(90, stations[0].place.distanceMeters)
        // The tram stop of another stop place in the street keeps a place of its own.
        assertEquals(tram.id, stations[1].place.id)
    }

    @Test
    fun twoStationsOfSimilarNamesStayApart() {
        // Two stations a short walk apart whose names start alike: two places.
        val allee = Place("900120001", "S+U Frankfurter Allee (Berlin)", 52.513600, 13.475300, distanceMeters = 100, products = listOf("suburban", "subway"))
        val tor = Place("900120008", "U Frankfurter Tor (Berlin)", 52.515400, 13.475000, distanceMeters = 250, products = listOf("subway"))
        assertEquals(2, nearbyStationsOf(listOf(allee, tor)).size)
        // A station and the one of the town's district of the same first word ("Herne", "Herne Mitte").
        val herne = Place("a", "Herne", 51.5440, 7.2190, distanceMeters = 10, products = listOf("regional"))
        val herneMitte = Place("b", "Herne Mitte", 51.5450, 7.2195, distanceMeters = 120, products = listOf("subway"))
        assertEquals(2, nearbyStationsOf(listOf(herne, herneMitte)).size)
    }

    @Test
    fun addressesStayAsTheyAre() {
        val address = Place("address:52.52,13.41", "Karl-Liebknecht-Str. 1", 52.52, 13.41, kind = PlaceKind.Address, distanceMeters = 5)
        val stations = nearbyStationsOf(listOf(alex, address))
        assertEquals(listOf(address.id, alex.id), stations.map { it.place.id })
    }

    @Test
    fun theOtherStopsOfAStationAreRememberedForItsDepartures() {
        val shown = nearbyStations(listOf(alexTram, alex, alexU8), limit = 1)
        assertEquals(listOf("900100003"), shown.map { it.id })
        assertEquals(setOf("900100705", "900100024"), StationMembers.of("900100003").map { it.id }.toSet())
        assertTrue(StationMembers.of("900100024").isEmpty())
    }

    @Test
    fun theBoardOfAStationHasEachRunOnceByTime() {
        fun run(line: String, minute: Long, trip: String?) = Departure(line, "subway", "S+U Pankow", minute * 60_000, 0, null, false, plannedTime = minute * 60_000, tripId = trip)
        val main = listOf(run("U2", 3, "a"), run("U2", 13, "b"))
        val part = listOf(run("U8", 5, "c"), run("U2", 3, "a"))
        val board = stationBoard(listOf(main, part))
        assertEquals(listOf("a", "c", "b"), board.map { it.tripId })
    }

    @Test
    fun theStartCardAsksForEnoughStopsToFindTheWholeStation() {
        // rv193: BVG's nearby stops from a spot at the side of S+U Alexanderplatz, nearest first:
        // the tram stop of the station, then bus stops of other names in the streets around,
        // the station itself only seventh. The start page asked for 3 stations, so for 6 stops.
        val tram = Place(
            "900100026", "U Alexanderplatz [Tram] (Berlin)", 52.522400, 13.412600, distanceMeters = 96,
            lines = listOf(StopLine("M4", "tram"), StopLine("M5", "tram"), StopLine("M6", "tram")), products = listOf("tram"),
        )
        fun bus(id: String, name: String, lat: Double, lon: Double, metres: Int) =
            Place(id, name, lat, lon, distanceMeters = metres, lines = listOf(StopLine("248", "bus")), products = listOf("bus"))
        val street = listOf(
            bus("900100516", "Spandauer Str./Marienkirche (Berlin)", 52.520700, 13.408400, 150),
            bus("900100517", "Memhardstr. (Berlin)", 52.523600, 13.411100, 155),
            bus("900100518", "Rathausstr. (Berlin)", 52.519400, 13.410800, 160),
            bus("900100519", "Karl-Liebknecht-Str./Memhardstr. (Berlin)", 52.523800, 13.410600, 165),
            bus("900100520", "Berolinastr. (Berlin)", 52.523300, 13.417900, 170),
        )
        val station = alex.copy(distanceMeters = 175)
        val raw = listOf(tram) + street + station + alexU8.copy(distanceMeters = 180)
        // Six stops: the station is not among them, the nearest place is the tram stop alone.
        val six = nearbyStations(raw.take(6), limit = 3)
        assertEquals("900100026", six.first().id)
        assertEquals(listOf("tram"), six.first().products)
        // Asked for as many as the stations need: the tram stop is a part of the station.
        val asked = stationLookupSize(3)
        assertTrue(asked >= raw.size)
        val nearest = nearbyStations(raw.take(asked), limit = 3).first()
        assertEquals("900100003", nearest.id)
        assertEquals("S+U Alexanderplatz Bhf (Berlin)", nearest.name)
        assertTrue(nearest.products.containsAll(listOf("suburban", "subway", "tram", "bus", "regional")))
        assertEquals(96, nearest.distanceMeters)
    }

    @Test
    fun everyStationLookupAsksForAtLeastTwentyStops() {
        assertEquals(20, stationLookupSize(1))
        assertEquals(20, stationLookupSize(3))
        assertEquals(20, stationLookupSize(10))
        assertEquals(40, stationLookupSize(20))
    }
}
