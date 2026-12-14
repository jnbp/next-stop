package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ways of rides without the short runs back of a shape stitched stop by stop (the S41 drew
 * zigzags and backward arrows at its stations, 0.3). Made-up coordinates only, no real places.
 */
class WayBacktracksTest {
    private val origin = 50.0 to 10.0

    /** The point [east] and [north] metres from the origin. */
    private fun at(east: Double, north: Double = 0.0) = BoardingGeometry.moved(origin, north, east)

    /**
     * The spikes of [path]: points where it turns back by more than 150 degrees and comes back
     * within [meters] of where it turned, along it.
     */
    private fun spikes(path: List<Pair<Double, Double>>, meters: Double = 400.0): List<Int> =
        (1 until path.lastIndex).filter { i ->
            if (PathJoin.turnDegrees(path[i - 1], path[i], path[i + 1]) <= 150.0) return@filter false
            var run = 0.0
            for (k in i + 1 until path.size) {
                run += PathJoin.meters(path[k - 1], path[k])
                if (run > meters) break
                if (PathJoin.nearest(path, path[k], 0, i).meters <= 30.0) return@filter true
            }
            false
        }

    private fun length(path: List<Pair<Double, Double>>) = path.zipWithNext { a, b -> PathJoin.meters(a, b) }.sum()

    private fun assertEastward(path: List<Pair<Double, Double>>) {
        assertEquals(emptyList<Int>(), spikes(path))
        for ((a, b) in path.zipWithNext()) assertTrue("$a to $b runs west", b.second >= a.second - 1e-9)
    }

    @Test
    fun aStraightWayStaysTheSame() {
        val way = (0..10).map { at(it * 100.0) }
        assertTrue(withoutBacktracks(way) === way)
        assertTrue(withoutBacktracks(listOf(at(0.0), at(10.0))).size == 2)
    }

    /** Two parts stitched at a station overlap: the first runs 170 m past where the next starts. */
    @Test
    fun anOverlapAtAStationIsLeftOut() {
        val way = listOf(at(0.0), at(400.0), at(650.0), at(480.0, 4.0), at(800.0, 2.0), at(1200.0))
        assertEquals(listOf(2), spikes(way))
        val clean = withoutBacktracks(way)
        assertEastward(clean)
        assertEquals(at(0.0), clean.first())
        assertEquals(at(1200.0), clean.last())
        assertEquals(1200.0, length(clean), 5.0)
    }

    /** A part that ends at the point of the whole station beside the track and comes back out. */
    @Test
    fun aSpikeIntoTheStationIsLeftOut() {
        val way = listOf(at(0.0), at(300.0), at(330.0, 40.0), at(302.0, 3.0), at(800.0))
        assertEquals(listOf(2), spikes(way))
        val clean = withoutBacktracks(way)
        assertEastward(clean)
        // Nothing of it reaches towards the point of the station any more.
        assertTrue(clean.all { kotlin.math.abs(northOf(it)) < 5.0 })
        assertEquals(800.0, length(clean), 5.0)
    }

    /** Three stations in a row, each with its fault, as the S41 had them: all go. */
    @Test
    fun faultsAtEveryStationGo() {
        val way = mutableListOf(at(0.0))
        for (station in 1..3) {
            val x = station * 1000.0
            way += listOf(at(x - 200.0), at(x + 120.0, 2.0), at(x - 60.0, 5.0), at(x + 300.0))
        }
        way += at(4000.0)
        assertEquals(3, spikes(way).size)
        val clean = withoutBacktracks(way)
        assertEastward(clean)
        assertEquals(4000.0, length(clean), 10.0)
    }

    /** A train that reverses in a terminus station and leaves the way it came after 900 m keeps its way. */
    @Test
    fun aRealReversalStays() {
        val way = listOf(at(0.0), at(500.0), at(1000.0), at(500.0, 3.0), at(100.0, 6.0), at(100.0, 900.0))
        assertTrue(withoutBacktracks(way) === way)
        // The same with a point every 10 m, as a shape of a feed has them.
        val dense = (0..100).map { at(it * 10.0) } + (99 downTo 10).map { at(it * 10.0, 3.0) } + (1..90).map { at(100.0, it * 10.0) }
        assertTrue(withoutBacktracks(dense) === dense)
    }

    /** A hairpin whose way back runs 60 m beside the way it came is no fault. */
    @Test
    fun aHairpinStays() {
        val way = listOf(at(0.0), at(500.0), at(0.0, 60.0), at(-300.0, 200.0))
        assertTrue(withoutBacktracks(way) === way)
    }

    @Test
    fun onlyRidesOnTracksAreCleaned() {
        val way = listOf(at(0.0), at(400.0), at(650.0), at(480.0, 4.0), at(1200.0))
        val time = OffsetDateTime.parse("2026-11-20T10:00:00+01:00")
        fun ride(product: String) = Leg(
            line = "X1", product = product, walking = false, from = "A", to = "B",
            departure = time, plannedDeparture = time, arrival = time.plusMinutes(5), plannedArrival = time.plusMinutes(5),
            departurePlatform = null, arrivalPlatform = null, direction = "B", cancelled = false, path = way,
        )
        for (product in listOf("suburban", "subway", "tram", "regional", "express")) {
            assertEastward(withoutBacktracks(ride(product)).path)
        }
        // A bus may turn in a turning place: its way stays as the provider sends it.
        val bus = ride("bus")
        assertTrue(withoutBacktracks(bus) === bus)
        val course = TripCourse(tripId = "t", line = "X1", product = "suburban", direction = "B", stops = emptyList(), path = way)
        assertEastward(withoutBacktracks(course).path)
        val clean = withoutBacktracks(course)
        assertTrue(withoutBacktracks(clean) === clean)
    }

    private fun northOf(point: Pair<Double, Double>) = (point.first - origin.first) * 111_320.0
}
