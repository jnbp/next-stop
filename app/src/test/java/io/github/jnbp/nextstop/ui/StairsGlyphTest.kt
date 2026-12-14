package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StairsGlyphTest {
    private val points = stairsGlyphPoints(centerX = 0f, bottom = 0f, unit = 1f)
    private val xs = points.filterIndexed { index, _ -> index % 2 == 0 }
    private val ys = points.filterIndexed { index, _ -> index % 2 == 1 }

    @Test
    fun matchesTheReferenceVariantB() {
        // The reference path in its 150-unit box, moved so the glyph is centred and stands on 0.
        val reference = listOf(21 to 131, 37 to 131, 37 to 101, 61 to 101, 61 to 71, 85 to 71, 85 to 41, 113 to 41)
        val middle = (21 + 113) / 2f
        reference.forEachIndexed { index, (x, y) ->
            assertEquals(x - middle, xs[index], 0.001f)
            assertEquals(-(131 - y).toFloat(), ys[index], 0.001f)
        }
    }

    @Test
    fun startsWithAFloorTreadAndAlternates() {
        // Horizontal first (the floor), then riser and tread in turn: every segment is straight.
        for (segment in 0 until xs.size - 1) {
            val horizontal = segment % 2 == 0
            if (horizontal) assertEquals(ys[segment], ys[segment + 1], 0f) else assertEquals(xs[segment], xs[segment + 1], 0f)
        }
        assertEquals(0f, ys.first(), 0f)
    }

    @Test
    fun risersAreTallerThanTreadsAndTheLandingIsLongest() {
        val treads = (0 until xs.size - 1 step 2).map { xs[it + 1] - xs[it] }
        val risers = (1 until xs.size - 1 step 2).map { ys[it] - ys[it + 1] }
        val inner = treads.subList(1, treads.size - 1)
        assertTrue(risers.all { riser -> inner.all { riser > it } })
        assertTrue(inner.all { treads.last() > it })
    }

    @Test
    fun centredAndScaled() {
        val scaled = stairsGlyphPoints(centerX = 50f, bottom = 40f, unit = 0.5f)
        val left = scaled.filterIndexed { index, _ -> index % 2 == 0 }
        assertEquals(100f, left.min() + left.max(), 0.001f)
        assertEquals(STAIRS_GLYPH_WIDTH * 0.5f, left.max() - left.min(), 0.001f)
        assertEquals(40f, scaled[1], 0f)
        // The stroke keeps its share of the width: 12 of 92 units, 2 dp at 15 dp.
        assertEquals(2f, STAIRS_GLYPH_STROKE * 15f / STAIRS_GLYPH_WIDTH, 0.05f)
    }
}
