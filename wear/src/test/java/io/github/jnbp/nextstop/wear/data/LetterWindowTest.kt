package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Test

class LetterWindowTest {
    @Test
    fun theCurrentLetterStaysInTheMiddleOfTheRail() {
        assertEquals(0 until 5, letterWindow(5, 2, 7))
        assertEquals(0 until 7, letterWindow(26, 1, 7))
        assertEquals(7 until 14, letterWindow(26, 10, 7))
        assertEquals(19 until 26, letterWindow(26, 25, 7))
        assertEquals(IntRange.EMPTY, letterWindow(0, 0, 7))
    }
}
