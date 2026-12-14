package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapSearchDockTest {
    @Test
    fun theSearchStaysAtTheBottomWhileNothingIsOpen() {
        assertFalse(mapSearchAtTop(stopCard = false, placeCard = false, noticeSheet = false))
    }

    @Test
    fun anyCardOrSheetAtTheBottomSendsTheSearchToTheTop() {
        assertTrue(mapSearchAtTop(stopCard = true, placeCard = false, noticeSheet = false))
        assertTrue(mapSearchAtTop(stopCard = false, placeCard = true, noticeSheet = false))
        assertTrue(mapSearchAtTop(stopCard = false, placeCard = false, noticeSheet = true))
    }

    @Test
    fun theFreeMapEndsAboveTheDockedSearch() {
        // Not docked: the tab bar is the edge.
        assertEquals(1800f, mapTabBottomEdge(1800f, Float.NaN, 16f), 0f)
        // Docked with its top at 1600: the edge is a gap above it.
        assertEquals(1584f, mapTabBottomEdge(1800f, 1600f, 16f), 0f)
        // Never below the tab bar.
        assertEquals(1800f, mapTabBottomEdge(1800f, 1900f, 16f), 0f)
    }
}
