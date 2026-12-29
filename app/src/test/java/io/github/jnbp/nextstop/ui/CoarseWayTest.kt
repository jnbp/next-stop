package io.github.jnbp.nextstop.ui

import kotlin.math.cos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Far out a road full of hairpins is a calm line, and its chevrons point the way it goes. */
class CoarseWayTest {
    private val lat = 46.25
    private val lon = 7.55
    private val north = 1.0 / 111_320.0
    private val east = 1.0 / (111_320.0 * cos(Math.toRadians(lat)))

    /**
     * A mountain road of 12 km going up north: hairpin after hairpin, each arm 450 m long, up the
     * slope and back down a good part of it again before the next turn.
     */
    private val hairpins: List<Pair<Double, Double>> = buildList {
        var y = 0.0
        for (turn in 0 until 60) {
            val side = if (turn % 2 == 0) 0.0 else 220.0
            add(lat + y * north to lon + side * east)
            // Up by 400 m, down again by 200 m.
            y += if (turn % 2 == 0) 400.0 else -200.0
            add(lat + y * north to lon + (side + 60) * east)
        }
        add(lat + 12_000 * north to lon)
    }

    /** The chevrons of [path] at [zoom], as directions up the screen (-1 is north). */
    private fun chevrons(path: List<Pair<Double, Double>>, zoom: Double, coarse: Boolean): List<Float> {
        val step = coarseStep(zoom)
        val way = if (coarse) coarseWay(path, step) else path
        val dp = metersPerDp(zoom, lat)
        val places = FloatArray(way.size * 2)
        way.forEachIndexed { index, (latitude, longitude) ->
            places[index * 2] = (500 + (longitude - lon) / east / dp).toFloat()
            places[index * 2 + 1] = (2000 - (latitude - lat) / north / dp).toFloat()
        }
        val found = mutableListOf<Float>()
        // Close together, so every part of the way is looked at.
        walkArrows(
            places, way.size, (way.size - 1).toFloat(), 7f, 1000f, 4000f, 10f,
            look = if (coarse) ARROW_LOOK_DP * coarseShare(step) else 0f,
        ) { _, _, _, dy -> found.add(dy) }
        return found
    }

    @Test
    fun aHairpinRoadNorthNeverPointsSouthFarOut() {
        // As it was: many chevrons point down.
        assertTrue(chevrons(hairpins, 10.0, coarse = false).any { it > 0.5f })
        for (zoom in listOf(7.0, 8.0, 8.7, 9.5, 10.0, 11.0)) {
            val shown = chevrons(hairpins, zoom, coarse = true)
            assertTrue("no chevrons at $zoom", shown.isNotEmpty())
            assertTrue("south at $zoom: ${shown.filter { it > 0f }}", shown.none { it > 0f })
        }
    }

    @Test
    fun farOutTheLineLosesItsKnots() {
        assertTrue(coarseWay(hairpins, coarseStep(8.0)).size <= 4)
        val nearer = coarseWay(hairpins, coarseStep(12.9)).size
        assertTrue("$nearer points", nearer > 40)
    }

    @Test
    fun closeUpTheWayIsExact() {
        assertSame(hairpins, coarseWay(hairpins, coarseStep(14.0)))
        assertSame(hairpins, coarseWay(hairpins, coarseStep(17.5)))
        assertEquals(0f, coarseShare(coarseStep(15.0)), 0f)
        assertEquals(1f, coarseShare(coarseStep(9.0)), 0f)
    }

    @Test
    fun whatIsLeftOutIsNoWiderThanTheLine() {
        for (zoom in listOf(8.0, 10.3, 12.4, 13.7)) {
            val way = coarseWay(hairpins, coarseStep(zoom))
            val most = hairpins.maxOf { io.github.jnbp.nextstop.data.PathJoin.nearest(way, it).meters } / metersPerDp(zoom, lat)
            assertTrue("$most dp at $zoom", most <= COARSE_WAY_DP + 0.1)
        }
    }

    @Test
    fun theDirectionIsThatOfTheWayAround() {
        // Right, up a little, right again: seen from far it goes right.
        val places = floatArrayOf(0f, 100f, 100f, 100f, 100f, 90f, 200f, 90f)
        val direction = wayDirection(places, 4, 1, 100f, 95f, 50f)
        assertTrue(directionX(direction) > 0.98f)
        // At the start of the way only what follows counts.
        assertEquals(1f, directionX(wayDirection(places, 4, 0, 0f, 100f, 50f)), 0.001f)
        // A way right back to where it was keeps the direction of its stretch.
        val back = floatArrayOf(0f, 0f, 50f, 0f, 0f, 0f)
        assertEquals(1f, directionX(wayDirection(back, 3, 0, 50f, 0f, 30f)), 0.001f)
    }
}
