package io.github.jnbp.nextstop.data

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv119 review: tickets and shared texts in other languages, synthetic and with main stations
 * only. Read by cues that do not depend on the language (times beside stations, trains, dates
 * in figures, platforms) and the words for departure and arrival, months and today/tomorrow.
 */
class TripImportLanguagesTest {
    private val today = LocalDate.of(2026, 12, 11)
    private fun t(h: Int, m: Int) = LocalTime.of(h, m)

    private fun check(text: String, from: String, to: String, date: LocalDate?, dep: LocalTime, arr: LocalTime, train: String? = null) {
        val trip = parseTripText(text.trimIndent(), today, TripImportKind.Pdf)
        assertEquals(text, from, trip.from)
        assertEquals(text, to, trip.to)
        assertEquals(text, date, trip.date)
        assertEquals(text, dep, trip.departure)
        assertEquals(text, arr, trip.arrival)
        if (train != null) assertTrue("$text: ${trip.lines}", train in trip.lines)
        assertTrue(trip.looksLikeTrip)
    }

    @Test
    fun englishTicket() = check(
        """
        Outward journey Wed, 16 Dec 2026
        dep 08:15 Berlin Hbf Platform 8
        ICE 1001
        arr 12:20 München Hbf Platform 21
        """,
        "Berlin Hbf", "München Hbf", LocalDate.of(2026, 12, 16), t(8, 15), t(12, 20), "ICE 1001",
    )

    @Test
    fun french() = check(
        """
        Aller le mercredi 16 décembre 2026
        Départ 08h15 Paris Est Voie 3
        TGV 9553
        Arrivée 11h55 Stuttgart Hbf Voie 9
        """,
        "Paris Est", "Stuttgart Hbf", LocalDate.of(2026, 12, 16), t(8, 15), t(11, 55), "TGV 9553",
    )

    @Test
    fun italian() = check(
        """
        Viaggio di andata 16 dicembre 2026
        Partenza 08:15 Milano Centrale Binario 7
        EC 41
        Arrivo 12:05 Zürich HB Binario 12
        """,
        "Milano Centrale", "Zürich HB", LocalDate.of(2026, 12, 16), t(8, 15), t(12, 5), "EC 41",
    )

    @Test
    fun spanish() = check(
        """
        Viaje de ida: 16/12/2026
        Salida 08:15 Madrid Atocha
        AVE 3071
        Llegada 10:45 Barcelona Sants
        """,
        "Madrid Atocha", "Barcelona Sants", LocalDate.of(2026, 12, 16), t(8, 15), t(10, 45), "AVE 3071",
    )

    @Test
    fun dutch() = check(
        """
        Heenreis 16 december 2026
        Vertrek 08:15 Amsterdam Centraal Spoor 5
        ICE 105
        Aankomst 11:50 Köln Hbf Spoor 4
        """,
        "Amsterdam Centraal", "Köln Hbf", LocalDate.of(2026, 12, 16), t(8, 15), t(11, 50), "ICE 105",
    )

    @Test
    fun polish() = check(
        """
        Podróż 16.12.2026
        Odjazd 08:15 Warszawa Centralna Peron 2
        EIC 1234
        Przyjazd 13:40 Berlin Hbf
        """,
        "Warszawa Centralna", "Berlin Hbf", LocalDate.of(2026, 12, 16), t(8, 15), t(13, 40), "EIC 1234",
    )

    @Test
    fun czech() = check(
        """
        Jízdenka platí 16. 12. 2026
        Odjezd 08:15 Praha hl.n. Nástupiště 3
        EC 172
        Příjezd 12:45 Dresden Hbf
        """,
        "Praha hl.n", "Dresden Hbf", LocalDate.of(2026, 12, 16), t(8, 15), t(12, 45), "EC 172",
    )

    @Test
    fun danish() = check(
        """
        Rejse 16. december 2026
        Afgang 08:15 København H Spor 7
        ICE 381
        Ankomst 12:56 Hamburg Hbf Spor 13
        """,
        "København H", "Hamburg Hbf", LocalDate.of(2026, 12, 16), t(8, 15), t(12, 56), "ICE 381",
    )

    @Test
    fun swedish() = check(
        """
        Resa idag
        Avgång 08:15 Stockholm C Spår 12
        SJ 3
        Ankomst 13:20 Göteborg C Spår 4
        """,
        "Stockholm C", "Göteborg C", today, t(8, 15), t(13, 20),
    )

    @Test
    fun hungarian() = check(
        """
        Utazás 2026.12.16.
        Indulás 08:15 Budapest-Keleti Vágány 6
        RJX 62
        Érkezés 15:10 München Hbf
        """,
        "Budapest-Keleti", "München Hbf", LocalDate.of(2026, 12, 16), t(8, 15), t(15, 10), "RJX 62",
    )

    @Test
    fun tomorrowWordsAndHeaders() {
        assertEquals(today.plusDays(1), parseTripText("demain 08:15 Paris Est → 11:55 Stuttgart Hbf", today).date)
        assertEquals(today.plusDays(1), parseTripText("domani da Milano Centrale a Zürich HB alle 08:15", today).date)
        assertEquals(today.plusDays(1), parseTripText("jutro z Warszawa Centralna do Berlin Hbf", today).date)
        assertEquals(today, parseTripText("hoy de Madrid Atocha a Barcelona Sants", today).date)
        val nl = parseTripText("van Amsterdam Centraal naar Köln Hbf, morgen", today)
        assertEquals("Amsterdam Centraal", nl.from)
        assertEquals("Köln Hbf", nl.to)
    }

    @Test
    fun placesSharedAsTextStayPlaces() {
        // A shop or a café shared from a maps app: no trip, also with opening hours.
        val shares = listOf(
            "Café am Platz\nMo-Fr 08:00 - 22:00\nHauptstraße 5, 10827 Berlin\nhttps://maps.app.goo.gl/abc",
            "Brandenburger Tor\nPariser Platz, 10117 Berlin",
            "Wir treffen uns morgen um 18:00 am Alexanderplatz",
            "Musée du Louvre – ouvert de 09h00 à 18h00",
            "Bäckerei Schmidt, geöffnet heute 06:30–18:00",
        )
        shares.forEach { assertFalse(it, parseTripText(it, today).looksLikeTrip) }
    }
}
