package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** rv179: the own position merges with a saved place under 40 m and parts only beyond 70 m. */
class PlaceMergeTest {
    // A made-up place; 0.0001 degrees of latitude is about 11 m.
    private val home = 50.0 to 10.0
    private val work = 50.01 to 10.0
    private fun north(metres: Double) = (home.first + metres / 111_195.0) to home.second

    @Test
    fun farAwayNothingMerges() {
        assertNull(mergedPlace(north(200.0), listOf(home, work), null))
    }

    @Test
    fun closeToAPlaceItMerges() {
        assertEquals(0, mergedPlace(north(30.0), listOf(home, work), null))
    }

    @Test
    fun betweenTheTwoLimitsItKeepsWhatItWas() {
        assertNull(mergedPlace(north(55.0), listOf(home, work), null))
        assertEquals(0, mergedPlace(north(55.0), listOf(home, work), 0))
    }

    @Test
    fun beyondTheOuterLimitItParts() {
        assertNull(mergedPlace(north(80.0), listOf(home, work), 0))
    }

    @Test
    fun theNearestPlaceWins() {
        val near = north(10.0)
        val nearer = north(25.0)
        assertEquals(1, mergedPlace(north(30.0), listOf(near, nearer), null))
    }

    @Test
    fun noPositionOrAPlaceWithoutOneNeverMerges() {
        assertNull(mergedPlace(null, listOf(home), 0))
        assertNull(mergedPlace(home, listOf(null), null))
        assertNull(mergedPlace(home, listOf(null), 0))
    }

    @Test
    fun aKeptIndexBeyondTheListIsDropped() {
        assertEquals(0, mergedPlace(home, listOf(home), 3))
    }
}
