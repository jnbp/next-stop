package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv179: which hints of a ride show, by what is known, what is wanted and the step-free search. */
class RideHintChoiceTest {
    private fun shown(
        choice: RideHintChoice = RideHintChoice(),
        stepFreeSearch: Boolean = false,
        occupancy: Boolean = true,
        bikes: Boolean = true,
        stepFree: Boolean = true,
    ) = rideHintsShown(occupancy, bikes, stepFree, choice, stepFreeSearch)

    @Test
    fun everythingKnownShowsByDefault() {
        assertEquals(RideHintsShown(occupancy = true, bikes = true, stepFree = true), shown())
    }

    @Test
    fun nothingKnownShowsNothing() {
        val none = shown(occupancy = false, bikes = false, stepFree = false)
        assertFalse(none.any)
    }

    @Test
    fun eachSwitchHidesOnlyItsHint() {
        assertEquals(RideHintsShown(false, true, true), shown(RideHintChoice(occupancy = false)))
        assertEquals(RideHintsShown(true, false, true), shown(RideHintChoice(bikes = false)))
        assertEquals(RideHintsShown(true, true, false), shown(RideHintChoice(stepFree = false)))
    }

    @Test
    fun aStepFreeSearchHidesTheStepFreeHint() {
        val result = shown(stepFreeSearch = true)
        assertFalse(result.stepFree)
        assertTrue(result.occupancy && result.bikes)
    }

    @Test
    fun aStepFreeSearchWithOnlyStepFreeKnownShowsNothing() {
        assertFalse(shown(stepFreeSearch = true, occupancy = false, bikes = false).any)
    }
}
