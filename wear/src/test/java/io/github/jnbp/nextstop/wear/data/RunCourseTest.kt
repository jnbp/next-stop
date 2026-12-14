package io.github.jnbp.nextstop.wear.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunCourseTest {
    private val t0 = 1_763_650_000_000L

    private fun stop(name: String, id: String?, minutes: Int, delay: Int = 0, cancelled: Boolean = false) = CourseStop(
        name = name,
        id = id,
        latitude = 52.5 + minutes / 1000.0,
        longitude = 13.4,
        planned = t0 + minutes * 60_000L,
        time = t0 + (minutes + delay) * 60_000L,
        cancelled = cancelled,
    )

    private val course = RunCourse(
        "1|2345|0|86|20112026",
        listOf(
            stop("S+U Alexanderplatz Bhf (Berlin)", "900100003", 0),
            stop("Spandauer Str./Marienkirche (Berlin)", "900100024", 2, delay = 1),
            stop("S+U Hauptbahnhof (Berlin)", "900003201", 9, cancelled = true),
        ),
    )

    @Test
    fun aCourseComesBackAsItWasSent() {
        val back = parseCourseJson(JSONObject(courseJson(course).toString()))
        assertEquals(course, back)
    }

    @Test
    fun thePlannedTimeIsSentOnlyWhereItDiffers() {
        val stops = courseJson(course).getJSONArray("stops")
        assertFalse(stops.getJSONObject(0).has("p"))
        assertTrue(stops.getJSONObject(1).has("p"))
        assertTrue(stops.getJSONObject(2).getBoolean("x"))
        assertFalse(stops.getJSONObject(0).has("x"))
    }

    @Test
    fun aCourseOfManyStopsStaysSmall() {
        val long = RunCourse("tr:20261120_12:30_de-DELFI_123456789", (0 until 60).map { stop("Haltestelle Nummer $it (Potsdam)", "de:12054:9000$it", it, delay = it % 3) })
        assertTrue(courseJson(long).toString().toByteArray().size < COURSE_MAX_BYTES)
    }

    @Test
    fun brokenStopsAreLeftOutAndOneStopIsNoCourse() {
        val json = JSONObject("""{"trip":"x","stops":[{"n":"A","t":1},{"id":"no name"},{"n":"B"}]}""")
        val parsed = parseCourseJson(json)!!
        assertEquals(listOf("A", "B"), parsed.stops.map { it.name })
        assertNull(parsed.stops[1].time)
        assertNull(parseCourseJson(JSONObject("""{"trip":"x","stops":[{"n":"A"}]}""")))
        assertNull(parseCourseJson(JSONObject("""{"stops":[{"n":"A"},{"n":"B"}]}""")))
    }

    @Test
    fun aHalfPositionIsNone() {
        val parsed = parseCourseJson(JSONObject("""{"trip":"x","stops":[{"n":"A","la":52.5},{"n":"B","la":52.5,"lo":13.4}]}"""))!!
        assertNull(parsed.stops[0].latitude)
        assertEquals(13.4, parsed.stops[1].longitude!!, 0.0)
    }

    @Test
    fun theWayIsCutAtItsMost() {
        val json = JSONObject().put("trip", "x").put("stops", courseJson(course).getJSONArray("stops"))
            .put("path", org.json.JSONArray().apply { repeat(COURSE_MAX_PATH + 50) { put(org.json.JSONArray().put(52.5).put(13.4 + it / 1e4)) } })
        assertEquals(COURSE_MAX_PATH, parseCourseJson(json)!!.path.size)
    }

    @Test
    fun theDepartureStopIsFoundByIdNameOrTime() {
        val stops = course.stops
        assertEquals(1, courseStopIndex(stops, "900100024", null, null))
        // A HAFAS id of the stop and a Transitous prefix.
        assertEquals(2, courseStopIndex(stops, "A=1@O=S+U Hauptbahnhof@L=900003201@", null, null))
        assertEquals(2, courseStopIndex(stops, null, "S+U Hauptbahnhof", null))
        assertEquals(1, courseStopIndex(stops, "unknown", null, t0 + 3 * 60_000L))
        assertEquals(-1, courseStopIndex(stops, "unknown", "Elsewhere", t0 + 300 * 60_000L))
        assertEquals(-1, courseStopIndex(stops, null, null, null))
    }

    @Test
    fun aRingLineMeetsItsStopTwiceAndTheNearestTimeWins() {
        val ring = listOf(stop("Ostkreuz", "1", 0), stop("Frankfurter Allee", "2", 3), stop("Ostkreuz", "1", 60))
        assertEquals(2, courseStopIndex(ring, "1", null, t0 + 59 * 60_000L))
        assertEquals(0, courseStopIndex(ring, "1", null, t0))
    }

    @Test
    fun aStopIsPastAMinuteAfterItsTime() {
        val first = course.stops[0]
        assertFalse(courseStopPast(first, first.time!! + 30_000L))
        assertTrue(courseStopPast(first, first.time!! + 90_000L))
        assertEquals(1, course.stops[1].delayMinutes)
    }

    @Test
    fun aDepartureCarriesItsRunAndItsSpot() {
        val departure = Departure("M41", "bus", "Hauptbahnhof", t0, 0, "11", false, tripId = "1|99|0|86|20112026", spot = 52.123456789 to 13.987654321)
        val json = JSONObject()
        putDepartureRun(json, departure)
        assertEquals("1|99|0|86|20112026", departureTripOf(json))
        assertEquals(52.12346, departureSpotOf(json)!!.first, 1e-9)
        assertNull(departureTripOf(JSONObject()))
        assertNull(departureSpotOf(JSONObject().put("spotLat", 52.5)))
    }
}
