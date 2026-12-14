package io.github.jnbp.nextstop.data

import java.io.File
import java.time.OffsetDateTime
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The walk of a change by the app's own measured way (see ChangeWalkWays.kt), with S Südkreuz
 * as the bundled transfer-walks-berlin.json and transfer-paths-berlin.json have it (© OpenStreetMap
 * contributors, ODbL 1.0), read from the assets: from the platform of tracks 7/8 to Pos. 1 of the
 * bus 204, measured at 179 s; the foot router's way from the provider's point of the station
 * to that position took 11 minutes.
 */
class ChangeWalkWaysTest {
    private val assets = listOf("src/main/assets", "app/src/main/assets").map(::File).first { it.isDirectory }

    private fun station(file: String, name: String): JSONObject {
        val all = JSONObject(File(assets, file).readText()).getJSONArray("stations")
        return (0 until all.length()).map { all.getJSONObject(it) }.first { it.getString("n") == name }
    }

    private fun rows(array: JSONArray): List<List<Any?>> = (0 until array.length()).map { i ->
        val row = array.getJSONArray(i)
        (0 until row.length()).map { row.get(it) }
    }

    // The index of a place in the walks of a complex: its platforms first, then its stops.
    private fun platformIndex(walks: JSONObject, ref: String): Int {
        val refs = station("transfer-paths-berlin.json", walks.getString("n")).getJSONArray("r")
        return (0 until refs.length()).first { refs.getString(it) == ref }
    }

    private fun stopIndex(walks: JSONObject, lat: Double, lon: Double): Int {
        val stops = walks.getJSONArray("s")
        val k = (0 until stops.length()).first { stops.getJSONArray(it).getDouble(0) == lat && stops.getJSONArray(it).getDouble(1) == lon }
        return walks.getJSONArray("p").length() + k
    }

    @Test
    fun suedkreuzFromTracks7And8ToPos1IsMeasuredAndHasItsWay() {
        val walks = station("transfer-walks-berlin.json", "Südkreuz")
        val from = platformIndex(walks, "7;8")
        // Pos. 1 of the stop area "S Südkreuz" in osm-berlin.json.
        val to = stopIndex(walks, 52.476581, 13.364155)
        val row = rows(walks.getJSONArray("w")).first { (it[0] as Number).toInt() == minOf(from, to) && (it[1] as Number).toInt() == maxOf(from, to) }
        val seconds = (row[2] as Number).toInt()
        assertEquals(179, seconds)
        assertEquals(0, (row[4] as Number).toInt())
        // Its way in the paths file runs from the platform to the position itself, about 200 m.
        val paths = station("transfer-paths-berlin.json", "Südkreuz")
        val way = TransferPathStation.build(paths.getString("id"), paths.getString("n"), List(paths.getJSONArray("r").length()) { paths.getJSONArray("r").getString(it) }, rows(paths.getJSONArray("g")))
            .way(from, to, stepFree = false)!!
        assertEquals(52.476581 to 13.364155, way.points.last().let { (a, b) -> Math.round(a * 1e6) / 1e6 to Math.round(b * 1e6) / 1e6 })
        val meters = routeMeters(way.points)
        assertTrue("$meters m", meters in 150.0..260.0)
        // Shown as 3 minutes, not the 11 of the router; never fewer than the provider planned.
        assertEquals(3L, measuredWalkMinutes(0, seconds, factor = 1.0) { 11L })
        assertEquals(5L, measuredWalkMinutes(5, seconds, factor = 1.0) { 11L })
        // A slower pace (the setting) takes longer.
        assertEquals(4L, measuredWalkMinutes(0, seconds, factor = 1.25) { 11L })
    }

    @Test
    fun withoutAMeasuredWayTheRouterDecides() {
        assertEquals(11L, measuredWalkMinutes(0, null) { 11L })
    }

    private val t: OffsetDateTime = OffsetDateTime.parse("2026-12-01T16:40:00+01:00")

    private fun leg(walking: Boolean, line: String?, from: String, to: String, dep: Long, arr: Long) = Leg(
        line = line, product = if (walking) "" else "bus", walking = walking, from = from, to = to,
        departure = t.plusMinutes(dep), plannedDeparture = t.plusMinutes(dep), arrival = t.plusMinutes(arr), plannedArrival = t.plusMinutes(arr),
        departurePlatform = null, arrivalPlatform = null, direction = null, cancelled = false,
    )

    @Test
    fun theRidesOfAChange() {
        val re = leg(false, "RE3", "A", "S Südkreuz", 0, 10)
        val walk = leg(true, null, "S Südkreuz", "S Südkreuz", 10, 10)
        val bus = leg(false, "204", "S Südkreuz", "Z", 14, 30)
        val legs = listOf(re, walk, bus)
        val rides = changeRidesOf(legs, walk)!!
        assertSame(re, rides.first)
        assertSame(bus, rides.second)
        // An equal copy of the walk finds them too.
        assertSame(bus, changeRidesOf(legs, walk.copy())!!.second)
        // The first and the last walk of a journey are no change.
        val first = leg(true, null, "Home", "A", -5, 0)
        assertNull(changeRidesOf(listOf(first, re), first))
        assertNull(changeRidesOf(legs, re))
    }
}
