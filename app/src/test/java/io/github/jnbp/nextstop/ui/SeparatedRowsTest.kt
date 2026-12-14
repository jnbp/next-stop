package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The legend of the times in rows without a loose dot (see [separatedRows]). */
class SeparatedRowsTest {
    // "09:00 Fahrplan", "09:00 pünktlich", "09:17 verspätet", "ca. 09:18 geschätzt, z. B. aus deinem Standort" at 11 sp, about.
    private val german = listOf(86, 90, 92, 262)
    private val dot = 12

    @Test
    fun theLastItemGoesBelowWithoutADotBeforeIt() {
        // A phone 360 dp wide, the card 328: three items in the first row, the long one alone in the second.
        assertEquals(listOf(listOf(0, 1, 2), listOf(3)), separatedRows(german, dot, 328))
    }

    @Test
    fun everythingInOneRowWhereItFits() {
        assertEquals(listOf(listOf(0, 1, 2, 3)), separatedRows(german, dot, 600))
    }

    @Test
    fun aNarrowScreenBreaksEarlierAndAnItemTooWideStandsAlone() {
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3)), separatedRows(german, dot, 200))
        assertEquals(listOf(listOf(0), listOf(1), listOf(2), listOf(3)), separatedRows(german, dot, 80))
    }

    @Test
    fun theSeparatorCounts() {
        assertEquals(listOf(listOf(0), listOf(1)), separatedRows(listOf(50, 50), 12, 111))
        assertEquals(listOf(listOf(0, 1)), separatedRows(listOf(50, 50), 12, 112))
        assertEquals(emptyList<List<Int>>(), separatedRows(emptyList(), 12, 100))
    }
}
