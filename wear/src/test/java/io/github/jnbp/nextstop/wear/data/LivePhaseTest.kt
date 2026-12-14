package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The phases of the action page of the live trip (r37wlive): the automatic phase from the trip
 * state, the manual step of the label ("Zum Einstieg ›"), "Back" within 5 s, and the automatic
 * phase taking over once it is as far along, never taking the page back behind a manual step.
 */
class LivePhaseTest {
    private val t0 = 1_763_035_560_000L
    private val minute = 60_000L

    private fun board(ride: Int = 0, atChange: Boolean = false, walk: Boolean = true, waiting: Boolean = false, leave: Boolean = false, left: Long = 10 * minute) =
        autoStageOf(StepKind.Board, ride, rides = 2, atChange = atChange, walkAhead = walk, waiting = waiting, leave = leave, left = left)

    @Test
    fun boardingFollowsTheWayToTheStop() {
        assertEquals(LiveStage(LivePhase.ToStart, 0), board())
        // At the stop by position, or the ride about to leave: boarding.
        assertEquals(LiveStage(LivePhase.Boarding, 0), board(waiting = true))
        assertEquals(LiveStage(LivePhase.Boarding, 0), board(left = 2 * minute))
        // No way before the first ride: boarding at once.
        assertEquals(LiveStage(LivePhase.Boarding, 0), board(walk = false))
        // Still time to set off: on the way, even close to the departure.
        assertEquals(LiveStage(LivePhase.ToStart, 0), board(leave = true, left = minute))
    }

    @Test
    fun aChangeComesBeforeBoarding() {
        assertEquals(LiveStage(LivePhase.Change, 1), board(ride = 1, atChange = true))
        assertEquals(LiveStage(LivePhase.Boarding, 1), board(ride = 1, atChange = true, waiting = true))
    }

    @Test
    fun theOtherStepsHaveTheirPhase() {
        assertEquals(LiveStage(LivePhase.OnBoard, 1), autoStageOf(StepKind.GetOff, 1, 2, false, false, false, false, 0))
        assertEquals(LiveStage(LivePhase.WalkToEnd, 2), autoStageOf(StepKind.WalkToEnd, 2, 2, false, true, false, false, 0))
        assertEquals(LiveStage(LivePhase.Arrived, 2), autoStageOf(StepKind.Arrived, -1, 2, false, false, false, false, 0))
        // An unknown ride (an older phone app) counts as the first.
        assertEquals(LiveStage(LivePhase.OnBoard, 0), autoStageOf(StepKind.GetOff, -1, 1, false, false, false, false, 0))
        // The get-off alert one stop before a change shows the change already (as before 0.3.1).
        assertEquals(LiveStage(LivePhase.Change, 1), autoStageOf(StepKind.GetOff, 0, 2, false, false, false, false, 0, changeAlert = true))
        assertEquals(LiveStage(LivePhase.OnBoard, 0), autoStageOf(StepKind.GetOff, 0, 2, false, false, false, false, 0, changeAlert = false))
        // No change ahead (last ride): the alert keeps the ride.
        assertEquals(LiveStage(LivePhase.OnBoard, 1), autoStageOf(StepKind.GetOff, 1, 2, false, false, false, false, 0, changeAlert = true))
    }

    @Test
    fun theRanksFollowTheWay() {
        val way = listOf(
            LiveStage(LivePhase.ToStart, 0), LiveStage(LivePhase.Boarding, 0), LiveStage(LivePhase.OnBoard, 0),
            LiveStage(LivePhase.Change, 1), LiveStage(LivePhase.Boarding, 1), LiveStage(LivePhase.OnBoard, 1),
            LiveStage(LivePhase.WalkToEnd, 2), LiveStage(LivePhase.Arrived, 2),
        )
        assertEquals(way.map { it.rank }.sorted(), way.map { it.rank })
        assertEquals(way.size, way.map { it.rank }.toSet().size)
    }

    @Test
    fun theLabelStepsOnePhase() {
        assertEquals(LiveStage(LivePhase.Boarding, 0), nextStage(LiveStage(LivePhase.ToStart, 0), 2, true))
        // From a change straight into the train ("Bin im Zug").
        assertEquals(LiveStage(LivePhase.OnBoard, 1), nextStage(LiveStage(LivePhase.Change, 1), 2, true))
        assertEquals(LiveStage(LivePhase.Change, 1), nextStage(LiveStage(LivePhase.OnBoard, 0), 2, true))
        assertEquals(LiveStage(LivePhase.WalkToEnd, 2), nextStage(LiveStage(LivePhase.OnBoard, 1), 2, true))
        assertEquals(LiveStage(LivePhase.Arrived, 2), nextStage(LiveStage(LivePhase.OnBoard, 1), 2, false))
        assertEquals(LiveStage(LivePhase.Arrived, 2), nextStage(LiveStage(LivePhase.WalkToEnd, 2), 2, true))
        assertNull(nextStage(LiveStage(LivePhase.Arrived, 2), 2, true))
    }

    @Test
    fun aManualStepShowsAtOnceAndBackUndoesIt() {
        val auto = LiveStage(LivePhase.ToStart, 0)
        val start = PhaseOverride(key = "trip").settle(auto, "trip", t0)
        val stepped = start.advance(auto, rides = 2, endWalk = true, now = t0)
        assertEquals(LiveStage(LivePhase.Boarding, 0), stepped.shown(auto))
        assertTrue(stepped.undoOpen(t0 + 4_999))
        val back = stepped.undo(t0 + 4_000)
        assertEquals(auto, back.shown(auto))
        assertFalse(back.undoOpen(t0 + 4_000))
    }

    @Test
    fun backCloses5SecondsAfterTheStep() {
        val auto = LiveStage(LivePhase.ToStart, 0)
        val stepped = PhaseOverride(key = "trip").advance(auto, 2, true, t0)
        assertFalse(stepped.undoOpen(t0 + UNDO_MILLIS))
        // Too late: nothing changes, the step stays.
        assertEquals(stepped, stepped.undo(t0 + UNDO_MILLIS))
        val settled = stepped.settle(auto, "trip", t0 + UNDO_MILLIS)
        assertEquals(LiveStage(LivePhase.Boarding, 0), settled.shown(auto))
        assertEquals(0L, settled.undoUntil)
    }

    @Test
    fun twoStepsUndoTheLastOnly() {
        val auto = LiveStage(LivePhase.ToStart, 0)
        val once = PhaseOverride(key = "trip").advance(auto, 2, true, t0)
        val twice = once.advance(auto, 2, true, t0 + 1_000)
        assertEquals(LiveStage(LivePhase.OnBoard, 0), twice.shown(auto))
        assertEquals(LiveStage(LivePhase.Boarding, 0), twice.undo(t0 + 2_000).shown(auto))
    }

    @Test
    fun theAutomaticPhaseNeverTakesThePageBack() {
        val stepped = PhaseOverride(key = "trip").advance(LiveStage(LivePhase.ToStart, 0), 2, true, t0)
        // The phone still says on the way, a moment later: the manual phase stays.
        val held = stepped.settle(LiveStage(LivePhase.ToStart, 0), "trip", t0 + 30_000)
        assertEquals(LiveStage(LivePhase.Boarding, 0), held.shown(LiveStage(LivePhase.ToStart, 0)))
    }

    @Test
    fun theAutomaticPhaseCatchesUpAndWinsWhenFurther() {
        val stepped = PhaseOverride(key = "trip").advance(LiveStage(LivePhase.ToStart, 0), 2, true, t0)
        // As far: it takes over, nothing to undo any more.
        val same = stepped.settle(LiveStage(LivePhase.Boarding, 0), "trip", t0 + 2_000)
        assertNull(same.stage)
        assertFalse(same.undoOpen(t0 + 2_000))
        // Further along: the automatic phase shows.
        val further = stepped.settle(LiveStage(LivePhase.OnBoard, 0), "trip", t0 + 2_000)
        assertEquals(LiveStage(LivePhase.OnBoard, 0), further.shown(LiveStage(LivePhase.OnBoard, 0)))
        // Even before settling, a further automatic phase wins.
        assertEquals(LiveStage(LivePhase.OnBoard, 0), stepped.shown(LiveStage(LivePhase.OnBoard, 0)))
    }

    @Test
    fun anotherTripDropsTheSteps() {
        val stepped = PhaseOverride(key = "trip").advance(LiveStage(LivePhase.ToStart, 0), 2, true, t0)
        val other = stepped.settle(LiveStage(LivePhase.ToStart, 0), "other", t0 + 1_000)
        assertNull(other.stage)
        assertEquals("other", other.key)
    }

    @Test
    fun noStepAfterTheArrival() {
        val auto = LiveStage(LivePhase.Arrived, 2)
        val state = PhaseOverride(key = "trip")
        assertEquals(state, state.advance(auto, 2, true, t0))
    }

    @Test
    fun theRingsFollowTheClock() {
        // 6 minutes on foot end 3 minutes before the departure: halfway 4.5 minutes before the walk's end.
        val departure = t0 + 20 * minute
        assertEquals(0f, approachFraction(departure - 10 * minute, departure, 6), 0.001f)
        assertEquals(0.5f, approachFraction(departure - 4 * minute - 30_000, departure, 6), 0.001f)
        assertEquals(1f, approachFraction(departure, departure, 6), 0.001f)
        assertEquals(0.25f, spanFraction(t0 + minute, t0, t0 + 4 * minute), 0.001f)
        assertEquals(0f, spanFraction(t0, t0, t0))
        assertEquals(0f, spanFraction(t0, 0L, t0))
    }

    @Test
    fun theCarStripOfARideComesFromTheStepOrThePlan() {
        val plan = listOf(
            PlanRide("U8", "subway", "Hermannstr.", "A", "B", t0, t0 + 10 * minute),
            PlanRide("S42", "suburban", null, "B", "C", t0 + 16 * minute, t0 + 30 * minute, boardPart = 2, sunLeft = false),
        )
        val trip = TripSnapshot(active = true, kind = StepKind.Board, planIndex = 0, plan = plan, boardPart = 0, sunLeft = true)
        assertEquals(BoardMark(0, false, true), boardMarkOf(trip, 0))
        assertEquals(BoardMark(2, false, false), boardMarkOf(trip, 1))
        assertNull(boardMarkOf(trip.copy(plan = listOf(plan[0])), 1))
    }

    @Test
    fun thePlanCarriesTheCarStripTheSunAndTheWays() {
        val map = ChangeMap(52.52, 13.41, 52.47, 13.43, meters = 240, minutes = 3)
        val plan = listOf(
            PlanRide("U8", "subway", null, "A", "B", t0, t0 + 10 * minute),
            PlanRide("S42", "suburban", null, "B", "C", t0 + 16 * minute, t0 + 30 * minute, boardPart = 2, boardEstimated = true, sunLeft = false, mapBefore = map),
        )
        val trip = TripSnapshot(active = true, kind = StepKind.GetOff, planIndex = 0, plan = plan, planMapEnd = map)
        val read = TripSnapshot.parse(trip.toJson())
        assertEquals(plan, read.plan)
        assertEquals(map, read.planMapEnd)
        // An older phone sends none of it.
        assertEquals(-1, read.plan[0].boardPart)
        assertNull(read.plan[0].sunLeft)
        assertNull(read.plan[0].mapBefore)
    }
}
