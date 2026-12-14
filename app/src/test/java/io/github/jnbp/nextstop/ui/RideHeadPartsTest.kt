package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class RideHeadPartsTest {
    @Test
    fun durationThenCourseLink() {
        assertEquals(listOf(RideHeadPart.Times, RideHeadPart.Course), rideHeadLineParts("11′", course = true))
    }

    @Test
    fun noCourseKeepsOnlyTheTimes() {
        assertEquals(listOf(RideHeadPart.Times), rideHeadLineParts("11′", course = false))
    }

    @Test
    fun onBoardOnlyTheLink() {
        assertEquals(listOf(RideHeadPart.Course), rideHeadLineParts(null, course = true))
        assertEquals(listOf(RideHeadPart.Course), rideHeadLineParts("", course = true))
    }

    @Test
    fun nothingGivesNoLine() {
        assertEquals(emptyList<RideHeadPart>(), rideHeadLineParts(null, course = false))
    }

    @Test
    fun theLinkShowsOnlyWhileUnfolded() {
        assertEquals(false, rideHeadLinkShown(open = false, course = true))
        assertEquals(true, rideHeadLinkShown(open = true, course = true))
        assertEquals(false, rideHeadLinkShown(open = true, course = false))
    }
}
