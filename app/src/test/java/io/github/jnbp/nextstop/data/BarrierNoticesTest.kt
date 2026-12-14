package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv149: "Hinweise zu Aufzügen und Barrieren" and "Ausblenden" in a notification. Made-up texts. */
class BarrierNoticesTest {
    private fun item(id: String, summary: String, text: String = "", until: OffsetDateTime? = null) =
        Disruption(id = id, summary = summary, text = text, lines = setOf("U9"), products = setOf("subway"), validUntil = until)

    private val lift = item("lift", "Aufzug außer Betrieb", "Der Aufzug zum Bahnsteig ist gestört.")
    private val escalator = item("esc", "Rolltreppe defekt")
    private val detour = item("detour", "Umleitung", "Die Linie wird umgeleitet.")
    private val replacement = item("sev", "Ersatzverkehr", "Bitte den Aufzug am Ausgang Süd nutzen.")

    @Test
    fun disruptionsAreSortedByTheirWords() {
        assertEquals(NoticeKind.Accessibility, disruptionKind(lift))
        assertEquals(NoticeKind.Accessibility, disruptionKind(escalator))
        assertEquals(NoticeKind.Disruption, disruptionKind(detour))
        // A real disruption that only mentions a lift stays a disruption.
        assertEquals(NoticeKind.Disruption, disruptionKind(replacement))
    }

    @Test
    fun stepFreeTravelAlwaysShowsThem() {
        assertTrue(accessNoticesShown(stepFree = true, wanted = false))
        assertTrue(accessNoticesShown(stepFree = true, wanted = true))
        assertTrue(accessNoticesShown(stepFree = false, wanted = true))
        assertFalse(accessNoticesShown(stepFree = false, wanted = false))
    }

    @Test
    fun offTheyLeaveCardsMapsAndTheOverview() {
        val all = listOf(lift, detour, escalator, replacement)
        assertEquals(listOf(detour, replacement), visibleDisruptions(all, shown = false))
        assertEquals(all, visibleDisruptions(all, shown = true))
    }

    @Test
    fun offTheQuietLineInAJourneyIsGoneToo() {
        val liftNotice = Warning("Aufzug außer Betrieb", "")
        val detourNotice = Warning("Umleitung", "Die Linie wird umgeleitet.")
        val none: (Warning) -> Boolean = { false }
        assertEquals(listOf(liftNotice), quietWarnings(listOf(liftNotice, detourNotice), stepFree = false, acknowledged = none, shown = true))
        assertTrue(quietWarnings(listOf(liftNotice, detourNotice), stepFree = false, acknowledged = none, shown = false).isEmpty())
        // The sign stays as it was: a detour raises it, a lift only for step-free travel.
        assertEquals(listOf(detourNotice), alertingWarnings(listOf(liftNotice, detourNotice), stepFree = false, acknowledged = none))
    }

    @Test
    fun liftsAreNotifiedOnlyForStepFreeTravel() {
        val all = listOf(lift, detour, escalator)
        assertEquals(listOf(detour), pushedDisruptions(all, stepFree = false))
        assertEquals(all, pushedDisruptions(all, stepFree = true))
    }

    @Test
    fun hidingFromTheNotificationIsLikeHidingInTheApp() {
        val now = 1_800_000_000_000L
        val until = OffsetDateTime.of(2027, 1, 20, 12, 0, 0, 0, ZoneOffset.UTC)
        val ends = item("end", "Umleitung", "Die Linie wird umgeleitet.", until)
        val request = disruptionHideRequest(listOf(ends, detour, ends), now)
        // Each notice once, by the key the app uses, to the end the app would give it.
        assertEquals(listOf(noticeAckKey(ends), noticeAckKey(detour)), request.map { it.first })
        assertEquals(noticeAckExpiry(until, now), request[0].second)
        val acks = noticeAcksWithHidden(emptyMap(), request, now)
        assertTrue(noticeAcknowledged(ends, acks, now))
        assertTrue(noticeAcknowledged(detour, acks, now))
        assertFalse(noticeAcknowledged(lift, acks, now))
        // A second tap (or the same notification again) changes nothing.
        assertEquals(acks, noticeAcksWithHidden(acks, request, now))
        // Changed words are another notice: shown again.
        assertFalse(noticeAcknowledged(detour.copy(text = "Die Linie wird ab morgen umgeleitet."), acks, now))
    }

    @Test
    fun aHiddenNoticeStaysAtLeastADay() {
        val now = 1_800_000_000_000L
        val past = OffsetDateTime.of(2020, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC)
        val old = item("old", "Umleitung", "Vorbei.", past)
        val acks = noticeAcksWithHidden(emptyMap(), disruptionHideRequest(listOf(old), now), now)
        assertTrue(acks.values.single() >= now + NOTICE_ACK_MIN_KEEP_MILLIS)
    }

    @Test
    fun aCancellationCannotBeHiddenFromTheNotification() {
        val cancelled = item("c", "Fahrt fällt aus", "Die Fahrt fällt aus.")
        assertEquals(noticeHideable(cancelled), disruptionHideRequest(listOf(cancelled), 0L).isNotEmpty())
    }
}
