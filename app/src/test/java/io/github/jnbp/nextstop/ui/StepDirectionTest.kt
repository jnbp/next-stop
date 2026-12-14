package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * r58watch: the step to board names the ride with where it goes ("U8 → Stop North"), in the
 * banner, the notification and the widget: line and platform alone do not tell the two ways of
 * one platform apart. The name as the phone shows a place of a ride everywhere (shownRideStop: with
 * the signs of the network). Made-up places.
 */
class StepDirectionTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T${clock}:00+01:00")

    private fun walk(from: String, to: String, leaves: String, arrives: String) =
        Leg(null, "walking", true, from, to, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false)

    private fun ride(line: String, from: String, to: String, leaves: String, arrives: String, direction: String?) =
        Leg(line, "subway", false, from, to, at(leaves), at(leaves), at(arrives), at(arrives), "2", null, direction, false, tripId = "$line@$leaves")

    private val first = ride("U2", "Stop A", "Stop B", "05:00", "05:10", "U Stop East")
    private val second = ride("U8", "Stop B", "Stop C", "05:16", "05:30", "S+U Stop North")

    @Test
    fun beforeBoardingTheStepKnowsWhereTheRideGoes() {
        val step = tripStep(Journey(listOf(first, second)), at("04:55"))
        assertEquals(StepKind.Board, step.kind)
        assertEquals("U Stop East", stepDirection(step))
        assertEquals("U2 → U Stop East", lineTowards(shortLine(step.leg?.line), "→ " + stepDirection(step)))
    }

    @Test
    fun atAChangeItIsTheDirectionOfTheNextRide() {
        val journey = Journey(listOf(first, walk("Stop B", "Stop B", "05:10", "05:14"), second))
        val step = tripStep(journey, at("05:12"))
        assertEquals(StepKind.Board, step.kind)
        assertEquals("U8", step.leg?.line)
        assertEquals("S+U Stop North", stepDirection(step))
    }

    @Test
    fun onBoardTheStepIsGettingOffAndNamesNoDirection() {
        val step = tripStep(Journey(listOf(first, second)), at("05:05"))
        assertEquals(StepKind.GetOff, step.kind)
        assertNull(stepDirection(step))
    }

    @Test
    fun withoutADirectionFromTheProviderTheLineStandsAlone() {
        for (none in listOf(null, "", "  ")) {
            val step = tripStep(Journey(listOf(ride("U8", "Stop B", "Stop C", "05:16", "05:30", none))), at("05:00"))
            assertNull(stepDirection(step))
            assertEquals("U8", lineTowards(shortLine(step.leg?.line), null))
        }
    }

    @Test
    fun theLineWithWhereItGoes() {
        assertEquals("U8 → Stop North", lineTowards("U8", "→ Stop North"))
        assertEquals("U8", lineTowards(" U8 ", " "))
        assertEquals("→ Stop North", lineTowards(null, "→ Stop North"))
        assertEquals("", lineTowards(null, null))
    }
}
