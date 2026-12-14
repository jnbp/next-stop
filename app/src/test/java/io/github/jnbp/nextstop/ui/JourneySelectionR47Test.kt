package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.HideRule
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.journeyComfort
import io.github.jnbp.nextstop.data.missChanges
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r47: the two charts of a search at "Sprint" a minute apart (made-up stops and lines, modelled
 * on the journeys described): a simpler journey leaving two minutes earlier to the same arrival
 * hides one with more changes; of the same times the one with fewer changes stays; a tighter
 * journey leaving later to the same arrival minute with fewer changes hides a more relaxed one;
 * and a Sprint journey that left before the knapp ones no longer empties an hour of the chart
 * (relaxed buffer). Times in minutes after 17:00; a change of 2' is Sprint, 3' Knapp, 4'-7' Normal.
 */
class JourneySelectionR47Test {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-05T17:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String, lat: Double) = Stop("90000010$id", "Stop $id", lat, 13.0, null)
    private val home = stop("0", 52.00)
    private val busStop = stop("1", 52.002)
    private val sStation = stop("2", 52.01)
    private val uChange = stop("3", 52.03)
    private val ring1 = stop("4", 52.025)
    private val ring2 = stop("5", 52.04)
    private val reStation = stop("6", 52.012)
    private val uEnd = stop("7", 52.06)
    private val dest = stop("9", 52.07)

    private fun ride(line: String, product: String, from: Stop, to: Stop, leaves: Long, arrives: Long, trip: String = "$line-$leaves", late: Long = 0) = Leg(
        line, product, false, from.name, to.name, at(leaves + late), at(leaves), at(arrives + late), at(arrives),
        null, null, null, false, fromPlace = from, toPlace = to, tripId = trip, realtime = true,
    )
    private fun walk(from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        null, "walk", true, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false, fromPlace = from, toPlace = to,
    )

    // A walk of 11' to the S-Bahn, the S-Bahn [s] minutes after 17:00 (11' ride), a 3' change to the U-Bahn (6'), 8' on foot.
    private fun walkS(s: Long, line: String = "SA", late: Long = 0) = Journey(
        listOf(walk(home, sStation, s - 10, s), ride(line, "suburban", sStation, uChange, s, s + 11, late = late), ride("UA", "subway", uChange, uEnd, s + 14, s + 20), walk(uEnd, dest, s + 20, s + 28)),
    )

    // The bus 2' earlier to the same S-Bahn (2' change: Sprint), then as [walkS].
    private fun busS(s: Long, late: Long = 0) = Journey(
        listOf(walk(home, busStop, s - 8, s - 6), ride("X1", "bus", busStop, sStation, s - 6, s - 2), ride("SA", "suburban", sStation, uChange, s, s + 11, late = late), ride("UA", "subway", uChange, uEnd, s + 14, s + 20), walk(uEnd, dest, s + 20, s + 28)),
    )

    // The bus to the same S-Bahn, off at the ring (2'), the ring (2'), another U-Bahn: three changes, the same arrival.
    private fun busRing(s: Long) = Journey(
        listOf(walk(home, busStop, s - 8, s - 6), ride("X1", "bus", busStop, sStation, s - 6, s - 2), ride("SA", "suburban", sStation, ring1, s, s + 7), ride("SR", "suburban", ring1, ring2, s + 9, s + 13), ride("UB", "subway", ring2, uEnd, s + 15, s + 21), walk(uEnd, dest, s + 21, s + 28)),
    )

    // 17:27: 10' on foot, a regional train, the ring (6'), a U-Bahn (6'): Normal, two changes, 18:09.
    private val re1727 = Journey(
        listOf(walk(home, reStation, 27, 37), ride("RE9", "regional", reStation, ring1, 37, 40), ride("SR", "suburban", ring1, ring2, 46, 49), ride("UB", "subway", ring2, uEnd, 55, 61), walk(uEnd, dest, 61, 69)),
    )

    private fun ids(list: List<Journey>?) = list.orEmpty().map { it.id }.toSet()

    @Test
    fun theFixturesHaveTheLevelsOfTheScreenshots() {
        assertEquals(TransferComfort.Risky, journeyComfort(walkS(31)))
        assertEquals(TransferComfort.VeryRisky, journeyComfort(busS(31)))
        assertEquals(TransferComfort.VeryRisky, journeyComfort(busRing(31)))
        assertEquals(TransferComfort.Normal, journeyComfort(re1727))
        assertEquals(at(59), walkS(31).arrival)
        assertEquals(at(59), busS(31).arrival)
        assertEquals(at(59), busRing(31).arrival)
    }

    @Test
    fun screenshotA_theSimplerJourneyTwoMinutesEarlierHidesTheOnesWithMoreChanges() {
        // A1 17:21 (walk, S, 3' U: Knapp, 17:59); A2 17:23 (bus, same S, same U: Sprint, 17:59);
        // A3 17:23 (bus, S, ring, U: three changes, 17:59).
        val a1 = walkS(31)
        val a2 = busS(31)
        val a3 = busRing(31)
        val sel = journeySelection(listOf(a1, a2, a3), TransferComfort.VeryRisky, now = at(13))
        assertEquals(setOf(a1.id), ids(sel.shown))
        assertEquals(HideRule.Simpler, sel.hideRules[a2.id])
        assertEquals(a1.id, sel.hiders[a2.id])
        assertEquals(HideRule.Simpler, sel.hideRules[a3.id])
        // Leaving 6 minutes later (more than max(5', 15 %) for one change) the bus one stays.
        val a2Later = Journey(listOf(walk(home, busStop, 29, 31), ride("X1", "bus", busStop, sStation, 31, 39), ride("SA", "suburban", sStation, uChange, 41, 42, trip = "SA-31"), ride("UA", "subway", uChange, uEnd, 45, 51), walk(uEnd, dest, 51, 59)))
        assertTrue(a2Later.id in ids(journeySelection(listOf(a1, a2Later), TransferComfort.VeryRisky, now = at(13)).shown))
    }

    @Test
    fun screenshotA_ofTheSameTimesTheOneWithFewerChangesStays() {
        // Without A1: A2 and A3 leave and arrive together, on other lines; A3 has one change more.
        val a2 = busS(31)
        val a3 = busRing(31)
        val sel = journeySelection(listOf(a2, a3), TransferComfort.VeryRisky, now = at(13))
        assertEquals(setOf(a2.id), ids(sel.shown))
        assertEquals(HideRule.Outrun, sel.hideRules[a3.id])
    }

    @Test
    fun screenshotB_aTighterJourneyLeavingLaterToTheSameMinuteWithFewerChangesHidesTheRelaxedOne() {
        // B1 17:27 Normal, two changes, 18:09; B2 17:31 Knapp, one change, 18:09.
        val b2 = Journey(
            listOf(walk(home, sStation, 31, 42), ride("SB", "suburban", sStation, uChange, 42, 54), ride("UA", "subway", uChange, uEnd, 57, 61), walk(uEnd, dest, 61, 69)),
        )
        assertEquals(TransferComfort.Risky, journeyComfort(b2))
        val sel = journeySelection(listOf(re1727, b2), TransferComfort.VeryRisky, now = at(14))
        assertEquals(setOf(b2.id), ids(sel.shown))
        assertEquals(HideRule.Comfort, sel.hideRules[re1727.id])
        // As many changes: both stay (case 7 of r44: no equal-arrival branch otherwise).
        val b2Twice = Journey(
            listOf(walk(home, sStation, 31, 42), ride("SB", "suburban", sStation, ring1, 42, 47), ride("SR", "suburban", ring1, uChange, 50, 54), ride("UA", "subway", uChange, uEnd, 57, 61), walk(uEnd, dest, 61, 69)),
        )
        assertEquals(setOf(re1727.id, b2Twice.id), ids(journeySelection(listOf(re1727, b2Twice), TransferComfort.VeryRisky, now = at(14)).shown))
    }

    @Test
    fun screenshotB_aSprintJourneyThatLeftBeforeNoLongerEmptiesTheHour() {
        // Sprint journeys by bus at 17:23 (17:59) and 17:43 (18:19), knapp ones on foot every 10
        // minutes from 17:21 to 18:11, a relaxed buffer of 10 minutes. Before r47 every knapp one
        // from 17:41 to 18:11 went (each arrives more than 10' after a Sprint one still under way
        // when it leaves): no column between 17:31 and 18:20.
        val sprint = listOf(busS(31), busS(51))
        val knapp = listOf(31L, 41L, 51L, 61L, 71L, 81L).map { walkS(it, line = if (it % 20 == 11L) "SA" else "SB") }
        val all = (sprint + knapp).sortedBy { it.departure }
        val sel = journeySelection(all, TransferComfort.VeryRisky, relaxedBufferMinutes = 10, now = at(13))
        assertEquals(ids(knapp), ids(sel.shown))
        // The Sprint ones are hidden by the simpler knapp one of the same S-Bahn, not the other way round.
        for (journey in sprint) assertEquals(HideRule.Simpler, sel.hideRules[journey.id])
    }

    @Test
    fun screenshotB_aMinuteLaterWithTheSBahnLateTheChartKeepsItsColumns() {
        // Two refreshes a minute apart; at the second the S-Bahn of 17:31 is 1' late (its change
        // becomes Sprint). The knapp columns from 17:41 on stay at both, and the memory goes on.
        fun list(late: Long) = (listOf(busS(31, late), busS(51)) + listOf(31L, 41L, 51L, 61L, 71L).map { walkS(it, late = if (it == 31L) late else 0) }).sortedBy { it.departure }
        val first = journeySelection(list(0), TransferComfort.VeryRisky, relaxedBufferMinutes = 10, now = at(13))
        val second = journeySelection(list(1), TransferComfort.VeryRisky, relaxedBufferMinutes = 10, now = at(14), hiddenBefore = first.remembered)
        val later = listOf(41L, 51L, 61L, 71L).map { walkS(it).id }.toSet()
        assertTrue(ids(first.shown).containsAll(later))
        assertTrue(ids(second.shown).containsAll(later))
    }

    @Test
    fun onlyAShownJourneyOfTheLevelMakesARelaxedOneGo() {
        // The Sprint journey of 17:23 (17:59) is hidden by the simpler knapp one of 17:21. The
        // normal one of 17:20 (18:20, less walking) arrives more than 10' after it but must not
        // go for it: nothing shown would stand for it (before r47 the buffer took it out first).
        val a1 = walkS(31)
        val sprint = busS(31)
        val normal = Journey(
            listOf(walk(home, busStop, 20, 22), ride("X1", "bus", busStop, sStation, 22, 26), ride("SC", "suburban", sStation, uEnd, 32, 72), walk(uEnd, dest, 72, 80)),
        )
        assertEquals(TransferComfort.Normal, journeyComfort(normal))
        val sel = journeySelection(listOf(normal, a1, sprint), TransferComfort.VeryRisky, relaxedBufferMinutes = 10, now = at(13))
        assertEquals(setOf(normal.id, a1.id), ids(sel.shown))
        assertEquals(HideRule.Simpler, sel.hideRules[sprint.id])
        // With a Sprint journey shown that leaves no earlier and gets there 20' earlier, it goes.
        val fast = Journey(listOf(walk(home, busStop, 20, 22), ride("X2", "bus", busStop, sStation, 22, 30), ride("SD", "suburban", sStation, uEnd, 32, 50), walk(uEnd, dest, 50, 58)))
        assertEquals(TransferComfort.VeryRisky, journeyComfort(fast))
        val withFast = journeySelection(listOf(normal, fast), TransferComfort.VeryRisky, relaxedBufferMinutes = 10, now = at(13))
        assertEquals(HideRule.Buffer, withFast.hideRules[normal.id])
    }

    @Test
    fun aSlotHoldsTheBetterJourneyOutOnlyForAShownMissJourney() {
        // B (17:21, 3' change, 17:59) missed its change a minute ago, so its slot showed A, the
        // miss journey (the next U-Bahn, 18:09). B can be done again but is held one more
        // refresh. C leaves with them, gets there 18:06 at A's level and beats A (walking more, so not
        // in every way: withoutClearlyWorse leaves it to the pass). Before r47 B
        // stayed held for A, A went for C, and the slot's column was gone from the chart.
        val b = walkS(31)
        val a = Journey(listOf(walk(home, sStation, 21, 31), ride("SA", "suburban", sStation, uChange, 31, 42), ride("UA", "subway", uChange, uEnd, 55, 61), walk(uEnd, dest, 61, 69)))
        val c = Journey(listOf(walk(home, busStop, 21, 33), ride("X3", "bus", busStop, ring1, 33, 45), ride("UE", "subway", ring1, uEnd, 53, 57), walk(uEnd, dest, 57, 66)))
        assertEquals(TransferComfort.Relaxed, journeyComfort(a))
        assertEquals(TransferComfort.Relaxed, journeyComfort(c))
        val now = at(14)
        val keepLegs = missChanges(b).first().keepLegs
        val slot = "\u0002${a.id}\u0000${b.id}\u0000$keepLegs\u00000\u0000${Math.floorDiv(now.toEpochSecond(), 60L) - 1}"
        val sel = journeySelection(listOf(b, a, c), TransferComfort.Risky, now = now, hiddenBefore = setOf(slot))
        assertEquals(HideRule.Outrun, sel.hideRules[a.id])
        assertEquals(setOf(b.id, c.id), ids(sel.shown))
    }

    @Test
    fun aWalkOnlyWayDoesNotHideARideLeavingFourMinutesLater() {
        // Review of r47: 30 minutes on foot from 17:20 hid the bus and U-Bahn of 17:24 to the same
        // arrival (one change, 4 minutes on foot): a much longer walk is no simpler journey.
        val walkOnly = Journey(listOf(walk(home, dest, 20, 50)))
        val ride = Journey(listOf(walk(home, busStop, 24, 26), ride("X1", "bus", busStop, sStation, 26, 34), ride("UA", "subway", sStation, uEnd, 38, 46), walk(uEnd, dest, 46, 50)))
        val sel = journeySelection(listOf(walkOnly, ride), TransferComfort.Normal, now = at(10))
        assertEquals(setOf(walkOnly.id, ride.id), ids(sel.shown))
        // A direct ride after 25 minutes on foot does not hide one change with 8 minutes on foot leaving 5' later either.
        val longWalk = Journey(listOf(walk(home, uChange, 10, 35), ride("UA", "subway", uChange, uEnd, 36, 53), walk(uEnd, dest, 53, 59)))
        val shortWalk = Journey(listOf(walk(home, busStop, 15, 17), ride("X1", "bus", busStop, sStation, 17, 30), ride("UA", "subway", sStation, uEnd, 35, 53, trip = "UA-36"), walk(uEnd, dest, 53, 59)))
        assertEquals(setOf(longWalk.id, shortWalk.id), ids(journeySelection(listOf(longWalk, shortWalk), TransferComfort.Normal, now = at(5)).shown))
    }

    @Test
    fun aLongJourneyHalfAnHourLaterIsAChoiceOfItsOwn() {
        // Review of r47: 19:03 to 21:10 with two changes hid 19:32 to 21:10 with four (15 % of
        // 98 minutes per change saved); the share is capped at SIMPLER_SLACK_MAX_MINUTES per change.
        fun far(leaves: Long, arrives: Long, changes: Int, tag: String): Journey {
            val legs = ArrayList<Leg>()
            val part = (arrives - leaves - 6L * changes) / (changes + 1)
            var t = leaves
            for (i in 0..changes) {
                val from = if (i == 0) home else stop("$tag$i", 52.1 + i * 0.1)
                val to = if (i == changes) dest else stop("$tag${i + 1}", 52.1 + (i + 1) * 0.1)
                legs += ride("$tag$i", "regional", from, to, t, if (i == changes) arrives else t + part)
                t += part + 6
            }
            return Journey(legs)
        }
        val two = far(123, 250, 2, "A")
        val four = far(152, 250, 4, "B")
        assertEquals(setOf(two.id, four.id), ids(journeySelection(listOf(two, four), TransferComfort.Normal, now = at(60)).shown))
        // Within the cap (two changes saved, 20 minutes at most) the simpler one still hides it.
        val fourSoon = far(140, 250, 4, "B")
        val sel = journeySelection(listOf(two, fourSoon), TransferComfort.Normal, now = at(60))
        assertEquals(setOf(two.id), ids(sel.shown))
        assertEquals(HideRule.Simpler, sel.hideRules[fourSoon.id])
    }

    @Test
    fun theBufferLeavesNoHoleWhenTheJourneyOfTheLevelMayLeaveFiveMinutesEarlier() {
        // Review of r47 (its case C): Sprint journeys by bus at 17:23, knapp ones on foot every 10
        // minutes, three refreshes a minute apart with the first S-Bahn 0, 1 and 2 minutes late,
        // at every buffer. No knapp column from the second on may go, at any of them.
        for (buffer in listOf(0, 5, 10, 20)) {
            fun list(late: Long) = (listOf(busS(31, late), busRing(31)) + (0..6).map { walkS(31 + 10L * it, if (it % 2 == 0) "SA" else "SB", if (it == 0) late else 0) }).sortedBy { it.departure }
            val later = (1..6).map { walkS(31 + 10L * it, if (it % 2 == 0) "SA" else "SB").id }.toSet()
            var memory = emptySet<String>()
            for (minute in 0L..2L) {
                val sel = journeySelection(list(minute), TransferComfort.VeryRisky, relaxedBufferMinutes = buffer, now = at(13 + minute), hiddenBefore = memory)
                assertTrue("buffer $buffer, minute $minute: ${later - ids(sel.shown)}", ids(sel.shown).containsAll(later))
                // Every journey hidden by the buffer is hidden by one that is shown.
                for ((id, rule) in sel.hideRules) if (rule == HideRule.Buffer) assertTrue(sel.hiders[id] in ids(sel.shown))
                memory = sel.remembered
            }
        }
        // A Sprint journey shown that leaves two minutes before a knapp one and gets there 13'
        // earlier makes it go (it left "earlier", so before the review it stayed); the knapp ones
        // from ten minutes later on stay.
        val fast = Journey(listOf(walk(home, busStop, 19, 21), ride("X9", "bus", busStop, ring1, 21, 33), ride("UC", "subway", ring1, uEnd, 35, 40), walk(uEnd, dest, 40, 46)))
        assertEquals(TransferComfort.VeryRisky, journeyComfort(fast))
        val knapp = (0..4).map { walkS(31 + 10L * it) }
        val sel = journeySelection((listOf(fast) + knapp).sortedBy { it.departure }, TransferComfort.VeryRisky, relaxedBufferMinutes = 10, now = at(13))
        assertEquals(HideRule.Buffer, sel.hideRules[knapp[0].id])
        assertEquals(setOf(fast.id) + knapp.drop(1).map { it.id }, ids(sel.shown))
    }
}
