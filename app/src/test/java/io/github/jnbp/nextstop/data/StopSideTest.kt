package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv140: a bus or tram ride is boarded and left at the stop position of its own direction of
 * travel (see [rideSpotCandidates], [kerbOffsetMeters]). Synthetic geometry: a two-way street
 * running west to east, one stop of one name with a position on each side, 25 m apart along the
 * street, both listing the line, no numbers (as most bus stops of the VBB). The provider gives
 * one point for the whole stop, right at the north position.
 */
class StopSideTest {
    private val lat = 50.0
    private val metersLon = 1.0 / (111_320.0 * Math.cos(Math.toRadians(lat)))
    private val metersLat = 1.0 / 111_320.0
    private fun at(east: Double, north: Double) = (lat + north * metersLat) to (10.0 + east * metersLon)

    private class Pos(val name: String, val position: Pair<Double, Double>, val lines: List<String> = listOf("M1"))

    // North side (left of an eastbound bus) at x = 0, south side (right of it) at x = 25, both 9 m off the middle.
    private val north = Pos("north", at(0.0, 9.0))
    private val south = Pos("south", at(25.0, -9.0))
    private val stop = listOf(north, south)
    // The provider's one point of the stop: at the north position.
    private val providerPoint = at(0.0, 8.0)

    private fun eastbound(endX: Double = 0.0) = listOf(at(-400.0, 0.0), at(-200.0, 0.0), at(-50.0, 0.0), at(endX, 0.0))
    private fun westbound(endX: Double = 0.0) = listOf(at(400.0, 0.0), at(200.0, 0.0), at(50.0, 0.0), at(endX, 0.0))

    private fun pick(
        path: List<Pair<Double, Double>>,
        boarding: Boolean,
        side: TrafficSide = TrafficSide.Right,
        quay: Boolean = false,
        place: Pair<Double, Double>? = providerPoint,
        positions: List<Pos> = stop,
    ): String? {
        val anchor = (if (boarding) path.firstOrNull() else path.lastOrNull()) ?: place!!
        val candidates = rideSpotCandidates(
            positions, { it.position }, { null }, { "M1" in it.lines }, anchor, path, boarding, side, place, quay,
        )
        return pickRideSpot(candidates, null)?.item?.name
    }

    @Test
    fun anEastboundBusIsLeftAtTheSouthPositionNotTheNearestToTheProvidersPoint() {
        // The way ends at the provider's point, beside the north position: before, the nearest one (north) was taken.
        assertEquals("south", pick(eastbound() + providerPoint, boarding = false))
    }

    @Test
    fun aWestboundBusIsLeftAtTheNorthPosition() {
        assertEquals("north", pick(westbound(25.0) + at(25.0, -8.0), boarding = false))
    }

    @Test
    fun boardingTakesTheSideOfTheDirectionOfTravelToo() {
        // The way starts at the provider's point and leaves eastward: the bus stops on the south side.
        val path = listOf(providerPoint, at(0.0, 0.0), at(60.0, 0.0), at(200.0, 0.0), at(400.0, 0.0))
        assertEquals("south", pick(path, boarding = true))
        val west = listOf(at(25.0, -8.0), at(25.0, 0.0), at(-40.0, 0.0), at(-200.0, 0.0), at(-400.0, 0.0))
        assertEquals("north", pick(west, boarding = true))
    }

    @Test
    fun withLeftHandTrafficAnEastboundBusStopsOnTheNorthSide() {
        assertEquals("north", pick(eastbound(25.0) + at(25.0, -8.0), boarding = false, side = TrafficSide.Left))
    }

    @Test
    fun aProviderPointAtTheQuayIsTrustedWithoutAWay() {
        // Transitous names the quay ("de:..:..:1:1") at the south position: taken, though no way says the direction.
        assertEquals("south", pick(emptyList(), boarding = false, quay = true, place = at(25.0, -8.0)))
    }

    @Test
    fun aProviderPointAtTheQuayWinsOverTheSideRule() {
        // An eastbound way, but the provider's own quay is the north one (a stop on the far side of a one-way loop, say).
        assertEquals("north", pick(eastbound() + providerPoint, boarding = false, quay = true))
    }

    @Test
    fun withoutAWayTheChoiceIsAsBefore() {
        // No direction: the nearest to the provider's point, as before rv140.
        assertEquals("north", pick(emptyList(), boarding = false))
    }

    @Test
    fun twoPositionsOnTheSameSideAreNotFiltered() {
        val both = listOf(Pos("near", at(0.0, -9.0)), Pos("far", at(30.0, -9.0)))
        assertEquals("near", pick(eastbound() + at(0.0, -8.0), boarding = false, positions = both))
    }

    @Test
    fun aSidewaysHopAtTheEndOfTheWayDoesNotTurnTheDirection() {
        val path = eastbound(12.0) + at(12.0, 8.0)
        assertTrue(kerbOffsetMeters(path, boarding = false, point = south.position, side = TrafficSide.Right)!! > 5.0)
        assertTrue(kerbOffsetMeters(path, boarding = false, point = north.position, side = TrafficSide.Right)!! < -5.0)
    }

    @Test
    fun noDirectionWithoutAWay() {
        assertNull(kerbOffsetMeters(emptyList(), boarding = false, point = south.position, side = TrafficSide.Right))
        assertNull(kerbOffsetMeters(listOf(at(0.0, 0.0), at(3.0, 0.0)), boarding = false, point = south.position, side = TrafficSide.Right))
    }

    @Test
    fun theSideOfTrafficByCountry() {
        assertEquals(TrafficSide.Right, trafficSideAt(52.52 to 13.40)) // Berlin
        assertEquals(TrafficSide.Left, trafficSideAt(51.507 to -0.128)) // London
        assertEquals(TrafficSide.Left, trafficSideAt(53.35 to -6.26)) // Dublin
        assertEquals(TrafficSide.Left, trafficSideAt(35.68 to 139.77)) // Tokyo
        assertEquals(TrafficSide.Left, trafficSideAt(-33.87 to 151.21)) // Sydney
        assertEquals(TrafficSide.Right, trafficSideAt(50.95 to 1.86)) // Calais
        assertEquals(TrafficSide.Right, trafficSideAt(35.10 to 129.04)) // Busan
        assertEquals(TrafficSide.Right, trafficSideAt(43.12 to 131.89)) // Vladivostok
        assertEquals(TrafficSide.Right, trafficSideAt(25.03 to 121.56)) // Taipei
        assertEquals(TrafficSide.Right, trafficSideAt(48.86 to 2.35)) // Paris
    }

    @Test
    fun aWalkAfterTheRideStartsAtItsStopPosition() {
        val spot = south.position
        // A straight walk from the provider's point: it starts at the stop position instead.
        val straight = listOf(providerPoint, at(100.0, 80.0))
        assertEquals(listOf(spot, at(100.0, 80.0)), walkFromSpot(straight, spot))
        // A way of its own: led from the stop position, cut where it lies beside it.
        val way = listOf(providerPoint, at(0.0, 20.0), at(0.0, 80.0))
        val led = walkFromSpot(way, spot)!!
        assertEquals(spot, led.first())
        assertEquals(at(0.0, 80.0), led.last())
        // Too far from where the walk starts: left as it is.
        assertNull(walkFromSpot(listOf(at(1000.0, 0.0), at(1100.0, 0.0)), spot))
        assertNull(walkFromSpot(emptyList(), spot))
    }

    @Test
    fun aCornerJustBeforeTheStopCountsTheStreetTheStopIsOn() {
        // North along a street, then east round a corner 50 m before the provider's point: the
        // positions are staggered along the eastward street, the own one (south) nearer the corner.
        val corner = listOf(at(0.0, -400.0), at(0.0, -100.0), at(0.0, 0.0), at(50.0, 0.0))
        val own = Pos("own", at(20.0, -8.0))
        val other = Pos("other", at(60.0, 8.0))
        assertTrue(kerbOffsetMeters(corner, boarding = false, point = own.position, side = TrafficSide.Right)!! > 5.0)
        assertTrue(kerbOffsetMeters(corner, boarding = false, point = other.position, side = TrafficSide.Right)!! < -5.0)
        assertEquals("own", pick(corner + at(50.0, 7.0), boarding = false, positions = listOf(own, other)))
    }

    @Test
    fun aTurningLoopAtTheEndOfTheLineCountsTheWayBack() {
        // East to the end of the line, round a turning loop, 40 m back west to the stop on the north side.
        val loop = ArrayList<Pair<Double, Double>>()
        loop.add(at(0.0, 0.0)); loop.add(at(300.0, 0.0))
        for (i in 0..12) {
            val a = Math.toRadians(-90.0 + i * 15.0)
            loop.add(at(300.0 + 15 * Math.cos(a), 15.0 + 15 * Math.sin(a)))
        }
        loop.add(at(260.0, 30.0))
        assertTrue(kerbOffsetMeters(loop, boarding = false, point = at(262.0, 38.0), side = TrafficSide.Right)!! > 5.0)
        assertTrue(kerbOffsetMeters(loop, boarding = false, point = at(262.0, 22.0), side = TrafficSide.Right)!! < -5.0)
    }

    @Test
    fun boardingRightAfterACornerCountsTheFirstStreet() {
        // The way leaves west, turns north after 30 m: the bus stops on the north side of the westward street.
        val board = listOf(at(0.0, 0.0), at(-30.0, 0.0), at(-30.0, 300.0))
        assertTrue(kerbOffsetMeters(board, boarding = true, point = at(-5.0, 8.0), side = TrafficSide.Right)!! > 5.0)
        assertTrue(kerbOffsetMeters(board, boarding = true, point = at(-5.0, -8.0), side = TrafficSide.Right)!! < -5.0)
    }

    @Test
    fun aPositionFarFromTheWayLiesOnNoSide() {
        // A bay of a bus station 60 m off the way: no side, so it is not filtered out by one.
        assertNull(kerbOffsetMeters(eastbound(), boarding = false, point = at(0.0, -60.0), side = TrafficSide.Right))
    }

    @Test
    fun aRefreshWithoutWaysKeepsTheStopPositionsChosenWithThem() {
        val time = java.time.OffsetDateTime.parse("2026-12-11T20:00:00+01:00")
        fun spot(p: Pos, label: String? = "") = WalkTarget(WalkTargetKind.StopPosition, label, p.position.first, p.position.second)
        fun ride(path: List<Pair<Double, Double>>, alight: WalkTarget?) = Leg(
            "M1", "bus", false, "A", "B", time, time, time.plusMinutes(5), time.plusMinutes(5),
            null, null, null, false, path = path, alightingSpot = alight,
        )
        val known = ride(eastbound() + south.position, spot(south))
        // Refreshed without polylines: no way, so the stop position nearest to the provider's point.
        val fresh = ride(emptyList(), spot(north))
        assertEquals(south.position, WalkAccess.keptWay(fresh, known).alightingSpot!!.position)
        // The provider names a position number since: that one.
        val numbered = ride(emptyList(), spot(north, "2"))
        assertEquals(north.position, WalkAccess.keptWay(numbered, known).alightingSpot!!.position)
        // A fresh answer with its way keeps its own choice.
        val withWay = ride(westbound(), spot(north))
        assertEquals(north.position, WalkAccess.keptWay(withWay, known).alightingSpot!!.position)
    }

    @Test
    fun theSideOfTrafficAtTheBordersOfTheCountriesWithPacks() {
        // Traffic on the left: each a city with a station pack.
        listOf(
            51.507 to -0.128,
            53.35 to -6.26,
            35.68 to 139.77,
            -33.87 to 151.21,
            28.61 to 77.21,
            19.08 to 72.88,
            24.86 to 67.0,
            31.55 to 74.34,
            33.69 to 73.05,
            34.0 to 71.5,
            30.18 to 67.0,
            6.93 to 79.85,
            23.81 to 90.41,
            22.57 to 88.36,
            13.08 to 80.27,
            12.97 to 77.59,
            26.14 to 91.74,
            24.8 to 93.94,
            30.73 to 76.78,
            34.08 to 74.8,
            27.7 to 85.3,
            13.75 to 100.5,
            18.79 to 98.98,
            7.88 to 98.39,
            16.43 to 102.83,
            17.41 to 102.79,
            7.0 to 100.47,
            3.14 to 101.69,
            1.35 to 103.82,
            -6.2 to 106.85,
            -7.25 to 112.75,
            -8.65 to 115.22,
            3.59 to 98.67,
            1.55 to 110.35,
            5.98 to 116.07,
            -1.29 to 36.82,
            -4.04 to 39.67,
            0.35 to 32.58,
            -6.8 to 39.28,
            -26.2 to 28.05,
            -33.92 to 18.42,
            -29.86 to 31.03,
            -22.56 to 17.08,
            -25.97 to 32.57,
            22.28 to 114.16,
            22.44 to 114.03,
            22.19 to 113.54,
            32.29 to -64.78,
            35.17 to 33.36,
            35.9 to 14.51,
            28.21 to 83.99,
            27.49 to 95.36,
            27.47 to 94.9,
            -36.85 to 174.76,
        ).forEach { assertEquals(it.toString(), TrafficSide.Left, trafficSideAt(it)) }
        // Traffic on the right, many of them right across a border from the ones above.
        listOf(
            52.52 to 13.4,
            50.95 to 1.86,
            35.1 to 129.04,
            43.12 to 131.89,
            25.03 to 121.56,
            48.86 to 2.35,
            34.53 to 69.17,
            31.6 to 65.7,
            34.43 to 70.45,
            33.34 to 69.92,
            29.5 to 60.86,
            27.37 to 62.33,
            25.29 to 60.64,
            29.65 to 91.1,
            39.47 to 75.99,
            31.48 to 79.8,
            17.97 to 102.6,
            11.55 to 104.92,
            13.66 to 102.56,
            13.36 to 103.86,
            15.12 to 105.8,
            16.55 to 104.75,
            16.69 to 98.5,
            20.45 to 99.88,
            16.8 to 96.16,
            21.97 to 96.08,
            20.15 to 92.9,
            21.3 to 92.85,
            24.22 to 94.31,
            9.98 to 98.55,
            12.44 to 98.6,
            11.6 to 102.98,
            10.8 to 106.6,
            14.6 to 120.98,
            6.9 to 122.07,
            5.03 to 119.77,
            22.53 to 114.05,
            22.48 to 113.91,
            22.54 to 114.12,
            22.27 to 113.57,
            23.13 to 113.26,
            9.0 to 38.75,
            3.55 to 39.05,
            2.05 to 45.32,
            -0.36 to 42.54,
            -1.95 to 30.06,
            -1.68 to 29.22,
            -3.38 to 29.36,
            -8.84 to 13.23,
            -14.92 to 13.49,
            -18.88 to 47.51,
            4.85 to 31.58,
            26.0 to 95.7,
            28.66 to 87.12,
            37.57 to 126.98,
            35.54 to 129.31,
            49.64 to -1.62,
            51.03 to 2.37,
            51.23 to 2.92,
            25.04 to 102.71,
            21.03 to 105.85,
        ).forEach { assertEquals(it.toString(), TrafficSide.Right, trafficSideAt(it)) }
    }
}
