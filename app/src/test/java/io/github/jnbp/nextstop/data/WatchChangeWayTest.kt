package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The way and the minutes of a change the phone sends to the watch (r43wway). Made-up points only. */
class WatchChangeWayTest {
    private val start = 52.0 to 13.0
    private val end = 52.001 to 13.001
    private val station = listOf(52.0001 to 13.0, 52.0005 to 13.0004, 52.0009 to 13.0011)
    private val foot = listOf(start, 52.0004 to 13.0002, end)

    @Test
    fun theWayThroughTheStationComesFirst() {
        val way = watchChangeWay(station, foot, start, end)
        assertEquals(station, way.points)
        assertTrue(way.known)
    }

    @Test
    fun elseTheRealWayOnFoot() {
        val way = watchChangeWay(null, foot, start, end)
        assertEquals(foot, way.points)
        assertTrue(way.known)
        // A station way of no length is none.
        assertEquals(foot, watchChangeWay(listOf(start), foot, start, end).points)
    }

    @Test
    fun theStraightLineUntilAWayIsKnown() {
        // FootPaths.wayBetween gives the two ends while it has no way.
        val way = watchChangeWay(null, listOf(start, end), start, end)
        assertEquals(listOf(start, end), way.points)
        assertFalse(way.known)
        assertFalse(watchChangeWay(null, emptyList(), start, end).known)
    }

    @Test
    fun theMinutesOfTheChangeAsThePhoneCountsThem() {
        assertEquals(4L, watchChangeMinutes(4, 2))
        // None counted: those of the way drawn.
        assertEquals(2L, watchChangeMinutes(0, 2))
        assertEquals(2L, watchChangeMinutes(null, 2))
        assertNull(watchChangeMinutes(null, null))
    }

    @Test
    fun aChangeWithoutAWalkLegSendsItsMinutes() {
        assertEquals(3L, planChangeWalk(3, 0, hasWalk = false))
        assertNull(planChangeWalk(0, 0, hasWalk = false))
        // With a walk leg only where fewer than its minutes (a walk stretched over the wait).
        assertEquals(2L, planChangeWalk(2, 9, hasWalk = true))
        assertNull(planChangeWalk(9, 9, hasWalk = true))
    }
}
