package io.github.jnbp.nextstop.wear.tile

import io.github.jnbp.nextstop.wear.data.RunNotice
import io.github.jnbp.nextstop.wear.data.SyncedWayNotice
import io.github.jnbp.nextstop.wear.data.SyncedWayNotices
import io.github.jnbp.nextstop.wear.data.parseWayNotices
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The tile "Störungen": what it shows of the notices the phone sent, and the rows (see WayNoticeView.kt). */
class WayNoticeViewTest {
    private val now = 1_000_000_000L
    private val minute = 60_000L

    private val suburban = SyncedWayNotice("S41", "suburban", "Bauarbeiten", "Zwischen A und B fahren keine Züge.")
    private val subway = SyncedWayNotice("U9", "subway", "U9: Halt entfällt", "Kein Halt in C.")
    private val lift = SyncedWayNotice("", "", "Aufzug außer Betrieb", "")
    private val tram = SyncedWayNotice("M27", "tram", "Tram M27: Umleitung", "Zwischen D und E.")

    @Test
    fun nothingFromThePhoneOrOldDataIsUnknownNotAllWell() {
        assertEquals(WayNoticeView.Unknown, wayNoticeView(null, now))
        val old = SyncedWayNotices(now - WAY_NOTICE_MAX_AGE_MILLIS - minute, emptyList())
        assertEquals(WayNoticeView.Unknown, wayNoticeView(old, now))
    }

    @Test
    fun freshWithoutNoticesIsAllClear() {
        assertEquals(WayNoticeView.Clear, wayNoticeView(SyncedWayNotices(now - 10 * minute, emptyList()), now))
    }

    @Test
    fun upToThreeRowsThenTwoAndTheRestCounted() {
        val three = wayNoticeView(SyncedWayNotices(now, listOf(suburban, subway, lift)), now)
        assertEquals(WayNoticeView.Rows(listOf("S41 · Bauarbeiten", "U9 · Halt entfällt", "Aufzug außer Betrieb"), 0), three)
        val four = wayNoticeView(SyncedWayNotices(now, listOf(suburban, subway, lift, tram)), now)
        assertEquals(WayNoticeView.Rows(listOf("S41 · Bauarbeiten", "U9 · Halt entfällt"), 2), four)
        val oneRow = wayNoticeView(SyncedWayNotices(now, listOf(suburban, subway)), now, maxRows = 1)
        assertEquals(WayNoticeView.Rows(listOf("S41 · Bauarbeiten"), 1), oneRow)
    }

    @Test
    fun theLinesInFrontOfAHeadlineGoWhenTheRowNamesThem() {
        assertEquals("Halt entfällt", shortNoticeTitle("U9", "U9: Halt entfällt"))
        assertEquals("Umleitung", shortNoticeTitle("M27", "Tram M27: Umleitung"))
        assertEquals("Umleitung", shortNoticeTitle("M45, 245", "Bus M45, 245: Umleitung"))
        // Another line, a line only as part of a word, or nothing after the colon: unchanged.
        assertEquals("U2: Halt entfällt", shortNoticeTitle("U9", "U2: Halt entfällt"))
        assertEquals("S410: Bauarbeiten", shortNoticeTitle("S41", "S410: Bauarbeiten"))
        assertEquals("U9:", shortNoticeTitle("U9", "U9:"))
        assertEquals("Hinweis: U9 hält nicht", shortNoticeTitle("", "Hinweis: U9 hält nicht"))
    }

    @Test
    fun aLongHeadlineIsCutAtAWord() {
        val long = SyncedWayNotice("S1", "suburban", "Ersatzverkehr mit Bussen zwischen Nordbahnhof und Wannsee wegen Bauarbeiten", "")
        val row = wayNoticeRow(long)
        assertEquals("S1 · Ersatzverkehr mit Bussen…", row)
        assertEquals(true, row.length <= WAY_NOTICE_ROW_TITLE_MAX + "S1 · ".length)
    }

    @Test
    fun theDetailsNameTheLinesAndKeepTheWholeText() {
        val details = wayNoticeDetails(SyncedWayNotices(now, listOf(subway, lift)))
        assertEquals(listOf(RunNotice("U9 · Halt entfällt", "Kein Halt in C."), RunNotice("Aufzug außer Betrieb", "")), details)
        assertEquals(emptyList<RunNotice>(), wayNoticeDetails(null))
    }

    @Test
    fun thePhonesSummaryIsReadAsItIsWritten() {
        val json = JSONObject(
            """{"checked": 123, "items": [
                {"line": "S41, S42", "product": "suburban", "title": "Bauarbeiten", "body": "Keine Züge."},
                {"line": "", "product": "", "title": "", "body": "Nur Text."},
                {"line": "U9", "title": "", "body": ""}
            ]}""",
        )
        val parsed = parseWayNotices(json)
        assertEquals(
            SyncedWayNotices(
                123,
                listOf(SyncedWayNotice("S41, S42", "suburban", "Bauarbeiten", "Keine Züge."), SyncedWayNotice("", "", "Nur Text.", "")),
            ),
            parsed,
        )
        assertEquals(SyncedWayNotices(5, emptyList()), parseWayNotices(JSONObject("""{"checked": 5, "items": []}""")))
        assertNull(parseWayNotices(null))
        assertNull(parseWayNotices(JSONObject("""{"items": []}""")))
    }
}
