package io.github.jnbp.nextstop.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchCourseTest {
    private val t0 = 1_763_650_000_000L

    private fun stop(index: Int, delay: Int = 0) = WatchCourseStop(
        name = "Haltestelle Nummer $index (Potsdam)",
        id = "de:12054:900$index",
        latitude = 52.39 + index * 0.001,
        longitude = 13.06,
        planned = t0 + index * 60_000L,
        time = t0 + (index + delay) * 60_000L,
    )

    @Test
    fun theFormatIsTheWatchs() {
        val json = watchCourseJson("tr:x", listOf(stop(0), stop(1, delay = 2), stop(2).copy(cancelled = true)))
        assertEquals("tr:x", json.getString("trip"))
        val stops = json.getJSONArray("stops")
        assertEquals("Haltestelle Nummer 0 (Potsdam)", stops.getJSONObject(0).getString("n"))
        assertFalse(stops.getJSONObject(0).has("p"))
        assertEquals(t0 + 60_000L, stops.getJSONObject(1).getLong("p"))
        assertEquals(t0 + 3 * 60_000L, stops.getJSONObject(1).getLong("t"))
        assertTrue(stops.getJSONObject(2).getBoolean("x"))
        assertFalse(json.has("path"))
    }

    @Test
    fun aLongCourseStaysUnderTheLimitAroundTheDeparture() {
        val stops = (0 until 300).map { stop(it) }
        val json = watchCourseJson("tr:x", stops, path = (0 until 1000).map { 52.0 + it * 0.0001 to 13.0 + (it % 7) * 0.0001 }, around = 150)
        assertTrue(json.toString().toByteArray().size <= WATCH_COURSE_MAX_BYTES)
        assertFalse(json.has("path"))
        val names = (0 until json.getJSONArray("stops").length()).map { json.getJSONArray("stops").getJSONObject(it).getString("n") }
        assertTrue("Haltestelle Nummer 150 (Potsdam)" in names)
    }

    @Test
    fun theStopsAroundTheDepartureKeepTheEnds() {
        val stops = (0 until 10).map { stop(it) }
        assertEquals((0 until 4).toList(), stopsAround(stops, 0, 4).map { it.id!!.removePrefix("de:12054:900").toInt() })
        assertEquals((6 until 10).toList(), stopsAround(stops, 9, 4).map { it.id!!.removePrefix("de:12054:900").toInt() })
        assertEquals((3 until 7).toList(), stopsAround(stops, 5, 4).map { it.id!!.removePrefix("de:12054:900").toInt() })
    }

    @Test
    fun aWayIsThinnedButKeepsItsEndsAndCorners() {
        // A straight line with one corner: the corner and both ends stay.
        val way = (0..500).map { 52.0 + it * 0.00001 to 13.0 } + (1..500).map { 52.005 to 13.0 + it * 0.00001 }
        val thin = thinCoursePath(way, WATCH_COURSE_MAX_PATH)
        assertTrue(thin.size <= WATCH_COURSE_MAX_PATH)
        assertEquals(way.first(), thin.first())
        assertEquals(way.last(), thin.last())
        assertTrue(52.005 to 13.0 in thin)
        // A short way stays as it is.
        assertEquals(way.take(10), thinCoursePath(way.take(10), WATCH_COURSE_MAX_PATH))
    }

    @Test
    fun aWindingWayIsThinnedToTheMost() {
        val way = (0 until 5000).map { 52.0 + it * 0.0001 to 13.0 + kotlin.math.sin(it / 3.0) * 0.001 }
        assertTrue(thinCoursePath(way, WATCH_COURSE_MAX_PATH).size <= WATCH_COURSE_MAX_PATH)
    }

    private val positions = listOf(
        WatchSpotPosition(52.50, 13.40, bus = true, tram = false, number = "1", lines = setOf("M41", "248")),
        WatchSpotPosition(52.51, 13.41, bus = true, tram = false, number = "2", lines = setOf("M41")),
        WatchSpotPosition(52.52, 13.42, bus = false, tram = true, number = "3", lines = setOf("M10")),
        WatchSpotPosition(52.53, 13.43, bus = true, tram = false, number = null, lines = setOf("N2")),
    )

    @Test
    fun aBusLeavesFromThePositionWithItsNumber() {
        assertEquals(52.51 to 13.41, departureSpotAmong("bus", "2", "M41", positions))
        // A tram's number is matched among the tram positions only.
        assertNull(departureSpotAmong("bus", "3", "M10", positions))
        assertEquals(52.52 to 13.42, departureSpotAmong("tram", "3", "M 10", positions))
    }

    @Test
    fun withoutANumberTheOnlyPositionOfTheLineCounts() {
        assertEquals(52.50 to 13.40, departureSpotAmong("bus", null, "248", positions))
        assertEquals(52.53 to 13.43, departureSpotAmong("bus", "9", "N2", positions))
        // Two positions serve the M41: not clear.
        assertNull(departureSpotAmong("bus", null, "M41", positions))
    }

    @Test
    fun trainsNeverMatchAStopPosition() {
        assertNull(departureSpotAmong("suburban", "1", "S5", positions))
        assertNull(departureSpotAmong("subway", "2", "U2", positions))
    }
}
