package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r40board: the small chips of a compact ride card without a boarding hint stand at the left,
 * where the hint would be; beside a hint they keep the right edge, and the hint keeps at least
 * two thirds of the row also when it wraps onto three lines (#264).
 */
class HintChipLayoutTest {
    @Test
    fun withoutAHintTheChipsStandAtTheLeft() {
        // A sun chip 40 px wide alone in a row of 300: its right edge at 40, so it starts at 0.
        assertEquals(40, chipBlockRight(rowWidth = 300, blockWidth = 40, hasHint = false))
        assertEquals(300, chipBlockRight(rowWidth = 300, blockWidth = 40, hasHint = true))
        // Never beyond the row.
        assertEquals(300, chipBlockRight(rowWidth = 300, blockWidth = 400, hasHint = false))
        assertEquals(0, chipBlockRight(rowWidth = 0, blockWidth = 40, hasHint = false))
    }

    @Test
    fun theSunChipNeverSqueezesAWrappingHintBelowTwoThirds() {
        val gap = 8
        // Rows of a phone in px, hints from short to "… kurzer Weg zum Ausgang D" on three lines,
        // the sun chip small, large ("Sonne links") and with the developer's "Test", plus others.
        for (maxWidth in listOf(280, 330, 360, 420, 600)) {
            for (mainWidth in listOf(60, 150, 260, 400, 640, 900)) {
                for (chips in listOf(listOf(30), listOf(96), listOf(130), listOf(48, 30, 96), listOf(200), listOf(30, 30, 30, 130))) {
                    val arrangement = hintChipArrangement(mainWidth, chips, gap, maxWidth)
                    val row = chips.sum() + gap * (chips.size - 1)
                    val hintWidth = when (arrangement) {
                        HintChipArrangement.Row -> maxWidth - row - gap
                        HintChipArrangement.Stacked -> maxWidth - chips.max() - gap
                        HintChipArrangement.Below -> maxWidth
                    }
                    val wraps = mainWidth > hintWidth
                    if (wraps) {
                        assertTrue("$maxWidth/$mainWidth/$chips: $arrangement leaves $hintWidth", hintWidth * 3 >= maxWidth * 2)
                    } else {
                        assertFalse(mainWidth > hintWidth)
                    }
                }
            }
        }
    }

    @Test
    fun aLongHintWithTheLargeSunChipKeepsItsShare() {
        // The hint of three lines in 360 px with the large sun chip of 130 px: the chip goes stacked or below.
        val arrangement = hintChipArrangement(mainWidth = 640, chipWidths = listOf(130), gap = 8, maxWidth = 360)
        assertTrue(arrangement != HintChipArrangement.Row)
        // A small sun chip of 30 px stays beside it, the hint keeps the rest.
        assertEquals(HintChipArrangement.Row, hintChipArrangement(mainWidth = 640, chipWidths = listOf(30), gap = 8, maxWidth = 360))
    }
}
