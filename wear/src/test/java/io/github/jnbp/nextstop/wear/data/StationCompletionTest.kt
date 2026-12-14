package io.github.jnbp.nextstop.wear.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv194: a station near the watch is shown whole whatever the provider's order: one that says
 * of itself that it is only a part of a station is looked up once by its name, a whole one never.
 */
class StationCompletionTest {
    // The user stands at the tram stop of Alexanderplatz.
    private val userLat = 52.522100
    private val userLon = 13.413300

    private val alexTram = Place(
        "900100026", "U Alexanderplatz [Tram] (Berlin)", 52.522400, 13.412600, distanceMeters = 96,
        lines = listOf(StopLine("M4", "tram"), StopLine("M5", "tram"), StopLine("M6", "tram")), products = listOf("tram"),
    )
    private val alex = Place("900100003", "S+U Alexanderplatz Bhf (Berlin)", 52.521536, 13.412089, products = listOf("suburban", "subway", "tram", "bus", "regional"))
    private val alexU8 = Place("900100705", "S+U Alexanderplatz Bhf (Berlin) [U8]", 52.521200, 13.412700, products = listOf("subway"))

    // Stops of other names in the streets around, as the provider lists them before the station.
    private val streets = (1..19).map { n ->
        Place("9001009$n", "Street Stop $n (Berlin)", 52.5221 + n * 0.0004, 13.4133 + n * 0.0004, distanceMeters = 100 + n * 10, products = listOf("bus"))
    }

    private class Counter(val answer: (String, Boolean) -> List<Place>) {
        val asked = ArrayList<Pair<String, Boolean>>()
        suspend fun lookUp(term: String, transitous: Boolean): List<Place> {
            asked += term to transitous
            return answer(term, transitous)
        }
    }

    private fun run(places: List<Place>, counter: Counter, complete: Int = STATION_COMPLETE_NEAREST, lat: Double = userLat, lon: Double = userLon) =
        runBlocking { completedStations(places, lat, lon, complete) { term, transitous -> counter.lookUp(term, transitous) } }

    @Test
    fun aPartOfAStationIsMadeWholeByOneLookupOfItsName() {
        StationParts.clear()
        // Far from here, another "Alexanderplatz": not part of this station, never shown.
        val elsewhere = Place("x1", "Alexanderplatz", 52.60, 13.50, products = listOf("bus"))
        val counter = Counter { _, _ -> listOf(alex, alexU8, elsewhere) }
        val stations = run(listOf(alexTram) + streets, counter)
        assertEquals(listOf("Alexanderplatz" to false), counter.asked)
        val first = stations.first()
        // The station stands for it, with its trains, and the tram stop is one of it.
        assertEquals("900100003", first.place.id)
        assertEquals("S+U Alexanderplatz Bhf (Berlin)", first.place.name)
        assertTrue(first.members.any { it.id == "900100026" })
        assertTrue(first.place.products.containsAll(listOf("suburban", "subway", "tram")))
        // The distance stays the one to the nearest stop of it, the tram stop.
        assertEquals(96, first.place.distanceMeters)
        assertFalse(stations.any { station -> (listOf(station.place) + station.members).any { it.id == "x1" } })
    }

    @Test
    fun aWholeStationIsNeverLookedUp() {
        StationParts.clear()
        val counter = Counter { _, _ -> error("no lookup for a whole station") }
        val tramByName = Place("900100024", "S+U Alexanderplatz/Dircksenstr. (Berlin)", 52.521468, 13.412211, distanceMeters = 96, products = listOf("tram"))
        val stations = run(listOf(tramByName, alex.copy(distanceMeters = 140), alexU8.copy(distanceMeters = 110)) + streets, counter)
        assertEquals(0, counter.asked.size)
        assertEquals("900100003", stations.first().place.id)
    }

    @Test
    fun berlinHbfIsFoundWhenItsBusBaysFillTheAnswer() {
        StationParts.clear()
        // Standing at the bus station of Berlin Hauptbahnhof: twenty bays named after the
        // station, the station's own stops beyond the first twenty of the provider's answer.
        val bays = (1..20).map { n ->
            Place("90000310$n", "S+U Berlin Hauptbahnhof [Bus Invalidenstr. $n]", 52.52600 + n * 0.00002, 13.36900 + n * 0.00002, distanceMeters = 20 + n, products = listOf("bus"))
        }
        val hbf = Place("900003201", "S+U Berlin Hauptbahnhof", 52.525592, 13.369545, products = listOf("express", "regional", "suburban", "subway", "bus"))
        val deep = Place("900003200", "S+U Berlin Hauptbahnhof [Gleis 1-8]", 52.524900, 13.369200, products = listOf("express", "regional"))
        val counter = Counter { term, _ -> if (term == "Berlin Hauptbahnhof") listOf(hbf, deep) else emptyList() }
        val stations = run(bays, counter, lat = 52.52600, lon = 13.36900)
        assertEquals(listOf("Berlin Hauptbahnhof" to false), counter.asked)
        val first = stations.first()
        assertEquals("900003201", first.place.id)
        assertTrue(first.place.products.containsAll(listOf("express", "regional", "suburban")))
        assertTrue(first.members.any { it.id == "900003200" })
    }

    @Test
    fun aTransitousStationOfPlatformsOnlyIsLookedUpAtTransitous() {
        StationParts.clear()
        // Leipzig Hbf from Transitous: only platforms of the stop place among the nearest stops.
        val platform = Place("tr:de-DELFI_de:14713:8010205:2:12", "Leipzig Hbf, Gleis 12", 51.345700, 12.382300, distanceMeters = 40, products = listOf("suburban"))
        val platform2 = Place("tr:de-DELFI_de:14713:8010205:1:3", "Leipzig Hbf, Gleis 3", 51.345300, 12.381800, distanceMeters = 60, products = listOf("regional"))
        val station = Place("tr:de-DELFI_de:14713:8010205", "Leipzig Hbf", 51.345400, 12.381900, products = listOf("express", "regional", "suburban"))
        val counter = Counter { _, transitous -> if (transitous) listOf(station) else emptyList() }
        val stations = run(listOf(platform, platform2), counter, lat = 51.3460, lon = 12.3825)
        assertEquals(listOf("Leipzig Hbf" to true), counter.asked)
        val all = (listOf(stations.first().place) + stations.first().members).map { it.id }.toSet()
        assertEquals(setOf(platform.id, platform2.id, station.id), all)
        assertTrue(stations.first().place.products.contains("express"))
    }

    @Test
    fun aStationIsLookedUpOnceAndAFailureIsNotAskedAgainAndAgain() {
        StationParts.clear()
        var calls = 0
        val counter = Counter { _, _ -> calls++; listOf(alex) }
        repeat(5) { run(listOf(alexTram) + streets, counter) }
        assertEquals(1, calls)
        // Without network: one try, then the station stays as found for a while.
        StationParts.clear()
        var failed = 0
        repeat(5) {
            runBlocking {
                completedStations(listOf(alexTram), userLat, userLon, 1) { _, _ -> failed++; throw java.io.IOException("offline") }
            }
        }
        assertEquals(1, failed)
    }

    @Test
    fun onlyTheNearestStationsAreMadeWhole() {
        StationParts.clear()
        // Three partial stations; with complete = 1 only the nearest is looked up.
        val a = Place("a1", "U Aaa [Tram]", 52.50, 13.40, distanceMeters = 10, products = listOf("tram"))
        val b = Place("b1", "U Bbb [Tram]", 52.51, 13.41, distanceMeters = 900, products = listOf("tram"))
        val counter = Counter { _, _ -> emptyList() }
        run(listOf(a, b), counter, complete = 1)
        assertEquals(listOf("Aaa" to false), counter.asked)
    }

    @Test
    fun partialStationsAreToldByTheirOwnNames() {
        fun station(name: String, vararg products: String) = NearbyStation(Place("1", name, 52.0, 13.0, products = products.toList()))
        assertTrue(stationLooksPartial(station("U Alexanderplatz [Tram]", "tram")))
        assertTrue(stationLooksPartial(station("S+U Berlin Hauptbahnhof [Bus Invalidenstr.]", "bus")))
        assertTrue(stationLooksPartial(station("U Alexanderplatz", "tram", "bus")))
        assertTrue(stationLooksPartial(station("S+U Frankfurter Allee", "subway")))
        assertFalse(stationLooksPartial(station("S+U Frankfurter Allee (Berlin)", "suburban", "subway", "tram")))
        assertFalse(stationLooksPartial(station("Kaiserin-Augusta-Str. (Berlin)", "bus")))
        assertFalse(stationLooksPartial(station("Leipzig Hbf", "regional")))
        assertEquals("Alexanderplatz", stationSearchTerm("U Alexanderplatz [Tram]"))
        assertEquals("Alexanderplatz", stationSearchTerm("S+U Alexanderplatz Bhf (Berlin) [U8]"))
        assertEquals("Berlin Hauptbahnhof", stationSearchTerm("S+U Berlin Hauptbahnhof [Bus Invalidenstr.]"))
        assertEquals("Leipzig Hbf", stationSearchTerm("Leipzig Hbf, Gleis 12"))
    }

    @Test
    fun aStationIsNamedAsOnThePhoneBeforeItIsShortened() {
        // The tapped station's header: "S+U Alexanderplatz" where it fits, as on the phone, not "Alexanderplatz" at once.
        assertEquals(
            listOf("S+U Alexanderplatz Bhf (Berlin)", "S+U Alexanderplatz", "Alexanderplatz"),
            stopNameWordings("S+U Alexanderplatz Bhf (Berlin)", home = "Berlin"),
        )
    }
}
