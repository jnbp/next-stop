package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchPlanBTest {
    @Test
    fun beforeTheFirstRide() {
        assertEquals(listOf(WatchPlanB.MissedRide, WatchPlanB.Late), watchPlanBItems(StepKind.Board, atChange = false, changeAhead = true))
    }

    @Test
    fun atAChangeTheConnectionInsteadOfTheRide() {
        assertEquals(listOf(WatchPlanB.MissedChange, WatchPlanB.Late), watchPlanBItems(StepKind.Board, atChange = true, changeAhead = false))
    }

    @Test
    fun onBoardWithAChangeAhead() {
        assertEquals(listOf(WatchPlanB.MissedChange, WatchPlanB.Late, WatchPlanB.WrongRide), watchPlanBItems(StepKind.GetOff, atChange = false, changeAhead = true))
    }

    @Test
    fun onTheLastRideOnlyTheWrongOne() {
        assertEquals(listOf(WatchPlanB.WrongRide), watchPlanBItems(StepKind.GetOff, atChange = false, changeAhead = false))
    }

    @Test
    fun noneOnTheWalkToTheEndOrOnceArrived() {
        assertEquals(emptyList<WatchPlanB>(), watchPlanBItems(StepKind.WalkToEnd, atChange = false, changeAhead = false))
        assertEquals(emptyList<WatchPlanB>(), watchPlanBItems(StepKind.Arrived, atChange = false, changeAhead = false))
    }

    @Test
    fun theNounOfTheRide() {
        assertEquals(RideNoun.UBahn, rideNounOf("subway"))
        assertEquals(RideNoun.SBahn, rideNounOf("suburban"))
        assertEquals(RideNoun.Bus, rideNounOf("coach"))
        assertEquals(RideNoun.Tram, rideNounOf("tram"))
        assertEquals(RideNoun.Ferry, rideNounOf("ferry"))
        assertEquals(RideNoun.Train, rideNounOf("regional"))
        assertEquals(RideNoun.Train, rideNounOf(null))
    }

    @Test
    fun steppedIntoTheTrainByHandTheChoicesOfTheRide() {
        assertEquals(
            listOf(WatchPlanB.MissedChange, WatchPlanB.Late, WatchPlanB.WrongRide),
            watchPlanBItemsShown(StepKind.Board, LivePhase.OnBoard, ride = 0, rides = 2, atChange = false, changeAhead = false),
        )
        assertEquals(listOf(WatchPlanB.WrongRide), watchPlanBItemsShown(StepKind.Board, LivePhase.OnBoard, ride = 1, rides = 2, atChange = true, changeAhead = false))
        // Otherwise as the step of the phone says.
        assertEquals(listOf(WatchPlanB.MissedRide, WatchPlanB.Late), watchPlanBItemsShown(StepKind.Board, LivePhase.Boarding, ride = 0, rides = 2, atChange = false, changeAhead = true))
    }
}
