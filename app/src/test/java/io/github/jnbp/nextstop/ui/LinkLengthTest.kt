package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How long shared links are for realistic journeys, v3 against the formats before it
 * ([liveLinkV2Json], [routeLinkV1Json]) and the route link v4 against v3: WhatsApp folds a long
 * message away behind "Mehr lesen" and the link in it can only be tapped after unfolding. Prints
 * the lengths of the whole message as the app shares it and checks that v3 is shorter: the live
 * link by 30 % (25 % for names the dictionary does not know), the route link by 20 %; and that the
 * route link v4 is a third shorter than v3 at least and at most 1.6 times as long as the live link.
 */
class LinkLengthTest {
    private val t0 = 1794640320L
    private val site = DEFAULT_SITE_ADDRESS

    private class S(val name: String, val id: String?, val lat: Double, val lon: Double)

    private sealed class Part
    private class Ride(
        val provider: String, val trip: String, val line: String, val product: String, val direction: String,
        val from: S, val to: S, val dep: Int, val arr: Int, val dd: Long = 0, val ad: Long = 0,
        val plFrom: String? = null, val plTo: String? = null, val stops: Int = 3,
    ) : Part()
    private class Walk(val from: S, val to: S, val dep: Int, val arr: Int, val meters: Int) : Part()

    private class Trip(val title: String, val parts: List<Part>, val destination: String, val name: String?)

    private fun bvg(n: Int) = "1|$n|${n % 37}|86|20112026"
    private fun tr(hm: String, n: Long) = "20261120_${hm}_de-DELFI_$n"
    private fun trStop(code: String, track: Int) = "de-DELFI_de:11000:$code::$track"
    // A HAFAS trip id of the long form, as some HAFAS systems answer (to see how such ids pack).
    private fun hafasLong(line: String, from: String, to: String, t1: String, t2: String, zi: Int) =
        "2|#VN#1#ST#1763560817#PI#0#ZI#$zi#TA#0#DA#201126#1S#$from#1T#$t1#LS#$to#LT#$t2#PU#86#RT#1#CA#${line.take(1)}#ZE#$line" +
            "#ZB#${line.padStart(7)}#PC#1#FR#$from#FT#$t1#TO#$to#TT#$t2#"

    private fun berlinBvg(long: Boolean): Trip {
        val a = S("U Hermannplatz", "900078101", 52.48693, 13.42484)
        val b = S("S+U Alexanderplatz", "900100003", 52.52151, 13.41127)
        val c = S("S Ostkreuz", "900120003", 52.50303, 13.46902)
        val d = S("S Adlershof", "900193002", 52.43475, 13.54137)
        val trip1 = if (long) hafasLong("U8", "900078101", "900100003", "1404", "1416", 101234) else bvg(31911)
        val trip2 = if (long) hafasLong("S5", "900100003", "900120003", "1421", "1431", 204111) else bvg(41203)
        val trip3 = if (long) hafasLong("S8", "900120003", "900193002", "1436", "1449", 305777) else bvg(52844)
        return Trip(
            if (long) "Berlin, 3 rides, long HAFAS ids" else "Berlin, 3 rides, BVG ids",
            listOf(
                Walk(S("Hobrechtstr. 40", null, 52.4880, 13.4300), a, 0, 4, 320),
                Ride("bvg", trip1, "U8", "subway", "S+U Wittenau", a, b, 5, 17, 1, 2, "1", "2", 6),
                Walk(b, b, 17, 20, 150),
                Ride("bvg", trip2, "S5", "suburban", "Strausberg Nord", b, c, 21, 31, 2, 2, "2", "3", 4),
                Ride("bvg", trip3, "S8", "suburban", "Wildau", c, d, 36, 49, 0, 1, "8", "1", 7),
                Walk(d, S("Rudower Chaussee 12", null, 52.4300, 13.5300), 49, 57, 640),
            ),
            "Rudower Chaussee 12", "Ana",
        )
    }

    private fun berlinTransitous(): Trip {
        val a = S("U Turmstr.", trStop("900003104", 1), 52.52589, 13.34205)
        val b = S("S+U Hauptbahnhof", trStop("900003201", 7), 52.52585, 13.36885)
        val b2 = S("S+U Hauptbahnhof", trStop("900003201", 12), 52.52510, 13.36940)
        val c = S("S+U Friedrichstr.", trStop("900100001", 3), 52.52020, 13.38712)
        val c2 = S("S+U Friedrichstr.", trStop("900100001", 9), 52.52003, 13.38790)
        val d = S("S+U Warschauer Str.", trStop("900120004", 2), 52.50580, 13.44960)
        val e = S("U Schlesisches Tor", trStop("900014101", 1), 52.50110, 13.44190)
        return Trip(
            "Berlin, 4 rides, Transitous ids",
            listOf(
                Walk(S("Perleberger Str. 20", null, 52.5300, 13.3450), a, 0, 6, 410),
                Ride("tr", tr("13:58", 3031892006), "U9", "subway", "S+U Rathaus Steglitz", a, b, 6, 12),
                Walk(b, b2, 12, 16, 220),
                Ride("tr", tr("14:02", 3454095424), "S7", "suburban", "Ahrensfelde", b2, c, 17, 20, 1, 1, "12", "3"),
                Walk(c, c2, 20, 23, 120),
                Ride("tr", tr("14:08", 3486107281), "S5", "suburban", "Strausberg Nord", c2, d, 24, 33, 0, 2, "9", "2"),
                Ride("tr", tr("14:20", 3469918117), "U1", "subway", "S+U Warschauer Str.", d, e, 36, 39),
                Walk(e, S("Falckensteinstr. 8", null, 52.4990, 13.4440), 39, 44, 300),
            ),
            "Falckensteinstr. 8", null,
        )
    }

    private fun longDistance(): Trip {
        val a = S("S Treptower Park", trStop("900190001", 2), 52.49380, 13.46160)
        val b = S("Berlin Hbf (tief)", trStop("900003201", 8), 52.52510, 13.36940)
        val c = S("Leipzig Hbf", "de-DELFI_de:14713:7310:1:3", 51.34540, 12.38210)
        val d = S("München Hbf", "de-DELFI_de:09162:6:4:18", 48.14030, 11.55850)
        val d2 = S("München Hbf", "de-DELFI_de:09162:6:2:2", 48.14080, 11.56070)
        val e = S("Odeonsplatz", "de-DELFI_de:09162:450:1:2", 48.14260, 11.57730)
        return Trip(
            "Berlin to Munich, long distance",
            listOf(
                Walk(S("Elsenstr. 3", null, 52.4920, 13.4580), a, 0, 5, 380),
                Ride("tr", tr("13:47", 3116620773), "S9", "suburban", "Flughafen BER", a, b, 6, 22, 0, 0, "2", "8", 6),
                Walk(b, b, 22, 32, 300),
                Ride("tr", tr("14:36", 3469919814), "ICE 1005", "express", "München Hbf", b, c, 36, 105, 3, 5, "8", "3", 1),
                Ride("tr", tr("14:36", 3469919814), "ICE 1005", "express", "München Hbf", c, d, 110, 282, 5, 7, "3", "18", 2),
                Walk(d, d2, 282, 290, 450),
                Ride("tr", tr("19:45", 3134462844), "U5", "subway", "Neuperlach Süd", d2, e, 292, 296, 0, 0, "2", "2", 2),
                Walk(e, S("Ludwigstr. 17", null, 48.1450, 11.5800), 296, 302, 420),
            ),
            "Ludwigstr. 17", "Ana",
        )
    }

    // Names that the dictionary does not know, to see what it does for places it was not made for.
    private fun unknownNames(): Trip {
        val a = S("S Frohnau", "900092201", 52.63230, 13.29050)
        val b = S("S Humboldthain", "900007104", 52.54470, 13.37940)
        val c = S("Invalidenpark", "900007105", 52.52930, 13.37920)
        val d = S("Charité - Campus Virchow-Klinikum", "900009104", 52.54290, 13.34470)
        return Trip(
            "Berlin, 3 rides, names unknown to the dictionary",
            listOf(
                Walk(S("Zeltinger Platz 4", null, 52.6300, 13.2950), a, 0, 7, 520),
                Ride("bvg", bvg(61234), "S1", "suburban", "Potsdam Hbf", a, b, 8, 31, 1, 1, "1", "2", 11),
                Walk(b, b, 31, 34, 180),
                Ride("bvg", bvg(71122), "247", "bus", "S+U Hauptbahnhof", b, c, 35, 44, 0, 0, null, null, 5),
                Ride("bvg", bvg(81933), "M10", "tram", "Turmstr.", c, d, 47, 55, 0, 2, null, null, 4),
                Walk(d, S("Föhrer Str. 15", null, 52.5440, 13.3480), 55, 59, 260),
            ),
            "Föhrer Str. 15", null,
        )
    }

    private fun place(s: S, minute: Int, delay: Long = 0) = LivePlace(s.name, s.id, s.lat, s.lon, t0 + minute * 60L, delay)

    private fun liveLegs(trip: Trip): List<LiveLeg> = trip.parts.map { part ->
        when (part) {
            is Walk -> LiveLeg(null, null, null, null, true, place(part.from, part.dep), place(part.to, part.arr))
            is Ride -> LiveLeg(
                part.provider, part.trip, part.line, part.direction, false,
                place(part.from, part.dep, part.dd), place(part.to, part.arr, part.ad),
            )
        }
    }

    // A way between two places, slightly winding, with a point every [step] metres.
    private fun way(from: S, to: S, step: Double, wiggle: Double): List<Pair<Double, Double>> {
        val meters = Math.hypot((to.lat - from.lat) * 111_000, (to.lon - from.lon) * 68_000)
        val n = Math.max(2, (meters / step).toInt())
        return (0..n).map { i ->
            val f = i.toDouble() / n
            val bend = Math.sin(f * Math.PI * 3) * wiggle * Math.sin(f * Math.PI)
            (from.lat + (to.lat - from.lat) * f + bend) to (from.lon + (to.lon - from.lon) * f - bend)
        }
    }

    /**
     * The legs of the route link: [v4] with the ways as the app writes them now (walks only, the
     * points between the stops), else as up to v3 (every way whole, walks to 4 m, rides to 6 m).
     */
    private fun routeLegs(trip: Trip, v4: Boolean = true): List<RouteLeg> = trip.parts.map { part ->
        when (part) {
            is Walk -> RouteLeg(
                null, null, null, null, null, true,
                RoutePlace(part.from.name, part.from.id, part.from.lat, part.from.lon, t0 + part.dep * 60L),
                RoutePlace(part.to.name, part.to.id, part.to.lat, part.to.lon, t0 + part.arr * 60L),
                meters = part.meters,
                shape = way(part.from, part.to, 8.0, 0.0004).let {
                    if (v4) routeShape(it, WALK_SHAPE_TOLERANCE_M, WALK_SHAPE_MAX_POINTS) else encodePolyline(simplifyPath(it, 4.0))
                },
            )
            is Ride -> RouteLeg(
                part.provider, part.trip, part.line, part.product, part.direction, false,
                RoutePlace(part.from.name, part.from.id, part.from.lat, part.from.lon, t0 + part.dep * 60L, part.dd, platform = part.plFrom),
                RoutePlace(part.to.name, part.to.id, part.to.lat, part.to.lon, t0 + part.arr * 60L, part.ad, platform = part.plTo),
                stopCount = part.stops, board = "m",
                // The page asks for the trip and draws its way: v4 leaves it out.
                shape = if (v4) null else encodePolyline(simplifyPath(way(part.from, part.to, 25.0, 0.004), 6.0)),
            )
        }
    }

    // To the airport by S-Bahn and FEX, stops with VBB numbers (as VBB HAFAS answers).
    private fun airportVbb(): Trip {
        val a = S("S+U Alexanderplatz", "900100003", 52.52151, 13.41127)
        val b = S("S Ostkreuz", "900120003", 52.50303, 13.46902)
        val c = S("Flughafen BER", "900260005", 52.36443, 13.50970)
        return Trip(
            "To the airport, S-Bahn and FEX, VBB stops",
            listOf(
                Walk(S("Rathausstr. 5", null, 52.5190, 13.4080), a, 0, 5, 350),
                Ride("bvg", bvg(31911), "S5", "suburban", "Strausberg Nord", a, b, 6, 16, 0, 1, "2", "3", 4),
                Walk(b, b, 16, 20, 120),
                Ride("bvg", bvg(25832), "FEX", "regional", "Flughafen BER", b, c, 22, 41, 1, 0, "5", "2", 1),
                Walk(c, S("Flughafen BER, Terminal 1", null, 52.3655, 13.5101), 41, 45, 200),
            ),
            "Flughafen BER, Terminal 1", null,
        )
    }

    /**
     * The legs of [trip] as a build with VBB (or pte) first shares them: the rides have trips of a
     * tagged backend, which the link leaves out, and their ways as routeLeg writes them ([found]:
     * as now, coarse where the page finds the trip at the BVG; else as before, to 6 m).
     */
    private fun taggedLegs(trip: Trip, found: Boolean): List<RouteLeg> = routeLegs(trip).zip(trip.parts) { leg, part ->
        if (part !is Ride) {
            leg
        } else {
            val path = way(part.from, part.to, 25.0, 0.004)
            leg.copy(
                provider = null,
                trip = null,
                shape = if (found && pageFindsTrip(part.line, part.from.id)) {
                    routeShape(path, FOUND_RIDE_SHAPE_TOLERANCE_M, FOUND_RIDE_SHAPE_MAX_POINTS)
                } else {
                    routeShape(path, RIDE_SHAPE_TOLERANCE_M)
                },
            )
        }
    }

    @Test
    fun linksWithVbbRidesAreAboutAsShortAsThoseWithTrips() {
        println("route link with VBB rides (no trip for the page): before -> now, against the same with BVG trips")
        for (trip in listOf(airportVbb(), berlinBvg(false), unknownNames())) {
            val end = (trip.parts.last() as? Walk)?.to ?: (trip.parts.last() as Ride).to
            val created = t0 - 300
            fun link(legs: List<RouteLeg>) = siteLink(site, "route", routeLinkJson(legs, trip.destination, end.lat, end.lon, created), "de")!!
            val withTrips = link(routeLegs(trip)).length
            val before = link(taggedLegs(trip, found = false)).length
            val now = link(taggedLegs(trip, found = true)).length
            println("${trip.title}: $before -> $now (with trips $withTrips, ${100 * now / withTrips} %)")
            // At most 1.2 times as long as with trips.
            assertTrue("${trip.title}: $now, with trips $withTrips", now * 10 <= withTrips * 12)
            assertTrue("${trip.title}: $before -> $now", now < before)
        }
    }

    private fun trips() = listOf(berlinBvg(false), berlinTransitous(), longDistance(), unknownNames(), berlinBvg(true))

    private fun liveMessage(trip: Trip, url: String) = "Ich bin unterwegs nach ${trip.destination}.\nVerfolge meine Fahrt live: $url"
    private fun routeMessage(trip: Trip, url: String) = "So kommst du nach ${trip.destination} – Schritt für Schritt mit Echtzeit: $url"

    @Test
    fun v3IsMuchShorterThanTheFormatsBefore() {
        val root = liveBase(site)!!
        println("message length (characters): before -> v3, payload in brackets")
        for (trip in trips()) {
            val last = trip.parts.last()
            val end = when (last) {
                is Walk -> last.to
                is Ride -> last.to
            }
            val dest = LivePlace(trip.destination, null, end.lat, end.lon, null, 0)
            val created = t0 - 300
            val live = liveLegs(trip)
            val liveOld = siteLinkV2(root, "live", liveLinkV2Json(trip.name, live, dest, created), "de")
            val liveNew = siteLink(site, "live", liveLinkCompactJson(trip.name, live, dest, created), "de")!!
            val route = routeLegs(trip, v4 = false)
            val routeOld = siteLinkV2(root, "route", routeLinkV1Json(route, trip.destination, end.lat, end.lon, created), "de")
            val routeNew = siteLink(site, "route", routeLinkJson(route, trip.destination, end.lat, end.lon, created, version = 3), "de", version = 3)!!
            val route4 = siteLink(site, "route", routeLinkJson(routeLegs(trip), trip.destination, end.lat, end.lon, created), "de")!!
            val lo = liveMessage(trip, liveOld).length
            val ln = liveMessage(trip, liveNew).length
            val ro = routeMessage(trip, routeOld).length
            val rn = routeMessage(trip, routeNew).length
            println(
                "${trip.title}: live $lo -> $ln (${liveOld.substringAfter("&d=").length} -> ${liveNew.substringAfter("#3d").length}, " +
                    "-${100 - 100 * liveNew.substringAfter("#3d").length / liveOld.substringAfter("&d=").length} %); " +
                    "route $ro -> $rn (${routeOld.substringAfter("&d=").length} -> ${routeNew.substringAfter("#3d").length}, " +
                    "-${100 - 100 * routeNew.substringAfter("#3d").length / routeOld.substringAfter("&d=").length} %)",
            )
            val oldLive = liveOld.substringAfter("&d=").length
            val newLive = liveNew.substringAfter("#3d").length
            val oldRoute = routeOld.substringAfter("&d=").length
            val newRoute = routeNew.substringAfter("#3d").length
            // The payload of the live link: 30 % shorter at least (a quarter for names the dictionary does not know).
            val least = if (trip.title.contains("unknown")) 25 else 30
            assertTrue("${trip.title}: live $oldLive -> $newLive", newLive * 100 <= oldLive * (100 - least))
            // The route link is mostly its ways, which hardly pack: a fifth shorter at least.
            assertTrue("${trip.title}: route $oldRoute -> $newRoute", newRoute * 100 <= oldRoute * 80)
            // v4 without the ways of the rides: a third shorter than v3 at least, and not much longer
            // than the live link. (These made-up walks wind far more than real ones; with real ways,
            // web/test/fixtures/route-samples.json, v4 is about half of v3, see route.test.js.)
            val route4Payload = route4.substringAfter("#4d").length
            println(
                "  route v3 -> v4: ${routeMessage(trip, routeNew).length} -> ${routeMessage(trip, route4).length} " +
                    "(link ${routeNew.length} -> ${route4.length}, payload $newRoute -> $route4Payload; live link ${liveNew.length})",
            )
            assertTrue("${trip.title}: route v4 $newRoute -> $route4Payload", route4Payload * 100 <= newRoute * 70)
            assertTrue("${trip.title}: route v4 ${route4.length}, live ${liveNew.length}", route4.length <= liveNew.length * 8 / 5)
        }
    }
}
