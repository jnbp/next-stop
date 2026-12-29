package io.github.jnbp.nextstop.ui

import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** A fresh answer for the followed trip and the overlays that replace the journey meanwhile (see applyFresh). */
class FreshApplyTest {
    // A stand-in for a journey: the trip id, what the answer brought, and the overlays on it.
    private class Trip(val id: String, val data: String, val overlays: Int = 0) {
        override fun toString() = "$id/$data/$overlays"
    }

    private val sameTrip: (Trip, Trip) -> Boolean = { a, b -> a.id == b.id }
    private val overlay: (Trip) -> Trip = { Trip(it.id, it.data, it.overlays + 1) }

    @Test
    fun unchangedStateTakesTheRefinedAnswerAsItIs() {
        val known = Trip("a", "old")
        val state = MutableStateFlow<Trip?>(known)
        val refined = Trip("a", "fresh")
        assertEquals(FreshApplied.Applied, applyFresh(state, known, refined, sameTrip, overlay))
        assertSame(refined, state.value)
    }

    @Test
    fun anOverlayMeanwhileNoLongerDropsTheAnswer() {
        // The tracks of "Wo ist meine Bahn" came in while the answer was under way: a new object, same trip.
        val known = Trip("a", "old")
        val state = MutableStateFlow<Trip?>(overlay(known))
        val result = applyFresh(state, known, Trip("a", "fresh"), sameTrip, overlay)
        assertEquals(FreshApplied.Applied, result)
        assertEquals("fresh", state.value!!.data)
        // The overlays are put on the fresh answer again.
        assertEquals(1, state.value!!.overlays)
    }

    @Test
    fun anotherTripIsNeverTouched() {
        val known = Trip("a", "old")
        val other = Trip("b", "other")
        val state = MutableStateFlow<Trip?>(other)
        assertEquals(FreshApplied.OtherTrip, applyFresh(state, known, Trip("a", "fresh"), sameTrip, overlay))
        assertSame(other, state.value)
    }

    @Test
    fun noTripFollowedAnyMoreIsNeverTouched() {
        val known = Trip("a", "old")
        val state = MutableStateFlow<Trip?>(null)
        assertEquals(FreshApplied.OtherTrip, applyFresh(state, known, Trip("a", "fresh"), sameTrip, overlay))
        assertNull(state.value)
    }

    @Test
    fun aStateThatKeepsMovingIsTriedThreeTimesThenKept() {
        val known = Trip("a", "old")
        val state = MutableStateFlow<Trip?>(overlay(known))
        var calls = 0
        // Each time the overlays are worked out, another overlay replaces the journey first.
        val racing: (Trip) -> Trip = { fresh ->
            calls++
            state.value = Trip("a", "old", 10 + calls)
            overlay(fresh)
        }
        assertEquals(FreshApplied.Kept, applyFresh(state, known, Trip("a", "fresh"), sameTrip, racing))
        assertEquals(FRESH_APPLY_ATTEMPTS, calls)
        assertEquals("old", state.value!!.data)
    }

    @Test
    fun aStateThatSettlesOnTheSecondTryTakesTheAnswer() {
        val known = Trip("a", "old")
        val state = MutableStateFlow<Trip?>(overlay(known))
        var calls = 0
        val racingOnce: (Trip) -> Trip = { fresh ->
            calls++
            if (calls == 1) state.value = Trip("a", "old", 5)
            overlay(fresh)
        }
        assertEquals(FreshApplied.Applied, applyFresh(state, known, Trip("a", "fresh"), sameTrip, racingOnce))
        assertEquals(2, calls)
        assertEquals("fresh", state.value!!.data)
    }

    @Test
    fun aTripSwitchedDuringTheTriesIsLeftAlone() {
        val known = Trip("a", "old")
        val state = MutableStateFlow<Trip?>(overlay(known))
        val switching: (Trip) -> Trip = { fresh ->
            state.value = Trip("b", "taken")
            overlay(fresh)
        }
        assertEquals(FreshApplied.OtherTrip, applyFresh(state, known, Trip("a", "fresh"), sameTrip, switching))
        assertEquals("b", state.value!!.id)
    }

    @Test
    fun freshnessCountsForTheSameTripEvenWhenKept() {
        assertTrue(freshCounts(FreshApplied.Applied))
        assertTrue(freshCounts(FreshApplied.Kept))
        assertFalse(freshCounts(FreshApplied.OtherTrip))
    }

    @Test
    fun theAgeStaysOnlyForTheTripItWasMarkedFor() {
        assertTrue(tripAgeStays("a", "a"))
        assertFalse(tripAgeStays("a", "b"))
        assertFalse(tripAgeStays(null, "a"))
        assertFalse(tripAgeStays("a", null))
        assertFalse(tripAgeStays(null, null))
    }
}
