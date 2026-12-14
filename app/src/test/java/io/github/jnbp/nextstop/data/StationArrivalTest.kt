package io.github.jnbp.nextstop.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r62: the last walk of a journey whose destination is the station itself is no walk. The case
 * of the UI walkthrough of 7 Dec 2026 (15-journey-foot): the S8 arrives at S Adlershof platform 3
 * and the destination is the place "S Adlershof" (the station's bus stop sign in OpenStreetMap);
 * the detail said "Walk 4' to S Adlershof". Positions: BVG's stop and the bundled station data
 * (osm-berlin.json: station Adlershof, stop area S Adlershof).
 */
class StationArrivalTest {
    private val stopAt = 52.435104 to 13.54055
    private val platform = OsmPlatform(52.435507 to 13.540423, 52.434268 to 13.542249, "3;4", "1", listOf("S8", "S9"))
    private val points = listOf(52.434735 to 13.541557, platform.a, platform.b, 52.433962 to 13.541818, 52.434264 to 13.542398, 52.434669 to 13.53968)

    @Test
    fun aPlaceOfTheStationsNameRightThereIsTheStation() {
        assertTrue(walkStaysInStation("S Adlershof (Berlin)", stopAt, "S Adlershof", 52.435296 to 13.540561, points))
        // Its address form, with the town after a comma, too.
        assertTrue(walkStaysInStation("S Adlershof (Berlin)", stopAt, "S Adlershof, Berlin", 52.43513 to 13.540781))
    }

    @Test
    fun aPlaceInsideTheStationAreaIsTheStationWhateverItsName() {
        assertTrue(walkStaysInStation("S Adlershof (Berlin)", stopAt, "Bahnhofsvorplatz", 52.4350 to 13.5410, points))
    }

    @Test
    fun anotherStopOrAPlaceFartherAwayKeepsItsWalk() {
        // The bus stop "S Adlershof/Franz-Ehrlich-Straße" is about 140 m away and another stop.
        assertFalse(walkStaysInStation("S Adlershof (Berlin)", stopAt, "S Adlershof/Franz-Ehrlich-Straße", 52.434018 to 13.539401, points))
        // The same name 400 m away is no part of the station.
        assertFalse(walkStaysInStation("S Adlershof (Berlin)", stopAt, "S Adlershof", 52.4385 to 13.5405, points))
        // Without positions nothing is known.
        assertFalse(walkStaysInStation("S Adlershof (Berlin)", null, "S Adlershof", 52.435296 to 13.540561, points))
        assertFalse(walkStaysInStation("S Adlershof (Berlin)", stopAt, "S Adlershof", null, points))
    }

    @Test
    fun theAreaOfAStationIsItsMiddlePlatformEndsAndEntrances() {
        val station = OsmStation("Adlershof", listOf("900193002"), "S", 52.434735, 13.541557, listOf(platform), emptyList(), emptyList())
        assertTrue(stationAreaPoints(station).containsAll(listOf(station.position, platform.a, platform.b)))
        assertTrue(stationAreaPoints(null).isEmpty())
    }
}
