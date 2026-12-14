package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime
import java.time.ZoneOffset

/** rv120: a notice taken note of stays hidden while it reads the same, and is news again once it changes. Made-up texts. */
class NoticeAcksTest {
    private val end = OffsetDateTime.of(2026, 12, 20, 4, 0, 0, 0, ZoneOffset.ofHours(1))
    private val now = end.minusDays(3).toInstant().toEpochMilli()

    private fun sev(summary: String = "U6: Ersatzverkehr", text: String = "Zwischen Nordbahnhof und Südplatz fahren Busse.", until: OffsetDateTime? = end, id: String? = null) =
        Warning(summary, text, id = id, validUntil = until)

    private fun acksOf(vararg warnings: Warning): Map<String, Long> =
        warnings.associate { noticeAckKey(it) to noticeAckExpiry(it.validUntil, now) }

    @Test
    fun theKeyStaysAcrossRefreshes() {
        val first = sev()
        // Another refresh: other spaces, line breaks, case and punctuation, another backend's id, a stop.
        val again = sev(summary = "  u6 -  Ersatzverkehr ", text = "Zwischen Nordbahnhof\nund Südplatz  fahren Busse", id = "HIM_123")
            .copy(stop = Stop(id = "s1", name = "Nordbahnhof", latitude = null, longitude = null, distanceMeters = null))
        assertEquals(noticeAckKey(first), noticeAckKey(again))
        // The same end in another offset is the same instant.
        assertEquals(noticeAckKey(first), noticeAckKey(sev(until = end.withOffsetSameInstant(ZoneOffset.UTC))))
    }

    @Test
    fun theOrderOfTheNoticesDoesNotMatter() {
        val lift = Warning("Aufzug außer Betrieb", "Der Aufzug am Ausgang Nord ist gestört.")
        val detour = Warning("Umleitung", "Bus 100 wird umgeleitet.")
        val acks = acksOf(sev())
        val acknowledged = { w: Warning -> noticeAcknowledged(w, acks, now) }
        val one = alertingWarnings(listOf(sev(), lift, detour), stepFree = false, acknowledged = acknowledged)
        val other = alertingWarnings(listOf(detour, lift, sev(id = "x")), stepFree = false, acknowledged = acknowledged)
        assertEquals(listOf(detour), one)
        assertEquals(one.toSet(), other.toSet())
    }

    @Test
    fun aChangedNoticeIsNewsAgain() {
        val acks = acksOf(sev())
        assertTrue(noticeAcknowledged(sev(), acks, now))
        // New words, a new end, no end any more, another notice: not acknowledged.
        assertFalse(noticeAcknowledged(sev(text = "Zwischen Nordbahnhof und Westpark fahren Busse."), acks, now))
        assertFalse(noticeAcknowledged(sev(summary = "U6: Ersatzverkehr verlängert"), acks, now))
        assertFalse(noticeAcknowledged(sev(until = end.plusDays(7)), acks, now))
        assertFalse(noticeAcknowledged(Warning("Umleitung", "Bus 100 wird umgeleitet."), acks, now))
        assertNotEquals(noticeAckKey(sev()), noticeAckKey(sev().copy(original = "U6: rail replacement")))
    }

    @Test
    fun anAcknowledgementEnds() {
        assertEquals(end.toInstant().toEpochMilli() + NOTICE_ACK_END_SLACK_SECONDS * 1000, noticeAckExpiry(end, now))
        assertEquals(now + NOTICE_ACK_KEEP_MILLIS, noticeAckExpiry(null, now))
        // Another notice, naming no end (the same words would match the first, see theSameNoticeFromAnotherSourceStaysHidden).
        val open = sev(text = "Zwischen Nordbahnhof und Westpark fahren Busse.", until = null)
        val acks = acksOf(sev(), open)
        assertTrue(noticeAcknowledged(open, acks, now + NOTICE_ACK_KEEP_MILLIS - 1))
        assertFalse(noticeAcknowledged(open, acks, now + NOTICE_ACK_KEEP_MILLIS + 1))
        // After the end of the notice it is gone from the store.
        val later = noticeAckExpiry(end, now) + 1
        assertEquals(setOf(noticeAckKey(open)), prunedNoticeAcks(acks, later).keys)
        assertFalse(noticeAcknowledged(sev(), acks, later))
        assertTrue(prunedNoticeAcks(acks, now + NOTICE_ACK_KEEP_MILLIS + 1).isEmpty())
        // Bounded: the ones that last longest stay.
        val many = (0 until NOTICE_ACK_MAX + 10).associate { "k$it" to now + 1000L + it }
        val kept = prunedNoticeAcks(many, now)
        assertEquals(NOTICE_ACK_MAX, kept.size)
        assertTrue("k${NOTICE_ACK_MAX + 9}" in kept && "k0" !in kept)
    }

    @Test
    fun theWarningSignCountsNoAcknowledgedNotice() {
        val lift = Warning("Aufzug außer Betrieb", "Der Aufzug am Ausgang Nord ist gestört.")
        val detour = Warning("Umleitung", "Bus 100 wird umgeleitet.")
        val all = listOf(sev(), detour, lift)
        val acks = acksOf(sev(), lift)
        val acknowledged = { w: Warning -> noticeAcknowledged(w, acks, now) }
        assertEquals(listOf(detour), alertingWarnings(all, stepFree = false, acknowledged = acknowledged))
        assertEquals(listOf(detour), alertingWarnings(all, stepFree = true, acknowledged = acknowledged))
        assertFalse(warningAlerts(sev(), stepFree = false, acknowledged = acknowledged))
        // The lift notice acknowledged is not quiet either: it is in the line of the hidden ones.
        assertTrue(quietWarnings(all, stepFree = false, acknowledged = acknowledged).isEmpty())
        assertEquals(listOf(sev(), lift), acknowledgedWarnings(all, acknowledged))
        // Nothing acknowledged: as before.
        val none = { _: Warning -> false }
        assertEquals(listOf(sev(), detour), alertingWarnings(all, stepFree = false, acknowledged = none))
        assertEquals(listOf(lift), quietWarnings(all, stepFree = false, acknowledged = none, shown = true))
    }

    @Test
    fun theOverviewAndTheJourneyShareTheKey() {
        val warning = sev(id = "HIM_9")
        val item = Disruption(
            id = disruptionId(warning), summary = warning.summary, text = warning.text,
            lines = setOf("U6"), products = setOf("subway"), validUntil = end, providerIds = setOf("other-id"),
        )
        assertEquals(noticeAckKey(warning), noticeAckKey(item))
        val acks = mapOf(noticeAckKey(item) to noticeAckExpiry(item.validUntil, now))
        assertTrue(noticeAcknowledged(warning, acks, now))
        val other = item.copy(id = "o", summary = "Umleitung", text = "Bus 100 wird umgeleitet.")
        assertEquals(listOf(other), unacknowledged(listOf(item, other), acks, now))
        assertEquals(listOf(item, other), unacknowledged(listOf(item, other), emptyMap(), now))
    }

    @Test
    fun theSameNoticeFromAnotherSourceStaysHidden() {
        val acks = acksOf(sev())
        // One source names no end, another rounds it: the same notice.
        assertTrue(noticeAcknowledged(sev(until = null), acks, now))
        assertTrue(noticeAcknowledged(sev(until = end.plusMinutes(59)), acks, now))
        assertTrue(noticeAcknowledged(sev(until = end.minusDays(1)), acks, now))
        // Extended: news again.
        assertFalse(noticeAcknowledged(sev(until = end.plusHours(2)), acks, now))
        // Acknowledged without an end; now it names one.
        val open = acksOf(sev(until = null))
        assertTrue(noticeAcknowledged(sev(), open, now))
        // "Wieder anzeigen" takes every acknowledgement of these words, whatever end it was made with.
        val both = acks + open
        assertTrue(withoutWordsOf(both, noticeAckKey(sev(until = end.plusMinutes(30)))).isEmpty())
        val other = acksOf(Warning("Umleitung", "Bus 100 wird umgeleitet."))
        assertEquals(other, withoutWordsOf(both + other, noticeAckKey(sev())))
    }

    @Test
    fun theKeyIsTheSameInEitherLanguage() {
        val foreign = "Személyzethiány miatt a vonat késik, kérjük figyeljék a hangosbemondást."
        val asCame = Warning(foreign, "")
        val inGerman = Warning("Hinweis der Bahn (auf Ungarisch)", "", original = foreign)
        val inEnglish = Warning("Note from the railway (in Hungarian)", "", original = foreign)
        assertEquals(noticeAckKey(asCame), noticeAckKey(inGerman))
        assertEquals(noticeAckKey(inGerman), noticeAckKey(inEnglish))
        // Two different foreign notices shown with the same note stay two.
        assertNotEquals(noticeAckKey(inGerman), noticeAckKey(inGerman.copy(original = "Más szöveg a pályafelújításról.")))
    }

    @Test
    fun aCancellationRemarkCanNeverBeHidden() {
        val remarks = listOf(
            Warning("Fahrt fällt aus", ""),
            Warning("Halt entfällt", ""),
            Warning("Stop cancelled", ""),
            Warning("Ersatzverkehr mit Bussen", ""),
            Warning("RE1: Fällt aus", ""),
            Warning("Dieser Zug fällt heute zwischen Nordbahnhof und Südplatz aus.", ""),
            // A standard phrase put into the app's words.
            Warning("Fällt aus", "", original = "Törölve"),
        )
        for (remark in remarks) {
            assertFalse(remark.summary, noticeHideable(remark))
            // Even acknowledged (an older version, the same key): it raises the sign.
            val acks = mapOf(noticeAckKey(remark) to now + 1_000_000)
            assertFalse(remark.summary, noticeAcknowledged(remark, acks, now))
            assertEquals(listOf(remark), alertingWarnings(listOf(remark), stepFree = false) { noticeAcknowledged(it, acks, now) })
            val item = Disruption(id = "c", summary = remark.summary, text = remark.text, lines = emptySet(), products = emptySet(), original = remark.original)
            assertFalse(noticeHideable(item))
            assertEquals(listOf(item), unacknowledged(listOf(item), mapOf(noticeAckKey(item) to now + 1_000_000), now))
        }
        // Notices of a line, of works or of a lift stay hideable.
        assertTrue(noticeHideable(sev()))
        assertTrue(noticeHideable(Warning("Aufzug außer Betrieb", "Der Aufzug am Ausgang Nord ist gestört.")))
        val works = Warning(
            "U6: Bauarbeiten",
            "Vom 14. bis 20. Dezember fallen zwischen Nordbahnhof und Südplatz alle Züge aus. Ersatzverkehr mit Bussen, bitte planen Sie mehr Zeit ein.",
        )
        assertTrue(noticeHideable(works))
    }
}
