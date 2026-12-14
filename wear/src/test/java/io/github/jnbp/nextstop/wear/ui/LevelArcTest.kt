package io.github.jnbp.nextstop.wear.ui

import io.github.jnbp.nextstop.wear.data.TransferComfort
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The arc of the transfer level picker on the watch: angles, touches, crown notches and when it closes. */
class LevelArcTest {
    private val w = 400f

    /** A point on the arc's circle (or [share] of the width from the middle) at [degrees]. */
    private fun at(degrees: Float, share: Float = LevelArc.RADIUS_SHARE): Pair<Float, Float> {
        val a = Math.toRadians(degrees.toDouble())
        return (w / 2 + w * share * cos(a).toFloat()) to (w / 2 + w * share * sin(a).toFloat())
    }

    @Test
    fun oneStopPerLevelFromTopToBottom() {
        assertEquals(TransferComfort.entries.size, LevelArc.LEVELS)
        assertEquals(LevelArc.START_DEGREES, LevelArc.degreesOf(0), 0f)
        assertEquals(LevelArc.END_DEGREES, LevelArc.degreesOf(3), 0f)
        // Evenly apart, Relaxed above (negative: up) and Sprint below.
        val stops = (0 until 4).map { LevelArc.degreesOf(it) }
        stops.zipWithNext().forEach { (a, b) -> assertEquals(110f / 3, b - a, 1e-4f) }
        assertTrue(stops.first() < 0f && stops.last() > 0f)
        // Out of range clamps.
        assertEquals(LevelArc.END_DEGREES, LevelArc.degreesOf(7), 0f)
        assertEquals(LevelArc.START_DEGREES, LevelArc.degreesOf(-1), 0f)
    }

    @Test
    fun angleToNearestLevel() {
        for (level in 0 until 4) assertEquals(level, LevelArc.levelAt(LevelArc.degreesOf(level)))
        // Just either side of the half-way point between Normal and Knapp.
        val mid = (LevelArc.degreesOf(1) + LevelArc.degreesOf(2)) / 2
        assertEquals(1, LevelArc.levelAt(mid - 0.5f))
        assertEquals(2, LevelArc.levelAt(mid + 0.5f))
        // Beyond the ends: the end levels.
        assertEquals(0, LevelArc.levelAt(-120f))
        assertEquals(3, LevelArc.levelAt(120f))
    }

    @Test
    fun touchAngleFromTheMiddle() {
        assertEquals(0f, LevelArc.touchDegrees(w, w / 2, w, w), 1e-4f)
        assertEquals(90f, LevelArc.touchDegrees(w / 2, w, w, w), 1e-4f)
        assertEquals(-90f, LevelArc.touchDegrees(w / 2, 0f, w, w), 1e-4f)
    }

    @Test
    fun aTouchOnTheArcPicksItsStop() {
        for (level in 0 until 4) {
            val (x, y) = at(LevelArc.degreesOf(level))
            assertEquals(level, LevelArc.levelAtTouch(x, y, w, w))
            // A finger a little inside the edge still counts.
            val (ix, iy) = at(LevelArc.degreesOf(level), 0.33f)
            assertEquals(level, LevelArc.levelAtTouch(ix, iy, w, w))
        }
        // A little beyond the ends: the end levels.
        val (bx, by) = at(LevelArc.END_DEGREES + 12f)
        assertEquals(3, LevelArc.levelAtTouch(bx, by, w, w))
    }

    @Test
    fun touchesAwayFromTheArcAreNotPicks() {
        // The middle (figure and "Fertig"), the left half, the top and the bottom.
        assertNull(LevelArc.levelAtTouch(w / 2, w / 2, w, w))
        val (cx, cy) = at(0f, 0.2f)
        assertNull(LevelArc.levelAtTouch(cx, cy, w, w))
        val (lx, ly) = at(180f)
        assertNull(LevelArc.levelAtTouch(lx, ly, w, w))
        val (tx, ty) = at(-90f)
        assertNull(LevelArc.levelAtTouch(tx, ty, w, w))
        val (dx, dy) = at(90f)
        assertNull(LevelArc.levelAtTouch(dx, dy, w, w))
        assertNull(LevelArc.levelAtTouch(10f, 10f, 0f, 0f))
    }

    @Test
    fun aDragFollowsTheFingerAndKeepsTheEnds() {
        val (x, y) = at(LevelArc.degreesOf(2), 0.1f)
        assertEquals(2, LevelArc.levelWhileDragging(x, y, w, w))
        val (bx, by) = at(100f)
        assertEquals(3, LevelArc.levelWhileDragging(bx, by, w, w))
    }

    @Test
    fun crownNotchesAddUpAndKeepTheRest() {
        assertEquals(0 to 30f, LevelArc.notches(30f))
        val (one, rest) = LevelArc.notches(30f + 45f)
        assertEquals(1, one)
        assertEquals(15f, rest, 1e-4f)
        assertEquals(-2, LevelArc.notches(-125f).first)
        assertEquals(3, LevelArc.stepBy(2, 5))
        assertEquals(0, LevelArc.stepBy(1, -3))
        assertEquals(2, LevelArc.stepBy(1, 1))
    }

    @Test
    fun closesShortlyAfterAPickAndAfterAWhileWithoutInput() {
        assertEquals(LevelArc.PICK_CLOSE_MILLIS, LevelArc.closeDelayMillis(picked = true, holding = false))
        assertEquals(LevelArc.IDLE_CLOSE_MILLIS, LevelArc.closeDelayMillis(picked = false, holding = false))
        assertNull(LevelArc.closeDelayMillis(picked = true, holding = true))
        assertTrue(LevelArc.PICK_CLOSE_MILLIS < LevelArc.IDLE_CLOSE_MILLIS)
        assertEquals(2_500L, LevelArc.IDLE_CLOSE_MILLIS)
        // The crown (no pick) waits the whole idle time from its last notch.
        assertFalse(LevelArc.closeDue(1_000L, 3_499L, picked = false, holding = false))
        assertTrue(LevelArc.closeDue(1_000L, 3_500L, picked = false, holding = false))
        assertTrue(LevelArc.closeDue(1_000L, 1_450L, picked = true, holding = false))
        assertFalse(LevelArc.closeDue(1_000L, 1_449L, picked = true, holding = false))
        // Never while the finger is still on the arc.
        assertFalse(LevelArc.closeDue(0L, 60_000L, picked = false, holding = true))
    }

    @Test
    fun oneTickPerLevelCrossedAtMostAll() {
        assertEquals(0, LevelArc.ticksBetween(2, 2))
        assertEquals(1, LevelArc.ticksBetween(1, 2))
        assertEquals(3, LevelArc.ticksBetween(0, 3))
        assertEquals(2, LevelArc.ticksBetween(3, 1))
        assertEquals(LevelArc.LEVELS - 1, LevelArc.ticksBetween(0, 99))
    }

    @Test
    fun withTouchExplorationItNeverClosesByItself() {
        assertNull(LevelArc.closeDelayMillis(picked = false, holding = false, explore = true))
        assertNull(LevelArc.closeDelayMillis(picked = true, holding = false, explore = true))
        assertEquals(LevelArc.IDLE_CLOSE_MILLIS, LevelArc.closeDelayMillis(picked = false, holding = false))
    }
}
