package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Departure
import io.github.jnbp.nextstop.data.StopZones
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.zoneForOffset
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv106: times abroad in the stop's local time, with a hint where that is not the phone's. */
class WorldTimeTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val tokyo = ZoneId.of("Asia/Tokyo")

    private fun departure(time: OffsetDateTime) = Departure("JY", "suburban", "Shinagawa", time, time, null, null, false)

    @Test
    fun aBoardAbroadSaysItsTimesAreLocal() {
        val at = OffsetDateTime.parse("2026-12-10T08:15:00+09:00")
        assertEquals(listOf("UTC+9"), boardForeignOffsets(listOf(departure(at), departure(at.plusMinutes(4))), berlin))
        // On the phone's own clock (the phone in Tokyo, or a board at home) nothing is said.
        assertEquals(emptyList<String>(), boardForeignOffsets(listOf(departure(at)), tokyo))
        val home = OffsetDateTime.parse("2026-12-10T08:15:00+01:00")
        assertEquals(emptyList<String>(), boardForeignOffsets(listOf(departure(home)), berlin))
    }

    @Test
    fun theDayIsTheDayOnTheStopsClocks() {
        // 00:30 in Tokyo on the 11th; at 15:50 UTC it is 00:50 on the 11th in Tokyo (16:50 on the
        // 10th in Berlin): "today" by Tokyo's calendar, as the board there shows it.
        val tokyoTime = OffsetDateTime.parse("2026-12-11T00:30:00+09:00")
        assertTrue(sameClockDay(tokyoTime, OffsetDateTime.parse("2026-12-10T15:50:00Z")))
        assertFalse(sameClockDay(tokyoTime, OffsetDateTime.parse("2026-12-10T14:00:00Z")))
        // At home it is the comparison of Berlin's days, as before.
        val times = listOf("2026-12-10T23:59:00+01:00", "2026-12-11T00:01:00+01:00", "2026-03-29T01:59:00+01:00", "2026-03-29T03:01:00+02:00")
        val now = OffsetDateTime.parse("2026-12-10T22:00:00+01:00")
        for (text in times) {
            val time = OffsetDateTime.parse(text)
            assertEquals(text, time.berlinDate() == now.berlinDate(), sameClockDay(time, now))
        }
    }

    @Test
    fun theNightsTheClocksChangeKeepTheirDayAtHome() {
        // The night summer time ends: at 00:30 (+02:00) on 25 October a departure at 23:30 (+01:00)
        // that evening is still today on Berlin's clocks, though the offsets differ.
        val octoberNow = OffsetDateTime.parse("2026-10-25T00:30:00+02:00")
        val octoberEvening = OffsetDateTime.parse("2026-10-25T23:30:00+01:00")
        assertTrue(sameClockDay(octoberEvening, octoberNow, berlin))
        // The evening before summer time starts: at 23:30 (+01:00) on 28 March a departure at
        // 08:00 (+02:00) on the 29th is tomorrow.
        val marchNow = OffsetDateTime.parse("2026-03-28T23:30:00+01:00")
        assertFalse(sameClockDay(OffsetDateTime.parse("2026-03-29T08:00:00+02:00"), marchNow, berlin))
        // Every minute pair of those nights agrees with Berlin's calendar, whatever the phone's zone.
        for (device in listOf(berlin, ZoneId.of("UTC"), tokyo)) {
            for (base in listOf("2026-10-24T20:00:00Z", "2026-03-28T20:00:00Z")) {
                val start = OffsetDateTime.parse(base)
                for (n in 0 until 12) for (t in 0 until 24) {
                    val now = start.plusMinutes(n * 30L).atZoneSameInstant(berlin).toOffsetDateTime()
                    val time = start.plusMinutes(t * 30L).atZoneSameInstant(berlin).toOffsetDateTime()
                    assertEquals("$now $time $device", time.berlinDate() == now.berlinDate(), sameClockDay(time, now, device))
                }
            }
        }
    }

    @Test
    fun aZoneLearnedAbroadKeepsItsSummerTime() {
        StopZones.reset()
        val newYorkWinter = OffsetDateTime.parse("2026-12-10T08:00:00-05:00")
        assertEquals(ZoneOffset.ofHours(-5), zoneForOffset(newYorkWinter, berlin))
        StopZones.learn(40.75, -73.99, "America/New_York")
        assertEquals(ZoneId.of("America/New_York"), zoneForOffset(newYorkWinter, berlin))
        // At home nothing changes: the phone's zone comes first.
        assertEquals(berlin, zoneForOffset(OffsetDateTime.parse("2026-12-10T08:00:00+01:00"), berlin))
        StopZones.reset()
    }

    @Test
    fun theSearchIsAboutTheOtherEndOfTheTrip() {
        val tokyoStation = Stop("tr:jp-tokyo", "Tokyo Station", 35.681, 139.767, null)
        val alex = Stop("tr:de-alex", "Alexanderplatz", 52.5219, 13.4132, null)
        assertEquals(tokyoStation.position, searchAnchorFor(SearchMode.Destination, tokyoStation, alex, null))
        assertEquals(alex.position, searchAnchorFor(SearchMode.Origin, tokyoStation, alex, null))
        assertEquals(tokyoStation.position, searchAnchorFor(SearchMode.Via, tokyoStation, alex, null))
        assertEquals(40.75 to -73.99, searchAnchorFor(SearchMode.MapPlace, null, null, 40.75 to -73.99))
        assertNull(searchAnchorFor(SearchMode.DepartureStop, tokyoStation, alex, 40.75 to -73.99))
        assertNull(searchAnchorFor(SearchMode.Destination, null, alex, null))
    }
}
