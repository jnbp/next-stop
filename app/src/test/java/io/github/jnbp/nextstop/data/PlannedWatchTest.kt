package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv74: "Planen" instead of "Start" far ahead, the background checks of a planned trip, what is
 * news, the words of its notification, Plan B and the alarm that moves. Public stations only.
 */
class PlannedWatchTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private fun t(hm: String, day: Int = 9): OffsetDateTime = OffsetDateTime.parse("2026-12-%02dT$hm:00+01:00".format(day))
    private val berlinHbf = Stop("de-DELFI_de:11000:900003201", "Berlin Hbf", 52.5251, 13.3694, null)
    private val dresdenHbf = Stop("de-DELFI_de:14612:28", "Dresden Hbf", 51.0405, 13.7320, null)
    private val neustadt = Stop("de-DELFI_de:14612:5", "Dresden-Neustadt", 51.0654, 13.7409, null)
    private val potsdam = Stop("de-DELFI_de:12054:900230999", "Potsdam Hbf", 52.3917, 13.0668, null)

    private fun ride(
        line: String, from: Stop, to: Stop, leaves: String, arrives: String,
        delay: Long = 0, arrDelay: Long = delay, platform: String? = null, cancelled: Boolean = false,
        warnings: List<Warning> = emptyList(), trip: String = "$line-$leaves",
    ) = Leg(
        line, "regional", false, from.name, to.name, t(leaves).plusMinutes(delay), t(leaves), t(arrives).plusMinutes(arrDelay), t(arrives),
        platform, null, to.name, cancelled, fromPlace = from, toPlace = to, tripId = trip, realtime = true, warnings = warnings,
    )

    private fun walk(from: String, to: Stop, leaves: String, arrives: String) = Leg(
        null, "walking", true, from, to.name, t(leaves), t(leaves), t(arrives), t(arrives), null, null, null, false, toPlace = to,
    )

    // Leave 07:36, walk 12 min, RJ 171 at 07:48 from Berlin Hbf, Dresden 09:42.
    private fun morning(delay: Long = 0, platform: String = "13", cancelled: Boolean = false, warnings: List<Warning> = emptyList()) =
        Journey(listOf(walk("Example Street 1", berlinHbf, "07:36", "07:48"), ride("RJ 171", berlinHbf, dresdenHbf, "07:48", "09:42", delay, platform = platform, cancelled = cancelled, warnings = warnings, trip = "rj171")))

    private val words = PlannedWords(
        leaveMoved = "Losgehen jetzt %1\$s statt %2\$s",
        late = "%1\$s +%2\$d",
        onTime = "%1\$s pünktlich",
        delayOnly = "%1\$s jetzt +%2\$d · Losgehen weiter um %3\$s",
        cancelled = "%1\$s fällt aus",
        broken = "Umstieg in %1\$s auf %2\$s klappt nicht mehr",
        planB = " – Plan B: %1\$s um %2\$s, an %3\$s",
        noPlanB = " – noch kein Plan B",
        sprint = "Umstieg in %1\$s auf %2\$s nur noch als Sprint",
        platform = "%1\$s fährt von Gleis %2\$s statt %3\$s",
        notice = "%1\$s: %2\$s",
        reminderMoved = "Erinnerung jetzt um %1\$s",
    )
    private val clock: (OffsetDateTime) -> String = { "%02d:%02d".format(it.hour, it.minute) }

    // --- the main button ---

    @Test
    fun farAheadThePlanButtonPlans() {
        val journey = morning()
        assertEquals(StartAction.Plan, startAction(journey, t("06:35")))
        // Exactly 60 minutes to the time to leave (the walk included): Start.
        assertEquals(StartAction.Start, startAction(journey, t("06:36")))
        assertEquals(StartAction.Start, startAction(journey, t("07:30")))
    }

    @Test
    fun theTimeToLeaveCountsTheWalkAndTheLiveDelay() {
        // The ride at 07:48 is 72 min after 06:36, but leaving is at 07:36: 60 min, Start.
        assertEquals(StartAction.Start, startAction(morning(), t("06:36")))
        // +20 on the first ride moves the walk with it (withLeadWalkOnTime): leaving at 07:56, Plan.
        assertEquals(StartAction.Plan, startAction(morning(delay = 20), t("06:50")))
    }

    // --- the checks ---

    @Test
    fun checksTheEveningBeforeAndTwoOneAndHalfAnHourBefore() {
        val times = plannedCheckTimes(t("07:36"), zone)
        assertEquals(listOf(t("20:00", day = 8), t("05:36"), t("06:36"), t("07:06")), times)
    }

    @Test
    fun theNextCheckIsTheNextOneAheadAndNoneFromFifteenMinutesBefore() {
        assertEquals(t("20:00", day = 8), nextPlannedCheck(t("07:36"), t("18:00", day = 8), zone))
        // Planned at 21:00 the evening before: the next is two hours before leaving.
        assertEquals(t("05:36"), nextPlannedCheck(t("07:36"), t("21:00", day = 8), zone))
        assertEquals(t("07:06"), nextPlannedCheck(t("07:36"), t("06:40"), zone))
        // From 15 min before leaving the live mechanisms take over: no check left.
        assertNull(nextPlannedCheck(t("07:36"), t("07:10"), zone))
        assertNull(nextPlannedCheck(t("07:36"), t("08:00"), zone))
    }

    @Test
    fun aTripOfTheSameDayHasNoEveningCheckAhead() {
        // Planned at 09:00 for 14:00: the evening before lies behind.
        assertEquals(t("12:00"), nextPlannedCheck(t("14:00"), t("09:00"), zone))
    }

    @Test
    fun noJobWhereNothingIsLeftToCheck() {
        val trip = PlannedTrip("p1", morning(), "Example Street 1", "Dresden Hbf", t("07:36"), 10)
        assertEquals(t("05:36"), plannedTripNextCheck(trip, t("22:00", day = 8), zone, on = true))
        // The setting off: no job (a planned one is cancelled).
        assertNull(plannedTripNextCheck(trip, t("22:00", day = 8), zone, on = false))
        // Its start offered by a notification, or the time to leave near or past: none.
        assertNull(plannedTripNextCheck(trip.copy(offered = true), t("22:00", day = 8), zone, on = true))
        assertNull(plannedTripNextCheck(trip, t("07:25"), zone, on = true))
        assertNull(plannedTripNextCheck(trip, t("09:00"), zone, on = true))
        // The time to leave moved later: the checks move with it.
        assertEquals(t("06:48"), plannedTripNextCheck(plannedTripRefreshed(trip, morning(delay = 12), t("06:40")), t("06:40"), zone, on = true))
    }

    @Test
    fun theJobsFollowTheTripsAndGoWithThem() {
        val a = PlannedTrip("a", morning(), "Example Street 1", "Dresden Hbf", t("07:36"), 10)
        val b = PlannedTrip("b", morning(), "Example Street 1", "Dresden Hbf", t("09:00"), 10)
        val now = t("22:00", day = 8)
        val first = plannedWorkChanges(emptyMap(), listOf(a, b), now, zone, on = true)
        assertEquals(setOf("a", "b"), first.enqueue.keys)
        assertTrue(first.cancel.isEmpty())
        // Nothing moved: nothing is planned again (a check that runs is not cancelled).
        val same = plannedWorkChanges(first.scheduled, listOf(a, b), now, zone, on = true)
        assertTrue(same.enqueue.isEmpty())
        assertTrue(same.cancel.isEmpty())
        // The trip b cancelled (or started, or past): its job goes.
        val gone = plannedWorkChanges(first.scheduled, listOf(a), now, zone, on = true)
        assertEquals(setOf("b"), gone.cancel)
        assertTrue(gone.enqueue.isEmpty())
        // The time to leave of a moved: its job is planned anew.
        val moved = plannedWorkChanges(first.scheduled, listOf(a.copy(leaveAt = t("07:48")), b), now, zone, on = true)
        assertEquals(setOf("a"), moved.enqueue.keys)
        // The checks switched off: every job goes.
        assertEquals(setOf("a", "b"), plannedWorkChanges(first.scheduled, listOf(a, b), now, zone, on = false).cancel)
        // Past: nothing left.
        assertEquals(setOf("a", "b"), plannedWorkChanges(first.scheduled, listOf(a, b), t("09:30"), zone, on = true).cancel)
    }

    @Test
    fun aMovedTimeToLeaveDoesNotBringTheSameCheckAgain() {
        val trip = PlannedTrip("p1", morning(), "Example Street 1", "Dresden Hbf", t("07:36"), 10)
        // The check of 2 h before (05:36) finds the train 5 min late: leave 07:41.
        val checked = plannedTripChecked(trip, trip, morning(delay = 5), t("05:36"), plannedLookOf(morning(delay = 5)), null, null)
        assertEquals(t("05:36"), checked.checkedAt)
        // Not 05:41 (2 h before the new time) but the check of 1 h before.
        assertEquals(t("06:41"), plannedTripNextCheck(checked, t("05:37"), zone, on = true))
        // Later by more than the gap: that one is a check of its own.
        val late = plannedTripChecked(trip, trip, morning(delay = 25), t("05:36"), plannedLookOf(morning(delay = 25)), null, null)
        assertEquals(t("06:01"), plannedTripNextCheck(late, t("05:37"), zone, on = true))
        // The start of the app plans the same (no second job).
        val first = plannedWorkChanges(mapOf("p1" to t("06:41").toInstant().toEpochMilli()), listOf(checked), t("05:38"), zone, on = true)
        assertTrue(first.enqueue.isEmpty())
        // Stored and read again.
        assertEquals(t("05:36"), plannedTripsOf(plannedTripsJson(listOf(checked))).single().checkedAt)
        assertNull(plannedTripsOf(plannedTripsJson(listOf(trip))).single().checkedAt)
    }

    @Test
    fun aJobThatRunsIsNotCancelledByTheStartOfTheApp() {
        val trip = PlannedTrip("p1", morning(), "Example Street 1", "Dresden Hbf", t("07:36"), 10)
        val running = mapOf("p1" to t("05:36").toInstant().toEpochMilli())
        // The job of 05:36 starts the app; the app plans anew at 05:36:30: the job stays.
        val atStart = plannedWorkChanges(running, listOf(trip), t("05:36").plusSeconds(30), zone, on = true)
        assertTrue(atStart.enqueue.isEmpty())
        assertTrue(atStart.cancel.isEmpty())
        assertEquals(running, atStart.scheduled)
        // The trip cancelled meanwhile: its job goes all the same.
        assertEquals(setOf("p1"), plannedWorkChanges(running, emptyList(), t("05:37"), zone, on = true).cancel)
        // Long overdue (lost, or no network for long): the next check is planned instead.
        val stale = plannedWorkChanges(running, listOf(trip), t("06:00"), zone, on = true)
        assertEquals(mapOf("p1" to t("06:36").toInstant().toEpochMilli()), stale.enqueue)
    }

    // --- news ---

    @Test
    fun aDelayThatMovesTheTimeToLeaveIsNews() {
        val told = plannedLookOf(morning())
        val now = plannedLookOf(morning(delay = 12))
        val news = plannedNews(told, now)
        assertEquals(listOf(PlannedNews.Leave(t("07:36"), t("07:48"), 12)), news)
        assertFalse(news.single().urgent)
        val lines = plannedNewsLines(news, morning(delay = 12), null, words, clock, remindAt = t("07:38"))
        assertEquals("Losgehen jetzt 07:48 statt 07:36 · RJ 171 +12", lines.first())
        // The reminder moves with it, and the notification says so.
        assertEquals("Erinnerung jetzt um 07:38", lines[1])
    }

    @Test
    fun aDelayThatCreepsUpIsToldOnceItAddsUp() {
        val start = plannedLookOf(morning())
        val two = plannedLookOf(morning(delay = 2))
        assertTrue(plannedNews(start, two).isEmpty())
        val told = plannedTold(start, two, emptyList())
        assertEquals(t("07:36"), told.leaveAt)
        val four = plannedLookOf(morning(delay = 4))
        assertEquals(listOf(PlannedNews.Leave(t("07:36"), t("07:40"), 4)), plannedNews(told, four))
        // Told once: the same again is no news.
        val after = plannedTold(told, four, plannedNews(told, four))
        assertTrue(plannedNews(after, four).isEmpty())
    }

    @Test
    fun aCancelledRideIsUrgentWithPlanBInTheText() {
        val told = plannedLookOf(morning())
        val now = plannedLookOf(morning(cancelled = true))
        val news = plannedNews(told, now)
        assertEquals(listOf(PlannedNews.Cancelled(0)), news)
        assertTrue(news.single().urgent)
        val planB = Journey(listOf(ride("S7", berlinHbf, potsdam, "08:02", "09:10")))
        assertEquals(listOf("RJ 171 fällt aus – Plan B: S7 um 08:02, an 09:10"), plannedNewsLines(news, morning(cancelled = true), planB, words, clock))
        assertEquals(listOf("RJ 171 fällt aus – noch kein Plan B"), plannedNewsLines(news, morning(cancelled = true), null, words, clock))
        assertEquals("c0", plannedPlanBFor(now))
    }

    @Test
    fun anotherPlatformIsNews() {
        val news = plannedNews(plannedLookOf(morning(platform = "13")), plannedLookOf(morning(platform = "14")))
        assertEquals(listOf(PlannedNews.Platform(0, "13", "14")), news)
        assertEquals(listOf("RJ 171 fährt von Gleis 14 statt 13"), plannedNewsLines(news, morning(platform = "14"), null, words, clock))
        // Only the sections told this time: the same track.
        assertTrue(plannedNews(plannedLookOf(morning(platform = "13")), plannedLookOf(morning(platform = "13 D-G"))).isEmpty())
    }

    @Test
    fun aNewNoticeIsNewsOnce() {
        val notice = Warning("Bauarbeiten zwischen Berlin und Dresden", "", id = "n1")
        val now = plannedLookOf(morning(warnings = listOf(notice)))
        val news = plannedNews(plannedLookOf(morning()), now)
        assertEquals(1, news.size)
        assertTrue(news.single() is PlannedNews.Notice)
        assertEquals(listOf("RJ 171: Bauarbeiten zwischen Berlin und Dresden"), plannedNewsLines(news, morning(warnings = listOf(notice)), null, words, clock))
        assertTrue(plannedNews(now, now).isEmpty())
        // Told with other news while the feed left it out; back again later: no news.
        val delayed = plannedLookOf(morning(delay = 6))
        val told = plannedTold(now, delayed, plannedNews(now, delayed))
        assertTrue(plannedNews(told, plannedLookOf(morning(delay = 6, warnings = listOf(notice)))).isEmpty())
    }

    @Test
    fun aBrokenChangeIsUrgentAndNotAlsoSprint() {
        ChangeRatings.clear()
        fun journey(delay: Long) = Journey(listOf(
            ride("RJ 171", berlinHbf, dresdenHbf, "07:27", "09:13", 0, arrDelay = delay, trip = "rj171"),
            ride("S1", dresdenHbf, neustadt, "09:21", "09:29"),
        ))
        val told = plannedLookOf(journey(0))
        val now = plannedLookOf(journey(42))
        assertEquals(1, now.broken)
        val news = plannedNews(told, now)
        assertEquals(listOf(PlannedNews.Broken(1)), news)
        assertEquals("b1", plannedPlanBFor(now))
        val planB = Journey(listOf(ride("RJ 171", berlinHbf, dresdenHbf, "07:27", "09:13", 0, arrDelay = 42, trip = "rj171"), ride("S1", dresdenHbf, neustadt, "10:21", "10:29")))
        assertEquals(
            listOf("Umstieg in Dresden Hbf auf S1 klappt nicht mehr – Plan B: S1 um 10:21, an 10:29"),
            plannedNewsLines(news, journey(42), planB, words, clock),
        )
    }

    // --- the stored trip, the alarm that moves, Plan B ---

    @Test
    fun whatWasToldAndPlanBAreKept() {
        val planB = Journey(listOf(ride("S7", berlinHbf, potsdam, "08:02", "09:10")))
        val trip = PlannedTrip("p1", morning(), "Example Street 1", "Dresden Hbf", t("07:36"), 10, told = plannedLookOf(morning(platform = "12")), planB = planB, planBFor = "c0")
        val back = plannedTripsOf(plannedTripsJson(listOf(trip))).single()
        assertEquals(trip.told, back.told)
        assertEquals("c0", back.planBFor)
        assertEquals(planB.id, back.planB?.id)
        // Stored by an older version: nothing told yet, no Plan B.
        val old = plannedTripsOf(plannedTripsJson(listOf(trip.copy(told = null, planB = null, planBFor = null)))).single()
        assertNull(old.told)
        assertNull(old.planB)
    }

    @Test
    fun theAlarmMovesWithTheTimeToLeave() {
        val trip = PlannedTrip("p1", morning(), "Example Street 1", "Dresden Hbf", t("07:36"), 10)
        val moved = plannedTripRefreshed(trip, morning(delay = 12), t("06:36"))
        assertEquals(t("07:48"), moved.leaveAt)
        assertEquals(t("07:38"), moved.remindAt)
        // What the alarm wakes the app for next is the moved reminder (see plannedWakeUp).
        assertEquals(t("07:38"), plannedWakeUp(listOf(moved), t("06:36")))
        // A reminder given already comes again at the later time.
        val reminded = trip.copy(reminded = true)
        assertFalse(plannedTripRefreshed(reminded, morning(delay = 12), t("07:30")).reminded)
        // Earlier by a minute or two: it stays given.
        assertTrue(plannedTripRefreshed(reminded, morning(delay = 2), t("07:30")).reminded)
    }

    @Test
    fun aCheckKeepsWhatHappenedMeanwhile() {
        val trip = PlannedTrip("p1", morning(), "Example Street 1", "Dresden Hbf", t("07:36"), 30)
        val told = plannedLookOf(morning(delay = 2))
        // The reminder came while the check ran (lead 30, the check of 30 min before): it stays given.
        val reminded = trip.copy(reminded = true)
        val after = plannedTripChecked(reminded, trip, morning(delay = 2), t("07:06"), told, null, null)
        assertTrue(after.reminded)
        assertEquals(t("07:38"), after.leaveAt)
        assertEquals(told, after.told)
        // The start offered meanwhile stays offered.
        assertTrue(plannedTripChecked(trip.copy(offered = true), trip, morning(delay = 2), t("07:06"), told, null, null).offered)
        // A Plan B taken meanwhile: the check of the way before changes nothing.
        val planB = Journey(listOf(walk("Example Street 1", berlinHbf, "07:50", "08:02"), ride("S7", berlinHbf, potsdam, "08:02", "09:10")))
        val taken = plannedTripOnPlanB(trip.copy(planB = planB, planBFor = "c0"))!!
        assertEquals(taken, plannedTripChecked(taken, trip, morning(delay = 2), t("07:06"), told, null, null))
    }

    @Test
    fun takingPlanBReplacesTheJourney() {
        val planB = Journey(listOf(walk("Example Street 1", berlinHbf, "07:50", "08:02"), ride("S7", berlinHbf, potsdam, "08:02", "09:10")))
        val trip = PlannedTrip("p1", morning(cancelled = true), "Example Street 1", "Dresden Hbf", t("07:36"), 10, reminded = true, planB = planB, planBFor = "c0")
        val taken = plannedTripOnPlanB(trip)!!
        assertEquals(planB.id, taken.journey.id)
        assertEquals(t("07:50"), taken.leaveAt)
        assertFalse(taken.reminded)
        assertNull(taken.planB)
        assertEquals(plannedLookOf(planB), taken.told)
        assertNull(plannedTripOnPlanB(taken))
    }

    @Test
    fun aPlanBThatHasLeftIsNotTakenAndTheTripStays() {
        // rv78: "Übernehmen" after the Plan B left would make the trip one in the past (cleared away silently).
        val planB = Journey(listOf(walk("Example Street 1", berlinHbf, "07:50", "08:02"), ride("S7", berlinHbf, potsdam, "08:02", "09:10")))
        val trip = PlannedTrip("p1", morning(cancelled = true), "Example Street 1", "Dresden Hbf", t("07:36"), 10, planB = planB, planBFor = "c0")
        assertFalse(plannedPlanBGone(trip, t("08:01")))
        assertTrue(plannedPlanBGone(trip, t("08:03")))
        // A late Plan B counts by its live departure.
        val late = Journey(listOf(walk("Example Street 1", berlinHbf, "07:50", "08:02"), ride("S7", berlinHbf, potsdam, "08:02", "09:10", delay = 5)))
        assertFalse(plannedPlanBGone(trip.copy(planB = late), t("08:05")))
        assertFalse(plannedPlanBGone(trip.copy(planB = null), t("12:00")))
        // Kept without it, so the next check searches anew.
        val kept = plannedTripWithoutPlanB(trip)
        assertEquals(trip.journey.id, kept.journey.id)
        assertNull(kept.planB)
        assertNull(kept.planBFor)
        assertNotNull(plannedPlanBFor(plannedLookOf(kept.journey)))
    }

    @Test
    fun planBGetsThereFirstAndLeavesLastAmongThoseThatDo() {
        val cancelled = morning(cancelled = true)
        val found = listOf(
            Journey(listOf(ride("RE 1", berlinHbf, dresdenHbf, "07:00", "09:30"))), // leaves too early
            Journey(listOf(ride("RE 2", berlinHbf, dresdenHbf, "07:30", "09:50"))),
            Journey(listOf(ride("RE 3", berlinHbf, dresdenHbf, "07:40", "09:51"))), // a minute later, leaves later
            Journey(listOf(ride("RE 4", berlinHbf, dresdenHbf, "07:45", "09:40", cancelled = true))),
            Journey(listOf(ride("RE 5", berlinHbf, dresdenHbf, "08:10", "10:20"))),
        )
        val best = plannedPlanB(cancelled, t("07:36"), found, t("06:36"))
        assertNotNull(best)
        assertEquals("RE 3", best!!.rides.first().line)
        // Nothing left that can still be caught: none.
        assertNull(plannedPlanB(cancelled, t("07:36"), found, t("08:30")))
    }
}
