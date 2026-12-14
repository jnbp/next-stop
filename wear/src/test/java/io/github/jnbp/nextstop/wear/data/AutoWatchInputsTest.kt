package io.github.jnbp.nextstop.wear.data

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoWatchInputsTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val minute = 60_000L

    private fun time(text: String): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    // A Wednesday noon.
    private val now = time("2026-11-18T12:00")
    private val start = AutoPoint(52.545, 13.353)
    private val target = Place("dest-a", "Ziel", 52.52, 13.387)

    private fun habit(days: Int, weekend: Boolean = false, saved: Boolean = false, lastAt: Long = time("2026-11-17T12:05"), minuteOfDay: Int = 12 * 60) =
        SyncedHabit(start, target, "Ziel", minuteOfDay, weekend, days, saved, lastAt)

    @Test
    fun theNextAppointmentNeedsALocationAndAFutureStart() {
        val list = listOf(
            SyncedAppointment("Gone", "Alexanderplatz", now - minute),
            SyncedAppointment("No place", " ", now + 5 * minute),
            SyncedAppointment("Later", "Hauptbahnhof", now + 90 * minute),
            SyncedAppointment("Training", "Sportplatz", now + 40 * minute),
        )
        assertEquals("Training", nextAppointment(list, now)?.title)
        assertNull(nextAppointment(emptyList(), now))
    }

    @Test
    fun aHabitBecomesOneUsePerDayOfItsKindBeforeToday() {
        val uses = habitUses(listOf(habit(days = 3)), now, zone)
        assertEquals(3, uses.size)
        val days = uses.map { java.time.Instant.ofEpochMilli(it.at).atZone(zone) }
        // From the day it was last taken on (Tuesday), weekdays back: Tue, Mon, Fri.
        assertEquals(listOf(17, 16, 13), days.map { it.dayOfMonth })
        assertTrue(days.all { it.hour == 12 && it.minute == 0 })
        assertTrue(uses.all { it.routeKey == "dest-a" && it.start == start && it.end == AutoPoint(52.52, 13.387) })
    }

    @Test
    fun aWeekendHabitUsesWeekendDaysAndNeverToday() {
        val uses = habitUses(listOf(habit(days = 2, weekend = true, lastAt = now)), now, zone)
        assertEquals(listOf(15, 14), uses.map { java.time.Instant.ofEpochMilli(it.at).atZone(zone).dayOfMonth })
    }

    @Test
    fun habitUsesStayWithinTheAgeOfHabits() {
        val uses = habitUses(listOf(habit(days = 200)), now, zone)
        assertTrue(uses.all { now - it.at < HABIT_MAX_AGE_DAYS * 24 * 60 * minute })
        assertTrue(uses.size in 30..45)
    }

    @Test
    fun theSummaryGivesTheSameHabitAsThePhone() {
        val habits = listOf(habit(days = 2))
        val inputs = AutoInputs(
            now = now,
            zone = zone,
            position = AutoPosition(AutoPoint(52.5451, 13.3531), now - minute, 20f),
            uses = habitUses(habits, now, zone),
            saved = habitSaved(habits),
        )
        assertEquals(AutoDecision(AutoKind.Habit, routeKey = "dest-a"), decideAuto(inputs))
        // One day is no habit, unless the way is saved.
        val one = listOf(habit(days = 1))
        assertEquals(AutoKind.Nearby, decideAuto(inputs.copy(uses = habitUses(one, now, zone), saved = habitSaved(one))).kind)
        val saved = listOf(habit(days = 1, saved = true))
        assertEquals(AutoKind.Habit, decideAuto(inputs.copy(uses = habitUses(saved, now, zone), saved = habitSaved(saved))).kind)
    }

    @Test
    fun theHabitOfAWayIsTheOneTakenLast() {
        val older = habit(days = 2, lastAt = time("2026-11-10T08:00"))
        val newer = habit(days = 2, lastAt = time("2026-11-17T18:00"), minuteOfDay = 18 * 60)
        assertEquals(newer, habitOf(listOf(older, newer), "dest-a"))
        assertNull(habitOf(listOf(older), "dest-b"))
    }
}
