package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BandSharesTest {
    @Test
    fun theBandFollowsTheDurations() {
        val shares = bandShares(listOf(6, 12, 12, 60), listOf(false, true, false, true), 0.1f)
        assertEquals(1f, shares.sum(), 0.001f)
        assertEquals(60f / 90f, shares[3], 0.001f)
        assertEquals(12f / 90f, shares[2], 0.001f)
    }

    @Test
    fun aShortRideStillHoldsItsName() {
        // A one-minute U2 beside an hour of S8: raised to the floor, the rest shrinks.
        val shares = bandShares(listOf(5, 1, 60), listOf(false, true, true), 0.17f)
        assertEquals(1f, shares.sum(), 0.001f)
        assertTrue(shares[1] >= 0.169f)
        assertTrue(shares[2] > shares[0])
        // Many rides: the floor is never more than an equal share.
        val many = bandShares(List(8) { 1L }, List(8) { true }, 0.17f)
        assertEquals(1f / 8, many[0], 0.001f)
        assertEquals(emptyList<Float>(), bandShares(emptyList(), emptyList(), 0.17f))
    }
}
