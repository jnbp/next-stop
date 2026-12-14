package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * r62: the row of an earlier start under a change fades beneath a pinned ride head as one piece.
 * The numbers are those of the UI walkthrough's screen at the foot of a journey (1080 x 2400,
 * 2.625 px per dp): the pinned head ends at 739 px, the link's row started at 656 px, so its first
 * line lay behind the head and only its second line showed below it.
 */
class WholeUnderHeadAlphaTest {
    private val headBottom = 739f
    private val clear = 24f * 2.625f

    @Test
    fun aRowWhoseTopIsBehindTheHeadIsGoneWhole() {
        assertEquals(0f, wholeUnderHeadAlpha(656f, headBottom, clear), 0.0001f)
        assertEquals(0f, wholeUnderHeadAlpha(headBottom, headBottom, clear), 0.0001f)
    }

    @Test
    fun aRowClearOfTheHeadIsFullyThere() {
        assertEquals(1f, wholeUnderHeadAlpha(headBottom + clear, headBottom, clear), 0.0001f)
        assertEquals(1f, wholeUnderHeadAlpha(1200f, headBottom, clear), 0.0001f)
    }

    @Test
    fun linearInBetweenAndNoDivisionByZero() {
        assertEquals(0.5f, wholeUnderHeadAlpha(headBottom + clear / 2, headBottom, clear), 0.0001f)
        assertEquals(1f, wholeUnderHeadAlpha(740f, headBottom, 0f), 0.0001f)
        assertEquals(0f, wholeUnderHeadAlpha(700f, headBottom, 0f), 0.0001f)
    }
}
