package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * r39whint: the live page and the overview take where to board a ride from one source
 * (boardMarkOf), so whenever the overview shows the car strip for a ride, the phase page of
 * that ride (boarding, the way to it, the change to it) shows it too.
 */
class LiveBoardHintTest {
    private val t0 = 1_763_035_560_000L
    private val minute = 60_000L

    private val plan = listOf(
        PlanRide("S1", "suburban", null, "A", "B", t0, t0 + 10 * minute, boardPart = 1, boardEstimated = true),
        PlanRide("U2", "subway", null, "B", "C", t0 + 16 * minute, t0 + 30 * minute, boardPart = 2),
    )

    @Test
    fun theBoardingPageShowsTheThirdTheOverviewShows() {
        // The step of now names no third (its hint text came without one), the plan does: before,
        // the boarding page read the step alone and showed nothing, the overview "Eher Mitte".
        val trip = TripSnapshot(active = true, kind = StepKind.Board, planIndex = 0, plan = plan, time = t0)
        val stage = autoStageOf(trip, t0 - minute)
        assertEquals(LiveStage(LivePhase.Boarding, 0), stage)
        assertNull(boardPartOf(trip))
        assertEquals(BoardMark(1, true, null), boardMarkOf(trip, stage.ride))
        assertEquals(boardMarkOf(trip, 0), boardMarkOf(trip, stage.ride))
    }

    @Test
    fun aStepThatKnowsOnlyTheSunKeepsTheThirdOfThePlan() {
        val trip = TripSnapshot(active = true, kind = StepKind.Board, planIndex = 0, plan = plan, sunLeft = true)
        // Before: BoardMark(-1, false, true), the strip gone on every page.
        assertEquals(BoardMark(1, true, true), boardMarkOf(trip, 0))
    }

    @Test
    fun thePlanKeepsItsSunWhereTheStepKnowsOnlyTheThird() {
        val sunny = plan.map { it.copy(sunLeft = false) }
        val trip = TripSnapshot(active = true, kind = StepKind.Board, planIndex = 0, plan = sunny, boardPart = 0)
        assertEquals(BoardMark(0, false, false), boardMarkOf(trip, 0))
    }

    @Test
    fun theStepWinsOverThePlanForItsOwnRide() {
        val trip = TripSnapshot(active = true, kind = StepKind.Board, planIndex = 0, plan = plan, boardPart = 2, sunLeft = false)
        assertEquals(BoardMark(2, false, false), boardMarkOf(trip, 0))
        // Another ride: its plan, never the step's.
        assertEquals(BoardMark(2, false, null), boardMarkOf(trip, 1))
    }

    @Test
    fun theChangePageOfTheNextRideHasItsHintFromTheGetOffAlert() {
        // On board before the change, the alert at the stop before: the change page of the next ride.
        val trip = TripSnapshot(active = true, kind = StepKind.GetOff, planIndex = 0, plan = plan, change = true, alert = true, boardPart = 0)
        val stage = autoStageOf(trip, t0 + 8 * minute)
        assertEquals(LiveStage(LivePhase.Change, 1), stage)
        assertEquals(BoardMark(2, false, null), boardMarkOf(trip, stage.ride))
    }

    @Test
    fun afterTheAutoJumpTheNextRideHasItsHint() {
        // The step of the next ride, boarded from the change: its own third.
        val trip = TripSnapshot(active = true, kind = StepKind.Board, planIndex = 1, plan = plan, rating = ChangeRating.Comfortable, time = t0 + 16 * minute)
        val stage = autoStageOf(trip, t0 + 15 * minute)
        assertEquals(LiveStage(LivePhase.Boarding, 1), stage)
        assertEquals(BoardMark(2, false, null), boardMarkOf(trip, stage.ride))
        // Nothing known anywhere: nothing on either page.
        assertNull(boardMarkOf(trip.copy(plan = plan.map { it.copy(boardPart = -1) }), 1))
    }

    @Test
    fun theBoardingPageShowsTheStripOrThePhonesFirstWords() {
        // r45fb: under the direction, compact: the car strip where the third is known.
        assertEquals(BoardLine.Strip(BoardMark(1, false, null)), boardLineOf(BoardMark(1, false, null), "Mitte einsteigen – kurzer Weg zur U3"))
        // No third with the hint: its words up to the dash, one line.
        assertEquals(BoardLine.Words("Mitte einsteigen"), boardLineOf(null, "Mitte einsteigen – kurzer Weg zur U3"))
        // Only the sun known: the words win, the sun has its own line below.
        assertEquals(BoardLine.Words("Eher vorne einsteigen"), boardLineOf(BoardMark(-1, false, true), "Eher vorne einsteigen"))
        // The sun alone: its car.
        assertEquals(BoardLine.Strip(BoardMark(-1, false, true)), boardLineOf(BoardMark(-1, false, true), null))
        assertNull(boardLineOf(null, null))
        assertNull(boardLineOf(null, "  "))
    }
}
