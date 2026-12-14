package io.github.jnbp.nextstop.data

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** rv119: trips shared as a calendar entry (.ics). Synthetic files after RFC 5545, main stations only. */
class TripImportIcsTest {
    private val today = LocalDate.of(2026, 12, 11)
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun calendar(vararg events: String) =
        "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Example//Test//EN\r\n" + events.joinToString("") + "END:VCALENDAR\r\n"

    @Test
    fun oneEventWithItsTextAndZone() {
        val ics = calendar(
            "BEGIN:VEVENT\r\nUID:1\r\nDTSTART;TZID=Europe/Berlin:20261216T081500\r\nDTEND;TZID=Europe/Berlin:20261216T122000\r\n" +
                "SUMMARY:ICE 1001 Berlin Hbf → München Hbf\r\nLOCATION:Berlin Hbf\r\n" +
                "DESCRIPTION:Berlin Hbf ab 08:15 Gl. 8\\nMünchen Hbf an 12:20 Gl. 21\\nhttps://www.bah\r\n n.de/buchung/start?vbid=x\r\n" +
                "END:VEVENT\r\n",
        )
        val trip = parseTripIcs(ics, today, berlin)!!
        assertEquals(TripImportKind.Calendar, trip.kind)
        assertEquals("Berlin Hbf", trip.from)
        assertEquals("München Hbf", trip.to)
        assertEquals(LocalDate.of(2026, 12, 16), trip.date)
        assertEquals(LocalTime.of(8, 15), trip.departure)
        assertEquals(LocalTime.of(12, 20), trip.arrival)
        assertEquals(listOf("ICE 1001"), trip.lines)
        // The folded line is joined again.
        assertEquals(listOf("https://www.bahn.de/buchung/start?vbid=x"), trip.links)
    }

    @Test
    fun utcTimesAreLocal() {
        val ics = calendar(
            "BEGIN:VEVENT\nDTSTART:20261216T071500Z\nDTEND:20261216T112000Z\nSUMMARY:Zug von Leipzig Hbf nach Dresden Hbf\nEND:VEVENT\n",
        )
        val trip = parseTripIcs(ics, today, berlin)!!
        assertEquals("Leipzig Hbf", trip.from)
        assertEquals("Dresden Hbf", trip.to)
        assertEquals(LocalTime.of(8, 15), trip.departure)
        assertEquals(LocalTime.of(12, 20), trip.arrival)
    }

    @Test
    fun oneEventPerRide() {
        val ics = calendar(
            "BEGIN:VEVENT\nDTSTART;TZID=Europe/Berlin:20261220T113100\nDTEND;TZID=Europe/Berlin:20261220T142000\nSUMMARY:IC 2025 Hannover Hbf - Köln Hbf\nEND:VEVENT\n",
            "BEGIN:VEVENT\nDTSTART;TZID=Europe/Berlin:20261220T100100\nDTEND;TZID=Europe/Berlin:20261220T111500\nSUMMARY:ICE 571 Hamburg Hbf - Hannover Hbf\nEND:VEVENT\n",
        )
        val trip = parseTripIcs(ics, today, berlin)!!
        assertEquals("Hamburg Hbf", trip.from)
        assertEquals("Köln Hbf", trip.to)
        assertEquals(LocalTime.of(10, 1), trip.departure)
        assertEquals(LocalTime.of(14, 20), trip.arrival)
        assertEquals(listOf("Hannover Hbf"), trip.changes)
        assertEquals(listOf("ICE 571", "IC 2025"), trip.lines)
    }

    @Test
    fun overnightEventArrivesTheNextDay() {
        val ics = calendar(
            "BEGIN:VEVENT\nDTSTART;TZID=Europe/Berlin:20261220T220700\nDTEND;TZID=Europe/Berlin:20261221T095700\nSUMMARY:NJ 40457 Berlin Hbf → Wien Hbf\nEND:VEVENT\n",
        )
        val trip = parseTripIcs(ics, today, berlin)!!
        assertEquals(1, trip.arrivalDays)
        assertEquals(LocalDate.of(2026, 12, 20), trip.date)
    }

    @Test
    fun theLocationIsTheStartWhereTheTextHasNone() {
        val ics = calendar(
            "BEGIN:VEVENT\nDTSTART;VALUE=DATE:20261216\nSUMMARY:Reise\nLOCATION:Leipzig Hbf\\, Willy-Brandt-Platz\nEND:VEVENT\n",
        )
        val trip = parseTripIcs(ics, today, berlin)!!
        assertEquals("Leipzig Hbf", trip.from)
        assertNull(trip.to)
        assertNull(trip.departure)
    }

    @Test
    fun noEventNoTrip() {
        assertNull(parseTripIcs("BEGIN:VCALENDAR\nEND:VCALENDAR\n", today, berlin))
        assertNull(parseTripIcs("not a calendar", today, berlin))
    }
}
