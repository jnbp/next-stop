package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A change from one train to another (U9 to S41 at Westhafen) has no bus or tram stop position
 * at its ends: the walk details leave out the bus stop on the bridge above the platform.
 */
class RailChangePinsTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T08:00:00+01:00")

    private fun leg(product: String, from: Long, to: Long, walking: Boolean = false) = Leg(
        if (walking) null else "L", product, walking, "A", "B",
        start.plusMinutes(from), start.plusMinutes(from), start.plusMinutes(to), start.plusMinutes(to),
        null, null, null, false,
    )

    @Test
    fun walkLegBetweenTwoTrainsIsARailChange() {
        val u9 = leg("subway", 0, 10)
        val walk = leg("", 10, 14, walking = true)
        val s41 = leg("suburban", 16, 30)
        assertTrue(railChange(listOf(u9, walk, s41), walk))
    }

    @Test
    fun walkToABusOrFromATramIsNoRailChange() {
        val u9 = leg("subway", 0, 10)
        val walk = leg("", 10, 14, walking = true)
        val bus = leg("bus", 16, 30)
        assertFalse(railChange(listOf(u9, walk, bus), walk))
        val tram = leg("tram", 0, 10)
        val s41 = leg("suburban", 16, 30)
        assertFalse(railChange(listOf(tram, walk, s41), walk))
    }

    @Test
    fun firstAndLastWalksAreNoRailChange() {
        val walkIn = leg("", 0, 5, walking = true)
        val u9 = leg("subway", 6, 10)
        val walkOut = leg("", 10, 14, walking = true)
        val legs = listOf(walkIn, u9, walkOut)
        assertFalse(railChange(legs, walkIn))
        assertFalse(railChange(legs, walkOut))
    }

    @Test
    fun madeUpWalkOfAChangeWithoutWalkLegIsFoundByItsTimes() {
        val u9 = leg("subway", 0, 10)
        val s41 = leg("suburban", 14, 30)
        val made = leg("", 10, 14, walking = true)
        assertTrue(railChange(listOf(u9, s41), made))
        val bus = leg("bus", 14, 30)
        assertFalse(railChange(listOf(u9, bus), made))
        // Times of no change in the journey: unknown, the walk keeps its stop positions.
        assertFalse(railChange(listOf(u9, s41), leg("", 3, 4, walking = true)))
    }

    @Test
    fun regionalAndExpressCountAsTrains() {
        val re = leg("regional", 0, 10)
        val walk = leg("", 10, 14, walking = true)
        val ice = leg("express", 16, 30)
        assertTrue(railChange(listOf(re, walk, ice), walk))
    }
}
