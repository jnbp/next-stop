package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The parts of a choice in a settings row share its whole width (see segmentWeights). */
class SegmentWeightsTest {
    @Test
    fun shortLabelsShareTheWidthAlike() {
        // "0′ / 30′ / 60′ / 120′" in a row of 300 px: four equal parts, none squeezed at the start.
        assertEquals(listOf(1f, 1f, 1f, 1f), segmentWeights(listOf(12, 24, 24, 36), available = 300, padding = 4, gap = 3))
    }

    @Test
    fun labelsThatOnlyFitByTheirOwnWidthGetWhatTheyNeed() {
        // Alike they would need 3 x 120 = 360 px; by their own widths 220 + 6 fit in 240.
        assertEquals(listOf(120f, 50f, 50f), segmentWeights(listOf(100, 30, 30), available = 240, padding = 10, gap = 3))
    }

    @Test
    fun noLabelsNoWeights() {
        assertEquals(emptyList<Float>(), segmentWeights(emptyList(), available = 100, padding = 4, gap = 3))
    }
}
