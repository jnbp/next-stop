package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StopTimeZonesTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val london = ZoneId.of("Europe/London")

    private fun ride(from: OffsetDateTime, to: OffsetDateTime) = Leg(
        "IC 1", "express", false, "A", "B", from, from, to, to, null, null, "B", false,
    )

    @Test
    fun aTimeIsKeptInTheLocalTimeOfItsStop() {
        // MOTIS: UTC and the zone of the place.
        val london9 = stopLocalTime("2026-11-24T09:00:00Z", "Europe/London", berlin)!!
        assertEquals("09:00", localClock(london9))
        val berlin10 = stopLocalTime("2026-11-24T09:00:00Z", "Europe/Berlin", london)!!
        assertEquals("10:00", localClock(berlin10))
        // The same moment, whatever clock shows it.
        assertEquals(london9.toInstant(), berlin10.toInstant())
        val helsinki = stopLocalTime("2026-11-24T09:00:00Z", "Europe/Helsinki", berlin)!!
        assertEquals("11:00", localClock(helsinki))
        // Summer time of the stop's zone, not of the phone's.
        assertEquals("10:00", localClock(stopLocalTime("2026-07-01T09:00:00Z", "Europe/London", berlin)!!))
        assertEquals("05:00", localClock(stopLocalTime("2026-07-01T09:00:00Z", "America/New_York", berlin)!!))
    }

    @Test
    fun withoutAZoneThePhonesTimeStandsIn() {
        assertEquals("10:00", localClock(stopLocalTime("2026-11-24T09:00:00Z", null, berlin)!!))
        assertEquals("10:00", localClock(stopLocalTime("2026-11-24T09:00:00Z", "", berlin)!!))
        assertEquals("10:00", localClock(stopLocalTime("2026-11-24T09:00:00Z", "Mars/Olympus", berlin)!!))
        assertEquals("09:00", localClock(stopLocalTime("2026-11-24T09:00:00Z", null, london)!!))
        // A time with an offset of its own is the same moment.
        assertEquals("10:00", localClock(stopLocalTime("2026-11-24T11:00:00+02:00", "Europe/Berlin", london)!!))
        // Without a zone, a text with an offset of its own stays as written (a time the app kept with its stop's offset).
        assertEquals("11:00", localClock(stopLocalTime("2026-11-24T11:00:00+02:00", null, london)!!))
        assertEquals("09:00", localClock(stopLocalTime("2026-11-24T09:00:00+00:00", null, london)!!))
        assertEquals("10:00", localClock(stopLocalTime("2026-11-24T09:00:00+00:00", null, berlin)!!))
        assertNull(stopLocalTime("soon", "Europe/Berlin", berlin))
        assertNull(stopLocalTime("", null, berlin))
    }

    @Test
    fun berlinTimesStayWhatTheyWere() {
        // The sources of Berlin send Berlin's offset: printed as it is, on a phone anywhere.
        val time = OffsetDateTime.parse("2026-11-21T18:28:00+01:00")
        assertEquals("18:28", localClock(time))
        assertEquals(0, zoneDifferenceMinutes(time, berlin))
        assertEquals(60, zoneDifferenceMinutes(time, london))
        assertEquals(emptyList<String>(), foreignOffsets(listOf(time), berlin))
    }

    @Test
    fun theHintNamesTheOffsetsThatAreNotThePhones() {
        val leaveLondon = stopLocalTime("2026-11-24T09:00:00Z", "Europe/London", berlin)!!
        val reachBrussels = stopLocalTime("2026-11-24T11:05:00Z", "Europe/Brussels", berlin)!!
        val journey = Journey(listOf(ride(leaveLondon, reachBrussels)))
        // A phone on Berlin time: London's clocks differ, Brussels's do not.
        assertEquals(listOf("UTC"), foreignOffsets(journeyClockTimes(journey), berlin))
        // A phone on London time: the other way round.
        assertEquals(listOf("UTC+1"), foreignOffsets(journeyClockTimes(journey), london))
        // A phone in New York: both, each once.
        assertEquals(listOf("UTC", "UTC+1"), foreignOffsets(journeyClockTimes(journey), ZoneId.of("America/New_York")))
        assertEquals(-60, zoneDifferenceMinutes(leaveLondon, berlin))
    }

    @Test
    fun offsetsAsPeopleWriteThem() {
        assertEquals("UTC", utcOffsetLabel(OffsetDateTime.parse("2026-11-24T09:00:00Z")))
        assertEquals("UTC+1", utcOffsetLabel(OffsetDateTime.parse("2026-11-24T09:00:00+01:00")))
        assertEquals("UTC+5:30", utcOffsetLabel(OffsetDateTime.parse("2026-11-24T09:00:00+05:30")))
        assertEquals("UTC−3:30", utcOffsetLabel(OffsetDateTime.parse("2026-11-24T09:00:00-03:30")))
        assertEquals("UTC−5", utcOffsetLabel(OffsetDateTime.parse("2026-11-24T09:00:00-05:00")))
    }

    @Test
    fun aNumberBecomesATimeInTheZoneGiven() {
        val millis = OffsetDateTime.parse("2026-11-24T09:00:00Z").toInstant().toEpochMilli()
        assertEquals("10:00", localClock(timeInZone(millis, berlin)))
        assertEquals("09:00", localClock(timeInZone(millis, london)))
    }

    @Test
    fun aPickedTimeIsOnTheClocksOfTheOrigin() {
        val day = java.time.LocalDate.of(2026, 11, 24)
        // 09:00 in London is 09:00 UTC, in Berlin 08:00 UTC, in Helsinki 07:00 UTC.
        assertEquals("2026-11-24T09:00:00Z", zonedPick(day, 9, 0, london).toInstant().toString())
        assertEquals("2026-11-24T08:00:00Z", zonedPick(day, 9, 0, berlin).toInstant().toString())
        assertEquals("2026-11-24T07:00:00Z", zonedPick(day, 9, 0, ZoneId.of("Europe/Helsinki")).toInstant().toString())
        // Shown again as picked.
        assertEquals("09:00", localClock(zonedPick(day, 9, 0, london)))
        // A summer day gets the summer offset of the zone.
        assertEquals("+02:00", zonedPick(java.time.LocalDate.of(2027, 7, 1), 9, 0, berlin).offset.toString())
    }

    @Test
    fun theOriginsZoneIsLearnedFromTheProviderOrGermany() {
        StopZones.reset()
        try {
            // Before any search: the phone's.
            assertEquals(london, StopZones.journeyZone(london))
            // A search from Berlin, on a phone that is on London time.
            StopZones.searchOrigin = 52.52 to 13.40
            assertEquals(berlin, StopZones.journeyZone(london))
            // A search from London on a phone on Berlin time: unknown until MOTIS has named the zone there.
            StopZones.searchOrigin = 51.53 to -0.12
            assertEquals(berlin, StopZones.journeyZone(berlin))
            StopZones.learn(51.50, -0.13, "Europe/London")
            assertEquals(london, StopZones.journeyZone(berlin))
            // A place a cell away takes it too; one far away does not; a name no device knows is not learned.
            assertEquals(london, StopZones.zoneAt(51.90, -0.60))
            assertNull(StopZones.zoneAt(40.41, -3.70))
            StopZones.learn(40.41, -3.70, "Mars/Olympus")
            assertNull(StopZones.zoneAt(40.41, -3.70))
            // A learned zone wins over Germany's box (Luxembourg lies in it: the same clocks either way).
            StopZones.learn(49.60, 6.13, "Europe/Luxembourg")
            assertEquals(ZoneId.of("Europe/Luxembourg"), StopZones.zoneAt(49.60, 6.13))
            assertEquals(berlin, StopZones.zoneAt(48.14, 11.56))
        } finally {
            StopZones.reset()
        }
    }

    @Test
    fun theZoneOfDeparturesComesFromTheirTimes() {
        StopZones.reset()
        try {
            assertEquals(berlin, StopZones.departuresZone(berlin))
            // Berlin's departures on a phone on London time: Berlin's clocks, with their summer time.
            StopZones.noteDepartures(OffsetDateTime.parse("2026-11-24T10:00:00+01:00"))
            assertEquals(berlin, StopZones.departuresZone(london))
            assertEquals(berlin, StopZones.departuresZone(berlin))
            // London's departures on a phone on Berlin time.
            StopZones.noteDepartures(OffsetDateTime.parse("2026-11-24T09:00:00Z"))
            assertEquals(london, StopZones.departuresZone(berlin))
            // The phone's own zone wins where its clocks show the same (a phone in Vienna stays in Vienna).
            val vienna = ZoneId.of("Europe/Vienna")
            assertEquals(vienna, zoneForOffset(OffsetDateTime.parse("2026-11-24T10:00:00+01:00"), vienna))
            assertEquals(ZoneId.of("Europe/Helsinki"), zoneForOffset(OffsetDateTime.parse("2026-11-24T11:00:00+02:00"), berlin))
            // Nothing European: the bare offset.
            assertEquals(java.time.ZoneOffset.ofHours(-5), zoneForOffset(OffsetDateTime.parse("2026-11-24T04:00:00-05:00"), berlin))
        } finally {
            StopZones.reset()
        }
    }
}
