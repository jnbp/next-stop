package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.ChangeTime
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.Tightness
import io.github.jnbp.nextstop.data.changeMinutesShown
import io.github.jnbp.nextstop.data.changeReach
import io.github.jnbp.nextstop.data.ChangeReach
import io.github.jnbp.nextstop.ui.companion.companionModel
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * One verdict for a change in the live trip (rv75): the box said "ab Steig 11 · 0′ Umstieg"
 * while the change card said "zu spät" for the same change.
 */
class ChangeVerdictTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T${clock}:00+01:00")
    private val b = Stop("b", "Example B", 50.0, 13.0, null)
    private val c = Stop("c", "Example C", 50.1, 13.1, null)

    private val ride = Leg("RE 1", "regional", false, "Example A", "Example B", at("09:30"), at("09:30"), at("10:00"), at("10:00"),
        null, "2", null, false, tripId = "re1", toPlace = b)
    private val walk = Leg(null, "walk", true, "Example B", "Example B", at("10:00"), at("10:00"), at("10:03"), at("10:03"),
        null, null, null, false, fromPlace = b, toPlace = b)
    private val bus = Leg("100", "bus", false, "Example B", "Example C", at("10:05"), at("10:05"), at("10:20"), at("10:20"),
        "11", null, null, false, tripId = "bus100", fromPlace = b, toPlace = c)
    private val journey = Journey(listOf(ride, walk, bus))

    @Test
    fun aChangeThatCannotBeMadeHasNoMinutes() {
        // The walk takes 3 minutes, the bus leaves 0 minutes after the arrival: too late, not "0′".
        val late = ChangeTime(minutes = 0, need = 3, tightness = Tightness.VeryRisky, walk = 3)
        assertNull(changeMinutesShown(late))
        assertEquals(ChangeReach.Late, changeReach(late))
        assertEquals(4L, changeMinutesShown(ChangeTime(minutes = 4, need = 3, tightness = Tightness.Risky, walk = 3)))
        assertNull(changeMinutesShown(ChangeTime(minutes = -2, need = 3, tightness = Tightness.VeryRisky, walk = 0)))
    }

    @Test
    fun theBoxAndTheCardReadOneChange() {
        // A re-routed walk makes the change too late: the model's change (the box, the sheet) says so as the card does.
        val detour = WalkDetour(legIndex = 1, minutes = 8, arrival = at("10:08"), late = true, nextProduct = "bus")
        val model = companionModel(journey, at("09:50"), emptyMap(), null, detour)
        val change = model.change!!
        assertFalse(change.time.possible)
        assertNull(changeMinutesShown(change.time))
        val card = detouredChange(model.changes.single(), journey.legs.indexOfFirst { it === bus }, detour)
        assertEquals(card.time, change.time)
        assertEquals(card.time, model.changes.single().time)
    }
}
