package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv103 (walkthrough of 10.12.): folded "Plan B · 1 way · at best +10′", unfolded "2 ways": the
 * unfold searched more (the other ways from the change stop, staying on beyond it). The folded row
 * gives no count until it knows what the open block shows; folded again after it, it counts that.
 */
class PlanBFoldedCountTest {
    private val summary = PlanBSummary(count = 1, bestDeltaMinutes = 10)

    @Test
    fun inTheDetailTheFoldedRowCountsNothingBeforeTheFirstUnfold() {
        assertTrue(planBHeadPartial(expanded = false, opened = false, lazy = true, search = WaysSearch.None, laterKnown = false))
        // Unfolded, and folded again after it: the same data as the open block.
        assertFalse(planBHeadPartial(expanded = true, opened = false, lazy = true, search = WaysSearch.Loading, laterKnown = false))
        assertFalse(planBHeadPartial(expanded = false, opened = true, lazy = true, search = WaysSearch.Done, laterKnown = true))
    }

    @Test
    fun inTheLiveTripItCountsOnceEverythingWasSearched() {
        // The other ways searched by themselves for the change ahead, the run of the vehicle known.
        assertFalse(planBHeadPartial(expanded = false, opened = false, lazy = false, search = WaysSearch.Done, laterKnown = true))
        // Not searched yet, or staying on still to search on the unfold.
        assertTrue(planBHeadPartial(expanded = false, opened = false, lazy = false, search = WaysSearch.None, laterKnown = true))
        assertTrue(planBHeadPartial(expanded = false, opened = false, lazy = false, search = WaysSearch.Done, laterKnown = false))
    }

    @Test
    fun aPartialRowSaysNoCountButStillSearchingOrNone() {
        val way = Journey(emptyList())
        val one = listOf(PlanBOption("k", way, way, 2, null, PlanBSource.values().first(), 10, TransferComfort.Normal, java.time.OffsetDateTime.parse("2026-01-01T10:00:00+01:00")))
        assertEquals(PlanBHeadWords.Partial, planBHeadWords(one, searching = false, search = WaysSearch.None, partial = true))
        assertEquals(PlanBHeadWords.Searching, planBHeadWords(emptyList(), searching = true, search = WaysSearch.Loading, partial = true))
        assertEquals(PlanBHeadWords.Blank, planBHeadWords(emptyList(), searching = false, search = WaysSearch.None, partial = true))
        assertEquals(PlanBHeadWords.Ways(summary), planBHeadWords(one, searching = false, search = WaysSearch.Done, partial = false))
    }
}
