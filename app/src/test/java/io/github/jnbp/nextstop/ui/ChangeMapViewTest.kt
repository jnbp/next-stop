package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The map of one change: it opens at the change, and nothing of the rest of the journey sticks to its edges. */
class ChangeMapViewTest {
    @Test
    fun aMarkFarOffTheMapHoldsNoName() {
        // The start of a journey 500 km north east, its end far south, seen from the change between.
        assertFalse(markInView(90_000f, -120_000f, 20f, 1080f, 2400f))
        assertFalse(markInView(-8_000f, 60_000f, 40f, 1080f, 2400f))
        assertFalse(markInView(500f, -21f, 20f, 1080f, 2400f))
        // Cut by the edge it is still there.
        assertTrue(markInView(-10f, 1200f, 20f, 1080f, 2400f))
        assertTrue(markInView(500f, 1200f, 20f, 1080f, 2400f))
    }

    @Test
    fun aNameKeepsOffTheLogo() {
        // A mark just above the lower left corner: below it lies the logo.
        val free = forcedLabelSide(150f, 2280f, 20f, 8f, 200f, 40f, 1080f, 2400f, 8f)
        assertEquals(0, free)
        val corner = forcedLabelSide(150f, 2320f, 20f, 8f, 200f, 40f, 1080f, 2400f, 8f, 340f, 100f)
        assertEquals("above it", 2, corner)
        assertNotEquals(3, corner)
    }

    @Test
    fun theCameraStartsNearTheWalkFromFarAway() {
        // From the frame of a journey through half of Europe to a change of 150 m.
        assertEquals(15.5, walkStartZoom(8.3, 17.5, 40.0)!!, 0.0)
        assertEquals(15.5, walkStartZoom(17.0, 17.5, 9_000.0)!!, 0.0)
        // A small move of the frame while the traveller walks just eases.
        assertNull(walkStartZoom(16.8, 17.5, 120.0))
        assertNull(walkStartZoom(16.8, Double.NaN, 120.0))
    }
}
