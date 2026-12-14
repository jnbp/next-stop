package io.github.jnbp.nextstop.wear.data

// Twin of app/src/test/java/io/github/jnbp/nextstop/data/AutoChoiceTest.kt: the same tests of the twin of decideAuto.

import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoChoiceTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val minute = 60_000L

    // A Wednesday, the Monday before, and the Saturday after.
    private fun at(day: Int, hour: Int, min: Int = 0): Long =
        ZonedDateTime.of(2026, 11, day, hour, min, 0, 0, zone).toInstant().toEpochMilli()

    private val wednesday = 18
    private val saturday = 21

    // Points well apart: a home, a workplace, a stop in between.
    private val home = AutoPoint(52.5693, 13.4020)
    private val work = AutoPoint(52.5219, 13.4132)
    private val elsewhere = AutoPoint(52.5450, 13.3530)

    /** A point about [meters] north of [point]. */
    private fun north(point: AutoPoint, meters: Double) = AutoPoint(point.latitude + meters / 111_195.0, point.longitude)

    private fun here(point: AutoPoint, now: Long, ageMinutes: Long = 1, accuracy: Float? = 20f) =
        AutoPosition(point, now - ageMinutes * minute, accuracy)

    private fun inputs(
        now: Long,
        position: AutoPosition? = null,
        tripRunning: Boolean = false,
        appointment: AutoAppointment? = null,
        nearestStop: AutoStop? = null,
        uses: List<AutoRouteUse> = emptyList(),
        saved: List<AutoSavedRoute> = emptyList(),
        withPlaces: Boolean = true,
    ) = AutoInputs(
        now = now,
        zone = zone,
        tripRunning = tripRunning,
        appointment = appointment,
        home = if (withPlaces) home else null,
        work = if (withPlaces) work else null,
        position = position,
        nearestStop = nearestStop,
        uses = uses,
        saved = saved,
    )

    @Test
    fun sampleDaysAreWhatTheTestsAssume() {
        assertEquals(DayOfWeek.WEDNESDAY, ZonedDateTime.of(2026, 11, wednesday, 8, 0, 0, 0, zone).dayOfWeek)
        assertEquals(DayOfWeek.SATURDAY, ZonedDateTime.of(2026, 11, saturday, 8, 0, 0, 0, zone).dayOfWeek)
    }

    // 1. Trip

    @Test
    fun followedTripWinsOverEverything() {
        val now = at(wednesday, 8, 20)
        val decision = decideAuto(
            inputs(
                now,
                position = here(home, now),
                tripRunning = true,
                appointment = AutoAppointment(now + 30 * minute, now + 5 * minute),
                nearestStop = AutoStop("Stop", north(home, 50.0)),
            ),
        )
        assertEquals(AutoKind.Trip, decision.kind)
    }

    // 2. and 6. Appointment

    @Test
    fun appointmentLeavingWithinAnHourComesFirstAndProminent() {
        val now = at(wednesday, 12, 0)
        val decision = decideAuto(
            inputs(
                now,
                position = here(elsewhere, now),
                appointment = AutoAppointment(now + 90 * minute, now + 45 * minute),
                nearestStop = AutoStop("Stop", north(elsewhere, 30.0)),
                uses = habitUses(elsewhere, wednesday, 12, 0),
            ),
        )
        assertEquals(AutoKind.Appointment, decision.kind)
        assertTrue(decision.soon)
    }

    @Test
    fun appointmentLeavingWithinTwoHoursYieldsToStopButNotToNearHome() {
        val now = at(wednesday, 12, 0)
        val appointment = AutoAppointment(now + 150 * minute, now + 100 * minute)
        val atStop = decideAuto(inputs(now, position = here(elsewhere, now), appointment = appointment, nearestStop = AutoStop("Stop", north(elsewhere, 60.0))))
        assertEquals(AutoKind.AtStop, atStop.kind)
        val nearHome = decideAuto(inputs(now, position = here(north(home, 200.0), now), appointment = appointment))
        assertEquals(AutoKind.Appointment, nearHome.kind)
        assertFalse(nearHome.soon)
    }

    @Test
    fun appointmentFarAheadIsNotShown() {
        val now = at(wednesday, 12, 0)
        val decision = decideAuto(inputs(now, position = here(elsewhere, now), appointment = AutoAppointment(now + 5 * 60 * minute, now + 4 * 60 * minute)))
        assertEquals(AutoKind.Nearby, decision.kind)
    }

    @Test
    fun appointmentWithoutWayCountsFromItsStart() {
        val now = at(wednesday, 12, 0)
        assertEquals(AutoKind.Appointment, decideAuto(inputs(now, appointment = AutoAppointment(now + 50 * minute, null))).kind)
        assertEquals(50L, appointmentLeaveMinutes(AutoAppointment(now + 50 * minute, null), now))
    }

    @Test
    fun leaveTimeJustPassedStillShowsUntilTheStart() {
        val now = at(wednesday, 12, 0)
        val decision = decideAuto(inputs(now, appointment = AutoAppointment(now + 20 * minute, now - 3 * minute)))
        assertEquals(AutoKind.Appointment, decision.kind)
        assertTrue(decision.soon)
    }

    @Test
    fun appointmentThatBegunIsNoLongerShown() {
        val now = at(wednesday, 12, 0)
        assertNull(appointmentLeaveMinutes(AutoAppointment(now - minute, now - 30 * minute), now))
        assertEquals(AutoKind.Nearby, decideAuto(inputs(now, appointment = AutoAppointment(now - minute, now - 30 * minute))).kind)
    }

    // 3. Habit

    /** Uses of the way "R" from [start] on the Monday and Tuesday before [day] at [hour]:[min]. */
    private fun habitUses(start: AutoPoint, day: Int, hour: Int, min: Int, key: String = "R", end: AutoPoint? = work) =
        listOf(AutoRouteUse(key, start, at(day - 2, hour, min), end), AutoRouteUse(key, start, at(day - 1, hour, min), end))

    @Test
    fun wayTakenOnTwoDaysAroundThisTimeFromHereIsAHabit() {
        val now = at(wednesday, 8, 20)
        val decision = decideAuto(
            inputs(now, position = here(north(home, 100.0), now), uses = habitUses(north(home, 250.0), wednesday, 8, 0)),
        )
        assertEquals(AutoKind.Habit, decision.kind)
        assertEquals("R", decision.routeKey)
    }

    @Test
    fun habitComesBeforeAStopAndTheCommute() {
        val now = at(wednesday, 8, 20)
        val decision = decideAuto(
            inputs(
                now,
                position = here(home, now),
                nearestStop = AutoStop("Stop", north(home, 40.0)),
                uses = habitUses(home, wednesday, 8, 10),
            ),
        )
        assertEquals(AutoKind.Habit, decision.kind)
    }

    @Test
    fun oneDayIsNoHabitUnlessTheWayIsSaved() {
        val now = at(wednesday, 18, 0)
        val once = listOf(AutoRouteUse("R", elsewhere, at(wednesday - 1, 18, 10), work))
        assertEquals(AutoKind.Nearby, decideAuto(inputs(now, position = here(elsewhere, now), uses = once, withPlaces = false)).kind)
        val saved = listOf(AutoSavedRoute("R", north(elsewhere, 100.0)))
        assertEquals(AutoKind.Habit, decideAuto(inputs(now, position = here(elsewhere, now), uses = once, saved = saved, withPlaces = false)).kind)
        // A saved way that starts elsewhere does not help.
        val far = listOf(AutoSavedRoute("R", north(elsewhere, 3000.0)))
        assertEquals(AutoKind.Nearby, decideAuto(inputs(now, position = here(elsewhere, now), uses = once, saved = far, withPlaces = false)).kind)
    }

    @Test
    fun usesOfOneDayAndOfTodayCountOnce() {
        val now = at(wednesday, 18, 0)
        val sameDay = listOf(
            AutoRouteUse("R", elsewhere, at(wednesday - 1, 17, 50), work),
            AutoRouteUse("R", elsewhere, at(wednesday - 1, 18, 5), work),
            AutoRouteUse("R", elsewhere, at(wednesday, 17, 40), work),
        )
        assertNull(habitRoute(inputs(now, uses = sameDay), here(elsewhere, now)))
    }

    @Test
    fun habitNeedsAboutThisTimeOfDay() {
        val now = at(wednesday, 8, 20)
        assertNull(habitRoute(inputs(now, uses = habitUses(elsewhere, wednesday, 9, 10)), here(elsewhere, now)))
        assertEquals("R", habitRoute(inputs(now, uses = habitUses(elsewhere, wednesday, 9, 5)), here(elsewhere, now)))
    }

    @Test
    fun habitAroundMidnight() {
        val now = at(wednesday, 0, 10)
        val uses = listOf(
            AutoRouteUse("N", elsewhere, at(wednesday - 2, 23, 50), home),
            AutoRouteUse("N", elsewhere, at(wednesday - 3, 23, 45), home),
        )
        assertEquals("N", habitRoute(inputs(now, uses = uses), here(elsewhere, now)))
        assertEquals(20, minutesApart(23 * 60 + 50, 10))
    }

    @Test
    fun weekdayHabitsDoNotCountOnTheWeekend() {
        val now = at(saturday, 8, 20)
        assertNull(habitRoute(inputs(now, uses = habitUses(elsewhere, wednesday, 8, 20)), here(elsewhere, now)))
        val weekend = listOf(
            AutoRouteUse("W", elsewhere, at(saturday - 6, 8, 0), work),
            AutoRouteUse("W", elsewhere, at(saturday - 7, 8, 30), work),
        )
        assertEquals("W", habitRoute(inputs(now, uses = weekend), here(elsewhere, now)))
    }

    @Test
    fun habitMustStartNearHere() {
        val now = at(wednesday, 8, 20)
        assertNull(habitRoute(inputs(now, uses = habitUses(north(elsewhere, 600.0), wednesday, 8, 20)), here(elsewhere, now)))
    }

    @Test
    fun wayToWhereOneIsIsNoHabit() {
        val now = at(wednesday, 8, 20)
        assertNull(habitRoute(inputs(now, uses = habitUses(elsewhere, wednesday, 8, 20, end = north(elsewhere, 100.0))), here(elsewhere, now)))
    }

    @Test
    fun oldUsesAreForgotten() {
        val now = at(wednesday, 8, 20)
        val old = listOf(
            AutoRouteUse("R", elsewhere, now - 60L * 24 * 60 * minute, work),
            AutoRouteUse("R", elsewhere, now - 63L * 24 * 60 * minute, work),
        )
        assertNull(habitRoute(inputs(now, uses = old), here(elsewhere, now)))
    }

    @Test
    fun wayOfMostDaysWins() {
        val now = at(wednesday, 8, 20)
        val uses = habitUses(elsewhere, wednesday, 8, 15, key = "A") +
            habitUses(elsewhere, wednesday, 8, 25, key = "B") +
            AutoRouteUse("B", elsewhere, at(wednesday - 7, 8, 20), work)
        assertEquals("B", habitRoute(inputs(now, uses = uses), here(elsewhere, now)))
    }

    @Test
    fun habitNeedsAFreshAndPrecisePosition() {
        val now = at(wednesday, 12, 0)
        val uses = habitUses(elsewhere, wednesday, 12, 0)
        val stale = decideAuto(inputs(now, position = here(elsewhere, now, ageMinutes = 40), uses = uses))
        assertEquals(AutoKind.Nearby, stale.kind)
        val vague = decideAuto(inputs(now, position = here(elsewhere, now, accuracy = 900f), uses = uses))
        assertEquals(AutoKind.Nearby, vague.kind)
        val unknownTime = decideAuto(inputs(now, position = AutoPosition(elsewhere, 0L, 10f), uses = uses))
        assertEquals(AutoKind.Nearby, unknownTime.kind)
        assertEquals(AutoKind.Nearby, decideAuto(inputs(now, position = null, uses = uses)).kind)
    }

    // 4. At a stop

    @Test
    fun atAStopShowsItsDepartures() {
        val now = at(wednesday, 12, 0)
        assertEquals(AutoKind.AtStop, decideAuto(inputs(now, position = here(elsewhere, now), nearestStop = AutoStop("S", north(elsewhere, 120.0)))).kind)
        assertEquals(AutoKind.Nearby, decideAuto(inputs(now, position = here(elsewhere, now), nearestStop = AutoStop("S", north(elsewhere, 220.0)))).kind)
        // Without coordinates the distance of the provider counts.
        assertTrue(atStop(here(elsewhere, now), AutoStop("S", null, 90)))
        assertFalse(atStop(here(elsewhere, now), AutoStop("S", null, null)))
        // Too vague, or too old, to say so.
        assertFalse(atStop(here(elsewhere, now, accuracy = 300f), AutoStop("S", elsewhere)))
        assertEquals(AutoKind.Nearby, decideAuto(inputs(now, position = here(elsewhere, now, ageMinutes = 20), nearestStop = AutoStop("S", elsewhere))).kind)
    }

    // 5. Commute

    @Test
    fun weekdayMorningAtHomeGoesToWork() {
        val now = at(wednesday, 7, 30)
        assertEquals(AutoKind.ToWork, decideAuto(inputs(now, position = here(home, now))).kind)
    }

    @Test
    fun morningAtWorkHasNoWayToWork() {
        val now = at(wednesday, 9, 30)
        assertEquals(AutoKind.Nearby, decideAuto(inputs(now, position = here(north(work, 150.0), now))).kind)
    }

    @Test
    fun weekdayEveningGoesHomeButNotWhenThere() {
        val now = at(wednesday, 17, 45)
        assertEquals(AutoKind.ToHome, decideAuto(inputs(now, position = here(work, now))).kind)
        assertEquals(AutoKind.ToHome, decideAuto(inputs(now, position = here(elsewhere, now))).kind)
        assertEquals(AutoKind.NearHome, decideAuto(inputs(now, position = here(north(home, 100.0), now))).kind)
    }

    @Test
    fun withoutPositionTheCommuteGoesByTheTime() {
        assertEquals(AutoKind.ToWork, decideAuto(inputs(at(wednesday, 7, 0))).kind)
        assertEquals(AutoKind.ToHome, decideAuto(inputs(at(wednesday, 18, 0))).kind)
        // A stale position does not count as being at home.
        val now = at(wednesday, 18, 0)
        assertEquals(AutoKind.ToHome, decideAuto(inputs(now, position = here(home, now, ageMinutes = 45))).kind)
    }

    @Test
    fun noCommuteAtMiddayOnWeekendsOrWithoutBothPlaces() {
        assertEquals(AutoKind.Nearby, decideAuto(inputs(at(wednesday, 13, 0))).kind)
        assertEquals(AutoKind.Nearby, decideAuto(inputs(at(saturday, 8, 0))).kind)
        assertEquals(AutoKind.Nearby, decideAuto(inputs(at(wednesday, 8, 0), withPlaces = false)).kind)
    }

    // 6. Near home, 7. Nearby

    @Test
    fun nearHomeAtOtherTimesShowsTheStopNotTheWayToWork() {
        val now = at(saturday, 8, 0)
        assertEquals(AutoKind.NearHome, decideAuto(inputs(now, position = here(north(home, 400.0), now))).kind)
        assertEquals(AutoKind.Nearby, decideAuto(inputs(now, position = here(north(home, 800.0), now))).kind)
        assertEquals(AutoKind.Nearby, decideAuto(inputs(now, position = here(home, now, ageMinutes = 30))).kind)
    }

    @Test
    fun skippedKindsFallThroughToTheNext() {
        val now = at(wednesday, 8, 20)
        val all = inputs(now, position = here(home, now), uses = habitUses(home, wednesday, 8, 20))
        assertEquals(AutoKind.Habit, decideAuto(all).kind)
        assertEquals(AutoKind.ToWork, decideAuto(all, skip = setOf(AutoKind.Habit)).kind)
        assertEquals(AutoKind.NearHome, decideAuto(all, skip = setOf(AutoKind.Habit, AutoKind.ToWork)).kind)
        // Nothing is skipped below the departures nearby.
        assertEquals(AutoKind.Nearby, decideAuto(all, skip = AutoKind.entries.toSet()).kind)
    }

    @Test
    fun distanceIsAboutRight() {
        val d = autoDistanceMeters(elsewhere, north(elsewhere, 400.0))
        assertTrue(d in 395.0..405.0)
    }
}
