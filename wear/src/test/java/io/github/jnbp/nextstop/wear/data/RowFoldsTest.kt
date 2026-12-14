package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RowFoldsTest {
    @Test
    fun aTapOpensARowAndTheSameTapClosesIt() {
        assertEquals("a", toggledRow(null, "a"))
        assertNull(toggledRow("a", "a"))
        // Only one at a time: another row takes over.
        assertEquals("b", toggledRow("a", "b"))
    }

    @Test
    fun anOpenRowClosesWhenItLeavesOrInAlwaysOn() {
        assertEquals("a", keptRow("a", listOf("a", "b"), ambient = false))
        assertNull(keptRow("a", listOf("b"), ambient = false))
        assertNull(keptRow("a", listOf("a"), ambient = true))
        assertNull(keptRow(null, listOf("a"), ambient = false))
    }

    @Test
    fun aRowThatLeftStaysWhereItWasOnItsWayOut() {
        val before = listOf(BoardRow("a", 1), BoardRow("b", 2), BoardRow("c", 3))
        val now = rowsWithLeaving(before, listOf("a", "c", "d"), listOf(1, 3, 4))
        assertEquals(listOf("a", "b", "c", "d"), now.map { it.key })
        assertEquals(listOf(false, true, false, false), now.map { it.leaving })
    }

    @Test
    fun theFirstRowLeavesAtTheTop() {
        val before = listOf(BoardRow("a", 1), BoardRow("b", 2))
        val now = rowsWithLeaving(before, listOf("b", "c"), listOf(2, 3))
        assertEquals(listOf("a", "b", "c"), now.map { it.key })
        assertEquals(true, now[0].leaving)
    }

    @Test
    fun aLeavingRowKeepsLeavingUntilItsWayOutEnds() {
        val first = rowsWithLeaving(listOf(BoardRow("a", 1), BoardRow("b", 2)), listOf("b"), listOf(2))
        val second = rowsWithLeaving(first, listOf("b"), listOf(2))
        assertEquals(listOf("a", "b"), second.map { it.key })
        val gone = rowsWithLeaving(second, listOf("b"), listOf(2), dropped = setOf("a"))
        assertEquals(listOf("b"), gone.map { it.key })
    }

    @Test
    fun twoRowsLeavingTogetherKeepTheirOrder() {
        val before = listOf(BoardRow("a", 1), BoardRow("b", 2), BoardRow("c", 3))
        val now = rowsWithLeaving(before, listOf("c"), listOf(3))
        assertEquals(listOf("a", "b", "c"), now.map { it.key })
        val middle = rowsWithLeaving(listOf(BoardRow("x", 0), BoardRow("a", 1), BoardRow("b", 2), BoardRow("c", 3)), listOf("x", "c"), listOf(0, 3))
        assertEquals(listOf("x", "a", "b", "c"), middle.map { it.key })
    }

    @Test
    fun aRowThatComesBackIsNoLongerLeaving() {
        val first = rowsWithLeaving(listOf(BoardRow("a", 1), BoardRow("b", 2)), listOf("b"), listOf(2))
        val back = rowsWithLeaving(first, listOf("a", "b"), listOf(1, 2))
        assertEquals(listOf(false, false), back.map { it.leaving })
    }

    @Test
    fun theWalkToTheSpotIsCountedWithDetours() {
        assertEquals(1, spotWalkMinutes(10.0))
        assertEquals(6, spotWalkMinutes(320.0))
        assertNull(spotWalkMinutes(null))
    }

    @Test
    fun theSecondButtonIsADarkerToneOfTheLine() {
        // The red of the U2 (E3000F) a third darker: 227 * 0.65 = 148, 15 * 0.65 = 10.
        assertEquals(0xFF94000AL, lineToneArgb(0xFFE3000FL))
        assertEquals(0xFF000000L, lineToneArgb(0xFF000000L))
    }
}
