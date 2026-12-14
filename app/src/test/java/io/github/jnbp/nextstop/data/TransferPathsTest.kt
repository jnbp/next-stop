package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ways of the change walks through the stations: a fixture of Köln Hauptbahnhof from
 * osm-regions/transfer-paths-nordrhein-westfalen.json (© OpenStreetMap contributors): from
 * platform 1 (index 0) to platform 6/7 (index 1) through the passage under the tracks and up
 * the escalator, step-free through the underpass and the lift.
 */
class TransferPathsTest {
    private val axis1 = doubleArrayOf(50.944379, 6.956416, 50.941499, 6.959856)
    private val axis67 = doubleArrayOf(50.945026, 6.956729, 50.941519, 6.960898)

    private val walks = TransferWalkStation(
        id = "",
        name = "Köln Hauptbahnhof",
        platforms = listOf(axis1, axis67),
        stops = emptyList(),
        walks = mapOf(TransferWalkStation.pairKey(0, 1) to TransferWalk(70, 114, false)),
        region = "nordrhein-westfalen",
    )

    private val paths = TransferPathStation.build(
        "",
        "Köln Hauptbahnhof",
        listOf("1", "6;7"),
        listOf(listOf(0, 1, "i~gd`BoxugLsRao@fEqE", "ce", "ufid`B}mtgLt@|Bj@bCZrBmAnAoWwz@\\_@t@w@YZ", "tctttclc")),
    )

    private fun platform(axis: DoubleArray) = WalkEnd.Platform(axis[0] to axis[1], axis[2] to axis[3])

    @Test
    fun polylineDecodesAtSixDecimals() {
        val points = decodePolyline("i~gd`BoxugLsRao@fEqE")
        assertEquals(3, points.size)
        assertEquals(50.942453, points[0].first, 1e-9)
        assertEquals(6.958488, points[0].second, 1e-9)
        // A cut string gives the points it holds whole.
        assertEquals(1, decodePolyline("i~gd`BoxugLsR").size)
        assertTrue(decodePolyline("").isEmpty())
    }

    @Test
    fun wayFromOnePlatformToTheOther() {
        val way = paths.way(0, 1, stepFree = false)!!
        assertEquals(listOf(WalkSegmentKind.Corridor, WalkSegmentKind.Escalator), way.kinds)
        assertEquals(way.points.size - 1, way.kinds.size)
        assertEquals("1", way.fromRef)
        assertEquals("6;7", way.toRef)
        // The other way round: the points and kinds reversed, the numbers swapped.
        val back = paths.way(1, 0, stepFree = false)!!
        assertEquals(way.points.reversed(), back.points)
        assertEquals(listOf(WalkSegmentKind.Escalator, WalkSegmentKind.Corridor), back.kinds)
        assertEquals("6;7", back.fromRef)
        assertEquals("1", back.toRef)
    }

    @Test
    fun stepFreeWayWhereAsked() {
        val free = paths.way(0, 1, stepFree = true)!!
        assertTrue(WalkSegmentKind.Lift in free.kinds)
        assertTrue(WalkSegmentKind.Escalator !in free.kinds)
        assertEquals(WalkSegmentKind.Tunnel, free.kinds.first())
        assertNull(paths.way(0, 5, stepFree = false))
    }

    @Test
    fun pairOfTheChangeIsTheLongestKnownWalk() {
        assertEquals(0 to 1, changeWayPair(walks, listOf(platform(axis1)), listOf(platform(axis67)), stepFree = false))
        assertEquals(1 to 0, changeWayPair(walks, listOf(platform(axis67)), listOf(platform(axis1)), stepFree = false))
        // A place not known: none.
        assertNull(changeWayPair(walks, listOf(WalkEnd.Platform(50.0 to 6.0, 50.1 to 6.1)), listOf(platform(axis67)), false))
        val estimated = TransferWalkStation("", "x", listOf(axis1, axis67), emptyList(),
            mapOf(TransferWalkStation.pairKey(0, 1) to TransferWalk(300, null, true)))
        assertNull(changeWayPair(estimated, listOf(platform(axis1)), listOf(platform(axis67)), false))
    }

    @Test
    fun rideTracksWinAtPlatformEnds() {
        val way = paths.way(0, 1, stepFree = false)!!
        val shown = withRideTracks(way, "1", "7")
        assertEquals("1", shown.fromRef)
        assertEquals("7", shown.toRef)
        // Without the provider's numbers, those of OpenStreetMap; at a stop (no number) none.
        assertEquals("6;7", withRideTracks(way, null, " ").toRef)
        assertNull(withRideTracks(way.copy(toRef = null), null, "3").toRef)
    }

    @Test
    fun partsNamedInOrderWithShortOnesLeftOut() {
        val p = listOf(50.0 to 7.0, 50.0001 to 7.0, 50.0003 to 7.0, 50.00031 to 7.0, 50.0005 to 7.0)
        val way = StationWalkWay(p, listOf(WalkSegmentKind.Open, WalkSegmentKind.Tunnel, WalkSegmentKind.Corridor, WalkSegmentKind.Steps))
        val parts = wayParts(way)
        // The corridor of about a metre is no passage; the tunnel and the steps are.
        assertEquals(listOf(WalkSegmentKind.Tunnel, WalkSegmentKind.Steps), parts.map { it.second })
        assertEquals(0.2, parts[0].first, 0.01)
        assertTrue(parts[1].first > 0.6)
        assertTrue(wayParts(StationWalkWay(p.take(1), emptyList())).isEmpty())
        assertEquals(WalkSegmentKind.Open, WalkSegmentKind.of('x'))
        assertEquals(WalkSegmentKind.Lift, WalkSegmentKind.of('l'))
    }
}
