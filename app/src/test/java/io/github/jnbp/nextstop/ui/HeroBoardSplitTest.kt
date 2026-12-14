package io.github.jnbp.nextstop.ui

import java.time.OffsetDateTime
import io.github.jnbp.nextstop.ui.companion.heroSubline
import io.github.jnbp.nextstop.ui.companion.heroSublineTail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv103 (walkthrough of 10.12.): the blue box of the live trip ran to three lines on the way to a
 * ride ("Take S25 → … / from … / Platform 2"). A plain step to board splits ("Take S25 → …" on one
 * line, "from …" heading the line below); "leave at", waiting at the stop and a missed ride stay
 * one sentence as before.
 */
class HeroBoardSplitTest {
    private val time: OffsetDateTime = OffsetDateTime.parse("2026-01-05T14:00:00+01:00")
    private fun step(kind: StepKind = StepKind.Board, leave: Boolean = false, waiting: Boolean = false, missed: Boolean = false) =
        TripStep(kind, time, null, "Halt A", leave = leave, waiting = waiting, missed = missed)

    @Test
    fun aPlainStepToBoardSplits() {
        assertTrue(heroBoardSplit(step()))
    }

    @Test
    fun theOtherStepsStayOneSentence() {
        assertFalse(heroBoardSplit(step(leave = true)))
        assertFalse(heroBoardSplit(step(waiting = true)))
        assertFalse(heroBoardSplit(step(missed = true)))
        assertFalse(heroBoardSplit(step(kind = StepKind.GetOff)))
        assertFalse(heroBoardSplit(step(kind = StepKind.Arrived)))
    }

    @Test
    fun theSplitLineReadsAsTheJoinedOne() {
        // rv103 review: drawn in two parts (a long stop name is cut, the platform kept), it reads the same.
        val head = "from Frankfurt (Main) Hauptbahnhof tief"
        val rest = heroSubline(listOf("Platform 103", null, " "))
        assertEquals(heroSubline(listOf(head, rest)), head + heroSublineTail(rest))
    }
}
