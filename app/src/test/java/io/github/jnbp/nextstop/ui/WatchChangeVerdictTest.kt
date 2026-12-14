package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.changeMinutesShown
import io.github.jnbp.nextstop.data.journeyChangesOf
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv78: the watch's change reads the verdict of the phone's change card (detour included), not
 * the change without it: the card said "zu spät", the watch "Sprint · 2′".
 */
class WatchChangeVerdictTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T${clock}:00+01:00")
    private val b = Stop("b", "Example B", 50.0, 13.0, null)
    private val c = Stop("c", "Example C", 50.1, 13.1, null)

    private val ride = Leg("RE 1", "regional", false, "Example A", "Example B", at("09:30"), at("09:30"), at("10:00"), at("10:00"),
        null, "2", null, false, tripId = "re1", toPlace = b)
    private val walk = Leg(null, "walk", true, "Example B", "Example B", at("10:00"), at("10:00"), at("10:03"), at("10:03"),
        null, null, null, false, fromPlace = b, toPlace = b)
    private val bus = Leg("100", "bus", false, "Example B", "Example C", at("10:06"), at("10:06"), at("10:20"), at("10:20"),
        "11", null, null, false, tripId = "bus100", fromPlace = b, toPlace = c)
    private val journey = Journey(listOf(ride, walk, bus))
    private val nextIndex = 2

    private fun card(detour: WalkDetour?) = detouredChange(journeyChanges(journey).single(), nextIndex, detour)

    @Test
    fun withoutADetourTheWatchGetsTheCardsMinutesAndRating() {
        val change = journeyChangesOf(journey).single()
        val verdict = watchChangeVerdict(change, journey.legs, null)
        val shown = card(null)
        assertEquals(shown.time.tightness, verdict.rating)
        assertEquals(changeMinutesShown(shown.time), verdict.gap)
        assertEquals(change.spare, verdict.spare)
        assertFalse(verdict.late)
    }

    @Test
    fun aDetourThatLosesTheChangeIsLateOnTheWatchAsOnTheCard() {
        val detour = WalkDetour(legIndex = 1, minutes = 9, arrival = at("10:09"), late = true, nextProduct = "bus")
        val verdict = watchChangeVerdict(journeyChangesOf(journey).single(), journey.legs, detour)
        val shown = card(detour)
        assertFalse(shown.time.possible)
        assertTrue(verdict.late)
        assertNull(verdict.gap)
        assertEquals(shown.time.tightness, verdict.rating)
    }

    @Test
    fun aDetourOfAnotherJourneyIsNotRead() {
        LiveWalkDetour.publish("other", WalkDetour(1, 9, at("10:09"), late = true))
        assertNull(LiveWalkDetour.of(journey.id))
        val detour = WalkDetour(1, 4, at("10:04"), late = false)
        LiveWalkDetour.publish(journey.id, detour)
        assertEquals(detour, LiveWalkDetour.of(journey.id))
        LiveWalkDetour.publish(journey.id, null)
        assertNull(LiveWalkDetour.of(journey.id))
    }
}
