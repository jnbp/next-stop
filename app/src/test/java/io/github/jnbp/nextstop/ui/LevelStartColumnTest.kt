package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Another transfer level starts the chart at a column's edge, near where the kept column stood. */
class LevelStartColumnTest {
    private val pitch = 160

    @Test
    fun theKeptColumnStaysInItsSlot() {
        // It stood third in view: two columns before it.
        assertEquals(5, levelStartColumn(7, 2 * pitch, pitch))
        assertEquals(7, levelStartColumn(7, 0, pitch))
    }

    @Test
    fun aHalfScrolledRowStartsAtTheNearestEdge() {
        // A row left halfway through a column is not taken over: whole columns only.
        assertEquals(5, levelStartColumn(7, 2 * pitch - 50, pitch))
        assertEquals(6, levelStartColumn(7, pitch + 30, pitch))
        // A column cut at the start (it began before the view): it starts the row whole.
        assertEquals(7, levelStartColumn(7, -40, pitch))
    }

    @Test
    fun neverBeforeTheFirstColumnNorPastTheKeptOne() {
        assertEquals(0, levelStartColumn(1, 3 * pitch, pitch))
        assertEquals(0, levelStartColumn(0, pitch, pitch))
        assertEquals(4, levelStartColumn(4, -3 * pitch, pitch))
        assertEquals(4, levelStartColumn(4, pitch, 0))
    }
}
