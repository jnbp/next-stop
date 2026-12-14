package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv130: a notice nobody took note of still raises the sign; one hide for the map and the rest; the overview away from Berlin. */
class NoticeSignTest {
    private val notice = Warning("U6: Bauarbeiten", "Zwischen Kurt-Schumacher-Platz und Alt-Tegel fahren Busse statt Bahnen, bitte mehr Zeit einplanen.")

    @Test
    fun anUnacknowledgedNoticeRaisesTheSign() {
        // The store as at the start (nothing taken note of): the default check of the badge and the stripe.
        assertTrue(warningAlerts(notice, stepFree = false))
        assertEquals(listOf(notice), alertingWarnings(listOf(notice), stepFree = false))
        assertFalse(noticeAcknowledged(notice, emptyMap()))
        // Acknowledgements of other notices change nothing.
        val other = Warning("S1: Weichenstörung", "Unregelmäßige Abstände.")
        val acks = mapOf(noticeAckKey(other) to System.currentTimeMillis() + 60_000)
        assertEquals(listOf(notice), alertingWarnings(listOf(notice, other), stepFree = false) { noticeAcknowledged(it, acks) })
    }

    @Test
    fun onlyTheNoticeTakenNoteOfGoesQuiet() {
        val acks = mapOf(noticeAckKey(notice) to System.currentTimeMillis() + 60_000)
        assertTrue(alertingWarnings(listOf(notice), stepFree = false) { noticeAcknowledged(it, acks) }.isEmpty())
        assertEquals(listOf(notice), acknowledgedWarnings(listOf(notice)) { noticeAcknowledged(it, acks) })
    }

    private fun item(id: String, summary: String) = Disruption(id = id, summary = summary, text = "", lines = emptySet(), products = emptySet())

    @Test
    fun hiddenFromTheMapBeforeBecomesTakenNoteOf() {
        val hidden = listOf(HiddenNotice("a", "Umleitung", lastSeen = 0), HiddenNotice("b", "Aufzug", lastSeen = 0), HiddenNotice("c", "Fahrt fällt aus", lastSeen = 0))
        val known = listOf(item("a", "Umleitung der Linie M10 wegen Bauarbeiten"), item("c", "Fahrt fällt aus"))
        val (acknowledge, left) = migratedMapHidden(hidden, known)
        // "a" is hidden everywhere now; "b" waits until it is seen; "c" (a cancellation remark) can never be hidden.
        assertEquals(listOf("a"), acknowledge.map { it.id })
        assertEquals(listOf("b"), left.map { it.id })
        assertEquals(emptyList<Disruption>() to emptyList<HiddenNotice>(), migratedMapHidden(emptyList(), known))
    }

    @Test
    fun berlinsLargeStationsOnlyNearBerlin() {
        assertTrue(berlinOverviewWanted(emptyList()))
        assertTrue(berlinOverviewWanted(listOf(52.52 to 13.40)))
        // Potsdam, and Budapest with home in Berlin.
        assertTrue(berlinOverviewWanted(listOf(52.39 to 13.06)))
        assertTrue(berlinOverviewWanted(listOf(47.4979 to 19.0402, 52.52 to 13.40)))
        // Budapest, Lisbon, Munich: their own large stations only.
        assertFalse(berlinOverviewWanted(listOf(47.4979 to 19.0402)))
        assertFalse(berlinOverviewWanted(listOf(38.7223 to -9.1393)))
        assertFalse(berlinOverviewWanted(listOf(48.1374 to 11.5755)))
    }
}
