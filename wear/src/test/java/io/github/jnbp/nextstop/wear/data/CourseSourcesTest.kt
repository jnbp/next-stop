package io.github.jnbp.nextstop.wear.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CourseSourcesTest {
    @Test
    fun aBvgTripBecomesItsStops() {
        val text = """{"trip":{"id":"1|2","stopovers":[
            {"stop":{"id":"900100003","name":"S+U Alexanderplatz Bhf (Berlin)","location":{"latitude":52.5219,"longitude":13.4115}},
             "arrival":null,"plannedArrival":null,"departure":"2026-11-20T12:00:00+01:00","plannedDeparture":"2026-11-20T11:58:00+01:00"},
            {"stop":{"id":"900003201","name":"S+U Hauptbahnhof (Berlin)","location":{"latitude":52.525,"longitude":13.369}},
             "arrival":"2026-11-20T12:10:00+01:00","plannedArrival":"2026-11-20T12:10:00+01:00","departure":null,"plannedDeparture":null,"cancelled":true}
        ]}}"""
        val course = bvgCourseOf("1|2", text)!!
        assertEquals(2, course.stops.size)
        assertEquals(2, course.stops[0].delayMinutes)
        assertEquals("900003201", course.stops[1].id)
        assertTrue(course.stops[1].cancelled)
        assertNull(bvgCourseOf("1|2", """{"trip":{"stopovers":[]}}"""))
    }

    @Test
    fun aTransitousTripBecomesItsStopsEachOnce() {
        val text = """{"legs":[{"mode":"BUS",
            "from":{"name":"Potsdam Hbf","stopId":"de:1","lat":52.39,"lon":13.06,"departure":"2026-11-20T11:00:00Z","scheduledDeparture":"2026-11-20T11:00:00Z"},
            "intermediateStops":[{"name":"Platz der Einheit","stopId":"de:2","lat":52.40,"lon":13.06,"arrival":"2026-11-20T11:05:00Z","scheduledArrival":"2026-11-20T11:04:00Z","departure":"2026-11-20T11:05:00Z","scheduledDeparture":"2026-11-20T11:04:00Z"}],
            "to":{"name":"Nauener Tor","stopId":"de:3","lat":52.41,"lon":13.06,"arrival":"2026-11-20T11:09:00Z","scheduledArrival":"2026-11-20T11:09:00Z"}},
            {"mode":"BUS","from":{"name":"Nauener Tor","stopId":"de:3","lat":52.41,"lon":13.06},"to":{"name":"Campus","stopId":"de:4","lat":52.42,"lon":13.05}}]}"""
        val course = transitousCourseOf("tr:abc", text)!!
        assertEquals(listOf("tr:de:1", "tr:de:2", "tr:de:3", "tr:de:4"), course.stops.map { it.id })
        assertEquals(1, course.stops[1].delayMinutes)
    }

    @Test
    fun theRunsHandleIsReadWithItsPrefix() {
        assertEquals("tr:x1", tripIdOf(JSONObject().put("tripId", "x1"), "tr:"))
        assertEquals("1|2", tripIdOf(JSONObject().put("tripId", "1|2")))
        assertNull(tripIdOf(JSONObject()))
    }
}
