package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** rv81: the walk under way is drawn from the own position to the platform, without loops. Made-up coordinates. */
class WalkAheadTest {
    private val lat = 52.5

    // About 6.8 m east per 0.0001 degree at this latitude, 11.1 m north per 0.0001.
    private fun p(east: Double, north: Double = 0.0) = lat + north to 13.3 + east

    @Test
    fun aDenseStraightWayStaysAsItIs() {
        val path = (0..40).map { p(it * 0.0001) }
        assertEquals(path, withoutLoops(path))
    }

    @Test
    fun aLoopThroughAHallIsCut() {
        // East 270 m, a loop of about 150 m (north, west, south back next to where it left), then on east.
        val path = listOf(p(0.0), p(0.002), p(0.004), p(0.004, 0.0005), p(0.0035, 0.0005), p(0.0040, 0.00005), p(0.006))
        val cut = withoutLoops(path)
        assertEquals(listOf(p(0.0), p(0.002), p(0.004), p(0.0040, 0.00005), p(0.006)), cut)
    }

    @Test
    fun theWalkStartsAtTheOwnPosition() {
        val ahead = listOf(p(0.001), p(0.003), p(0.005))
        val own = p(0.0008, 0.0002)
        assertEquals(listOf(own) + ahead, walkAheadFrom(own, ahead))
        // No position, or one far away: the way as it is.
        assertSame(ahead, walkAheadFrom(null, ahead))
        assertSame(ahead, walkAheadFrom(p(0.1), ahead))
    }

    @Test
    fun withPositionsOnlyTheVehicleRiddenOrWaitedForTakesTheDot() {
        // Without the companion's positions as before: any vehicle near the dot.
        assertEquals(true, mayCarryNear("re1", tracked = false, onBoard = null, waiting = null))
        // On foot to the station: the train coming in does not take the dot.
        assertEquals(false, mayCarryNear("re1", tracked = true, onBoard = null, waiting = null))
        assertEquals(true, mayCarryNear("re1", tracked = true, onBoard = "re1", waiting = null))
        assertEquals(true, mayCarryNear("re1", tracked = true, onBoard = null, waiting = "re1"))
        assertEquals(false, mayCarryNear("s2", tracked = true, onBoard = null, waiting = "re1"))
    }
}
