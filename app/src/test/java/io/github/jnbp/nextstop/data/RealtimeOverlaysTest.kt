package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The store of the realtime overlays: what is known applies without a request; nothing known, nothing changes. */
class RealtimeOverlaysTest {
    private fun at(time: String): OffsetDateTime = OffsetDateTime.parse("2026-11-20T$time:00+01:00")
    private val now = at("10:00").toInstant().toEpochMilli()
    private val potsdam = Stop("tr:de-VBB_de:12054:900230999::3", "S Potsdam Hauptbahnhof", 52.3914, 13.0670, null)
    private val griebnitzsee = Stop("tr:de-VBB_de:12054:900230005::2", "S Griebnitzsee", 52.3943, 13.1271, null)

    private fun ride(tripId: String) = Leg(
        line = "S7", product = "suburban", walking = false, from = potsdam.name, to = griebnitzsee.name,
        departure = at("10:05"), plannedDeparture = at("10:05"), arrival = at("10:12"), plannedArrival = at("10:12"),
        departurePlatform = "3", arrivalPlatform = null, direction = "Ahrensfelde", cancelled = false, realtime = true,
        fromPlace = potsdam, toPlace = griebnitzsee, tripId = tripId,
    )

    @Test
    fun aKnownTripUpdateAppliesWithoutARequest() {
        RealtimeOverlays.clear()
        RealtimeOverlays.allowed = { false }
        val journey = Journey(legs = listOf(ride("tr:20261120_10:05_de-VBB_555")))
        RealtimeOverlays.putTrip(OverlaySource.VbbRt, RtTripUpdate("555", stops = listOf(RtStopTime(stopId = "de:12054:900230999:1", departureDelay = 180))), now - 5_000)
        val shown = RealtimeOverlays.journeys(listOf(journey), fetched = true, now = now).single()
        assertEquals(at("10:08"), shown.legs.single().departure)
        assertEquals("vbb-rt", shown.legs.single().liveSource)
        assertEquals("vbb-rt", RealtimeOverlays.shownValue("tr:20261120_10:05_de-VBB_555")!!.source)
        // Shown again: the same answer stays (no older value replaces it).
        val again = RealtimeOverlays.journey(shown, fetched = false, now = now + 1_000)
        assertEquals(at("10:08"), again.legs.single().departure)
        RealtimeOverlays.clear()
    }

    @Test
    fun nothingKnownLeavesTheSameObjects() {
        RealtimeOverlays.clear()
        RealtimeOverlays.allowed = { false }
        val list = listOf(Journey(legs = listOf(ride("tr:20261120_10:05_de-VBB_777"))), Journey(legs = listOf(ride("1|bvg"))))
        assertSame(list, RealtimeOverlays.journeys(list, fetched = true, now = now))
        val departures = listOf(Departure("S7", "suburban", "Ahrensfelde", at("10:05"), at("10:05"), 0, "3", false, tripId = "tr:20261120_10:05_de-VBB_777", at = potsdam.position))
        assertSame(departures, RealtimeOverlays.departures(departures, potsdam.id, fetched = true, now = now))
    }

    @Test
    fun switchedOffSourcesAreNotUsed() {
        RealtimeOverlays.clear()
        RealtimeOverlays.allowed = { false }
        RealtimeOverlays.disabled = setOf(OverlaySource.VbbRt.key)
        RealtimeOverlays.putTrip(OverlaySource.VbbRt, RtTripUpdate("556", stops = listOf(RtStopTime(stopId = "de:12054:900230999", departureDelay = 180))), now)
        val journey = Journey(legs = listOf(ride("tr:20261120_10:05_de-VBB_556")))
        assertSame(journey, RealtimeOverlays.journey(journey, fetched = true, now = now))
        RealtimeOverlays.disabled = emptySet()
        RealtimeOverlays.clear()
    }

    @Test
    fun theStationsAlertsComeOnTheBoardOnce() {
        RealtimeOverlays.clear()
        RealtimeOverlays.allowed = { false }
        // gtfs.de starts off (data volume): switched on by hand here.
        RealtimeOverlays.disabled = disabledOverlays(emptySet(), setOf(OverlaySource.GtfsDeAlerts.key))
        RealtimeOverlays.putAlerts(listOf(RtAlert("9", "Aufzug außer Betrieb", "Gleis 3", informed = listOf(RtInformed(stopId = "de:12054:900230999:1:3")))), now)
        val departures = listOf(
            Departure("S7", "suburban", "Ahrensfelde", at("10:05"), at("10:05"), 0, "3", false, tripId = "1|x", at = potsdam.position),
            Departure("S7", "suburban", "Ahrensfelde", at("10:15"), at("10:15"), 0, "3", false, tripId = "1|y", at = potsdam.position),
        )
        val shown = RealtimeOverlays.departures(departures, potsdam.id, fetched = true, now = now)
        assertEquals(listOf("Aufzug außer Betrieb"), shown.flatMap { it.warnings }.map { it.summary }.distinct())
        assertEquals(1, disruptionsOfDepartures(shown).size)
        // Shown again with it: not twice.
        val again = RealtimeOverlays.departures(shown, potsdam.id, fetched = false, now = now)
        assertSame(shown, again)
        assertTrue(alertsByStop(emptyList()).isEmpty())
        RealtimeOverlays.disabled = emptySet()
        RealtimeOverlays.clear()
    }

    @Test
    fun gtfsDeNoticesStayAwayWhileItIsOffAsItStarts() {
        RealtimeOverlays.clear()
        RealtimeOverlays.allowed = { false }
        RealtimeOverlays.disabled = disabledOverlays(emptySet(), emptySet())
        RealtimeOverlays.putAlerts(listOf(RtAlert("9", "Aufzug außer Betrieb", "Gleis 3", informed = listOf(RtInformed(stopId = "de:12054:900230999:1:3")))), now)
        val departures = listOf(Departure("S7", "suburban", "Ahrensfelde", at("10:05"), at("10:05"), 0, "3", false, tripId = "1|x", at = potsdam.position))
        assertSame(departures, RealtimeOverlays.departures(departures, potsdam.id, fetched = true, now = now))
        RealtimeOverlays.disabled = emptySet()
        RealtimeOverlays.clear()
    }
}
