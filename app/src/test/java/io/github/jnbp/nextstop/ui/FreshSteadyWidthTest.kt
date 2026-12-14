package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv100/rv120/rv125: the width the age chip above the chart keeps for the face it shows. */
class FreshSteadyWidthTest {
    @Test
    fun theNumberIsMeasuredWithItsCurrentDigitCount() {
        // rv125: one digit for 0-9 (no gap after "vor 5 s"), two for 10-99, as equal-width zeros.
        assertEquals(listOf("Live · vor 0 s"), freshFaceSamples("Live · vor %1\$d s"))
        assertEquals(listOf("Live · vor 0 s"), freshFaceSamples("Live · vor %1\$d s", 1))
        assertEquals(listOf("Live · vor 00 s"), freshFaceSamples("Live · vor %1\$d s", 2))
        assertEquals(listOf("Stand vor 000′"), freshFaceSamples("Stand vor %1\$d′", 3))
        assertEquals(listOf("Live · vor 0 s"), freshFaceSamples("Live · vor %1\$d s", 0))
    }

    @Test
    fun theDigitCountChangesOnlyWithTheLengthOfTheNumber() {
        assertEquals(1, freshDigits(null))
        assertEquals(1, freshDigits(0))
        assertEquals((1..9).map { 1 }, (1L..9L).map { freshDigits(it) })
        assertEquals(2, freshDigits(10))
        assertEquals(2, freshDigits(55))
        assertEquals(2, freshDigits(99))
        assertEquals(3, freshDigits(100))
        // The steps the chip shows (5, 10, 15 ... 55 s) give one width below 10 and one from 10 on: one change only.
        val widths = (0L..55L step 5).map { freshFaceSamples("Live · vor %1\$d s", freshDigits(it)).single().length }
        assertEquals(2, widths.distinct().size)
        assertEquals(1, widths.zipWithNext().count { (a, b) -> a != b })
    }

    @Test
    fun wordsWithoutANumberAreTakenOnce() {
        assertEquals(listOf("Live · aktualisiert…"), freshSteadySamples(listOf("Live · aktualisiert…", "Live · aktualisiert…")))
        assertEquals(listOf("Live · gerade eben"), freshFaceSamples("Live · gerade eben", 2))
        assertTrue(freshSteadySamples(emptyList()).isEmpty())
    }

    @Test
    fun aFaceKeepsTheWidthOfItsOwnWordsOnly() {
        // rv120: no room for other, longer faces (the gap); rv125: nor for a digit the number does not have yet.
        val width = { text: String -> text.length }
        assertEquals("Live · vor 5 s".length, widestSample(freshFaceSamples("Live · vor %1\$d s", freshDigits(5)), width))
        assertEquals("Live · vor 15 s".length, widestSample(freshFaceSamples("Live · vor %1\$d s", freshDigits(15)), width))
        assertEquals("Live · gerade eben".length, widestSample(freshFaceSamples("Live · gerade eben"), width))
        assertTrue(widestSample(freshFaceSamples("Live · vor %1\$d s", 2), width) < "Live · aktualisiert…".length)
        assertEquals(0, widestSample(emptyList(), width))
    }
}
