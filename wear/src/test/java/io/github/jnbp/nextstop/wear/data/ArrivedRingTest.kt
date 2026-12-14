package io.github.jnbp.nextstop.wear.data

import io.github.jnbp.nextstop.wear.tile.ringGapHalfDegrees
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArrivedRingTest {
    @Test
    fun theRingLeavesTheTimeAndTheButtonFree() {
        // From right of the time (-60°) over 300°, a gap of 25° each side of six o'clock.
        val arcs = arcsAroundEdgeButton(-60f, 300f, 25f)
        assertEquals(listOf(-60f to 125f, 115f to 125f), arcs)
    }

    @Test
    fun withoutGapOneArc() {
        assertEquals(listOf(-60f to 300f), arcsAroundEdgeButton(-60f, 300f, 0f))
    }

    @Test
    fun aGapAsWideAsTheRingLeavesNothing() {
        assertTrue(arcsAroundEdgeButton(-60f, 300f, 150f).isEmpty())
    }

    @Test
    fun theGapOfTheEdgeButtonOnSmallAndLargeWatches() {
        for (screen in listOf(192f, 227f)) {
            val gap = ringGapHalfDegrees(screen, 12f)
            assertTrue("gap $gap on $screen", gap in 20f..60f)
            val arcs = arcsAroundEdgeButton(-60f, 300f, gap)
            assertEquals(2, arcs.size)
            assertEquals(arcs[0].second, arcs[1].second, 0.001f)
        }
    }
}
