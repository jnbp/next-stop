package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreselectStopRuleTest {
    @Test
    fun onByDefaultTheNearestStopIsMarked() {
        assertTrue(stopMarkedAtOpen(preselect = true))
        assertTrue(stopMarkedAfterSelect(preselect = true, pinned = false, marked = false))
    }

    @Test
    fun offTheAppOpensWithoutAMarkedStop() {
        assertFalse(stopMarkedAtOpen(preselect = false))
        assertFalse(stopMarkedAfterSelect(preselect = false, pinned = false, marked = false))
    }

    @Test
    fun offAStopPickedByHandStaysMarked() {
        assertTrue(stopMarkedAfterSelect(preselect = false, pinned = false, marked = true))
    }

    @Test
    fun aPinnedPlaceKeepsItsCard() {
        assertFalse(stopMarkedAfterSelect(preselect = true, pinned = true, marked = false))
    }

    // rv114: the map tab opens idle, its search docked at the bottom (rv109map): a stop the app
    // marked by itself (the nearest) shows no card there; one picked by hand keeps its card.
    @Test
    fun onTheMapTabTheAppMarksNoStopByItself() {
        assertFalse(stopMarkedAfterSelect(preselect = true, pinned = false, marked = false, onMapTab = true))
        assertTrue(stopMarkedAfterSelect(preselect = true, pinned = false, marked = true, onMapTab = true))
    }

    @Test
    fun theMapTabOpensWithoutTheCardOfAStopTheAppMarked() {
        assertFalse(stopMarkedOnMapTab(marked = true, byHand = false))
        assertTrue(stopMarkedOnMapTab(marked = true, byHand = true))
        assertFalse(stopMarkedOnMapTab(marked = false, byHand = true))
        // Idle (no card): the search is docked at the bottom.
        assertFalse(mapSearchAtTop(stopCard = stopMarkedOnMapTab(marked = true, byHand = false), placeCard = false, noticeSheet = false))
    }

    // rv114 review: leaving the map tab, the mark it let go of comes back (preselect on, no pinned place).
    @Test
    fun theMarkTheMapTabLetGoOfComesBackOnTheOtherTabs() {
        assertTrue(stopMarkedAfterMapTab(marked = false, preselect = true, pinned = false))
        assertFalse(stopMarkedAfterMapTab(marked = false, preselect = true, pinned = true))
        assertFalse(stopMarkedAfterMapTab(marked = false, preselect = false, pinned = false))
        assertTrue(stopMarkedAfterMapTab(marked = true, preselect = false, pinned = false))
    }
}
