package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardSpanTest {
    @Test
    fun theStopBoardKeepsItsSpan() {
        assertEquals(BoardSpan(12, 60), boardSpan(all = false))
    }

    @Test
    fun theFullListLoadsMoreOverALongerTime() {
        val all = boardSpan(all = true)
        val own = boardSpan(all = false)
        assertTrue(all.results > own.results)
        assertTrue(all.minutes > own.minutes)
    }

    @Test
    fun allDeparturesShowsBelowALoadedStopBoardOnly() {
        assertTrue(showsAllDepartures(all = false, loaded = true))
        assertFalse(showsAllDepartures(all = false, loaded = false))
        assertFalse(showsAllDepartures(all = true, loaded = true))
    }
}
