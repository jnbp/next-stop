package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv62: what withoutStationPlaces must keep. Only a place named as a stop with its sign is the
 * station; a sight, square or town hall that shares the plain name of its station or bus stop is
 * a destination of its own. Addresses of one street close together are different houses, also
 * in the provider's form "PLZ Town-District, Street N" (all alike before the comma).
 */
class StationPlaceKeepTest {
    private fun stop(name: String, lat: Double, lon: Double) = Stop("bvg:$name", name, lat, lon, null, setOf("suburban"))
    private fun poi(name: String, lat: Double, lon: Double) = Stop("osm:N$name", name, lat, lon, null, kind = PlaceKind.Poi, detail = "Berlin")
    private fun address(name: String, lat: Double, lon: Double) = Stop("address:$name", name, lat, lon, null, kind = PlaceKind.Address)

    @Test
    fun aSightOfTheStationsPlainNameStays() {
        val station = stop("S+U Brandenburger Tor (Berlin)", 52.5163, 13.3812)
        val gate = poi("Brandenburger Tor", 52.5163, 13.3777)
        assertEquals(listOf(station, gate), withoutStationPlaces(listOf(station, gate)))
        val busStop = stop("Schloss Charlottenburg (Berlin)", 52.5195, 13.2950)
        val palace = poi("Schloss Charlottenburg", 52.5208, 13.2958)
        assertEquals(listOf(busStop, palace), withoutStationPlaces(listOf(busStop, palace)))
        val square = address("Alexanderplatz", 52.5218, 13.4130)
        val alex = stop("S+U Alexanderplatz Bhf (Berlin)", 52.5219, 13.4132)
        assertEquals(listOf(alex, square), withoutStationPlaces(listOf(alex, square)))
    }

    @Test
    fun aPlaceWithTheSignIsTheStation() {
        val station = stop("S Adlershof (Berlin)", 52.435104, 13.54055)
        val sign = address("S Adlershof", 52.435296, 13.540561)
        assertEquals(listOf(station), withoutStationPlaces(listOf(station, sign)))
    }

    @Test
    fun housesOfOneStreetStay() {
        val houses = listOf(
            address("13353 Berlin-Wedding, Torfstr. 1", 52.5430, 13.3530),
            address("13353 Berlin-Wedding, Torfstr. 12", 52.5433, 13.3534),
            address("13353 Berlin-Wedding, Torfstr. 17", 52.5435, 13.3537),
        )
        assertEquals(houses, withoutStationPlaces(houses))
        val one = address("Friedrichstraße 1", 52.4990, 13.3910)
        val ten = address("Friedrichstraße 10", 52.4993, 13.3911)
        assertEquals(listOf(one, ten), withoutStationPlaces(listOf(one, ten)))
        val street = address("Karl-Marx-Allee", 52.5180, 13.4370)
        val house = address("Karl-Marx-Allee 3", 52.5181, 13.4372)
        assertEquals(listOf(street, house), withoutStationPlaces(listOf(street, house)))
    }

    @Test
    fun oneSpotFoundTwiceStillShowsOnce() {
        val a = poi("Alexa", 52.5196, 13.4150)
        val b = poi("Alexa Shopping Center", 52.5197, 13.4151)
        assertEquals(listOf(a), withoutStationPlaces(listOf(a, b)))
        assertTrue(oneSpot(address("Street 12", 52.5, 13.4), address("Street 12, District", 52.5, 13.4001)))
        assertFalse(oneSpot(address("Street 1", 52.5, 13.4), address("Street 10", 52.5, 13.4001)))
    }

    @Test
    fun theEntrancesOfAStationAreNotItsArea() {
        val platform = OsmPlatform(52.435507 to 13.540423, 52.434268 to 13.542249, "3;4", "1", listOf("S8"))
        val station = OsmStation("Adlershof", listOf("900193002"), "S", 52.434735, 13.541557, listOf(platform), emptyList(), emptyList())
        assertEquals(listOf(station.position, platform.a, platform.b), stationAreaPoints(station))
        // A shop 50 m from an entrance on the street, 120 m from the stop, keeps its walk.
        assertFalse(walkStaysInStation("S Adlershof (Berlin)", 52.435104 to 13.54055, "Bäckerei", 52.4361 to 13.5400, stationAreaPoints(station)))
    }

    @Test
    fun aSquareOrHallOfThePlainNameKeepsItsWalk() {
        // The square beside the station, 60 m from its stop but not within its platforms.
        assertFalse(walkStaysInStation("S+U Alexanderplatz Bhf (Berlin)", 52.5219 to 13.4132, "Alexanderplatz", 52.5214 to 13.4127))
        assertFalse(walkStaysInStation("Philharmonie (Berlin)", 52.5100 to 13.3700, "Philharmonie", 52.5098 to 13.3699))
        assertTrue(walkStaysInStation("S+U Alexanderplatz Bhf (Berlin)", 52.5219 to 13.4132, "S+U Alexanderplatz Bhf", 52.5220 to 13.4130))
    }
}
