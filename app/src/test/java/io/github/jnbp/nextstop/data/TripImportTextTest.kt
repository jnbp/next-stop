package io.github.jnbp.nextstop.data

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv119: trips shared as a text. The fixtures are written after the formats the apps use
 * (DB Navigator "Reise teilen" in German and English, ÖBB, SBB, Google Maps, bahn.de links),
 * synthetic and with main stations only.
 */
class TripImportTextTest {
    private val today = LocalDate.of(2026, 12, 11)
    private fun t(h: Int, m: Int) = LocalTime.of(h, m)

    @Test
    fun dbNavigatorGerman() {
        val trip = parseTripText(
            """
            Meine Reise: Berlin Hbf → München Hbf
            Mi., 16.12.2026
            ab 08:15 Berlin Hbf, Gl. 8
            ICE 1001
            an 12:20 München Hbf, Gl. 21
            Preis 12.50 €
            https://www.bahn.de/buchung/start?vbid=0a1b2c3d-1234
            """.trimIndent(),
            today,
        )
        assertEquals("Berlin Hbf", trip.from)
        assertEquals("München Hbf", trip.to)
        assertEquals(LocalDate.of(2026, 12, 16), trip.date)
        assertEquals(t(8, 15), trip.departure)
        assertEquals(t(12, 20), trip.arrival)
        assertEquals(listOf("ICE 1001"), trip.lines)
        assertEquals(emptyList<String>(), trip.changes)
        assertEquals(1, trip.links.size)
        assertEquals(0, trip.arrivalDays)
        assertTrue(trip.looksLikeTrip)
    }

    @Test
    fun dbNavigatorWithAChange() {
        val trip = parseTripText(
            """
            Hinfahrt am 16.12.2026
            Berlin Hbf ab 08:15 Gleis 8  ICE 1001
            Erfurt Hbf an 10:02 Gleis 3
            Erfurt Hbf ab 10:10 Gleis 5  ICE 1003
            München Hbf an 12:20 Gleis 21
            """.trimIndent(),
            today,
        )
        assertEquals("Berlin Hbf", trip.from)
        assertEquals("München Hbf", trip.to)
        assertEquals(t(8, 15), trip.departure)
        assertEquals(t(12, 20), trip.arrival)
        assertEquals(listOf("Erfurt Hbf"), trip.changes)
        assertEquals(listOf("ICE 1001", "ICE 1003"), trip.lines)
    }

    @Test
    fun aChangeOnOneLine() {
        val trip = parseTripText(
            "16.12.2026\nab 08:15 Berlin Hbf\nErfurt Hbf an 10:02 ab 10:10\nan 12:20 München Hbf",
            today,
        )
        assertEquals("Berlin Hbf", trip.from)
        assertEquals("München Hbf", trip.to)
        assertEquals(listOf("Erfurt Hbf"), trip.changes)
        assertEquals(t(12, 20), trip.arrival)
    }

    @Test
    fun dbNavigatorEnglish() {
        val trip = parseTripText(
            """
            My trip: Leipzig Hbf → Dresden Hbf
            Wed, 16 Dec 2026
            dep 09:05 Leipzig Hbf, platform 12
            RE 50
            arr 10:47 Dresden Hbf, platform 17
            """.trimIndent(),
            today,
        )
        assertEquals("Leipzig Hbf", trip.from)
        assertEquals("Dresden Hbf", trip.to)
        assertEquals(LocalDate.of(2026, 12, 16), trip.date)
        assertEquals(t(9, 5), trip.departure)
        assertEquals(t(10, 47), trip.arrival)
        assertEquals(listOf("RE 50"), trip.lines)
    }

    @Test
    fun oebbOneLine() {
        val trip = parseTripText(
            "Meine Reise mit den ÖBB\nWien Hbf (ab 08:30) → Salzburg Hbf (an 11:00)\nFr, 18.12.2026, RJX 162",
            today,
        )
        assertEquals("Wien Hbf", trip.from)
        assertEquals("Salzburg Hbf", trip.to)
        assertEquals(LocalDate.of(2026, 12, 18), trip.date)
        assertEquals(t(8, 30), trip.departure)
        assertEquals(t(11, 0), trip.arrival)
        assertEquals(listOf("RJX 162"), trip.lines)
    }

    @Test
    fun sbbWithLink() {
        val trip = parseTripText(
            """
            Zürich HB → Bern
            Datum: 17.12.2026
            Abfahrt: 07:32 Zürich HB, Gleis 31
            Ankunft: 08:28 Bern, Gleis 7
            IC 1 (Zug 709)
            https://www.sbb.ch/de?von=Z%C3%BCrich%20HB&nach=Bern&date=2026-12-17&time=07:32
            """.trimIndent(),
            today,
        )
        assertEquals("Zürich HB", trip.from)
        assertEquals("Bern", trip.to)
        assertEquals(t(7, 32), trip.departure)
        assertEquals(t(8, 28), trip.arrival)
        assertEquals(listOf("IC 1"), trip.lines)
    }

    @Test
    fun googleMapsTwelveHours() {
        val trip = parseTripText(
            """
            Berlin Hbf to München Hbf
            8:15 AM Berlin Hbf
            ICE 1001
            12:20 PM München Hbf
            https://www.google.com/maps/dir/Berlin+Hbf/M%C3%BCnchen+Hbf/
            """.trimIndent(),
            today,
        )
        assertEquals("Berlin Hbf", trip.from)
        assertEquals("München Hbf", trip.to)
        assertEquals(t(8, 15), trip.departure)
        assertEquals(t(12, 20), trip.arrival)
    }

    @Test
    fun googleMapsLinkAloneIsNoTripButHasItsEnds() {
        val trip = parseTripText("https://www.google.com/maps/dir/?api=1&origin=Leipzig+Hbf&destination=Dresden+Hbf&travelmode=transit", today)
        assertEquals("Leipzig Hbf", trip.from)
        assertEquals("Dresden Hbf", trip.to)
        assertTrue(trip.complete)
        assertFalse(trip.looksLikeTrip)
    }

    @Test
    fun bahnDeSearchLink() {
        val trip = parseTripText("https://www.bahn.de/buchung/fahrplan/suche#sts=true&so=Hamburg%20Hbf&zo=K%C3%B6ln%20Hbf&hd=2026-12-20T14:00:00", today)
        assertEquals("Hamburg Hbf", trip.from)
        assertEquals("Köln Hbf", trip.to)
        assertEquals(LocalDate.of(2026, 12, 20), trip.date)
        assertEquals(t(14, 0), trip.departure)
        assertTrue(trip.looksLikeTrip)
    }

    @Test
    fun aBookingLinkWithOnlyAnIdAddsNothing() {
        val trip = parseTripText("https://www.bahn.de/buchung/start?vbid=0a1b2c3d", today)
        assertNull(trip.from)
        assertTrue(trip.empty)
        assertEquals(1, trip.links.size)
    }

    @Test
    fun nightTrainArrivesTheNextDay() {
        val trip = parseTripText("Berlin Hbf → Wien Hbf\nSo., 20.12.2026\nab 22:07 Berlin Hbf\nNJ 40457\nan 09:57 Wien Hbf", today)
        assertEquals(t(22, 7), trip.departure)
        assertEquals(t(9, 57), trip.arrival)
        assertEquals(1, trip.arrivalDays)
        assertEquals(listOf("NJ 40457"), trip.lines)
    }

    @Test
    fun headerWithARangeOfTimes() {
        val trip = parseTripText("ICE 1001 Berlin Hbf – München Hbf\n16.12.2026, 08:15 – 12:20", today)
        assertEquals("Berlin Hbf", trip.from)
        assertEquals("München Hbf", trip.to)
        assertEquals(t(8, 15), trip.departure)
        assertEquals(t(12, 20), trip.arrival)
        assertEquals(listOf("ICE 1001"), trip.lines)
    }

    @Test
    fun fromToWordsWithoutLines() {
        val trip = parseTripText("Von Leipzig Hbf nach Dresden Hbf, morgen um 09:05", today)
        assertEquals("Leipzig Hbf", trip.from)
        assertEquals("Dresden Hbf", trip.to)
        assertEquals(LocalDate.of(2026, 12, 12), trip.date)
        assertEquals(t(9, 5), trip.departure)
    }

    @Test
    fun stationNamesKeepTheirWords() {
        val trip = parseTripText("ab 07:10 Neustadt an der Weinstraße Hbf\nan 08:02 Frankfurt(Main)Hbf", today)
        assertEquals("Neustadt an der Weinstraße Hbf", trip.from)
        assertEquals("Frankfurt(Main)Hbf", trip.to)
    }

    @Test
    fun aPlaceIsNoTrip() {
        val trip = parseTripText("Café Beispiel\nBeispielstraße 1, 10115 Berlin\nhttps://maps.app.goo.gl/abc", today)
        assertFalse(trip.looksLikeTrip)
        assertFalse(parseTripText("Café Nord – Bar Süd", today).looksLikeTrip)
    }

    @Test
    fun durationAndTransferLinesAreNoStops() {
        val trip = parseTripText("Dauer: 4:05 h\nab 08:15 Berlin Hbf\nUmstieg 8 Min.\nan 12:20 München Hbf", today)
        assertEquals(t(8, 15), trip.departure)
        assertEquals("Berlin Hbf", trip.from)
        assertEquals(emptyList<String>(), trip.changes)
    }

    @Test
    fun datesInTheirForms() {
        assertEquals(LocalDate.of(2026, 12, 16), findTripDate("am 16.12.", today))
        assertEquals(LocalDate.of(2027, 1, 5), findTripDate("am 05.01.", today))
        assertEquals(LocalDate.of(2026, 12, 16), findTripDate("16.12.26", today))
        assertEquals(LocalDate.of(2026, 12, 16), findTripDate("2026-12-16", today))
        assertEquals(LocalDate.of(2026, 12, 16), findTripDate("16/12/2026", today))
        assertEquals(LocalDate.of(2026, 12, 16), findTripDate("12/16/2026", today))
        assertEquals(LocalDate.of(2026, 12, 16), findTripDate("Mittwoch, 16. Dezember 2026", today))
        assertEquals(LocalDate.of(2026, 12, 16), findTripDate("Mi., 16. Dez.", today))
        assertEquals(LocalDate.of(2026, 12, 16), findTripDate("December 16, 2026", today))
        assertEquals(LocalDate.of(2027, 3, 2), findTripDate("2 March", today))
        assertEquals(LocalDate.of(2026, 3, 4), findTripDate("4. März 2026", today))
        assertEquals(today, findTripDate("heute", today))
        assertEquals(today.plusDays(1), findTripDate("tomorrow", today))
        assertNull(findTripDate("ab 08:15 Berlin Hbf", today))
        // A day just past (a share opened late) stays in this year.
        assertEquals(LocalDate.of(2026, 12, 9), findTripDate("9.12.", today))
    }

    @Test
    fun trainsAndLines() {
        assertEquals(listOf("S 5", "U 2", "Bus M41", "RE 1", "ICE 1001"), findTrains("S5 und U2, Bus M41, RE 1 dann ICE1001"))
        assertEquals(emptyList<String>(), findTrains("Gleis 5, 12:20, Wagen 7"))
        assertEquals("ICE1001", importTrainKey("ICE 1001"))
    }

    @Test
    fun emptyAndOddTextsDoNotBreak() {
        assertTrue(parseTripText("", today).empty)
        assertTrue(parseTripText("   \n\n", today).empty)
        assertFalse(parseTripText("99:99 ab ab an an → → →", today).looksLikeTrip)
        parseTripText("x".repeat(20_000), today)
    }
}
