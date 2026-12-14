package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv137 (the owner's Pixel, live walk: the name of the destination beside its badge was cut at
 * the right edge of the map): names are placed whole on the map; the destination near the right
 * edge takes the left side of its badge, and is kept inside where no side fits.
 */
class MapLabelFitTest {
    private val areaWidth = 1080f
    private val areaHeight = 1900f
    private val margin = 10f

    @Test
    fun aNameRunningOffTheEdgeDoesNotCount() {
        assertTrue(labelInView(500f, 600f, 300f, 40f, areaWidth, areaHeight, margin))
        assertFalse(labelInView(900f, 600f, 300f, 40f, areaWidth, areaHeight, margin))
        assertFalse(labelInView(-5f, 600f, 300f, 40f, areaWidth, areaHeight, margin))
        assertFalse(labelInView(500f, 1880f, 300f, 40f, areaWidth, areaHeight, margin))
    }

    @Test
    fun theDestinationNearTheRightEdgeIsNamedOnItsLeft() {
        // The badge 60 px from the right edge, a long name: it does not fit on the right.
        val side = forcedLabelSide(1020f, 900f, 40f, 10f, 360f, 40f, areaWidth, areaHeight, margin)
        assertEquals(1, side)
        val left = labelSideX(side, 1020f, 40f, 10f, 360f)
        assertTrue(labelInView(left, 880f, 360f, 40f, areaWidth, areaHeight, margin))
        // Near the left edge: on its right, as always.
        assertEquals(0, forcedLabelSide(60f, 900f, 40f, 10f, 360f, 40f, areaWidth, areaHeight, margin))
    }

    @Test
    fun whereNoSideFitsTheNameIsKeptInside() {
        val side = forcedLabelSide(540f, 900f, 40f, 10f, 1200f, 40f, areaWidth, areaHeight, margin)
        assertEquals(0, side)
        assertEquals(margin, keepInView(590f, 1200f, areaWidth, margin), 0f)
        assertEquals(areaWidth - margin - 300f, keepInView(950f, 300f, areaWidth, margin), 0f)
        assertEquals(400f, keepInView(400f, 300f, areaWidth, margin), 0f)
    }
}
