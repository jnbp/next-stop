package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The drawn info icon: the shape of the draft, centred exactly at every size. */
class InfoIconShapeTest {
    @Test
    fun followsTheDraftOnTheGridOf24() {
        val shape = InfoIconShape(24f)
        assertEquals(2f, shape.ringStroke, 1e-4f)
        assertEquals(11f, shape.ringRadius, 1e-4f)
        assertEquals(1.5f, shape.dotRadius, 1e-4f)
        assertEquals(7.3f - 12f, shape.dotY, 1e-4f)
        assertEquals(10.6f - 12f, shape.stemTop, 1e-4f)
        assertEquals(17.3f - 12f, shape.stemBottom, 1e-4f)
        assertEquals(2.3f, shape.stemStroke, 1e-4f)
    }

    @Test
    fun theIStandsInTheMiddleOfItsRingAtEverySize() {
        for (side in listOf(12f, 16f, 20f, 36f, 48f, 63f)) {
            val shape = InfoIconShape(side)
            // The ring fills the box: its outer edge is the edge of the box.
            assertEquals(side / 2f, shape.ringRadius + shape.ringStroke / 2f, 1e-3f)
            // The "i" is centred up and down to within a few hundredths of the box.
            val middle = (shape.glyphTop + shape.glyphBottom) / 2f
            assertTrue("off by $middle at $side", kotlin.math.abs(middle) < side * 0.01f)
            // The dot and the stem do not touch, and both lie inside the ring.
            assertTrue(shape.dotY + shape.dotRadius < shape.stemTop - shape.stemStroke / 2f)
            assertTrue(-shape.glyphTop < shape.ringRadius - shape.ringStroke / 2f)
            assertTrue(shape.glyphBottom < shape.ringRadius - shape.ringStroke / 2f)
        }
    }
}
