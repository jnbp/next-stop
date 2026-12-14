package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.HOLE_MINUTES
import io.github.jnbp.nextstop.data.HideRule
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.journeyComfort
import io.github.jnbp.nextstop.data.journeyReachable
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r49, the hole guard of the selection (see fillHoles): no rule leaves a hole between two
 * departures shown while journeys that can be done are hidden inside it. After the review's
 * cases of a night service (a bus every half hour, 57 and 60 minutes between two columns).
 * Made-up stops and lines; times in minutes after 01:00.
 */
class HoleGuardTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-06T01:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String, lat: Double) = Stop("90000012$id", "Halt $id", lat, 13.0, null)
    private val home = stop("0", 52.00)
    private val busStop = stop("1", 52.002)
    private val hub = stop("2", 52.01)
    private val end = stop("7", 52.06)
    private val dest = stop("9", 52.07)

    private fun ride(line: String, from: Stop, to: Stop, leaves: Long, arrives: Long, late: Long = 0) = Leg(
        line, if (line.startsWith("N")) "bus" else "suburban", false, from.name, to.name, at(leaves + late), at(leaves), at(arrives + late), at(arrives),
        null, null, null, false, fromPlace = from, toPlace = to, tripId = "$line-$leaves", realtime = true,
    )
    private fun walk(from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        null, "walk", true, from.name, to.name, at(leaves), null, at(arrives), null, null, null, null, false, fromPlace = from, toPlace = to,
    )

    // A night bus at [leaves] + 2 (8 minutes), then the train [train] of [trainLeaves] (20 minutes), 4 minutes on foot.
    private fun night(k: Int, leaves: Long, trainLeaves: Long = leaves + 20, train: String = "T", late: Long = 0) = Journey(
        listOf(walk(home, busStop, leaves, leaves + 2), ride("N$k", busStop, hub, leaves + 2, leaves + 10, late), ride(train, hub, end, trainLeaves, trainLeaves + 20), walk(end, dest, trainLeaves + 20, trainLeaves + 24)),
    )

    private fun shown(list: List<Journey>, level: TransferComfort = TransferComfort.Risky, now: Long = 0, buffer: Int = 0) =
        journeySelection(list, level, relaxedBufferMinutes = buffer, now = at(now)).shown.orEmpty().map { it.id }

    @Test
    fun aJourneyHiddenInTheMiddleOfAnHourShows() {
        // Buses at 01:10, 01:40 and 02:10; the one of 01:40 only gets the train of the one of
        // 02:10: it leaves earlier for the same arrival, and every rule hides it.
        val first = night(1, 10)
        val middle = night(2, 40, trainLeaves = 90)
        val last = night(3, 70)
        assertTrue(listOf(first, middle, last).all { journeyReachable(it) && journeyComfort(it) == TransferComfort.Relaxed })
        // With no column before it there is no gap between two columns: it stays hidden.
        assertEquals(listOf(last.id), shown(listOf(middle, last)))
        // An hour between the first and the last, with it hidden inside: it shows.
        val all = listOf(first, middle, last)
        assertEquals(all.map { it.id }, shown(all))
        // It hides nothing and is hidden by no rule in what the selection tells.
        val selection = journeySelection(all, TransferComfort.Risky, now = at(0))
        assertTrue(selection.hideRules.isEmpty())
        assertTrue(selection.held.isEmpty() && selection.waiting.isEmpty())
        assertEquals(setOf(middle.id), selection.filled)
        // The developer capture says so.
        val capture = org.json.JSONObject(selectionCaptureJson(all, SelectionCaptureArgs(TransferComfort.Risky, now = at(0)), "A", "B"))
        val told = (0 until 3).map { capture.getJSONArray("journeys").getJSONObject(it) }
        assertEquals(listOf("shown", "shown", "shown"), told.map { it.getString("decision") })
        assertEquals(listOf(false, true, false), told.map { it.optBoolean("holeFill") })
    }

    @Test
    fun aShortGapOrAHiddenServiceAsRareAsTheGapIsLeftAlone() {
        // 20 minutes between two columns: never filled.
        assertEquals(HOLE_MINUTES, 20L)
        val a = night(1, 10)
        val b = night(3, 30)
        val between = night(2, 20, trainLeaves = 50)
        assertEquals(listOf(a.id, b.id), shown(listOf(a, between, b)))
        // 50 minutes with hidden journeys of 01:20 and 01:45 (a headway of 25: twice that is the gap): left alone.
        val late = night(3, 60)
        val h1 = night(4, 20, trainLeaves = 80)
        val h2 = night(5, 45, trainLeaves = 80)
        assertEquals(listOf(a.id, late.id), shown(listOf(a, h1, h2, late)))
        // 51 minutes: the best of them shows (the same arrival and changes: the one that leaves
        // last, 01:45), and then the other one too: alone in the 35 minutes before it.
        val later = night(3, 61)
        val g1 = night(4, 20, trainLeaves = 81)
        val g2 = night(5, 45, trainLeaves = 81)
        assertEquals(listOf(a.id, g1.id, g2.id, later.id), shown(listOf(a, g1, g2, later)))
        // With a column of 01:30 before it only the one of 01:45 is needed (15 and 16 minutes).
        val mid = night(6, 30)
        assertEquals(listOf(a.id, mid.id, g2.id, later.id), shown(listOf(a, g1, mid, g2, later)))
    }

    @Test
    fun ofSeveralHiddenTheOneThereFirstThenWithFewestChangesShows() {
        // An hour between 01:10 and 02:10, four journeys of 01:40 hidden inside (the review's
        // case of 02:05): to the train of 02:30 with one change (there 02:54), with two changes
        // (the same arrival), and two that get there a minute later.
        val first = night(1, 10)
        val last = night(3, 70)
        fun two(k: Int, trainLeaves: Long) = Journey(
            listOf(walk(home, busStop, 40, 42), ride("N$k", busStop, hub, 42, 46), ride("N${k}b", hub, hub, 50, 60), ride("T", hub, end, trainLeaves, trainLeaves + 20), walk(end, dest, trainLeaves + 20, trainLeaves + 24)),
        )
        val one = night(4, 40, trainLeaves = 90)
        val twoChanges = two(5, 90)
        val laterOne = night(6, 40, trainLeaves = 91, train = "T2")
        val laterTwo = two(7, 91)
        val all = listOf(first, twoChanges, laterTwo, laterOne, one, last)
        assertEquals(listOf(first.id, one.id, last.id), shown(all))
        // Without it the one with two changes of the same arrival.
        assertEquals(listOf(first.id, twoChanges.id, last.id), shown(all - one))
    }

    @Test
    fun whatCannotBeDoneOrIsTighterThanTheLevelFillsNoHole() {
        val first = night(1, 10)
        val last = night(3, 70)
        // The bus of 01:40 is 12 minutes late: its train of 02:00 is gone.
        val missed = night(2, 40, late = 12)
        assertFalse(journeyReachable(missed))
        assertEquals(listOf(first.id, last.id), shown(listOf(first, missed, last)))
        // A Sprint journey of 01:40 (2 minutes for its change) at Knapp: not shown, hole or not; at Sprint it is a column anyway.
        val sprint = night(2, 40, trainLeaves = 52, train = "T3")
        assertEquals(TransferComfort.VeryRisky, journeyComfort(sprint))
        assertEquals(listOf(first.id, last.id), shown(listOf(first, sprint, last)))
        assertEquals(listOf(first.id, sprint.id, last.id), shown(listOf(first, sprint, last), TransferComfort.VeryRisky))
        // One that has left fills none either (01:45 now).
        val middle = night(2, 40, trainLeaves = 90)
        assertEquals(listOf(first.id, middle.id, last.id), shown(listOf(first, middle, last), now = 5))
        assertFalse(middle.id in shown(listOf(first, middle, last), now = 45))
    }

    @Test
    fun theRelaxedBufferLeavesNoHole() {
        // The review's first case: Sprint chosen, a buffer of 10 minutes. The column of 01:40 is
        // more relaxed and gets there half an hour after the Sprint one that leaves with it: the
        // buffer hides it, and 01:10 to 02:10 was a hole.
        val first = night(1, 25, trainLeaves = 37, train = "S1")
        val sprint = night(2, 41, trainLeaves = 53, train = "S2")
        val relaxed = night(4, 40, trainLeaves = 85, train = "S4")
        val last = night(3, 60, trainLeaves = 72, train = "S3")
        assertEquals(TransferComfort.VeryRisky, journeyComfort(sprint))
        // Columns every 16 to 19 minutes: no hole, the buffer hides the relaxed one.
        val dense = journeySelection(listOf(first, relaxed, sprint, last), TransferComfort.VeryRisky, relaxedBufferMinutes = 10, now = at(0))
        assertEquals(HideRule.Buffer, dense.hideRules[relaxed.id])
        assertEquals(listOf(first.id, sprint.id, last.id), dense.shown.orEmpty().map { it.id })
        // The Sprint column leaves at 01:36 and the next one only at 02:11: 35 minutes with the
        // relaxed one of 01:40 hidden inside. It shows.
        val early = night(2, 36, trainLeaves = 48, train = "S2")
        val late = night(3, 71, trainLeaves = 83, train = "S3")
        val holed = journeySelection(listOf(first, early, relaxed, late), TransferComfort.VeryRisky, relaxedBufferMinutes = 10, now = at(0))
        assertEquals(listOf(first.id, early.id, relaxed.id, late.id), holed.shown.orEmpty().map { it.id })
        assertTrue(holed.hideRules.isEmpty())
    }
}
