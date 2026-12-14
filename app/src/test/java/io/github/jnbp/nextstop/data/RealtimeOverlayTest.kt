package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Realtime overlays (0.3): a ride of Transitous takes the live times of the freshest plausible
 * source; one source per ride; cancellations only from a source authoritative for the trip.
 * Places: Potsdam (VBB area), Karlsruhe, Munich - none near anyone's home.
 */
class RealtimeOverlayTest {
    private fun at(time: String): OffsetDateTime = OffsetDateTime.parse("2026-11-20T$time:00+01:00")
    private val now = at("10:00").toInstant().toEpochMilli()

    private val potsdam = Stop("tr:de-VBB_de:12054:900230999::3", "S Potsdam Hauptbahnhof", 52.3914, 13.0670, null)
    private val babelsberg = Stop("tr:de-VBB_de:12054:900230003::1", "S Babelsberg", 52.3916, 13.0928, null)
    private val griebnitzsee = Stop("tr:de-VBB_de:12054:900230005::2", "S Griebnitzsee", 52.3943, 13.1271, null)
    private val trip = "tr:20261120_10:05_de-VBB_17001234"

    private fun ride(delayMinutes: Long? = 2) = Leg(
        line = "S7", product = "suburban", walking = false, from = potsdam.name, to = griebnitzsee.name,
        departure = at("10:05").plusMinutes(delayMinutes ?: 0), plannedDeparture = at("10:05"),
        arrival = at("10:12").plusMinutes(delayMinutes ?: 0), plannedArrival = at("10:12"),
        departurePlatform = "3", arrivalPlatform = null, direction = "Ahrensfelde", cancelled = false, realtime = delayMinutes != null,
        fromPlace = potsdam, toPlace = griebnitzsee, tripId = trip,
        stopovers = listOf(
            Stopover(
                babelsberg.name, at("10:08").plusMinutes(delayMinutes ?: 0), at("10:08").plusMinutes(delayMinutes ?: 0), babelsberg,
                delaySeconds = delayMinutes?.let { (it * 60).toInt() }, plannedArrival = at("10:08"), plannedDeparture = at("10:08"),
            ),
        ),
    )

    private fun update(vararg stops: Pair<String, Int>, cancelled: Boolean = false) =
        RtTripUpdate("17001234", stops = stops.map { (id, delay) -> RtStopTime(stopId = id, arrivalDelay = delay, departureDelay = delay) }, cancelled = cancelled)

    @Test
    fun takesTransitousTripHandlesApart() {
        val parsed = transitousTrip(trip)!!
        assertEquals("de-VBB", parsed.tag)
        assertEquals("17001234", parsed.id)
        assertEquals("20261120", parsed.date)
        assertEquals("FR:ServiceJourney::SN9898FERRE_1", transitousTrip("tr:20261118_06:29_fr-horaires-sncf_FR:ServiceJourney::SN9898FERRE_1")!!.id)
        assertNull(transitousTrip("1|171|0|80|19112026"))
    }

    @Test
    fun stopKeysCompareStationsAcrossFeeds() {
        assertEquals("de:12054:900230999", overlayStopKey("tr:de-VBB_de:12054:900230999::3"))
        assertEquals("de:12054:900230999", overlayStopKey("de:12054:900230999:2:53"))
        assertEquals("000123", overlayStopKey("tr:de-VBN_000123"))
        assertNull(overlayStopKey(null))
    }

    @Test
    fun picksTheSourcesOfTheRegion() {
        val all: (OverlaySource) -> Boolean = { true }
        assertEquals(listOf(OverlaySource.VbbRt), overlaySourcesFor(trip, potsdam.position, all))
        val karlsruhe = 49.0094 to 8.4044
        assertEquals(listOf(OverlaySource.KvvSiri, OverlaySource.EfaKvv), overlaySourcesFor("tr:20261120_10:05_de-DELFI_1", karlsruhe, all))
        val munich = 48.1402 to 11.5600
        assertEquals(listOf(OverlaySource.EfaMvv), overlaySourcesFor("tr:20261120_10:05_de-DELFI_1", munich, all))
        // A ride of BVG (no prefix) stays as it is.
        assertTrue(overlaySourcesFor("1|123", munich, all).isEmpty())
        // Switched off: the next EFA server of the area stands in; none at all where none is on.
        assertEquals(listOf(OverlaySource.EfaBayern), overlaySourcesFor("tr:20261120_10:05_de-DELFI_1", munich) { it != OverlaySource.EfaMvv })
        assertTrue(overlaySourcesFor(trip, potsdam.position) { false }.isEmpty())
        assertEquals("MVV", overlayRegion(munich.first, munich.second))
    }

    @Test
    fun aTripUpdateGoesOnToLaterStops() {
        val live = tripUpdateRunLive(update("de:12054:900230999::1" to 240), overlayStopsOf(ride()), now)!!
        assertEquals(3, live.stops.size)
        assertEquals(at("10:09"), live.stops[0].departure)
        assertEquals(at("10:12"), live.stops[1].arrival)
        assertEquals(at("10:16"), live.stops[2].arrival)
    }

    @Test
    fun aStopWithoutDataEndsWhatGoesOn() {
        val update = RtTripUpdate(
            "x",
            stops = listOf(RtStopTime(stopId = "de:12054:900230999", departureDelay = 240), RtStopTime(stopId = "de:12054:900230003", noData = true)),
        )
        val live = tripUpdateRunLive(update, overlayStopsOf(ride()), now)!!
        assertEquals(1, live.stops.size)
    }

    @Test
    fun aStopIsFoundByItsPlannedTimeWhereIdsDiffer() {
        val planned = at("10:08").toEpochSecond()
        val update = RtTripUpdate("x", stops = listOf(RtStopTime(stopId = "other-id", arrivalTime = planned + 300, arrivalDelay = 300, departureTime = planned + 300, departureDelay = 300)))
        val live = tripUpdateRunLive(update, overlayStopsOf(ride()), now)!!
        assertEquals(at("10:13"), live.stops.first().arrival)
        assertEquals("S Babelsberg", live.stops.first().name)
    }

    @Test
    fun anUpdateOfOtherStopsSaysNothing() {
        assertNull(tripUpdateRunLive(update("elsewhere" to 60), overlayStopsOf(ride()), now))
    }

    @Test
    fun aFresherOverlayWinsForTheWholeRide() {
        val candidate = OverlayLive(OverlaySource.VbbRt, tripUpdateRunLive(update("de:12054:900230999" to 240), overlayStopsOf(ride()), now)!!, now - 10_000, true)
        val (shown, value) = ride().withFreshest(listOf(candidate), baseMillis = now - 60_000, previous = null, nowMillis = now)
        assertEquals("vbb-rt", value.source)
        assertEquals("vbb-rt", shown.liveSource)
        assertFalse(shown.hafasLive)
        assertEquals(at("10:09"), shown.departure)
        assertEquals(240, shown.stopovers.single().delaySeconds)
        assertEquals(at("10:16"), shown.arrival)
        assertEquals(at("10:05"), shown.plannedDeparture)
    }

    @Test
    fun anOlderOverlayLeavesTheProvidersTimes() {
        val candidate = OverlayLive(OverlaySource.VbbRt, tripUpdateRunLive(update("de:12054:900230999" to 240), overlayStopsOf(ride()), now)!!, now - 120_000, true)
        val leg = ride()
        val (shown, value) = leg.withFreshest(listOf(candidate), baseMillis = now - 60_000, previous = null, nowMillis = now)
        assertSame(leg, shown)
        assertEquals(TRANSITOUS_LIVE, value.source)
    }

    @Test
    fun aRideWithoutLiveTimesTakesAnyPlausibleOverlay() {
        val candidate = OverlayLive(OverlaySource.VbbRt, tripUpdateRunLive(update("de:12054:900230999" to 60), overlayStopsOf(ride(null)), now)!!, now - 300_000, true)
        val (shown, _) = ride(null).withFreshest(listOf(candidate), baseMillis = now, previous = null, nowMillis = now)
        assertTrue(shown.realtime)
        assertEquals(at("10:06"), shown.departure)
    }

    @Test
    fun onlyAnAuthoritativeSourceCancels() {
        val stops = overlayStopsOf(ride())
        val cancelledRun = tripUpdateRunLive(update(cancelled = true), stops, now)!!
        val (byFeed, _) = ride().withFreshest(listOf(OverlayLive(OverlaySource.VbbRt, cancelledRun, now, true)), now - 60_000, null, now)
        assertTrue(byFeed.cancelled)
        val (byBoard, value) = ride().withFreshest(listOf(OverlayLive(OverlaySource.EfaVrr, cancelledRun, now, false)), now - 60_000, null, now)
        assertFalse(byBoard.cancelled)
        assertEquals("efa-vrr", value.source)
    }

    @Test
    fun implausibleValuesAreLeftOut() {
        val base = RtValue(TRANSITOUS_LIVE, 120, false, now - 60_000, true)
        fun overlay(delay: Int?, millis: Long = now, cancelled: Boolean = false, authoritative: Boolean = true) =
            RtValue("vbb-rt", delay, cancelled, millis, authoritative)
        assertEquals("vbb-rt", pickFreshest(base, listOf(overlay(180)), null, now).source)
        // Far too late, far too early, too old, says nothing.
        assertSame(base, pickFreshest(base, listOf(overlay(9 * 3600)), null, now))
        assertSame(base, pickFreshest(base, listOf(overlay(-20 * 60)), null, now))
        assertSame(base, pickFreshest(base, listOf(overlay(180, millis = now - 20 * 60_000)), null, now))
        assertSame(base, pickFreshest(base, listOf(overlay(null)), null, now))
        // A cancellation of a source that is not authoritative.
        assertSame(base, pickFreshest(base, listOf(overlay(null, cancelled = true, authoritative = false)), null, now))
        // Ten minutes made up within 30 seconds: a jump back.
        val shownBefore = RtValue("efa-vrr", 900, false, now - 30_000, false)
        assertSame(base, pickFreshest(base, listOf(overlay(300)), shownBefore, now))
        // An older answer of the source shown before.
        assertSame(base, pickFreshest(base, listOf(RtValue("efa-vrr", 120, false, now - 40_000, false)), shownBefore, now))
    }

    @Test
    fun theNewestOfSeveralOverlaysWins() {
        val base = RtValue(TRANSITOUS_LIVE, 0, false, now - 60_000, true)
        val vbb = RtValue("vbb-rt", 120, false, now - 20_000, true)
        val efa = RtValue("efa-vrr", 180, false, now - 5_000, false)
        assertEquals("efa-vrr", pickFreshest(base, listOf(vbb, efa), null, now).source)
    }

    @Test
    fun aBoardOfAnotherSourceGivesADepartureItsLiveTime() {
        val ours = Departure(
            line = "S1", product = "suburban", direction = "Bad Herrenalb", time = at("10:05"), plannedTime = at("10:05"),
            delaySeconds = null, platform = "2", cancelled = false, tripId = "tr:20261120_10:05_de-DELFI_9", at = 49.0094 to 8.4044,
        )
        val theirs = listOf(
            ours.copy(line = "S11", time = at("10:06"), delaySeconds = 60, tripId = null),
            ours.copy(line = "S 1", direction = "Hochstetten", time = at("10:09"), plannedTime = at("10:06"), delaySeconds = 180, tripId = null),
            ours.copy(line = "S 1", time = at("10:08"), delaySeconds = 180, tripId = null),
        )
        val run = matchingBoardDeparture(ours.line, ours.direction, ours.plannedTime, theirs)!!
        assertEquals("Bad Herrenalb", run.direction)
        val live = RunLive(listOfNotNull(liveStopOf(run, ours.at)), wholeRun = false, atMillis = now)
        val (shown, value) = ours.withFreshest(listOf(OverlayLive(OverlaySource.EfaKvv, live, now, false)), now - 60_000, null, now)
        assertEquals("efa-kvv", value.source)
        assertEquals(180, shown.delaySeconds)
        assertEquals("efa-kvv", shown.liveSource)
        assertNull(matchingBoardDeparture("S2", null, at("10:05"), theirs))
        assertNull(matchingBoardDeparture("S1", null, at("10:15"), theirs))
    }

    @Test
    fun aSiriJourneyIsFoundByLineStopAndTime() {
        val journey = SiriJourney(
            line = "S1", direction = "Bad Herrenalb", journeyRef = "j", cancelled = false, recordedAt = null,
            calls = listOf(SiriCall(null, "Karlsruhe Marktplatz (Pyramide U)", null, null, at("10:05"), at("10:07"))),
        )
        val board = OverlayStop(null, "Marktplatz (Pyramide U)", null, null, at("10:04"))
        assertSame(journey, matchingSiriJourney("S 1", board, listOf(journey)))
        assertNull(matchingSiriJourney("S2", board, listOf(journey)))
        assertNull(matchingSiriJourney("S1", board.copy(plannedDeparture = at("10:20")), listOf(journey)))
    }

    @Test
    fun alertsOfTheStopsComeOnceAndOnlyWhileTheyHold() {
        val nowSeconds = at("10:00").toEpochSecond()
        val alerts = listOf(
            RtAlert("1", "Aufzug außer Betrieb", "Der Aufzug zu Gleis 3 ist defekt.", informed = listOf(RtInformed(stopId = "de:12054:900230999:1:3"))),
            RtAlert("2", "Bauarbeiten", null, periods = listOf(nowSeconds - 7200 to nowSeconds - 3600), informed = listOf(RtInformed(stopId = "de:12054:900230999"))),
            RtAlert("3", "Anderswo", null, informed = listOf(RtInformed(stopId = "de:08212:89"))),
            RtAlert("4", "Nur Linie", null, informed = listOf(RtInformed(routeId = "r1"))),
        )
        val found = overlayWarnings(alerts, setOf("de:12054:900230999"), nowSeconds)
        assertEquals(listOf("Aufzug außer Betrieb"), found.map { it.summary })
        assertEquals("gtfsde-alerts:1", found.single().id)
        val existing = listOf(Warning("Aufzug außer Betrieb", "Gleis 3"))
        assertTrue(newWarnings(existing, found).isEmpty())
        assertEquals(1, newWarnings(emptyList(), found + found).size)
    }
}
