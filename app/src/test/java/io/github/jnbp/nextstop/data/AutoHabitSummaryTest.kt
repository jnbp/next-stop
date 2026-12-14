package io.github.jnbp.nextstop.data

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoHabitSummaryTest {
    private val zone = ZoneId.of("Europe/Berlin")

    private fun time(text: String): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    // A Wednesday noon; uses start near a point well away from any home.
    private val now = time("2026-11-18T12:00")
    private val start = AutoPoint(52.54512, 13.35309)

    private fun use(key: String, at: String, from: AutoPoint = start) = AutoRouteUse(key, from, time(at), AutoPoint(52.52, 13.387))

    @Test
    fun usesBecomeOneHabitPerWayStartKindOfDayAndTime() {
        val uses = listOf(
            use("dest-a", "2026-11-16T08:05"),
            use("dest-a", "2026-11-17T07:55"),
            use("dest-a", "2026-11-17T08:10"),
            // The same way at another time of day, and on a weekend.
            use("dest-a", "2026-11-16T17:00"),
            use("dest-a", "2026-11-17T17:20"),
            use("dest-a", "2026-11-14T10:00"),
            use("dest-a", "2026-11-15T10:20"),
        )
        val summary = autoHabitSummary(uses, emptyList(), now, zone)
        assertEquals(3, summary.size)
        val morning = summary.first { !it.weekend && it.minuteOfDay < 12 * 60 }
        assertEquals(2, morning.days)
        assertEquals(8 * 60 + 2, morning.minuteOfDay)
        assertEquals(AutoPoint(52.545, 13.353), morning.start)
        assertEquals(time("2026-11-17T08:10"), morning.lastAt)
        assertTrue(summary.any { it.weekend && it.days == 2 })
        assertTrue(summary.any { !it.weekend && it.minuteOfDay == 17 * 60 + 10 })
    }

    @Test
    fun oneDayIsLeftOutUnlessTheWayIsSavedFromThere() {
        val uses = listOf(use("dest-a", "2026-11-17T08:00"), use("dest-b", "2026-11-17T09:00"))
        val saved = listOf(AutoSavedRoute("dest-b", AutoPoint(52.546, 13.354)), AutoSavedRoute("dest-a", AutoPoint(52.60, 13.30)))
        val summary = autoHabitSummary(uses, saved, now, zone)
        assertEquals(listOf("dest-b"), summary.map { it.routeKey })
        assertTrue(summary.single().saved)
        assertTrue(autoHabitSummary(uses, listOf(AutoSavedRoute("dest-a", null)), now, zone).single().saved)
    }

    @Test
    fun oldAndFutureUsesAreLeftOutAndTheListIsShort() {
        val old = listOf(use("dest-a", "2026-09-01T08:00"), use("dest-a", "2026-09-02T08:00"))
        assertTrue(autoHabitSummary(old, emptyList(), now, zone).isEmpty())
        val many = (0 until 30).flatMap { index ->
            listOf(use("dest-$index", "2026-11-16T08:00"), use("dest-$index", "2026-11-17T08:00"))
        } + use("dest-top", "2026-11-13T08:00") + use("dest-top", "2026-11-16T08:00") + use("dest-top", "2026-11-17T08:00")
        val summary = autoHabitSummary(many, emptyList(), now, zone)
        assertEquals(HABIT_SUMMARY_MAX, summary.size)
        assertEquals("dest-top", summary.first().routeKey)
        assertFalse(summary.any { it.days < HABIT_MIN_DAYS })
    }

    @Test
    fun startsAreRoundedToAboutAHundredMetres() {
        val rounded = roundedStart(AutoPoint(52.54549, 13.35351))
        assertEquals(AutoPoint(52.545, 13.354), rounded)
        assertTrue(autoDistanceMeters(rounded, AutoPoint(52.54549, 13.35351)) < 100.0)
    }
}
