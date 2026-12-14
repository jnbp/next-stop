package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r43: the one rule that hides a journey another one makes pointless (withoutOutrunTighter),
 * case by case. Levels are given; times in minutes after 14:00. Made-up stops only.
 */
class OutrunRuleCasesTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T14:00:00+01:00")
    private fun at(minutes: Long, seconds: Long = 0) = start.plusMinutes(minutes).plusSeconds(seconds)
    private val home = Stop("900000000", "Stop 0", 51.99, 13.0, null)
    private val a = Stop("900000001", "Stop 1", 52.0, 13.0, null)
    private val b = Stop("900000002", "Stop 2", 52.01, 13.0, null)
    private val c = Stop("900000003", "Stop 3", 52.02, 13.0, null)
    private val d = Stop("900000004", "Stop 4", 52.03, 13.0, null)
    private val e = Stop("900000005", "Stop 5", 52.04, 13.0, null)
    private val end = Stop("900000009", "Stop 9", 52.05, 13.0, null)

    private fun ride(line: String, from: Stop, to: Stop, leaves: Long, arrives: Long, live: Boolean = false, cancelled: Boolean = false, arrivesSeconds: Long = 0, cycling: Boolean = false) = Leg(
        line, "subway", false, from.name, to.name, at(leaves), at(leaves), at(arrives, arrivesSeconds), at(arrives),
        null, null, null, cancelled, realtime = live, fromPlace = from, toPlace = to, tripId = "$line-$leaves", cycling = cycling,
    )
    private fun walk(from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        null, "walk", true, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false, fromPlace = from, toPlace = to,
    )

    // One change at Stop 2: [first] to it, [second] on to the end.
    private fun once(tag: String, leaves: Long, change: Long, arrives: Long, live: Boolean = false, before: Leg? = null, after: Leg? = null) =
        Journey(listOfNotNull(before, ride("A$tag", a, b, leaves, change, live), ride("B$tag", b, end, change + 5, arrives, live), after))

    private val levels = HashMap<String, TransferComfort>()
    private fun level(journey: Journey, level: TransferComfort = TransferComfort.Normal) = journey.also { levels[it.id] = level }
    private fun run(
        list: List<Journey>,
        keep: Set<String> = emptySet(),
        now: OffsetDateTime? = null,
        hiddenBefore: Set<String> = emptySet(),
        reachable: (Journey) -> Boolean = ::journeyReachable,
    ) = withoutOutrunTighter(list, keep, levelOf = { levels.getValue(it.id) }, reachable = reachable, now = now, hiddenBefore = hiddenBefore)

    @Test
    fun theDepartureIsTheStartOfTheFirstWalk() {
        // Both ride from 14:05; the faster one needs a walk from 14:00, the slower one from 14:03:
        // by the first ride they would leave together, by the time to set off the faster one
        // leaves earlier and hides nothing.
        val walkingFast = level(once("x", 5, 15, 30, before = walk(home, a, 0, 5)))
        val slow = level(once("s", 5, 15, 45, before = walk(home, a, 3, 5)))
        assertEquals(listOf(walkingFast, slow), run(listOf(walkingFast, slow)))
        // Leaving at 14:00 too, the slower one goes.
        val slowEarly = level(once("e", 5, 15, 45, before = walk(home, a, 0, 5)))
        assertEquals(listOf(walkingFast), run(listOf(walkingFast, slowEarly)))
    }

    @Test
    fun theArrivalIsTheEndOfTheLastWalk() {
        // Its last ride ends at 14:30, but 15 minutes on foot after it: there at 14:45.
        val longWalk = level(once("w", 5, 15, 30, after = walk(end, home, 30, 45)))
        val other = level(once("o", 5, 15, 40, after = walk(end, home, 40, 42)))
        assertEquals(listOf(other), run(listOf(longWalk, other)))
    }

    @Test
    fun aTimetableJourneyDoesNotHideALiveOneByAMinute() {
        val live = level(once("l", 5, 15, 40, live = true))
        val planned1 = level(once("p", 5, 15, 39))
        assertEquals(listOf(live, planned1), run(listOf(live, planned1)))
        val plannedSame = level(once("q", 5, 15, 40))
        assertEquals(listOf(live, plannedSame), run(listOf(live, plannedSame)))
        // Clearly better (3 minutes): it does.
        val planned3 = level(once("r", 5, 15, 37))
        assertEquals(listOf(planned3), run(listOf(live, planned3)))
    }

    @Test
    fun aMissedCancelledOrDepartedJourneyHidesNone() {
        val slow = level(once("s", 5, 15, 45))
        // A change missed by the live times: the second ride leaves before the first one is there.
        val missed = level(Journey(listOf(ride("Am", a, b, 5, 15, live = true), ride("Bm", b, end, 12, 30, live = true))))
        assertFalse(journeyReachable(missed))
        assertEquals(listOf(slow, missed), run(listOf(slow, missed)))
        val cancelled = level(Journey(listOf(ride("Ac", a, b, 5, 15, cancelled = true), ride("Bc", b, end, 20, 30))))
        assertEquals(listOf(slow, cancelled), run(listOf(slow, cancelled)))
        // At 14:06 the one of 14:05 has left: it hides no journey that can still be taken.
        val fast = level(once("f", 5, 15, 30))
        val slowEarlier = level(once("t", 4, 14, 45))
        val slowLater = level(once("u", 5, 15, 50))
        assertEquals(listOf(fast), run(listOf(fast, slowEarlier, slowLater)))
        val facts = listOf(fast, slowEarlier, slowLater).map { OutrunFacts(it, 1, true, at(4, 30)) }
        // 14:04:30: the one of 14:04 has left, the others not. It is no rival; the fast one is.
        assertTrue(facts[1].left && !facts[1].rival && !facts[1].rivalOf(facts[0]))
        assertTrue(facts[0].rival && facts[0].rivalOf(facts[1]))
        // r49: once both have left, what the fast one hid stays hidden (review: it came back
        // beside it in the past of the chart the minute both were gone).
        assertEquals(listOf(fast), run(listOf(fast, slowEarlier, slowLater), now = at(6)))
        val gone = listOf(fast, slowEarlier, slowLater).map { OutrunFacts(it, 1, true, at(6)) }
        assertTrue(!gone[0].rival && gone[0].rivalOf(gone[1]) && gone[0].rivalOf(gone[2]))
        // One that left earlier than another hides it no more (the mirror: simplerHides, the buffer).
        assertFalse(gone[1].rivalOf(gone[0]))
    }

    @Test
    fun ofTheSameTimesTheOneWithFewerChangesStaysAlone() {
        // r49 (review): the same minutes with one change (timetable times) and with two (live).
        val one = level(once("o", 5, 15, 40))
        val two = level(Journey(listOf(ride("A2", a, b, 5, 12, live = true), ride("B2", b, c, 15, 25, live = true), ride("C2", c, end, 28, 40, live = true))))
        assertEquals(listOf(one), run(listOf(one, two)))
        assertEquals(listOf(one), run(listOf(two, one)))
        // Nine minutes more on foot are not weighed (as simplerHides: up to SIMPLER_WALK_MORE_MINUTES)...
        val walks9 = level(once("w", 14, 20, 40, before = walk(home, a, 5, 14)))
        assertEquals(listOf(walks9), run(listOf(walks9, two)))
        // ...thirteen are: two choices.
        val walks13 = level(once("v", 18, 22, 40, before = walk(home, a, 5, 18)))
        assertEquals(listOf(walks13, two), run(listOf(walks13, two)))
        // The same number of changes at the same level: the timetable one hides no live one (as before).
        val twin = level(once("q", 5, 15, 40, live = true))
        assertEquals(listOf(one, twin), run(listOf(one, twin)))
    }

    @Test
    fun aMoreRelaxedTimetableJourneyHidesATighterLiveOneOfTheSameArrival() {
        // r49 (review): Sprint from 14:05, live; Knapp two minutes later, there in the same minute, by the timetable.
        val tight = level(once("t", 5, 15, 40, live = true), TransferComfort.VeryRisky)
        val relaxed = level(once("r", 7, 17, 40), TransferComfort.Risky)
        assertEquals(listOf(relaxed), run(listOf(tight, relaxed)))
        // At the same level the minute in doubt still counts: both stay.
        val same = level(once("s", 7, 17, 40), TransferComfort.VeryRisky)
        assertEquals(listOf(tight, same), run(listOf(tight, same)))
    }

    @Test
    fun aDirectJourneyAlwaysStays() {
        val direct = level(Journey(listOf(ride("D", a, end, 5, 90))), TransferComfort.Relaxed)
        val fast = level(once("f", 5, 15, 30), TransferComfort.Relaxed)
        assertEquals(listOf(direct, fast), run(listOf(direct, fast)))
    }

    @Test
    fun fewerChangesAreWorthSomeMinutes() {
        // Urban: 20 minutes with three changes, 25 minutes with one (two fewer): it stays.
        val three = level(Journey(listOf(ride("A1", a, b, 0, 4), ride("A2", b, c, 5, 9), ride("A3", c, d, 10, 14), ride("A4", d, end, 15, 20))))
        val one = level(Journey(listOf(ride("B1", a, e, 0, 12), ride("B2", e, end, 14, 25))))
        assertEquals(listOf(three, one), run(listOf(three, one)))
        // Long distance: 3 h with two changes, 3 h 25 with one: it stays (15 % of 3 h is 27 minutes).
        val icTwo = level(Journey(listOf(ride("C1", a, b, 0, 60), ride("C2", b, c, 65, 120), ride("C3", c, end, 125, 180))))
        val iceOne = level(Journey(listOf(ride("E1", a, c, 0, 120), ride("E2", c, end, 130, 205))))
        assertEquals(listOf(icTwo, iceOne), run(listOf(icTwo, iceOne)))
        // 30 minutes with two changes, 60 with one: it goes.
        val quick = level(Journey(listOf(ride("F1", a, b, 0, 10), ride("F2", b, c, 12, 20), ride("F3", c, end, 22, 30))))
        val slowOne = level(Journey(listOf(ride("G1", a, e, 0, 40), ride("G2", e, end, 45, 60))))
        assertEquals(listOf(quick), run(listOf(quick, slowOne)))
    }

    @Test
    fun twinsInTimeOnOtherLinesBothStayOnTheSameLinesTheFirst() {
        val one = level(once("1", 5, 15, 40))
        val other = level(once("2", 5, 15, 40))
        assertEquals(listOf(one, other), run(listOf(one, other)))
        val twin = level(Journey(one.legs.map { it.copy(tripId = it.tripId + "x", departurePlatform = "2") }))
        levels[twin.id] = TransferComfort.Normal
        assertEquals(1, run(listOf(one, twin)).size)
    }

    @Test
    fun keptOnesStay() {
        val fast = level(once("f", 5, 15, 30))
        val slow = level(once("s", 5, 15, 45))
        assertEquals(listOf(fast, slow), run(listOf(fast, slow), keep = setOf(slow.id)))
        val keptId = slow.copy(keptId = KeptJourneyId("kept", "rides"))
        levels[keptId.id] = TransferComfort.Normal
        assertEquals(listOf(fast, keptId), run(listOf(fast, keptId)))
    }

    @Test
    fun realtimeJitterDoesNotMakeAColumnComeAndGo() {
        // The other one leaves a minute later and gets there at 14:40; ours arrives as the live times say.
        val other = level(once("o", 6, 16, 40))
        // The timetable stays (14:40, so the id stays); only the live arrival moves.
        fun ours(arrives: Long, seconds: Long = 0) = level(Journey(listOf(ride("Ax", a, b, 5, 15), ride("Bx", b, end, 20, 40).copy(arrival = at(arrives, seconds), realtime = false))))
        var hidden = emptySet<String>()
        val shownSeq = ArrayList<Boolean>()
        // 14:42, 14:40:30, 14:39:30 (hidden: not a minute better), 14:39 (back), 14:39:30 (stays), 14:39:50 (stays).
        for ((minute, seconds) in listOf(42L to 0L, 40L to 30L, 39L to 30L, 39L to 0L, 39L to 30L, 39L to 50L)) {
            val journey = ours(minute, seconds)
            val result = run(listOf(journey, other), hiddenBefore = hidden)
            val shown = journey in result
            shownSeq += shown
            hidden = if (shown) emptySet() else setOf(journey.id)
        }
        assertEquals(listOf(false, false, false, true, true, true), shownSeq)
    }

    @Test
    fun aBikeJourneyOnlyHidesBikeJourneys() {
        val bike = level(Journey(listOf(ride("A", a, b, 5, 15, cycling = true), ride("B", b, end, 20, 30))))
        val slow = level(once("s", 5, 15, 45))
        assertEquals(listOf(bike, slow), run(listOf(bike, slow)))
    }

    @Test
    fun theWatchGetsTheSameRule() {
        val fast = once("f", 5, 15, 30)
        val slow = once("s", 5, 15, 45)
        val missed = Journey(listOf(ride("Am", a, b, 3, 15, live = true), ride("Bm", b, end, 12, 20, live = true)))
        val shown = watchJourneys(listOf(slow, missed, fast), TransferComfort.VeryRisky, 5)
        assertTrue(fast in shown)
        assertFalse(slow in shown)
        assertFalse(missed in shown)
        // None left that can be done: those that cannot are sent, the watch shows them as they are.
        assertEquals(listOf(missed), watchJourneys(listOf(missed), TransferComfort.VeryRisky, 5))
    }
}
