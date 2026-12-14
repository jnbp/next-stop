package io.github.jnbp.nextstop.ui

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.zip.Inflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The route link ("So kommst du hin", web/route): the JSON of the app must be exactly what the
 * page reads. web/test/fixtures/route-v4.json holds it for a fixed connection; the page's tests
 * (node web/test/route.test.js) decode the same file, write it again with their encoder and read
 * route-v4.deflate.txt, the file deflated with the dictionary of v4 as here. (route-v3.json and
 * route-v1.json there are the JSON of the app before v4, which the page still reads.)
 */
class RouteLinkTest {
    private val t0 = 1794640320L

    private fun fixtureLegs() = listOf(
        RouteLeg(
            provider = null, trip = null, line = null, product = null, direction = null, walk = true,
            from = RoutePlace("Startstraße 1", null, 52.52, 13.405, t0),
            to = RoutePlace("S+U Alexanderplatz", "900100003", 52.52151, 13.41127, t0 + 240, entrance = "B"),
            meters = 180,
            // v3: the whole way.
            shape = encodePolyline(listOf(52.52 to 13.405, 52.5208 to 13.4085, 52.52151 to 13.41127)),
        ),
        RouteLeg(
            provider = "bvg", trip = "1|31911|21|86|14112026", line = "S5", product = "suburban", direction = "Strausberg Nord", walk = false,
            from = RoutePlace("S+U Alexanderplatz", "900100003", 52.52151, 13.41127, t0 + 300, 2, platform = "2"),
            to = RoutePlace("S Ostkreuz", "900120003", 52.50303, 13.46902, t0 + 840, 3, platform = "3"),
            stopCount = 3, board = "m",
        ),
        RouteLeg(
            provider = "tr", trip = "de-DELFI_1234#5", line = "RE7", product = "regional", direction = "Frankfurt (Oder) \"Bhf\" ü€😀", walk = false,
            from = RoutePlace("S Ostkreuz", "de-DELFI_000:11", 52.50281, 13.46985, t0 + 1200, -1, platform = "Pos. 11", spot = "3"),
            to = RoutePlace("Flughafen BER", "de-DELFI_000:22", 52.36443, 13.5097, t0 + 2280),
            stopCount = 0, board = "r", boardEstimated = true, cancelled = true,
        ),
    )

    /**
     * The connection of the v4 fixture: the one of v3 with the ways as v4 has them (only the
     * points between the stops, none for rides with a trip), and then a bus without a trip (whose
     * way stays in the link) to where the connection ends.
     */
    private fun fixtureLegs4(): List<RouteLeg> {
        val v3 = fixtureLegs()
        return listOf(
            v3[0].copy(shape = routeShape(listOf(52.52 to 13.405, 52.5211 to 13.4062, 52.52151 to 13.41127), WALK_SHAPE_TOLERANCE_M)),
            v3[1],
            v3[2],
            RouteLeg(
                provider = null, trip = null, line = "BER1", product = "bus", direction = "Terminal 1", walk = false,
                from = RoutePlace("Flughafen BER", "de-DELFI_000:22", 52.36443, 13.5097, t0 + 2400),
                to = RoutePlace("Flughafen BER, Terminal 1", null, 52.3655, 13.5101, t0 + 2700),
                stopCount = 1,
                shape = routeShape(listOf(52.36443 to 13.5097, 52.3648 to 13.5093, 52.3652 to 13.5099, 52.3655 to 13.5101), RIDE_SHAPE_TOLERANCE_M),
            ),
        )
    }

    private fun fixtureJson4() = routeLinkJson(fixtureLegs4(), "Flughafen BER, Terminal 1", 52.3655, 13.5101, t0 - 600)

    /** A file of web/test/fixtures, from the module folder (Gradle) or the repository root. */
    private fun fixture(name: String): String {
        val file = listOf("../web/test/fixtures/$name", "web/test/fixtures/$name").map(::File).first { it.exists() }
        return file.readText(Charsets.UTF_8).trim()
    }

    @Test
    fun jsonIsExactlyTheFixtureOfThePage() {
        assertEquals(fixture("route-v4.json"), fixtureJson4())
        // The format before, which the page still reads.
        val json = routeLinkJson(fixtureLegs(), "Flughafen BER, Terminal 1", 52.3655, 13.5101, t0 - 600, version = 3)
        assertEquals(fixture("route-v3.json"), json)
    }

    @Test
    fun deflatedJsonRoundTripsAndReadsTheFileOfThePageTests() {
        val json = fixtureJson4()
        val packed = deflateRaw(json, LINK_DICTIONARY_4)
        assertTrue(packed.size < json.toByteArray(Charsets.UTF_8).size)
        assertEquals(json, inflateRaw(packed, LINK_DICTIONARY_4))
        assertEquals(json, inflateRaw(Base64.getUrlDecoder().decode(fixture("route-v4.deflate.txt")), LINK_DICTIONARY_4))
        val json3 = routeLinkJson(fixtureLegs(), "Flughafen BER, Terminal 1", 52.3655, 13.5101, t0 - 600, version = 3)
        assertEquals(json3, inflateRaw(Base64.getUrlDecoder().decode(fixture("route-v3.deflate.txt"))))
    }

    @Test
    fun theDictionaryOfV4IsThatOfThePageByteForByte() {
        val bytes = LINK_DICTIONARY_4.toByteArray(Charsets.UTF_8)
        val crc = java.util.zip.CRC32().apply { update(bytes) }.value
        assertEquals(fixture("link-dictionary-4.txt"), "${bytes.size} ${java.lang.Long.toHexString(crc)}")
        assertTrue(LINK_DICTIONARY_4.startsWith(LINK_DICTIONARY))
    }

    @Test
    fun v4LeavesOutWhatThePageKnowsOrAsksFor() {
        val json = fixtureJson4()
        // Stops to about 10 m; the walk only with the point between its two ends, after its stop.
        assertTrue(json, json.contains("[\"Startstraße 1\",0,525200,134050]"))
        val inner = encodePolyline(listOf(52.5211 to 13.4062))
        assertTrue(json, json.contains("\"" + rebasePolyline(inner, -5252000, -1340500) + "\""))
        // The rides with a trip have no way, the bus without one has its two points between.
        assertTrue(json, json.contains("\"Strausberg Nord\",0,2,3,"))
        assertTrue(json, json.contains("\"BER1\",\"bus\",\"Terminal 1\",\""))
        // The destination is where the bus ends: not written again.
        assertTrue(json, json.endsWith("]]]"))
        val link = siteLink(DEFAULT_SITE_ADDRESS, "route", json, "de")!!
        assertTrue(link, link.startsWith("https://nextstop.bapo.me/route/#4d"))
    }

    @Test
    fun aWayStartsAfterItsStop() {
        // The first point of a way is written after the stop it leaves from; the rest stays.
        val shape = encodePolyline(listOf(52.52 to 13.405, 52.5208 to 13.4085, 52.52151 to 13.41127))
        val moved = rebasePolyline(shape, -5252000, -1340500)
        assertEquals("??" + shape.substring(10), moved)
        assertEquals(shape, rebasePolyline(moved, 5252000, 1340500))
        // Text that is no polyline stays as it is.
        assertEquals("", rebasePolyline("", 1, 1))
        assertEquals("_", rebasePolyline("_", 1, 1))
        val json = routeLinkJson(fixtureLegs(), "Flughafen BER, Terminal 1", 52.3655, 13.5101, t0 - 600, version = 3)
        assertTrue(json.contains("\"??" + shape.substring(10) + "\""))
    }

    private fun inflateRaw(bytes: ByteArray, dictionary: String = LINK_DICTIONARY): String {
        val inflater = Inflater(true)
        try {
            inflater.setDictionary(dictionary.toByteArray(Charsets.UTF_8))
            inflater.setInput(bytes)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (!inflater.finished()) {
                val n = inflater.inflate(buffer)
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                out.write(buffer, 0, n)
            }
            return out.toString(Charsets.UTF_8.name())
        } finally {
            inflater.end()
        }
    }

    @Test
    fun fragmentRoundTripsThroughBase64Url() {
        val json = fixtureJson4()
        val encoded = base64Url(json)
        assertTrue(encoded.matches(Regex("[A-Za-z0-9_-]+")))
        assertEquals(json, String(Base64.getUrlDecoder().decode(encoded), Charsets.UTF_8))
    }

    @Test
    fun polylineMatchesTheDecoderOfThePage() {
        // The same strings are checked against the JavaScript encoder in route.test.js.
        assertEquals("_yp_IgdypA_D{TmCiP", encodePolyline(listOf(52.52 to 13.405, 52.5208 to 13.4085, 52.52151 to 13.41127)))
        assertEquals("b_vmEaa|y[cmL}uP", encodePolyline(listOf(-33.86882 to 151.20929, -33.8 to 151.3)))
        assertEquals("_p~iF~ps|U_ulLnnqC_mqNvxq`@", encodePolyline(listOf(38.5 to -120.2, 40.7 to -120.95, 43.252 to -126.453)))
    }

    @Test
    fun shapesStayShort() {
        // A straight line needs no shape: the page draws it between the two ends.
        assertNull(routeShape(listOf(52.5 to 13.4, 52.50005 to 13.40005, 52.5001 to 13.4001), 4.0))
        assertNull(routeShape(listOf(52.5 to 13.4, 52.6 to 13.5), 4.0))
        // A bend: only the point between the ends, which the page draws from the stops.
        assertEquals(encodePolyline(listOf(52.5208 to 13.4085)), routeShape(listOf(52.52 to 13.405, 52.5208 to 13.4085, 52.52151 to 13.41127), 4.0))
        // A long walk stays a few hundred characters at most.
        val walk = (0 until 3000).map { i -> (52.5 + i * 0.00003) to (13.4 + Math.sin(i / 300.0) * 0.004 + Math.sin(i / 9.0) * 0.00008) }
        val walkShape = routeShape(walk, WALK_SHAPE_TOLERANCE_M, WALK_SHAPE_MAX_POINTS)!!
        assertTrue(decodeForTest(walkShape).size <= WALK_SHAPE_MAX_POINTS - 2)
        // A long winding way keeps its look in a few hundred characters.
        val long = (0 until 2000).map { i -> (52.5 + i * 0.0001) to (13.4 + Math.sin(i / 50.0) * 0.01) }
        val shape = routeShape(long, 25.0)
        assertNotNull(shape)
        assertTrue("shape of ${shape!!.length} chars", shape.length < 800)
        val simple = simplifyPath(long, 25.0)
        assertEquals(long.first(), simple.first())
        assertEquals(long.last(), simple.last())
    }

    @Test
    fun emptyFieldsAreLeftOut() {
        val leg = RouteLeg(
            provider = null, trip = null, line = " ", product = null, direction = null, walk = true,
            from = RoutePlace("A", "", null, null, 10, platform = ""),
            to = RoutePlace("B", null, 1.0, 2.0, 20),
            meters = 0, board = "x",
        )
        assertEquals("[0,0,[[\"A\"],[\"B\",0,100000,200000]],[[0,1,0,0,-1]],[\"B\"]]", routeLinkJson(listOf(leg), "B", null, null, 5, version = 3))
        // v4: positions to 1e-4; the destination has no position of its own, unlike the end of the walk.
        assertEquals("[0,0,[[\"A\"],[\"B\",0,10000,20000]],[[0,1,0,0,-1]],[\"B\"]]", routeLinkJson(listOf(leg), "B", null, null, 5))
        // Where the walk ends, by the same name: no destination at all.
        assertEquals("[0,0,[[\"A\"],[\"B\",0,10000,20000]],[[0,1,0,0,-1]]]", routeLinkJson(listOf(leg), "B", 1.00001, 2.00002, 5))
        assertEquals("[0,0,[[\"A\"],[\"B\",0,10000,20000]],[[0,1,0,0,-1]],[\"C\",0,0]]", routeLinkJson(listOf(leg), "C", 1.0, 2.0, 5))
    }

    @Test
    fun aWayByBikeSaysSo() {
        // The bike combo: the way to the first stop is ridden; the page then says so instead of "on foot".
        val ride = RouteLeg(
            provider = null, trip = null, line = null, product = null, direction = null, walk = true, bike = true,
            from = RoutePlace("A", null, null, null, 10),
            to = RoutePlace("B", null, null, null, 20),
        )
        assertEquals("[0,0,[[\"A\"],[\"B\"]],[[0,1,0,0,-2]]]", routeLinkJson(listOf(ride), "B", null, null, 5))
        // Only a way on the street can be ridden by bike.
        val train = ride.copy(walk = false, line = "S1")
        assertEquals("[0,0,[[\"A\"],[\"B\"]],[[0,1,0,0,0,0,\"S1\"]]]", routeLinkJson(listOf(train), "B", null, null, 5))
    }

    /** A curve of [radius] metres through [degrees], one point per degree. */
    private fun curve(radius: Double, degrees: Int, startLat: Double = 52.5, startLon: Double = 13.4): List<Pair<Double, Double>> =
        (0..degrees).map { step ->
            val angle = Math.toRadians(step.toDouble())
            (startLat + radius * Math.sin(angle) / 111_320.0) to
                (startLon + radius * (1 - Math.cos(angle)) / (111_320.0 * Math.cos(Math.toRadians(startLat))))
        }

    /** The largest change of direction between two segments of [points], in degrees. */
    private fun sharpestTurn(points: List<Pair<Double, Double>>): Double {
        val k = Math.cos(Math.toRadians(points[0].first))
        val headings = points.zipWithNext { a, b -> Math.atan2(b.first - a.first, (b.second - a.second) * k) }
        return headings.zipWithNext { a, b ->
            var d = Math.toDegrees(b - a)
            while (d > 180) d -= 360
            while (d < -180) d += 360
            Math.abs(d)
        }.maxOrNull() ?: 0.0
    }

    @Test
    fun rideShapesKeepTheirCurvesRound() {
        // A ride through a curve of 300 m radius: no corner sharper than 25 degrees in the link.
        val shape = routeShape(curve(300.0, 90), RIDE_SHAPE_TOLERANCE_M, ROUTE_SHAPE_MAX_POINTS)!!
        assertTrue("turn of ${sharpestTurn(decodeForTest(shape))} degrees", sharpestTurn(decodeForTest(shape)) <= 25.0)
    }

    @Test
    fun aLongWindingRideStaysAReasonableLink() {
        // 20 km of rails that wind all the way (a point every 10 m): the link stays a few kilobytes.
        val winding = (0 until 2000).map { i -> (52.4 + i * 0.00009) to (13.3 + Math.sin(i / 40.0) * 0.004) }
        val shape = routeShape(winding, RIDE_SHAPE_TOLERANCE_M, ROUTE_SHAPE_MAX_POINTS)!!
        assertTrue("shape of ${shape.length} chars", shape.length < 2500)
        assertTrue(decodeForTest(shape).size <= ROUTE_SHAPE_MAX_POINTS)
    }

    @Test
    fun thePageFindsTheTripOfARideFromAVbbStopWithALine() {
        assertTrue(pageFindsTrip("S5", "900100003"))
        assertTrue(pageFindsTrip("FEX", "900260005"))
        assertTrue(!pageFindsTrip(null, "900100003"))
        assertTrue(!pageFindsTrip(" ", "900100003"))
        assertTrue(!pageFindsTrip("S5", null))
        assertTrue(!pageFindsTrip("S5", "de-DELFI_de:11000:900100003::1"))
        assertTrue(!pageFindsTrip("S5", "90010000"))
        assertTrue(!pageFindsTrip("S5", "8011160"))
    }

    /**
     * A connection as a build with VBB first shares it: an S-Bahn whose trip the page finds at the
     * BVG (a coarse way) and a bus from a stop without a VBB number (its way to 6 m).
     * web/test/fixtures/route-v4-found.json holds it; the page's tests read it back.
     */
    private fun foundJson(): String {
        val s5 = (0..60).map { i -> (52.52151 - i * 0.000303) to (13.41127 + i * 0.000946 + Math.sin(i / 12.0) * 0.004) }
        val bus = listOf(52.36443 to 13.5097, 52.3648 to 13.5093, 52.3652 to 13.5099, 52.3655 to 13.5101)
        val legs = listOf(
            RouteLeg(
                provider = null, trip = null, line = "S5", product = "suburban", direction = "Strausberg Nord", walk = false,
                from = RoutePlace("S+U Alexanderplatz", "900100003", 52.52151, 13.41127, t0 + 300, 2, platform = "2"),
                to = RoutePlace("S Ostkreuz", "900120003", s5.last().first, s5.last().second, t0 + 840, 3, platform = "3"),
                stopCount = 3,
                shape = routeShape(s5, FOUND_RIDE_SHAPE_TOLERANCE_M, FOUND_RIDE_SHAPE_MAX_POINTS),
            ),
            RouteLeg(
                provider = null, trip = null, line = "BER1", product = "bus", direction = "Terminal 1", walk = false,
                from = RoutePlace("Flughafen BER", "de-DELFI_000:22", 52.36443, 13.5097, t0 + 2400),
                to = RoutePlace("Flughafen BER, Terminal 1", null, 52.3655, 13.5101, t0 + 2700),
                stopCount = 1,
                shape = routeShape(bus, RIDE_SHAPE_TOLERANCE_M),
            ),
        )
        return routeLinkJson(legs, "Flughafen BER, Terminal 1", 52.3655, 13.5101, t0 - 600)
    }

    @Test
    fun aRideThePageFindsHasACoarseWayAndTheJsonIsThatOfThePage() {
        val json = foundJson()
        assertEquals(fixture("route-v4-found.json"), json)
        // The S-Bahn: a few points only, still a way (not a straight line).
        val s5 = Regex("\\[\\d+,\\d+,\\d+,\\d+,0,0,\"S5\",\"suburban\",\"Strausberg Nord\",\"([^\"]+)\"").find(json)
        assertNotNull(json, s5)
        assertTrue(s5!!.groupValues[1].length in 4..60)
    }

    /** A Google encoded polyline (precision 5) back to points, as decodePolyline in web/shared/core.js. */
    private fun decodeForTest(text: String): List<Pair<Double, Double>> {
        val out = mutableListOf<Pair<Double, Double>>()
        var index = 0
        var lat = 0L
        var lon = 0L
        fun next(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                val b = text[index++].code - 63
                result = result or ((b and 0x1f).toLong() shl shift)
                shift += 5
                if (b < 0x20) break
            }
            return if (result and 1L != 0L) (result shr 1).inv() else result shr 1
        }
        while (index < text.length) {
            lat += next()
            lon += next()
            out.add(lat / 1e5 to lon / 1e5)
        }
        return out
    }
}
