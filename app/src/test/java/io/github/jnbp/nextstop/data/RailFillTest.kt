package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** A train drawn as air lines between its stations follows the railways of the long-distance network instead. */
class RailFillTest {
    // Berlin Hbf, Wittenberge, Ludwigslust, Hamburg Hbf.
    private val berlin = 52.5251 to 13.3694
    private val wittenberge = 52.9960 to 11.7550
    private val ludwigslust = 53.3290 to 11.4930
    private val hamburg = 53.5530 to 10.0065

    // A railway from [a] to [b]: a point every two kilometres or so along a bend sideways.
    private fun railway(a: Pair<Double, Double>, b: Pair<Double, Double>, bend: Double = 0.02): List<Pair<Double, Double>> {
        val steps = 80
        return (0..steps).map { step ->
            val f = step.toDouble() / steps
            val side = bend * kotlin.math.sin(f * Math.PI)
            (a.first + (b.first - a.first) * f + side) to (a.second + (b.second - a.second) * f)
        }
    }

    private fun meters(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
        val north = (b.first - a.first) * 111_320.0
        val east = (b.second - a.second) * 111_320.0 * kotlin.math.cos((a.first + b.first) / 2 * Math.PI / 180)
        return kotlin.math.sqrt(north * north + east * east)
    }

    @Test
    fun aStationOnALongStraightStepLiesOnTheWay() {
        // A simplified way: one step of over 100 km, the station halfway along it.
        val way = listOf(berlin, wittenberge, hamburg)
        val middle = (berlin.first + wittenberge.first) / 2 to (berlin.second + wittenberge.second) / 2
        val on = nearestOnWay(middle, way)
        assertEquals(0, on.segment)
        assertTrue(on.meters < 50.0)
        assertEquals(0.5, on.share, 0.01)
        assertEquals(1, nearestOnWay(ludwigslust, way).segment)
    }

    @Test
    fun aPieceRunsBackwardsWhereTheWayDoes() {
        val way = listOf(0.0 to 0.0, 0.0 to 1.0, 0.0 to 2.0, 0.0 to 3.0)
        val a = nearestOnWay(0.0 to 0.5, way)
        val b = nearestOnWay(0.0 to 2.5, way)
        assertEquals(listOf(0.0 to 0.5, 0.0 to 1.0, 0.0 to 2.0, 0.0 to 2.5), wayPiece(way, a, b))
        assertEquals(listOf(0.0 to 2.5, 0.0 to 2.0, 0.0 to 1.0, 0.0 to 0.5), wayPiece(way, b, a))
        // Both on one step: no point of the way between them.
        val c = nearestOnWay(0.0 to 0.75, way)
        assertEquals(listOf(0.0 to 0.5, 0.0 to 0.75), wayPiece(way, a, c))
        assertEquals(listOf(0.0 to 0.75, 0.0 to 0.5), wayPiece(way, c, a))
    }

    @Test
    fun aHopFollowsOneWayThatPassesBothStations() {
        // A whole track from Berlin to Hamburg passing Wittenberge and Ludwigslust.
        val track = railway(berlin, wittenberge, 0.0) + railway(wittenberge, ludwigslust, 0.0).drop(1) + railway(ludwigslust, hamburg, 0.0).drop(1)
        val rail = RailWays(listOf(track))
        val way = railBetween(wittenberge, hamburg, rail)
        assertNotNull(way)
        assertTrue(meters(way!!.first(), wittenberge) < 50.0)
        assertTrue(meters(way.last(), hamburg) < 50.0)
        // Through Ludwigslust, not straight across.
        assertTrue(way.any { meters(it, ludwigslust) < 50.0 })
        // The other way round too.
        val back = railBetween(hamburg, wittenberge, rail)!!
        assertTrue(meters(back.first(), hamburg) < 50.0 && meters(back.last(), wittenberge) < 50.0)
    }

    @Test
    fun aNonStopHopJoinsTheWaysOfTheStopsBetween() {
        // The hops of ICE trains that stop at Wittenberge and Ludwigslust; one is kept the other way round.
        val rail = RailWays(
            listOf(
                railway(berlin, wittenberge),
                railway(ludwigslust, wittenberge),
                railway(hamburg, ludwigslust),
            ),
        )
        val way = railBetween(berlin, hamburg, rail)
        assertNotNull(way)
        assertTrue(meters(way!!.first(), berlin) < 50.0)
        assertTrue(meters(way.last(), hamburg) < 50.0)
        assertTrue(way.any { meters(it, wittenberge) < 50.0 } && way.any { meters(it, ludwigslust) < 50.0 })
        assertTrue(longestGap(way) < AIR_GAP_METERS)
        // In order: the distance to Hamburg shrinks along the way, bar the bends.
        assertTrue(meters(way[way.size / 4], hamburg) > meters(way[way.size * 3 / 4], hamburg))
    }

    @Test
    fun noWayWhereTheNetworkDoesNotKnowTheRailway() {
        val rail = RailWays(listOf(railway(berlin, wittenberge)))
        assertNull(railBetween(ludwigslust, hamburg, rail))
        // Only one of the two stations on it.
        assertNull(railBetween(berlin, hamburg, rail))
        // A way of the network that is itself an air line is no railway.
        assertNull(railBetween(berlin, hamburg, RailWays(listOf(listOf(berlin, hamburg)))))
        // A way far round is no way between them.
        val round = railway(berlin, ludwigslust, 1.5) + railway(ludwigslust, wittenberge, 1.5).drop(1)
        assertNull(railBetween(berlin, wittenberge, RailWays(listOf(round))))
        assertNull(railBetween(berlin, hamburg, RailWays(emptyList())))
    }

    @Test
    fun onlyTheAirHopsOfARideAreFilled() {
        val stops = listOf(berlin, wittenberge, ludwigslust, hamburg)
        val rail = RailWays(listOf(railway(berlin, wittenberge), railway(wittenberge, ludwigslust), railway(ludwigslust, hamburg)))
        // All air lines, as the regional HAFAS draws a Railjet.
        val filled = railFilled(stops, stops, rail)
        assertTrue(filled.size > stops.size * 10)
        assertTrue(airHops(filled, stops).isEmpty())
        assertEquals(stops.first(), filled.first())
        assertTrue(meters(filled.last(), hamburg) < 50.0)
        // Its own way up to Wittenberge stays as it is (another bend), air lines after it are filled.
        val own = railway(berlin, wittenberge, -0.03)
        val mixed = own + listOf(ludwigslust, hamburg)
        val partly = railFilled(mixed, stops, rail)
        assertEquals(own, partly.take(own.size))
        assertTrue(airHops(partly, stops).isEmpty())
        // Nothing to fill: the same way.
        val whole = railway(berlin, wittenberge) + railway(wittenberge, ludwigslust).drop(1) + railway(ludwigslust, hamburg).drop(1)
        assertSame(whole, railFilled(whole, stops, rail))
        // A network that knows none of the hops: the same way.
        assertSame(stops, railFilled(stops, stops, RailWays(listOf(railway(52.0 to 8.0, 52.3 to 8.6)))))
        // A stop without a position joins the hop it lies in.
        val partlyKnown = railFilled(stops, listOf(berlin, null, ludwigslust, hamburg), rail)
        assertTrue(partlyKnown.size > stops.size * 10)
    }

    @Test
    fun onlyTrainsAcrossTheLandAreDrawnAlongTheNetwork() {
        val stops = listOf(berlin, wittenberge)
        RailFill.take(listOf(railway(berlin, wittenberge)))
        val path = listOf(berlin, wittenberge)
        assertSame(path, RailFill.drawn("bus|1", "bus", "X9", path, stops))
        val drawn = RailFill.drawn("rj|1", "express", "RJ 382", path, stops)
        assertTrue(drawn.size > 10)
        // Kept for the trip: the same way again.
        assertSame(drawn, RailFill.drawn("rj|1", "express", "RJ 382", path, stops))
        RailFill.take(emptyList())
        assertSame(path, RailFill.drawn("rj|2", "express", "RJ 382", path, stops))
    }
}
