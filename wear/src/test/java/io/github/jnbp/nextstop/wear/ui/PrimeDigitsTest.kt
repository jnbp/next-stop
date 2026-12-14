package io.github.jnbp.nextstop.wear.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The digits right before a minute sign, drawn tight to it (r31wear). */
class PrimeDigitsTest {
    @Test
    fun theLastDigitOfANumberBeforeTheSign() {
        assertEquals(listOf(0), primeDigits("2′"))
        assertEquals(listOf(1), primeDigits("12′"))
    }

    @Test
    fun everyNumberWithASignInALine() {
        assertEquals(listOf(4, 14), primeDigits("ab 15′ · noch 6′"))
    }

    @Test
    fun aSignWithoutANumberOrNoSignIsLeftAlone() {
        assertEquals(emptyList<Int>(), primeDigits("′"))
        assertEquals(emptyList<Int>(), primeDigits("+ ′"))
        assertEquals(emptyList<Int>(), primeDigits("15:42"))
    }
}
