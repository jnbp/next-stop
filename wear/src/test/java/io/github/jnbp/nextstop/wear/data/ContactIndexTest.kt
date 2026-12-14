package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** All contacts are reachable: every letter has its place in the list and in the index (r31wear). */
class ContactIndexTest {
    @Test
    fun eachHeaderStandsAfterTheContactsOfTheLetterBefore() {
        // Title, search and four index rows, then A (2 contacts), F (3), Z (1).
        assertEquals(listOf(6, 9, 13), letterItemIndices(6, listOf(2, 3, 1)))
    }

    @Test
    fun manyLettersBeyondFAllGetAPlace() {
        val sizes = List(26) { 10 }
        val headers = letterItemIndices(2, sizes)
        assertEquals(26, headers.size)
        assertEquals(2 + 25 * 11, headers.last())
    }

    @Test
    fun theIndexComesInRowsWithTheLastOneShorter() {
        assertEquals(listOf(0 until 4, 4 until 8, 8 until 9), letterRows(9, 4))
        assertEquals(7, letterRows(27, 4).size)
        assertEquals(emptyList<IntRange>(), letterRows(1, 4))
        assertEquals(emptyList<IntRange>(), letterRows(0, 4))
    }

    @Test
    fun theLetterOfTheItemInTheMiddle() {
        val headers = listOf(6, 9, 13)
        assertEquals(-1, letterAt(headers, 3))
        assertEquals(0, letterAt(headers, 6))
        assertEquals(1, letterAt(headers, 12))
        assertEquals(2, letterAt(headers, 40))
    }
}
