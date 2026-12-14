package io.github.jnbp.nextstop.wear.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The results of the last route search, shown again at once back from a journey (r36wear). */
class KeptResultsTest {
    private val t0 = 1_800_000_000_000L
    private val kept = KeptResults(Triple(null, "Example Square", 1), listOf("a", "b"), t0)

    @Test
    fun theSameSearchFindsItsResults() {
        assertEquals(listOf("a", "b"), keptResultsFor(kept, Triple(null, "Example Square", 1))?.value)
    }

    @Test
    fun anotherSearchFindsNone() {
        assertNull(keptResultsFor(kept, Triple(null, "Sample Street", 1)))
        assertNull(keptResultsFor(kept, Triple("Test Park", "Example Square", 1)))
        assertNull(keptResultsFor(kept, Triple(null, "Example Square", 2)))
        assertNull(keptResultsFor<List<String>>(null, Triple(null, "Example Square", 1)))
    }

    @Test
    fun freshForAMinuteThenStale() {
        assertFalse(keptResultsStale(t0, t0))
        assertFalse(keptResultsStale(t0, t0 + KEPT_RESULTS_FRESH_MILLIS - 1))
        assertTrue(keptResultsStale(t0, t0 + KEPT_RESULTS_FRESH_MILLIS))
    }

    @Test
    fun aClockGoneBackIsStale() {
        assertTrue(keptResultsStale(t0, t0 - 1))
    }
}
