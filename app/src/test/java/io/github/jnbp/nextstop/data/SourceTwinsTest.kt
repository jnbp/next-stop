package io.github.jnbp.nextstop.data

import io.github.jnbp.nextstop.ui.journeySelection
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv123: one ride found by two sources under two names (see sameRideAcrossSources), and
 * variants that only differ in a short first bus or tram (see startFeederKey). Times, lines,
 * trip handles and stations as in two captures of the wide selection check of 11 Dec 2026
 * (public stations only): the airport express to BER as "FEX 605" of the VBB and "FEX 021889"
 * of DELFI (a journey to Dresden), and a journey from the airport whose first bus the provider
 * named 741 in one answer and 738 in the next.
 */
class SourceTwinsTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-12-11T$clock:00+01:00")

    private val gesundbrunnen = Stop("900007102", "S+U Gesundbrunnen Bhf (Berlin)", 52.548638, 13.388372, null)
    private val gesundbrunnenFeed = Stop("tr:de-VBB_de:11000:900007102:1:50", "S+U Gesundbrunnen Bhf (Berlin)", 52.549316, 13.389883, null)
    private val potsdamerPlatz = Stop("900100020", "S+U Potsdamer Platz Bhf (Berlin)", 52.509355, 13.376551, null)
    private val potsdamerPlatzFeed = Stop("tr:de-VBB_de:11000:900100020:1:50", "S+U Potsdamer Platz Bhf (Berlin)", 52.50922, 13.375728, null)
    private val ber = Stop("900260009", "Flughafen BER", 52.36461, 13.50987, null)
    private val berFeed = Stop("tr:de-DELFI_de:12061:900260009", "Flughafen BER", 52.364803, 13.51195, null)
    private val berBus = Stop("tr:de-DELFI_de:12061:900260009::5", "Flughafen BER", 52.365498, 13.50924, null)
    private val kienberger = Stop("tr:de-DELFI_de:12061:900260552::1", "Schönefeld (bei Berlin), Kienberger Allee", 52.376015, 13.543817, null)
    private val dresden = Stop("tr:de-DELFI_de:14612:28:11:Gleis1", "Dresden Hauptbahnhof", 51.039876, 13.731396, null)
    private val hauptbahnhof = Stop("tr:de-DELFI_de:11000:900003200", "S+U Berlin Hauptbahnhof", 52.525593, 13.369545, null)
    private val spandau = Stop("tr:de-DELFI_de:11000:900029101", "S Spandau Bhf (Berlin)", 52.53465, 13.196898, null)

    private fun ride(
        line: String,
        product: String,
        from: Stop,
        to: Stop,
        leaves: String,
        arrives: String,
        trip: String?,
        live: Boolean = false,
        planLeaves: String = leaves,
        planArrives: String = arrives,
    ) = Leg(
        line, product, false, from.name, to.name, at(leaves), at(planLeaves), at(arrives), at(planArrives),
        null, null, to.name, false, realtime = live, fromPlace = from, toPlace = to, tripId = trip,
    )

    private fun walk(from: Stop, to: Stop, leaves: String, arrives: String) = Leg(
        null, "", true, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = from, toPlace = to,
    )

    private val ic = ride("IC 2179", "express", berFeed, dresden, "14:55", "16:28", "tr:20261211_11:26_de-DELFI_3509097282", live = true)

    // The journey the app put together from the VBB's head (S1, FEX 605) and the tail with the IC.
    private val vbb = Journey(
        listOf(
            walk(gesundbrunnen, gesundbrunnen, "14:04", "14:07"),
            ride("S1", "suburban", gesundbrunnen, potsdamerPlatz, "14:07", "14:19", "1|25|22|86|11122026"),
            walk(potsdamerPlatz, potsdamerPlatz, "14:19", "14:19"),
            ride("FEX 605", "regional", potsdamerPlatz, ber, "14:23", "14:43", "1|103521|2|86|11122026"),
            walk(ber, berFeed, "14:43", "14:47"),
            ic,
        ),
    )

    // The same journey from Transitous: S1 and the express under DELFI's train number, live.
    private val transitous = Journey(
        listOf(
            ride("S1", "suburban", gesundbrunnenFeed, potsdamerPlatzFeed, "14:07", "14:19", "tr:20261211_13:31_de-VBB_308656469", live = true),
            walk(potsdamerPlatzFeed, potsdamerPlatzFeed, "14:19", "14:23"),
            ride("FEX 021889", "regional", potsdamerPlatzFeed, berFeed, "14:23", "14:43", "tr:20261211_14:19_de-DELFI_3509578594", live = true),
            walk(berFeed, berFeed, "14:43", "14:48"),
            ic,
        ),
    )

    @Test
    fun theAirportExpressUnderTwoNamesIsOneRide() {
        assertTrue(sameRideAcrossSources(vbb.rides[1], transitous.rides[1]))
        assertTrue(sameRideAcrossSources(vbb.rides[0], transitous.rides[0]))
        assertTrue(sameRidesAcrossSources(vbb, transitous))
        val kept = withoutDuplicateRides(listOf(vbb, transitous))
        // One column; the copy with live times stays.
        assertEquals(1, kept.size)
        assertEquals("FEX 021889", kept[0].rides[1].line)
        assertEquals(1, withoutDuplicateRides(listOf(transitous, vbb)).size)
    }

    @Test
    fun theCopyKeptTakesTheHintsOnlyItsTwinHas() {
        val hint = RideFeature.values().first()
        val withHints = vbb.copy(
            legs = vbb.legs.map { leg -> if (leg.line == "FEX 605") leg.copy(features = setOf(hint), departurePlatform = "1", plannedDeparturePlatform = "1") else leg },
        )
        val kept = withoutDuplicateRides(listOf(withHints, transitous)).single()
        val fex = kept.rides[1]
        assertEquals("FEX 021889", fex.line)
        assertTrue(fex.realtime)
        assertEquals(setOf(hint), fex.features)
        // Not the platforms: the copy kept is rated as its source sent it.
        assertEquals(null, fex.departurePlatform)
        // The hints are no part of what the rating reads: the copy keeps the ratings of the original.
        assertEquals(ratingKeyOf(transitous.legs), ratingKeyOf(kept.legs))
    }

    @Test
    fun theCopyKeptTakesTheNoticesOnlyItsTwinHas() {
        // rv130: the VBB's notice on the express; Transitous's live copy stays and must not lose it (the sign was gone).
        val notice = Warning("Bauarbeiten", "Zwischen Potsdamer Platz und Flughafen BER fahren die Züge mit geänderten Zeiten.")
        val withNotice = vbb.copy(legs = vbb.legs.map { leg -> if (leg.line == "FEX 605") leg.copy(warnings = listOf(notice)) else leg })
        val kept = withoutDuplicateRides(listOf(withNotice, transitous)).single()
        assertEquals("FEX 021889", kept.rides[1].line)
        assertEquals(listOf(notice), kept.rides[1].warnings)
        assertEquals(listOf(notice), alertingWarnings(kept.warnings, stepFree = false, acknowledged = { false }))
        // The same notice on both copies is said once.
        val both = transitous.copy(legs = transitous.legs.map { leg -> if (leg.line == "FEX 021889") leg.copy(warnings = listOf(notice.copy(id = "tr-1"))) else leg })
        assertEquals(1, withoutDuplicateRides(listOf(withNotice, both)).single().rides[1].warnings.size)
        // The hints and notices are no part of what the rating reads.
        assertEquals(ratingKeyOf(transitous.legs), ratingKeyOf(kept.legs))
    }

    @Test
    fun theChartShowsTheTwinsAsOneColumn() {
        val shown = journeySelection(listOf(vbb, transitous), TransferComfort.Normal).shown.orEmpty()
        assertEquals(1, shown.size)
    }

    @Test
    fun otherLinesOrOtherMinutesStayApart() {
        val fex = transitous.rides[1]
        val hafas = vbb.rides[1]
        // Another planned minute: another run.
        assertFalse(sameRideAcrossSources(hafas, fex.copy(plannedDeparture = at("14:53"), departure = at("14:53"), plannedArrival = at("15:13"), arrival = at("15:13"))))
        // Another station at either end.
        assertFalse(sameRideAcrossSources(hafas, fex.copy(to = "S+U Berlin Hauptbahnhof", toPlace = hauptbahnhof)))
        // A bus at the same minutes (a replacement bus "FEX"): never the train.
        assertFalse(sameRideAcrossSources(hafas, fex.copy(product = "bus", line = "FEX")))
        // Another kind of train with the number.
        assertFalse(sameRideAcrossSources(hafas, fex.copy(line = "RE 021889")))
        // Two regional lines at the same minute: RE 1 and RE 7 are two trains, whatever the source.
        val re1 = hafas.copy(line = "RE 1")
        assertFalse(sameRideAcrossSources(re1, fex.copy(line = "RE 7")))
        assertTrue(sameRideAcrossSources(re1, fex.copy(line = "RE1")))
        // Two numbers of one kind from one source are two trains.
        assertFalse(sameRideAcrossSources(hafas, hafas.copy(line = "FEX 21889", tripId = "1|103599|2|86|11122026")))
        // Buses with other line numbers are other buses, even at the same minutes from two sources.
        val bus741 = ride("741", "bus", kienberger, berBus, "13:05", "13:10", "1|5000|1|86|11122026")
        val bus738 = ride("738", "bus", kienberger, berBus, "13:05", "13:10", "tr:20261211_13:02_de-DELFI_3510099999")
        assertFalse(sameRideAcrossSources(bus741, bus738))
        val twoJourneys = listOf(
            vbb,
            transitous.copy(legs = transitous.legs.map { if (it.line == "FEX 021889") it.copy(line = "RE 7") else it }),
        )
        assertEquals(2, withoutDuplicateRides(twoJourneys).size)
    }

    @Test
    fun aHeldCopyFromAnotherSourceDoesNotComeBackBesideItsTwin() {
        // The capture to Prague: the railjet as the Austrian feed has it (on screen, held) and as
        // DELFI has it, two minutes later from the door; the same metro after it.
        val hauptbahnhofVbb = Stop("tr:de-VBB_de:11000:900003200:1:50", "S+U Berlin Hauptbahnhof", 52.52496, 13.368911, null)
        val holesovice = Stop("tr:de-DELFI_000005400201", "Praha-Holesovice", 50.110214, 14.440013, null)
        val metro = Stop("tr:cz-PID_U115Z101P", "Nádraží Holešovice", 50.1094, 14.4399, null)
        val hlavni = Stop("tr:cz-PID_U142Z101P", "Hlavní nádraží", 50.0831, 14.4353, null)
        fun copy(door: String, trip: String) = Journey(
            listOf(
                walk(hauptbahnhofVbb, hauptbahnhof, door, "15:28"),
                ride("RJ 177", "express", hauptbahnhof, holesovice, "15:28", "19:15", trip),
                walk(holesovice, metro, "19:28", "19:35"),
                ride("C", "subway", metro, hlavni, "19:35", "19:40", "tr:20261211_19:24_cz-PID_993_167_251209"),
            ),
        )
        val austrian = copy("15:25", "tr:20261211_13:17_at-Railway-Current-Reference-Data-2026_38")
        val german = copy("15:27", "tr:20261211_13:17_de-DELFI_3509102487")
        assertTrue(sameRidesAcrossSources(austrian, german))
        val shown = journeySelection(listOf(austrian, german), TransferComfort.VeryRisky, hold = setOf(austrian.id, german.id)).shown.orEmpty()
        assertEquals(1, shown.size)
    }

    // The bus from Kienberger Allee to the airport, then the express and the RB10 to Spandau.
    private fun fromTheAirport(bus: String, trip: String, busLeaves: String = "13:05", busArrives: String = "13:10", walkToBus: String = "12:53") = Journey(
        listOf(
            walk(ber, kienberger, walkToBus, busLeaves),
            ride(bus, "bus", kienberger, berBus, busLeaves, busArrives, trip, live = true),
            walk(berBus, berFeed, busArrives, "13:15"),
            ride("FEX 021878", "regional", berFeed, hauptbahnhof, "13:16", "13:39", "tr:20261211_13:16_de-DELFI_3505978848", live = true),
            walk(hauptbahnhof, hauptbahnhof, "13:39", "13:44"),
            ride("RB10", "regional", hauptbahnhof, spandau, "13:48", "13:59", "tr:20261211_13:38_de-DELFI_3505945195", live = true),
        ),
    )

    @Test
    fun oneBusTripUnderTwoLineNamesIsOneRide() {
        // The capture: the very same trip handle, once named 741 and once 738.
        val a = fromTheAirport("741", "tr:20261211_13:02_de-DELFI_3510042466")
        val b = fromTheAirport("738", "tr:20261211_13:02_de-DELFI_3510042466")
        assertTrue(sameRidesAcrossSources(a, b))
        assertEquals(1, withoutDuplicateRides(listOf(a, b)).size)
        assertEquals(1, journeySelection(listOf(a, b), TransferComfort.Normal).shown.orEmpty().size)
        // The copy shown the time before stays, whatever the provider calls the bus now (no swap of labels).
        assertEquals(b.id, withoutDuplicateRides(listOf(a, b), prefer = setOf(b.id)).single().id)
        assertEquals(a.id, withoutDuplicateRides(listOf(b, a), prefer = setOf(a.id)).single().id)
        assertEquals(listOf(b.id), journeySelection(listOf(a, b), TransferComfort.Normal, sticky = setOf(b.id)).shown.orEmpty().map { it.id })
    }

    @Test
    fun anotherShortFirstBusToTheSameTrainsIsAnAlternative() {
        val a = fromTheAirport("741", "741-trip")
        val b = fromTheAirport("738", "738-trip")
        assertFalse(sameRidesAcrossSources(a, b))
        assertEquals(startFeederKey(a), startFeederKey(b))
        val grouped = groupFeederAlternatives(listOf(a, b))
        assertEquals(1, grouped.size)
        assertEquals(1, grouped[0].groupedAlternatives)
        val shown = journeySelection(listOf(a, b), TransferComfort.Normal).shown.orEmpty()
        assertEquals(1, shown.size)
        assertEquals(1, shown[0].groupedAlternatives)
    }

    @Test
    fun aFirstBusThatMakesTheTravellerLeaveEarlierForNothingStillGoes() {
        // As before rv123: the variant that sets off a minute earlier for the same arrival is clearly
        // worse and goes (withoutClearlyWorse), it is no alternative of the later one.
        val later = fromTheAirport("741", "741-trip")
        val earlier = fromTheAirport("738", "738-trip", walkToBus = "12:52")
        val shown = journeySelection(listOf(earlier, later), TransferComfort.Normal).shown.orEmpty()
        assertEquals(listOf(later.id), shown.map { it.id })
        assertEquals(0, shown[0].groupedAlternatives)
        // Grouped on their own, the one that sets off later stands for both.
        assertEquals(later.id, groupFeederAlternatives(listOf(earlier, later)).single().id)
    }

    @Test
    fun aFirstBusThatSetsOffAtAnotherTimeOrToOtherTrainsStaysAColumn() {
        val a = fromTheAirport("741", "741-trip")
        // Ten minutes earlier from the door: a choice of its own.
        val early = fromTheAirport("738", "738-trip", busLeaves = "12:55", busArrives = "13:00", walkToBus = "12:43")
        assertEquals(2, groupFeederAlternatives(listOf(a, early)).size)
        // A long first ride is no feeder.
        val long = fromTheAirport("738", "738-trip", busLeaves = "12:50", busArrives = "13:10", walkToBus = "12:38").let { j ->
            j.copy(legs = listOf(walk(ber, kienberger, "12:53", "12:53")) + j.legs.drop(1))
        }
        assertEquals(null, startFeederKey(long))
        // Other trains after the bus.
        val otherRb = fromTheAirport("738", "738-trip").let { j ->
            j.copy(legs = j.legs.dropLast(1) + j.legs.last().copy(line = "RB14", tripId = "rb14-trip"))
        }
        assertEquals(2, groupFeederAlternatives(listOf(a, otherRb)).size)
        // A train as the first ride is no feeder.
        val byTrain = fromTheAirport("S9", "s9-trip").let { j -> j.copy(legs = j.legs.map { if (it.line == "S9") it.copy(product = "suburban") else it }) }
        assertEquals(null, startFeederKey(byTrain))
    }
}
