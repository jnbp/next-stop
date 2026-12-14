package io.github.jnbp.nextstop.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv106: Next Stop answers wherever Transitous has data, not only in Europe: the start page,
 * the position, nearby stops, the widget and the search all go by inWideArea / covers.
 */
class WorldReachTest {
    private val covered = mapOf(
        "New York" to (40.750 to -73.993),
        "Tokyo" to (35.681 to 139.767),
        "Sydney" to (-33.870 to 151.207),
        "Auckland" to (-36.848 to 174.763),
        "Toronto" to (43.645 to -79.380),
        "Sao Paulo" to (-23.550 to -46.633),
        "Mountain View" to (37.420 to -122.080),
        "Honolulu" to (21.307 to -157.858),
        "Anchorage" to (61.218 to -149.900),
        "Singapore" to (1.290 to 103.850),
        "Cape Town" to (-33.925 to 18.424),
        "Mexico City" to (19.432 to -99.133),
        "Seoul" to (37.554 to 126.970),
        "Mumbai" to (18.940 to 72.835),
        "Saint-Denis, Réunion" to (-20.882 to 55.450),
        "Fort-de-France, Martinique" to (14.604 to -61.067),
        "Las Palmas, Canary Islands" to (28.124 to -15.430),
        "Funchal, Madeira" to (32.650 to -16.908),
    )

    private val nowhere = mapOf(
        "Ulaanbaatar (Mongolia has no feed)" to (47.918 to 106.917),
        "the middle of the Pacific" to (0.0 to -150.0),
        "Antarctica" to (-80.0 to 0.0),
        "Abeche (Chad has no feed)" to (13.83 to 20.83),
    )

    @Test
    fun placesOnEveryContinentWithTransitousDataAreCovered() {
        covered.forEach { (name, at) ->
            assertTrue(name, inWideArea(at.first, at.second))
            assertTrue(name, SourcePolicy.covers(DataSource.Transitous, at.first, at.second))
            // The app's own Berlin source stays in its area.
            assertFalse(name, SourcePolicy.covers(DataSource.Bvg, at.first, at.second))
        }
        assertEquals(listOf("US"), reachCountriesAt(40.750, -73.993))
        assertEquals(listOf("JP"), reachCountriesAt(35.681, 139.767))
    }

    @Test
    fun theHonestNoDataStaysWhereNothingCovers() {
        nowhere.forEach { (name, at) -> assertFalse(name, inWideArea(at.first, at.second)) }
    }

    @Test
    fun europeIsCoveredAsBefore() {
        // Every point of the box that was the whole area before rv106 still counts.
        var latitude = 34.0
        while (latitude <= 71.5) {
            var longitude = -25.0
            while (longitude <= 45.0) {
                assertTrue("$latitude,$longitude", inWideArea(latitude, longitude))
                longitude += 2.5
            }
            latitude += 2.5
        }
        assertTrue(inEurope(52.52, 13.40))
        assertFalse(inEurope(40.75, -73.99))
    }

    @Test
    fun theCountriesAreThoseOfTheFeedList() {
        val asset = listOf(File("app/src/main/assets/region-coverage.json"), File("src/main/assets/region-coverage.json")).first { it.isFile }
        val table = parseRegionCoverage(asset.readText())
        assertTrue("the table has countries", table.countryCodes.size > 50)
        // A country Transitous lists without a box would stay "no data"; a box without a feed would promise data.
        assertEquals(table.countryCodes.sorted(), TRANSITOUS_REACH.keys.sorted())
    }

    @Test
    fun theBoxesAreSane() {
        TRANSITOUS_REACH.forEach { (country, boxes) ->
            assertTrue(country, boxes.isNotEmpty())
            boxes.forEach { box ->
                assertTrue(country, box.south < box.north && box.west < box.east)
                assertTrue(country, box.south >= -90.0 && box.north <= 90.0 && box.west >= -180.0 && box.east <= 180.0)
            }
        }
    }
}
