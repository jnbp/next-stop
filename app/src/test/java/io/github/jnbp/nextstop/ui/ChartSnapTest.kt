package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** A picked column cut at the end of the chart slides in, and the row still starts at a column's edge. */
class ChartSnapTest {
    private val pitch = 160

    @Test
    fun aPeekingColumnSlidesInByWholeColumns() {
        // The fifth column peeks in, 100 px of it are cut: one whole column further.
        assertEquals(pitch, snappedRevealDelta(100, 0, pitch, 4 * pitch))
        // Cut by exactly one column: that one.
        assertEquals(pitch, snappedRevealDelta(pitch, 0, pitch, 4 * pitch))
    }

    @Test
    fun aRowLeftHalfwayEndsAtAnEdge() {
        // The first column is 60 px past the start already: 100 more for the pick, rounded up to the next edge.
        assertEquals(pitch - 60, snappedRevealDelta(50, 60, pitch, 4 * pitch))
        assertEquals(2 * pitch - 60, snappedRevealDelta(120, 60, pitch, 4 * pitch))
    }

    @Test
    fun neverPastThePicksOwnStart() {
        assertEquals(30, snappedRevealDelta(100, 0, pitch, 30))
        assertEquals(0, snappedRevealDelta(0, 60, pitch, 4 * pitch))
        assertEquals(40, snappedRevealDelta(40, 10, 0, 100))
    }
}
