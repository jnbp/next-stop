package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchNoticesTest {
    private val detour = Warning("Störung.", "Wegen eines Einsatzes fahren die Busse eine Umleitung.", id = "1")
    private val lift = Warning("Aufzug", "Der Aufzug ist außer Betrieb.", id = "2", code = "bf")

    @Test
    fun aNoticeOfManyRunsIsSentOnce() {
        val table = watchNoticeTable(listOf(listOf(detour), listOf(detour), emptyList()), stepFree = false)
        assertEquals(listOf("Störung." to "Wegen eines Einsatzes fahren die Busse eine Umleitung."), table.notices)
        assertEquals(listOf(listOf(0), listOf(0), emptyList<Int>()), table.places)
    }

    @Test
    fun liftsOnlyForStepFreeTravel() {
        assertEquals(emptyList<Pair<String, String>>(), watchNoticeTable(listOf(listOf(lift)), stepFree = false).notices)
        assertEquals(1, watchNoticeTable(listOf(listOf(lift)), stepFree = true).notices.size)
    }

    @Test
    fun theAnswerStaysSmall() {
        val many = (1..20).map { Warning("Notice $it", "x ".repeat(2_000), id = "$it") }
        val table = watchNoticeTable(listOf(many), stepFree = false)
        assertEquals(WATCH_NOTICES_MAX, table.notices.size)
        assertTrue(table.notices.all { it.second.length <= WATCH_NOTICE_BODY_MAX })
        assertEquals((0 until WATCH_NOTICES_MAX).toList(), table.places.single())
    }

    @Test
    fun aTextIsCutAtASpace() {
        assertEquals("aaaa bbbb…", cutNotice("aaaa bbbb cccc", 12))
        assertEquals("short", cutNotice("short", 12))
    }
}
