package io.github.jnbp.nextstop.wear.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultsPullTest {
    private val knapp = Triple("A", "B", "Risky")
    private val sprint = Triple("A", "B", "VeryRisky")

    @Test
    fun theResultsOfThisSearchStayOverItsPull() {
        assertTrue(resultsStayOverPull(pulled = true, shownFor = knapp, searchFor = Triple("A", "B", "Risky"), shownCount = 3))
    }

    @Test
    fun aNewLevelDuringThePullNeverShowsTheOldLevelsResults() {
        assertFalse(resultsStayOverPull(pulled = true, shownFor = knapp, searchFor = sprint, shownCount = 3))
    }

    @Test
    fun withoutAPullOrWithNothingShownTheSkeletonsShow() {
        assertFalse(resultsStayOverPull(pulled = false, shownFor = knapp, searchFor = knapp, shownCount = 3))
        assertFalse(resultsStayOverPull(pulled = true, shownFor = knapp, searchFor = knapp, shownCount = 0))
        assertFalse(resultsStayOverPull(pulled = true, shownFor = null, searchFor = knapp, shownCount = 3))
    }
}
