package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.ChangeRatings
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.MissFallbackWork
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.MissInputs
import io.github.jnbp.nextstop.data.NextRun
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.Stopover
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.journeyComfort
import io.github.jnbp.nextstop.data.missChanges
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r47: the chart selection with everything rule 3 works with, as on a phone at Sprint: 49
 * journeys of two changes, 30 departures boards of 30 runs with their courses and a connecting
 * search of 8 journeys per change. Made-up stops and lines. The phone measured 104 ms per
 * selection (5.2 s at most). The work is counted, not the time measured.
 */
class SelectionPerfR47Test {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-05T17:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: Int) = Stop("9000002${"%03d".format(id)}", "Stop P$id", 52.0 + id * 0.003, 13.0, null)
    private val home = stop(0)
    private val dest = stop(999)
    private fun ride(line: String, from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        line, "subway", false, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = from, toPlace = to, tripId = "$line-${from.id}-$leaves", realtime = true,
    )
    private fun walk(from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        null, "walk", true, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false, fromPlace = from, toPlace = to,
    )

    private val journeys: List<Journey> = (0 until 49).map { k ->
        val t = 2L * k
        val a = stop(1 + k % 4)
        val b = stop(10 + k % 7)
        val c = stop(20 + k % 5)
        val gap1 = 2L + k % 6
        val gap2 = 2L + (k / 2) % 6
        Journey(
            listOf(
                walk(home, a, t, t + 5), ride("L${k % 4}", a, b, t + 5, t + 15), ride("M${k % 7}", b, c, t + 15 + gap1, t + 25 + gap1),
                ride("N${k % 5}", c, dest, t + 25 + gap1 + gap2, t + 40 + gap1 + gap2), walk(dest, dest, t + 40 + gap1 + gap2, t + 44 + gap1 + gap2),
            ),
        )
    }

    private fun inputs(): MissInputs {
        val changes = journeys.flatMap { missChanges(it) }.distinctBy { it.key }.take(30)
        val boards = changes.associate { change ->
            val next = change.next
            change.key to (0 until 30).map { n ->
                val leaves = next.plannedDeparture!!.plusMinutes(2L * n - 4)
                val leg = next.copy(departure = leaves, plannedDeparture = leaves, arrival = leaves, plannedArrival = null, tripId = "${next.line}-run-$n")
                NextRun(leg, listOf(Stopover(next.to, leaves.plusMinutes(10), leaves.plusMinutes(10), next.toPlace)))
            }
        }
        val pages = changes.associate { change ->
            val stop = change.next.fromPlace!!
            change.key to (0 until 8).map { n ->
                val leaves = change.next.plannedDeparture!!.plusMinutes(2L * n)
                val minutes = java.time.Duration.between(start, leaves).toMinutes()
                Journey(listOf(ride(change.next.line!!, stop, change.next.toPlace!!, minutes, minutes + 10).copy(tripId = "${change.next.line}-run-${n + 2}"), ride("N9", change.next.toPlace!!, dest, minutes + 13, minutes + 25)))
            }
        }
        return MissInputs(boards, pages)
    }

    @Test
    fun aSelectionWorksOutOnlyWhatIsNew() {
        // Work counted, not time measured (review of r47: a budget in ms fails on a busy machine):
        // the ratings of changes worked out (ChangeRatings.computed) and the fallbacks of rule 3
        // (MissFallbackWork.computed). The times are printed for the curious only.
        assertEquals(49, journeys.size)
        assertTrue(journeys.any { journeyComfort(it) == TransferComfort.VeryRisky })
        val fixed = inputs()
        assertEquals(30, fixed.boards.size)
        fun select(list: List<Journey>, minute: Int, inputs: MissInputs) =
            journeySelection(list, TransferComfort.VeryRisky, relaxedBufferMinutes = 10, now = at(minute.toLong()), missInputs = inputs)
        var ratings = ChangeRatings.computed
        var fallbacks = MissFallbackWork.computed
        var t0 = System.nanoTime()
        fun work(): Pair<Long, Long> {
            val out = (ChangeRatings.computed - ratings) to (MissFallbackWork.computed - fallbacks)
            ratings = ChangeRatings.computed
            fallbacks = MissFallbackWork.computed
            return out
        }
        fun millis(runs: Int): Double = ((System.nanoTime() - t0) / 1e6 / runs).also { t0 = System.nanoTime() }
        // The first selection of a search rates and works out everything once.
        select(journeys, 0, fixed)
        val first = work()
        val firstMs = millis(1)
        assertTrue("first: $first", first.first >= journeys.size && first.second >= 1)
        // Again with the same clock, list and inputs: nothing is worked out.
        select(journeys, 0, fixed)
        assertEquals(0L to 0L, work())
        // Every minute with the same list and inputs: only a journey that comes to hide one for the
        // first time (as others leave) has its fallbacks worked out, a few in twenty minutes.
        for (minute in 1..20) select(journeys, minute, fixed)
        val same = work()
        val sameMs = millis(20)
        assertTrue("same inputs: $same of $first at first", same.second * 4 <= first.second && same.first * 4 <= first.first)
        for (minute in 1..20) select(journeys, minute, fixed)
        assertEquals(0L to 0L, work())
        // A refresh without news: copies of the journeys in a new list (the ratings stay; the
        // fallbacks are kept per list and worked out once for the new one).
        val copies = journeys.map { it.copy() }
        select(copies, 21, fixed)
        val copied = work()
        assertEquals(0L, copied.first)
        assertTrue("copies: $copied", copied.second <= journeys.size)
        select(copies, 21, fixed)
        assertEquals(0L to 0L, work())
        // The same journeys read again from the provider (other objects, the same content): no rating either.
        val again = journeys.map { journey -> Journey(journey.legs.map { it.copy() }) }
        select(again, 21, fixed)
        assertEquals(0L, work().first)
        millis(1)
        // The boards coming in one by one (AppRoot: a new MissInputs over the same lists each
        // time): only the journeys with a change at the new board are worked out again.
        val boardKeys = fixed.boards.keys.toList()
        val steps = (20..30).map { n -> MissInputs(boardKeys.take(n).associateWith { fixed.boards.getValue(it) }, fixed.pages) }
        select(journeys, 27, steps.first())
        work()
        millis(1)
        for ((index, one) in steps.drop(1).withIndex()) select(journeys, 28 + index, one)
        val oneByOne = work()
        val oneByOneMs = millis(steps.size - 1)
        assertTrue("one by one: $oneByOne", oneByOne.second < journeys.size.toLong() * (steps.size - 1) / 2)
        // All boards new at once (a refresh of them): the fallbacks once more, no rating of the journeys shown.
        val fresh = inputs()
        select(journeys, 40, fresh)
        val allNew = work()
        val freshMs = millis(1)
        assertTrue("all new: $allNew", allNew.second <= journeys.size)
        println(
            "selection with 49 journeys, 30 boards: first %.2f ms (%d ratings, %d fallbacks), same inputs %.2f ms (%d, %d in 20), boards one by one %.2f ms (%d fallbacks each), all boards new %.2f ms (%d ratings, %d fallbacks)"
                .format(firstMs, first.first, first.second, sameMs, same.first, same.second, oneByOneMs, oneByOne.second / (steps.size - 1), freshMs, allNew.first, allNew.second),
        )
    }
}
