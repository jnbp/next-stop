package io.github.jnbp.nextstop.data

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class AppointmentSearchTest {
    private val zone = ZoneId.of("Europe/Berlin")

    private fun at(hour: Int, minute: Int = 0, day: Int = 20): Long =
        ZonedDateTime.of(2026, 11, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private data class Item(val name: String, val begin: Long)

    @Test
    fun dayStartsAtLocalMidnight() {
        assertEquals(at(0), startOfDayMillis(at(15, 30), zone))
        assertEquals(at(0), startOfDayMillis(at(0), zone))
    }

    @Test
    fun upcomingFirstThenAllOfTodayLatestFirst() {
        val now = at(15)
        val items = listOf(
            Item("yesterday", at(18, day = 19)),
            Item("morning", at(8)),
            Item("noon", at(12)),
            Item("lunch", at(13)),
            Item("now", at(15)),
            Item("evening", at(19)),
            Item("tomorrow", at(9, day = 21)),
        )
        val ordered = appointmentsForSearch(items, now, startOfDayMillis(now, zone)) { it.begin }
        assertEquals(listOf("now", "evening", "tomorrow", "lunch", "noon", "morning"), ordered.map { it.name })
    }

    @Test
    fun keepsAppointmentsLongOver() {
        // Over for hours, more than the start card keeps (60 min, at most 2), still found.
        val now = at(23, 30)
        val items = listOf(Item("a", at(7)), Item("b", at(9)), Item("c", at(11)))
        val ordered = appointmentsForSearch(items, now, startOfDayMillis(now, zone)) { it.begin }
        assertEquals(listOf("c", "b", "a"), ordered.map { it.name })
    }

    @Test
    fun emptyStaysEmpty() {
        assertEquals(emptyList<Item>(), appointmentsForSearch(emptyList<Item>(), at(12), at(0)) { it.begin })
    }
}
