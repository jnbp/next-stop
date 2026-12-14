package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv137 (the owner's Pixel, live walk after getting off, dark map: the lines "M48" and "101" of
 * the stop looked broken, stray white strokes at both ends): the lines of a stop position are one
 * pill with one rim round it, their parts side by side inside it with a thin line between two,
 * nothing outside the rounded shape, and a clear pixel to every edge of the picture.
 */
class StopPositionLayoutTest {
    private val AA_ROOM = 1.5f
    private val densities = listOf(1f, 1.5f, 2f, 2.625f, 2.75f, 3f, 3.5f, 4f)

    private fun near(message: String, expected: Float, actual: Float) =
        assertEquals(message, expected.toDouble(), actual.toDouble(), 1e-3)

    @Test
    fun nothingDrawnTouchesTheEdgeOfThePicture() {
        for (density in densities) for (pill in listOf(null, 40f * density)) for (count in 0..4) {
            val widths = List(count) { (14f + 7f * it) * density }
            val at = stopPositionLayout(pill, widths, density)
            val what = "density $density, pill $pill, $count lines"
            // rv167: anti-aliasing feathers a shape half a pixel past its edge: a pixel and a half of room.
            assertTrue("$what: top ${at.top}", at.top - at.rim >= AA_ROOM)
            assertTrue("$what: bottom ${at.bottom} of ${at.height}", at.bottom + at.rim <= at.height - AA_ROOM)
            if (pill != null) {
                assertTrue("$what: pill left", at.pillLeft >= AA_ROOM)
                assertTrue("$what: pill right", at.pillRight <= at.width - AA_ROOM)
            }
            if (count > 0) {
                assertTrue("$what: rim left ${at.groupLeft - at.rim}", at.groupLeft - at.rim >= AA_ROOM)
                assertTrue("$what: rim right ${at.groupRight + at.rim} of ${at.width}", at.groupRight + at.rim <= at.width - AA_ROOM)
                if (pill != null) assertTrue("$what: pill clear of the lines", at.pillRight < at.groupLeft - at.rim)
            }
        }
    }

    @Test
    fun theLinesAreOnePillWithTheirPartsSideBySide() {
        for (density in densities) {
            val widths = listOf(26f * density, 22f * density, 14f * density)
            val at = stopPositionLayout(null, widths, density)
            near("density $density: first part at the left edge", at.groupLeft, at.segments[0])
            near("density $density: last part at the right edge", at.groupRight, at.segments[widths.size])
            for (index in widths.indices) near("density $density: part $index", widths[index], at.segments[index + 1] - at.segments[index])
            // The lines between two parts lie inside the pill, clear of its rounded ends.
            for (index in 1 until widths.size) {
                val x = at.segments[index]
                assertTrue(x - at.separator / 2f > at.groupLeft + at.corner && x + at.separator / 2f < at.groupRight - at.corner)
            }
        }
    }

    @Test
    fun oneLineHasNoSeparatorAndThePillStaysAsWideAsItsText() {
        val at = stopPositionLayout(null, listOf(30f), 1f)
        assertEquals(2, at.segments.size)
        near("width", 30f, at.groupRight - at.groupLeft)
    }
}
