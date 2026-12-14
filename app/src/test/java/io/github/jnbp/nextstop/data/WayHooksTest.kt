package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ends of ways without hooks and spikes: the S-Bahn's line at a change from an RE started with
 * a "Z" from the platform to the track, and the way through the station ran out from the
 * platform and straight back (a V at the pin of its track). Made-up coordinates only.
 */
class WayHooksTest {
    private val origin = 50.0 to 10.0

    /** The point [east] and [north] metres from the origin. */
    private fun at(east: Double, north: Double) = BoardingGeometry.moved(origin, north, east)

    private fun eastOf(point: Pair<Double, Double>) = (point.second - origin.second) * 111_320.0 * kotlin.math.cos(Math.toRadians(origin.first))
    private fun northOf(point: Pair<Double, Double>) = (point.first - origin.first) * 111_320.0

    /** The sharpest turn of [path] at any of its points, in degrees. */
    private fun sharpest(path: List<Pair<Double, Double>>): Double =
        (1 until path.lastIndex).maxOfOrNull { PathJoin.turnDegrees(path[it - 1], path[it], path[it + 1]) } ?: 0.0

    private val time = OffsetDateTime.parse("2026-11-21T10:00:00+01:00")

    private fun stop(name: String, point: Pair<Double, Double>) = Stop(name, name, point.first, point.second, null)

    private fun leg(
        product: String,
        path: List<Pair<Double, Double>>,
        from: Stop? = null,
        departure: OffsetDateTime = time,
        arrival: OffsetDateTime = time.plusMinutes(10),
        fromName: String = "A",
        toName: String = "B",
        walking: Boolean = false,
    ) = Leg(
        line = if (walking) null else "S25", product = product, walking = walking, from = fromName, to = toName,
        departure = departure, plannedDeparture = departure, arrival = arrival, plannedArrival = arrival,
        departurePlatform = null, arrivalPlatform = null, direction = "B", cancelled = false, path = path, fromPlace = from,
    )

    /**
     * The hook: the way starts at the point of the stop 19 m beside the track, runs onto the
     * track 40 m ahead and turns back the way the train goes (south). It starts beside the stop
     * on the track now and never turns back.
     */
    @Test
    fun theHookFromTheStopOntoTheTrackGoes() {
        val stopPoint = at(19.0, 0.0)
        val way = listOf(stopPoint, at(0.0, 40.0), at(0.0, -200.0), at(0.0, -1000.0))
        assertTrue(sharpest(way) > 150.0)
        val ride = clippedAtStops(leg("suburban", way, from = stop("A", stopPoint)))
        val start = ride.path.first()
        assertEquals(0.0, eastOf(start), 1.0)
        assertEquals(0.0, northOf(start), 1.0)
        assertTrue(sharpest(ride.path) < 1.0)
        for ((a, b) in ride.path.zipWithNext()) assertTrue("$a to $b runs north", northOf(b) <= northOf(a) + 1e-6)
        assertEquals(way.last(), ride.path.last())
    }

    /** The stub alone: from the point of the stop square onto the track (a corner of 90 degrees). */
    @Test
    fun theStubFromTheStopOntoTheTrackGoes() {
        val stopPoint = at(19.0, 0.0)
        val way = listOf(stopPoint, at(0.0, 0.0), at(0.0, -200.0), at(0.0, -1000.0))
        val ride = clippedAtStops(leg("regional", way, from = stop("A", stopPoint)))
        assertEquals(0.0, eastOf(ride.path.first()), 1.0)
        assertTrue(sharpest(ride.path) < 1.0)
    }

    /**
     * Cut at the middle of its platform beside the track (OsmStations.refine): the way starts at
     * that point of the platform, runs to the track 40 m ahead and back. It starts where the
     * middle of the platform lies beside the track.
     */
    @Test
    fun thePlatformCutLeavesNoZ() {
        val platform = OsmPlatform(at(4.0, -80.0), at(4.0, 100.0), "1;2", "0", listOf("S25"))
        val way = listOf(at(4.0, 10.0), at(0.0, 50.0), at(0.0, -200.0), at(0.0, -1000.0))
        val ride = PlatformChange.clipAtPlatforms(leg("suburban", way), listOf(platform), emptyList())
        assertEquals(0.0, eastOf(ride.path.first()), 1.0)
        assertEquals(10.0, northOf(ride.path.first()), 1.0)
        assertTrue(sharpest(ride.path) < 1.0)
    }

    /** At its end alike: past the stop onto the point of the station and back. */
    @Test
    fun aHookAtTheEndGoesToo() {
        val way = listOf(at(0.0, 1000.0), at(0.0, 200.0), at(0.0, -40.0), at(-19.0, 0.0))
        val clean = withoutEndHooks(way)
        assertEquals(0.0, eastOf(clean.last()), 1.0)
        assertEquals(0.0, northOf(clean.last()), 1.0)
        assertTrue(sharpest(clean) < 1.0)
    }

    /** A train that turns at a junction 120 m on keeps its way: the way after it passes far from the start. */
    @Test
    fun aRealTurnStays() {
        val way = listOf(at(0.0, 0.0), at(0.0, 120.0), at(150.0, 40.0), at(800.0, 40.0))
        assertSame(way, withoutEndHooks(way))
        val straight = (0..10).map { at(0.0, it * -100.0) }
        assertSame(straight, withoutEndHooks(straight))
    }

    /** Trams (they may loop) and buses keep their ways as they are. */
    @Test
    fun onlyRidesOnRailsLoseTheirHooks() {
        val way = listOf(at(19.0, 0.0), at(0.0, 40.0), at(0.0, -200.0), at(0.0, -1000.0))
        val tram = leg("tram", way)
        assertSame(tram, withoutEndHooks(tram))
        val bus = leg("bus", way)
        assertSame(bus, withoutEndHooks(bus))
        assertTrue(sharpest(withoutEndHooks(leg("subway", way)).path) < 1.0)
    }

    /**
     * The spike: the way through the station runs 22 m out from the platform (up an escalator)
     * and straight back to 4 m beside where it started. It goes from the pin of the platform
     * straight on now, the pin where it was, every part with its kind.
     */
    @Test
    fun theSpikeAtThePlatformGoes() {
        val e = WalkSegmentKind.Escalator
        val c = WalkSegmentKind.Corridor
        val points = listOf(at(0.0, 0.0), at(7.0, 21.0), at(4.0, 0.0), at(30.0, -30.0), at(60.0, -30.0))
        val way = StationWalkWay(points, listOf(e, e, c, c), "2", "7")
        assertTrue(sharpest(points) > 150.0)
        val clean = withoutEndSpikes(way)
        assertEquals(points.first(), clean.points.first())
        assertEquals(points.last(), clean.points.last())
        assertEquals(clean.points.size - 1, clean.kinds.size)
        assertTrue(sharpest(clean.points) < 100.0)
        assertTrue(clean.points.all { northOf(it) < 5.0 })
        assertEquals(c, clean.kinds.last())
        assertEquals("2", clean.fromRef)
        // The other way round (a change to the track of the spike): the spike at its end goes alike.
        val back = withoutEndSpikes(way.reversed())
        assertEquals(points.first(), back.points.last())
        assertEquals(back.points.size - 1, back.kinds.size)
        assertTrue(sharpest(back.points) < 100.0)
    }

    /**
     * Südkreuz (OpenStreetMap, the paths asset of 2026-11-20): the way from the S-Bahn's track 1;2
     * to the RE's 7;8 runs up the escalator 22 m and back over it. Drawn from 7;8 the spike
     * stood at the pin "Gl. 2" of the small map; it goes, the pins stay.
     */
    @Test
    fun theSpikeAtSuedkreuzGoes() {
        val points = listOf(
            52.475831 to 13.365032, 52.476019 to 13.365143, 52.47583 to 13.365089, 52.475631 to 13.365454,
            52.475445 to 13.365572, 52.475416 to 13.365699, 52.475431 to 13.365707, 52.47562 to 13.365816,
        )
        val way = StationWalkWay(points, "eeeccce".map { WalkSegmentKind.of(it) }, "1;2", "7;8").reversed()
        assertTrue(sharpest(way.points) > 150.0)
        val clean = withoutEndSpikes(way)
        assertEquals(way.points.first(), clean.points.first())
        assertEquals(way.points.last(), clean.points.last())
        assertEquals(clean.points.size - 1, clean.kinds.size)
        assertTrue(clean.points.none { it.first > 52.4759 })
        assertTrue(sharpest(clean.points.takeLast(3)) < 150.0)
    }

    /** A way out and back in the middle of the walk, or one that does not come back, stays. */
    @Test
    fun otherWaysThroughTheStationStay() {
        val o = WalkSegmentKind.Open
        val middle = StationWalkWay(listOf(at(-100.0, 0.0), at(0.0, 0.0), at(5.0, 22.0), at(4.0, 0.0), at(60.0, -30.0)), List(4) { o })
        assertSame(middle, withoutEndSpikes(middle))
        val corner = StationWalkWay(listOf(at(0.0, 0.0), at(0.0, 22.0), at(40.0, 22.0)), List(2) { o })
        assertSame(corner, withoutEndSpikes(corner))
        // Lifts stand on one spot (a part of no length): kept with their kind.
        val l = WalkSegmentKind.Lift
        val lift = StationWalkWay(listOf(at(0.0, 0.0), at(0.0, 0.0), at(0.0, 30.0), at(30.0, 30.0)), listOf(l, o, o))
        assertSame(lift, withoutEndSpikes(lift))
    }

    /**
     * The walk of a change on the big map: from the pin of the RE's platform to the pin of the
     * S-Bahn's, joined to where the RE's line ends and where the S-Bahn's starts (30 m along
     * its track), not past it and back.
     */
    @Test
    fun theWalkOfAChangeMeetsTheLines() {
        val walk = listOf(at(60.0, -30.0), at(30.0, -30.0), at(4.0, 0.0), at(3.0, 0.0))
        val rideEnd = at(66.0, -40.0)
        val rideStart = at(0.0, 30.0)
        val joined = joinedChangeWalk(walk, rideEnd, rideStart)
        assertEquals(rideEnd, joined.first())
        assertEquals(rideStart, joined.last())
        assertTrue(sharpest(joined) < 150.0)
        assertEquals(walk, joinedChangeWalk(walk, null, null))
    }

    @Test
    fun theRidesAroundAChangeAreFound() {
        val change = time.plusMinutes(10)
        val board = time.plusMinutes(16)
        val re = leg("regional", listOf(at(0.0, 0.0), at(0.0, 100.0)), arrival = change, fromName = "A", toName = "Hub")
        val s = leg("suburban", listOf(at(5.0, 100.0), at(5.0, 300.0)), departure = board, arrival = board.plusMinutes(5), fromName = "Hub", toName = "C")
        val walk = leg("", listOf(at(0.0, 100.0), at(5.0, 100.0)), departure = change, arrival = board, fromName = "Hub", toName = "Hub", walking = true)
        val (before, after) = changeRidesAround(listOf(re, s), walk)
        assertSame(re, before)
        assertSame(s, after)
        val (none, alone) = changeRidesAround(listOf(s), walk)
        assertEquals(null, none)
        assertSame(s, alone)
    }
}
