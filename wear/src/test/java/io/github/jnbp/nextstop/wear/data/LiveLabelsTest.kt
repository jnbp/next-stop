package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveLabelsTest {
    @Test
    fun theWayToTheFirstRideSaysWhereToGo() {
        assertEquals(PhaseWord.ToTrack, phaseWordOf(LivePhase.ToStart, "subway"))
        assertEquals(PhaseWord.ToTrack, phaseWordOf(LivePhase.ToStart, "suburban"))
        assertEquals(PhaseWord.ToTrack, phaseWordOf(LivePhase.ToStart, "regional"))
        assertEquals(PhaseWord.ToBus, phaseWordOf(LivePhase.ToStart, "bus"))
        assertEquals(PhaseWord.ToBus, phaseWordOf(LivePhase.ToStart, "coach"))
        assertEquals(PhaseWord.ToTram, phaseWordOf(LivePhase.ToStart, "tram"))
        assertEquals(PhaseWord.ToFerry, phaseWordOf(LivePhase.ToStart, "ferry"))
        assertEquals(PhaseWord.ToStop, phaseWordOf(LivePhase.ToStart, null))
        assertEquals(PhaseWord.ToStop, phaseWordOf(LivePhase.ToStart, "taxi"))
    }

    @Test
    fun theOtherPhasesSayTheirShortName() {
        assertEquals(PhaseWord.Change, phaseWordOf(LivePhase.Change, "bus"))
        assertEquals(PhaseWord.Board, phaseWordOf(LivePhase.Boarding, "subway"))
        assertEquals(PhaseWord.OnBoard, phaseWordOf(LivePhase.OnBoard, "subway"))
        assertEquals(PhaseWord.ToDestination, phaseWordOf(LivePhase.WalkToEnd, null))
        assertEquals(PhaseWord.Arrived, phaseWordOf(LivePhase.Arrived, null))
    }

    @Test
    fun theStopsLeftHaveTheirCaptionUnderTheNumber() {
        assertEquals(RideCaption.StopsToChange to true, rideCaptionOf(left = 10, longHop = false, change = true))
        assertEquals(RideCaption.StopsToEnd to true, rideCaptionOf(left = 4, longHop = false, change = false))
        assertEquals(RideCaption.StopsToEnd to true, rideCaptionOf(left = 0, longHop = false, change = false))
    }

    @Test
    fun theLastHopHasItsCaptionOverTheValue() {
        assertEquals(RideCaption.ChangeIn to false, rideCaptionOf(left = 1, longHop = true, change = true))
        assertEquals(RideCaption.GetOffIn to false, rideCaptionOf(left = 1, longHop = true, change = false))
        assertEquals(RideCaption.NextStation to false, rideCaptionOf(left = 1, longHop = false, change = true))
    }

    @Test
    fun aLongHopOfAnHourOrMoreSaysAtWithTheClockTime() {
        assertEquals(RideCaption.GetOffAt to false, rideCaptionOf(left = 1, longHop = true, change = false, atClock = true))
        assertEquals(RideCaption.ChangeAt to false, rideCaptionOf(left = 1, longHop = true, change = true, atClock = true))
        // Only the long hop shows a time; the count of stops keeps its caption.
        assertEquals(RideCaption.StopsToEnd to true, rideCaptionOf(left = 5, longHop = false, change = false, atClock = true))
    }
}
