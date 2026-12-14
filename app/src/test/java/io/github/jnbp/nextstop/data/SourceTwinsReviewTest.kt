package io.github.jnbp.nextstop.data

import io.github.jnbp.nextstop.ui.journeySelection
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv127, review of rv123 (see SourceTwinsTest): rides that look alike at the same minute but are
 * not one ride stay apart; twins keep the copy that runs; the cost of comparing many journeys.
 * Public main stations and made-up ones; times and lines made up.
 */
class SourceTwinsReviewTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-12-11T$clock:00+01:00")

    private val hbf = Stop("900003201", "S+U Berlin Hauptbahnhof", 52.525589, 13.369548, null)
    private val hbfDeep = Stop("tr:de-DELFI_de:11000:900003201:3:52", "Berlin Hbf (tief)", 52.52492, 13.36932, null)
    private val ostkreuz = Stop("900120003", "S Ostkreuz Bhf (Berlin)", 52.503, 13.469, null)
    private val westkreuz = Stop("900024101", "S Westkreuz (Berlin)", 52.501, 13.283, null)
    private val alexS = Stop("900100003", "S+U Alexanderplatz Bhf (Berlin)", 52.521, 13.411, null)
    private val alexU = Stop("900100703", "U Alexanderplatz (Berlin) [U2]", 52.5216, 13.4129, null)
    private val potsdamHbf = Stop("900230999", "S Potsdam Hauptbahnhof", 52.3917, 13.0669, null)
    private val frankfurtOder = Stop("tr:de-DELFI_de:12053:900360000", "Frankfurt (Oder), Bahnhof", 52.3365, 14.5462, null)
    private val markt1 = Stop("tr:de-DELFI_de:A:1", "Markt", 51.0, 12.0, null)
    private val bahnhof1 = Stop("tr:de-DELFI_de:A:2", "Bahnhof", 51.01, 12.0, null)
    private val markt2 = Stop("tr:de-DELFI_de:B:1", "Markt", 53.0, 10.0, null)
    private val bahnhof2 = Stop("tr:de-DELFI_de:B:2", "Bahnhof", 53.01, 10.0, null)
    private val markt3 = Stop("tr:de-DELFI_de:C:1", "Marktplatz Nord", 53.0, 10.0, null)
    private val bahnhof3 = Stop("tr:de-DELFI_de:C:2", "Bahnhofsvorplatz Nord", 53.01, 10.0, null)

    private fun ride(
        line: String,
        product: String,
        from: Stop,
        to: Stop,
        leaves: String,
        arrives: String,
        trip: String?,
        live: Boolean = false,
        cancelled: Boolean = false,
    ) = Leg(
        line, product, false, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, to.name, cancelled, realtime = live, fromPlace = from, toPlace = to, tripId = trip,
    )

    private val hafasTrip = "1|1234|5|86|11122026"
    private val delfiTrip = "tr:20261211_10:00_de-DELFI_3500000001"
    private val vbbFeedTrip = "tr:20261211_10:00_de-VBB_300000001"

    @Test
    fun twoRegionalTrainsOfOneKindAtTheSameMinuteOnOtherRoutesStayApart() {
        // RE 1 and RE 7 (two corridors) at the very same minutes from and to the same stations.
        val re1 = ride("RE 1", "regional", hbf, frankfurtOder, "10:00", "11:05", hafasTrip)
        val re7 = ride("RE 7", "regional", hbf, frankfurtOder, "10:00", "11:05", delfiTrip)
        assertFalse(sameRideAcrossSources(re1, re7))
        // Two train numbers from the one source: two trains.
        assertFalse(sameRideAcrossSources(re1.copy(line = "RE 3101"), re7.copy(line = "RE 3701", tripId = "1|9999|5|86|11122026")))
        // A line and a train number from two sources: taken as one train (the known limit of the rule:
        // two trains of one kind from and to the same stations at the same two minutes).
        assertTrue(sameRideAcrossSources(re1, re7.copy(line = "RE 3701")))
        // One source without a handle: never by numbers.
        assertFalse(sameRideAcrossSources(re1.copy(tripId = null), re7.copy(line = "RE 3701")))
    }

    @Test
    fun otherKindsOfTrainAtTheSameMinuteStayApart() {
        val fex = ride("FEX 605", "regional", hbf, potsdamHbf, "10:00", "10:30", hafasTrip)
        assertFalse(sameRideAcrossSources(fex, ride("RE 1", "regional", hbf, potsdamHbf, "10:00", "10:30", delfiTrip)))
        assertFalse(sameRideAcrossSources(fex, ride("RE 21889", "regional", hbf, potsdamHbf, "10:00", "10:30", delfiTrip)))
        val ice = ride("ICE 1000", "express", hbf, frankfurtOder, "10:00", "11:05", hafasTrip)
        assertFalse(sameRideAcrossSources(ice, ride("IC 2000", "express", hbf, frankfurtOder, "10:00", "11:05", delfiTrip)))
        assertFalse(sameRideAcrossSources(ice, ride("IC 1000", "express", hbf, frankfurtOder, "10:00", "11:05", delfiTrip)))
    }

    @Test
    fun aTrainIsNeverItsReplacementBus() {
        val re1 = ride("RE 1", "regional", hbf, potsdamHbf, "10:00", "10:30", hafasTrip)
        assertFalse(sameRideAcrossSources(re1, ride("RE 1", "bus", hbf, potsdamHbf, "10:00", "10:30", delfiTrip)))
        assertFalse(sameRideAcrossSources(re1, ride("RE 1 Ersatz", "regional", hbf, potsdamHbf, "10:00", "10:30", delfiTrip)))
        assertFalse(sameRideAcrossSources(re1, ride("SEV RE1", "bus", hbf, potsdamHbf, "10:00", "10:30", delfiTrip)))
    }

    @Test
    fun theRingBothWaysAndSBahnBesideUBahnStayApart() {
        // S41 and S42 between the same two stations at the same minutes (half the ring each way).
        val s41 = ride("S41", "suburban", ostkreuz, westkreuz, "10:00", "10:30", hafasTrip)
        assertFalse(sameRideAcrossSources(s41, ride("S42", "suburban", ostkreuz, westkreuz, "10:00", "10:30", vbbFeedTrip)))
        // Same line name, same minutes, at an S-Bahn and a U-Bahn station of one place: other kinds of transport.
        val s = ride("S5", "suburban", alexS, ostkreuz, "10:00", "10:09", hafasTrip)
        val u = ride("S5", "subway", alexU, ostkreuz, "10:00", "10:09", vbbFeedTrip)
        assertFalse(sameRideAcrossSources(s, u))
        assertFalse(sameRideAcrossSources(ride("U5", "subway", alexU, ostkreuz, "10:00", "10:09", hafasTrip), ride("S5", "subway", alexU, ostkreuz, "10:00", "10:09", vbbFeedTrip)))
    }

    @Test
    fun oneStationOnTwoLevelsIsOneStationTwoTownsAreNot() {
        // The deep and the high level of a main station, a hundred metres apart: one ride.
        val a = ride("RE 2", "regional", hbf, potsdamHbf, "10:00", "10:30", hafasTrip)
        val b = ride("RE 2", "regional", hbfDeep, potsdamHbf, "10:00", "10:30", delfiTrip)
        assertTrue(sameRideAcrossSources(a, b))
        // Bus 100 in two towns at the same minutes, stops with other names far apart: two buses.
        val town1 = ride("100", "bus", markt1, bahnhof1, "10:00", "10:05", "tr:20261211_10:00_de-DELFI_1")
        val town2 = ride("100", "bus", markt3, bahnhof3, "10:00", "10:05", "tr:20261211_10:00_de-DELFI_2")
        assertFalse(sameRideAcrossSources(town1, town2))
        // The same stop names in two towns are taken as one station (sameStation by name): the journeys
        // of one search that start at one place never board them both at one minute.
        assertTrue(sameRideAcrossSources(town1, ride("100", "bus", markt2, bahnhof2, "10:00", "10:05", "tr:20261211_10:00_de-DELFI_2")))
    }

    @Test
    fun aSplittingTrainBoardedAndLeftAtTheSameStationsIsOneRide() {
        // Two portions of one train (two numbers in one source) are kept apart; the user rides the same.
        val front = ride("RE 3305", "regional", hbf, potsdamHbf, "10:00", "10:30", "1|111|5|86|11122026")
        val rear = ride("RE 3355", "regional", hbf, potsdamHbf, "10:00", "10:30", "1|222|5|86|11122026")
        assertFalse(sameRideAcrossSources(front, rear))
        assertTrue(sameRideAcrossSources(front, rear.copy(tripId = delfiTrip)))
    }

    private fun journey(vararg rides: Leg) = Journey(rides.toList())

    @Test
    fun theCopyThatRunsStaysEvenWhenTheCancelledOneWasShownBefore() {
        val runs = journey(ride("FEX 605", "regional", hbf, potsdamHbf, "10:00", "10:30", hafasTrip, live = true))
        val cancelled = journey(ride("FEX 21889", "regional", hbf, potsdamHbf, "10:00", "10:30", delfiTrip, live = true, cancelled = true))
        assertTrue(sameRidesAcrossSources(runs, cancelled))
        assertEquals(runs.id, withoutDuplicateRides(listOf(cancelled, runs), prefer = setOf(cancelled.id)).single().id)
        assertEquals(runs.id, withoutDuplicateRides(listOf(runs, cancelled), prefer = setOf(cancelled.id)).single().id)
    }

    @Test
    fun aLiveCancellationIsNotHiddenByATimetableCopy() {
        // One source knows the train is cancelled (live), the other only has the timetable: the
        // cancellation must stay visible, not the copy that only seems to run.
        val timetable = journey(ride("FEX 605", "regional", hbf, potsdamHbf, "10:00", "10:30", hafasTrip, live = false))
        val cancelled = journey(ride("FEX 21889", "regional", hbf, potsdamHbf, "10:00", "10:30", delfiTrip, live = true, cancelled = true))
        assertEquals(cancelled.id, withoutDuplicateRides(listOf(timetable, cancelled)).single().id)
        assertEquals(cancelled.id, withoutDuplicateRides(listOf(cancelled, timetable), prefer = setOf(timetable.id)).single().id)
        // The chart offers no column that rides it (a cancelled journey shows only with the setting).
        assertTrue(journeySelection(listOf(timetable, cancelled), TransferComfort.Normal).shown.orEmpty().none { it.id == timetable.id })
        // The user's swap still stays.
        assertEquals(timetable.id, withoutDuplicateRides(listOf(cancelled, timetable.copy(userSwap = true))).single().id)
        // Both copies live and one runs: the one that runs, as for copies under one name (bestFirst).
        val live = journey(ride("FEX 605", "regional", hbf, potsdamHbf, "10:00", "10:30", hafasTrip, live = true))
        assertEquals(live.id, withoutDuplicateRides(listOf(cancelled, live)).single().id)
    }

    @Test
    fun threeHundredJourneysAreComparedQuickly() {
        // The worst case: all of them in one bucket (one minute to leave, one to arrive, two rides).
        val many = (0 until 300).map { i ->
            journey(
                ride("RE ${1000 + i}", "regional", hbf, ostkreuz, "10:00", "10:20", "1|$i|5|86|11122026"),
                ride("S${i % 50}", "suburban", ostkreuz, westkreuz, "10:25", "10:55", "tr:20261211_10:00_de-VBB_$i"),
            )
        }
        withoutDuplicateRides(many)
        val started = System.nanoTime()
        repeat(5) { assertEquals(300, withoutDuplicateRides(many).size) }
        val millis = (System.nanoTime() - started) / 5 / 1_000_000
        println("SourceTwinsReviewTest: withoutDuplicateRides of 300 journeys in one bucket: $millis ms")
        assertTrue("$millis ms", millis < 500)
        // And the whole selection of a wide search: 300 journeys every minute.
        val wide = (0 until 300).map { i ->
            val leaves = at("08:00").plusMinutes(i.toLong())
            Journey(listOf(Leg("RE ${i % 7}", "regional", false, hbf.name, potsdamHbf.name, leaves, leaves, leaves.plusMinutes(30), leaves.plusMinutes(30), null, null, null, false, fromPlace = hbf, toPlace = potsdamHbf, tripId = "1|w$i|5|86|11122026")))
        }
        val t0 = System.nanoTime()
        journeySelection(wide, TransferComfort.Normal)
        println("SourceTwinsReviewTest: journeySelection of 300 journeys: ${(System.nanoTime() - t0) / 1_000_000} ms")
    }

    private val stopA = Stop("tr:de-DELFI_de:X:1", "Beispielstraße", 52.40, 13.50, null)
    private val stopB = Stop("tr:de-DELFI_de:X:2", "Musterweg", 52.401, 13.502, null)
    private val home = Stop("", "Start", 52.399, 13.501, null)

    private fun walkLeg(from: Stop, to: Stop, leaves: String, arrives: String) = Leg(
        null, "", true, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = from, toPlace = to,
    )

    // A short first bus to the same train: [busLeaves] from [stop], the train at 13:16.
    private fun viaBus(line: String, stop: Stop, door: String, busLeaves: String, busArrives: String) = Journey(
        listOf(
            walkLeg(home, stop, door, busLeaves),
            ride(line, "bus", stop, hbf, busLeaves, busArrives, "tr:20261211_13:00_de-DELFI_$line", live = true),
            walkLeg(hbf, hbf, busArrives, busArrives),
            ride("RE 1", "regional", hbf, frankfurtOder, "13:16", "14:20", "tr:20261211_13:16_de-DELFI_77", live = true),
        ),
    )

    // r50: a selected (followed, open) column must not vanish; rv123 counted it into the column of
    // another first bus to the same train.
    @Test
    fun aSelectedVariantWithAnotherFirstBusDoesNotVanish() {
        val relaxed = viaBus("741", stopA, "12:57", "13:00", "13:05")
        val tight = viaBus("738", stopB, "12:58", "13:02", "13:13")
        assertEquals(startFeederKey(relaxed), startFeederKey(tight))
        val level = TransferComfort.VeryRisky
        val plain = journeySelection(listOf(relaxed, tight), level).shown.orEmpty()
        for (selected in listOf(relaxed, tight)) {
            val shown = journeySelection(listOf(relaxed, tight), level, keep = setOf(selected.id)).shown.orEmpty()
            assertTrue(selected.rides.first().line!!, shown.any { it.id == selected.id })
            // The column shown without the selection stays as it was.
            assertTrue(shown.any { it.id == plain.single().id })
        }
        assertEquals(listOf(relaxed.id), plain.map { it.id })
    }

    @Test
    fun aColumnOnScreenIsNotSwappedForAnotherFirstBus() {
        // Two first buses a minute apart to the same train, both relaxed: the later one stands for both.
        val earlier = viaBus("741", stopA, "12:56", "12:59", "13:04")
        val later = viaBus("738", stopB, "12:57", "13:00", "13:05")
        val level = TransferComfort.VeryRisky
        // Without a screen before: the earlier one is clearly worse (leaves earlier for the same arrival).
        assertEquals(listOf(later.id), journeySelection(listOf(earlier, later), level).shown.orEmpty().map { it.id })
        // The earlier one was on screen (shown before, held): the later one comes in a refresh.
        val onScreen = setOf(earlier.id)
        val next = journeySelection(listOf(earlier, later), level, sticky = onScreen, hold = onScreen).shown.orEmpty()
        assertTrue(next.any { it.id == earlier.id })
    }
}
