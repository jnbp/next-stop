package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The disruptions on the user's ways in short for the watch's tile "Störungen" (see WatchWayNotices.kt). */
class WatchWayNoticesTest {
    private val now = OffsetDateTime.of(2026, 11, 20, 12, 0, 0, 0, ZoneOffset.ofHours(1))
    private val nowMillis = now.toInstant().toEpochMilli()
    private val minute = 60_000L

    private fun notice(id: String, summary: String, text: String, vararg runs: Pair<String, String>) = Disruption(
        id = id,
        summary = summary,
        text = text,
        lines = runs.map { it.first }.toSortedSet(),
        products = runs.map { it.second }.toSet(),
        carriers = runs.map { NoticeLine(it.first, it.second) },
    )

    private val tram = notice("a", "Umleitung", "Tram M27: Umleitung zwischen A und B wegen Bauarbeiten am Gleis.", "M27" to "tram")
    private val suburban = notice("b", "Bauarbeiten", "Zwischen C und D fahren keine Züge, Ersatzverkehr mit Bussen.", "S41" to "suburban", "S42" to "suburban", "S8" to "suburban")
    private val subway = notice("c", "Halt entfällt", "U2: Kein Halt in E wegen Bauarbeiten am Bahnsteig.", "U2" to "subway")

    @Test
    fun nothingLookedAtLatelyIsNotKnownRatherThanAllWell() {
        assertNull(watchWayNotices(emptyList(), nowMillis, now))
        val old = WayNoticeSource(nowMillis - WATCH_WAY_NOTICES_MAX_AGE_MILLIS - minute, listOf(tram))
        assertNull(watchWayNotices(listOf(old), nowMillis, now))
    }

    @Test
    fun freshWaysWithoutNoticesAreAllWell() {
        val found = watchWayNotices(listOf(WayNoticeSource(nowMillis - 5 * minute, emptyList())), nowMillis, now)
        assertEquals(WatchWayNotices(nowMillis - 5 * minute, emptyList()), found)
    }

    @Test
    fun onlyFreshWaysCountEachNoticeOnceInTheirOrder() {
        val found = watchWayNotices(
            listOf(
                WayNoticeSource(nowMillis - 20 * minute, listOf(subway, tram)),
                WayNoticeSource(nowMillis - WATCH_WAY_NOTICES_MAX_AGE_MILLIS - minute, listOf(suburban)),
                WayNoticeSource(nowMillis - 2 * minute, listOf(tram.copy(lines = sortedSetOf("M27", "M10")))),
            ),
            nowMillis,
            now,
        )!!
        assertEquals(listOf("U2", "M27"), found.notices.map { it.line })
        // The newest look at a way the summary was made of.
        assertEquals(nowMillis - 2 * minute, found.checkedMillis)
    }

    @Test
    fun noticesOverOrNotBegunAreLeftOut() {
        val over = tram.copy(validUntil = now.minusMinutes(1))
        val later = subway.copy(validFrom = now.plusHours(3))
        val holds = suburban.copy(validFrom = now.minusDays(1), validUntil = now.plusDays(1))
        val found = watchWayNotices(listOf(WayNoticeSource(nowMillis, listOf(over, later, holds))), nowMillis, now)!!
        assertEquals(listOf("Bauarbeiten"), found.notices.map { it.title })
    }

    @Test
    fun aNoticeNamesAtMostTwoLinesAndTheKindOfTheFirst() {
        val short = watchWayNotice(suburban)!!
        assertEquals("S41, S42", short.line)
        assertEquals("suburban", short.product)
        assertEquals("Bauarbeiten", short.title)
        assertEquals("Zwischen C und D fahren keine Züge, Ersatzverkehr mit Bussen.", short.body)
    }

    @Test
    fun aNoticeWithoutHeadlineTakesItsTextAsTitleAndNoBody() {
        val bare = notice("d", "", "Aufzug außer Betrieb.")
        val short = watchWayNotice(bare)!!
        assertEquals("Aufzug außer Betrieb.", short.title)
        assertEquals("", short.body)
        assertEquals("", short.line)
        assertNull(watchWayNotice(notice("e", " ", " ")))
    }

    @Test
    fun theSummaryStaysSmall() {
        val long = (1..20).map { notice("n$it", "Störung $it " + "x".repeat(300), "Text " + "y ".repeat(800), "U$it" to "subway") }
        val found = watchWayNotices(listOf(WayNoticeSource(nowMillis, long)), nowMillis, now)!!
        assertEquals(WATCH_WAY_NOTICES_MAX, found.notices.size)
        assertTrue(found.notices.all { it.title.length <= WATCH_NOTICE_TITLE_MAX && it.body.length <= WATCH_WAY_NOTICE_BODY_MAX })
        val bytes = found.notices.sumOf { (it.line + it.product + it.title + it.body).toByteArray(Charsets.UTF_8).size + 40 }
        assertTrue("$bytes", bytes < 4_000)
    }
}
