package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * rv161: "Keine Verbindungen gefunden" only after a search that found nothing (see searchPanel).
 * Before, the map said so for half a second while the selection of the journeys just found was
 * still worked out off the main thread (count 0 read as "none").
 */
class SearchPanelTest {
    @Test
    fun journeysFoundButNotYetSelectedAreStillLoading() {
        assertEquals(SearchPanel.Loading, searchPanel(loading = false, searching = true, error = null, found = 12, shown = null, filtered = 0))
        assertEquals(SearchPanel.Loading, searchPanel(loading = false, searching = false, error = null, found = 12, shown = null, filtered = 0))
    }

    @Test
    fun theSequenceOfANewSearchNeverSaysNone() {
        // Asked, first level in, selection worked out, other levels in, done.
        val steps = listOf(
            searchPanel(true, false, null, 0, null, 0),
            searchPanel(false, true, null, 8, null, 0),
            searchPanel(false, true, null, 8, 5, 0),
            searchPanel(false, true, null, 12, 5, 0),
            searchPanel(false, false, null, 12, null, 0),
            searchPanel(false, false, null, 12, 7, 0),
        )
        assert(SearchPanel.None !in steps) { steps.toString() }
        assertEquals(SearchPanel.Results, steps.last())
    }

    @Test
    fun aFirstLevelWithNothingShownWaitsForTheOthers() {
        assertEquals(SearchPanel.Loading, searchPanel(false, true, null, 0, 0, 0))
        assertEquals(SearchPanel.None, searchPanel(false, false, null, 0, 0, 0))
    }

    @Test
    fun errorsAndFiltersAsBefore() {
        assertEquals(SearchPanel.Error, searchPanel(false, false, "offline", 0, null, 0))
        assertEquals(SearchPanel.Filtered, searchPanel(false, false, null, 4, 0, 4))
        assertEquals(SearchPanel.Filtered, searchPanel(false, true, null, 4, 0, 4))
        assertEquals(SearchPanel.None, searchPanel(false, false, null, 0, null, 0))
    }
}
