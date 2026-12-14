package io.github.jnbp.nextstop.data

import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv88plan: recurring trips on saved routes ("Wiederholen"): the next occurrence (days of the
 * week, a time to depart at or arrive by, DST, "Diesmal nicht"), when it is planned (the evening
 * before), which journey of a search it takes, and how the days read. Public stations only.
 */
class PlannedRepeatTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val berlinHbf = Stop("de-DELFI_de:11000:900003201", "Berlin Hbf", 52.5251, 13.3694, null)
    private val potsdam = Stop("de-DELFI_de:12054:900230999", "Potsdam Hbf", 52.3917, 13.0668, null)
    private val weekdays = setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY)

    // 9 Dec 2026 is a Wednesday.
    private fun t(hm: String, day: Int = 9, month: Int = 12, offset: String = "+01:00"): OffsetDateTime =
        OffsetDateTime.parse("2026-%02d-%02dT$hm:00$offset".format(month, day))

    private fun repeat(days: Set<DayOfWeek> = weekdays, time: String = "07:40", anchor: RepeatAnchor = RepeatAnchor.Depart, skip: LocalDate? = null, upTo: LocalDate? = null) =
        PlannedRepeat(berlinHbf, potsdam, days, LocalTime.parse(time), anchor, skip, upTo)

    // --- the next occurrence ---

    @Test
    fun laterTodayIsNext() {
        assertEquals(t("07:40").toInstant(), nextRepeatOccurrence(repeat(), t("06:00"), zone)?.toInstant())
    }

    @Test
    fun pastTodayGoesToTheNextDayOfTheWeek() {
        assertEquals(t("07:40", day = 10).toInstant(), nextRepeatOccurrence(repeat(), t("08:00"), zone)?.toInstant())
        // Friday evening: Monday next.
        assertEquals(t("07:40", day = 14).toInstant(), nextRepeatOccurrence(repeat(), t("18:00", day = 11), zone)?.toInstant())
    }

    @Test
    fun tooCloseToPlanIsLeftForTheNextOne() {
        // Ten minutes before: the live trip is the user's to start; the next day is planned.
        assertEquals(t("07:40", day = 10).toInstant(), nextRepeatOccurrence(repeat(), t("07:30"), zone)?.toInstant())
    }

    @Test
    fun noDaysNoOccurrence() {
        assertNull(nextRepeatOccurrence(repeat(days = emptySet()), t("06:00"), zone))
    }

    @Test
    fun aSkippedDayIsLeftOut() {
        val skipped = repeat(skip = LocalDate.of(2026, 12, 9))
        assertEquals(t("07:40", day = 10).toInstant(), nextRepeatOccurrence(skipped, t("06:00"), zone)?.toInstant())
    }

    @Test
    fun aDayPlannedAlreadyIsNotPlannedAgain() {
        val planned = repeat(upTo = LocalDate.of(2026, 12, 10))
        assertEquals(t("07:40", day = 11).toInstant(), nextRepeatOccurrence(planned, t("21:00", day = 9), zone)?.toInstant())
    }

    @Test
    fun diesmalNichtSkipsTheNextOccurrenceOnly() {
        val r = repeat()
        val skipped = repeatSkipNext(r, t("21:00"), zone)
        assertEquals(LocalDate.of(2026, 12, 10), skipped.skip)
        assertEquals(t("07:40", day = 11).toInstant(), nextRepeatOccurrence(skipped, t("21:00"), zone)?.toInstant())
        // Once that day has gone, the skip is spent: the following Thursday comes as usual.
        assertEquals(t("07:40", day = 17).toInstant(), nextRepeatOccurrence(skipped.copy(days = setOf(THURSDAY)), t("09:00", day = 10), zone)?.toInstant())
    }

    @Test
    fun springForwardMovesATimeInTheGapByAnHour() {
        // 29 Mar 2026 (Sunday): 02:00 to 03:00 does not exist in Berlin; 02:30 is 03:30 that day.
        val r = repeat(days = setOf(SUNDAY), time = "02:30")
        val occurrence = nextRepeatOccurrence(r, t("12:00", day = 28, month = 3), zone)
        assertEquals(OffsetDateTime.parse("2026-03-29T03:30:00+02:00").toInstant(), occurrence?.toInstant())
    }

    @Test
    fun theClockTimeStaysAcrossTheChange() {
        // Before and after 29 Mar: 07:40 local both times, the offset changes.
        val r = repeat(days = setOf(SATURDAY, MONDAY))
        assertEquals(OffsetDateTime.parse("2026-03-28T07:40:00+01:00").toInstant(), nextRepeatOccurrence(r, t("06:00", day = 28, month = 3), zone)?.toInstant())
        assertEquals(OffsetDateTime.parse("2026-03-30T07:40:00+02:00").toInstant(), nextRepeatOccurrence(r, t("12:00", day = 28, month = 3), zone)?.toInstant())
    }

    @Test
    fun fallBackTakesTheFirstOfTheTwiceTime() {
        // 25 Oct 2026 (Sunday): 02:30 comes twice; the earlier (summer time) counts.
        val r = repeat(days = setOf(SUNDAY), time = "02:30")
        assertEquals(OffsetDateTime.parse("2026-10-25T02:30:00+02:00").toInstant(), nextRepeatOccurrence(r, t("12:00", day = 24, month = 10, offset = "+02:00"), zone)?.toInstant())
    }

    // --- when it is planned ---

    @Test
    fun plannedFromTheEveningBefore() {
        val r = repeat()
        val occurrence = nextRepeatOccurrence(r, t("19:00"), zone)!!
        assertEquals(t("20:00").toInstant(), repeatPlanFrom(occurrence).toInstant())
        assertNull(repeatDue(r, t("19:00"), zone))
        assertEquals(t("07:40", day = 10).toInstant(), repeatDue(r, t("20:00"), zone)?.toInstant())
        // Opened in the morning of the day itself, before leaving: planned then.
        assertEquals(t("07:40", day = 10).toInstant(), repeatDue(r, t("06:30", day = 10), zone)?.toInstant())
    }

    @Test
    fun theEveningBeforeAcrossTheClockChange() {
        // Monday 30 Mar 07:40 (summer time): planned Sunday 29 Mar 20:00 summer time.
        val occurrence = nextRepeatOccurrence(repeat(days = setOf(MONDAY)), t("12:00", day = 28, month = 3), zone)!!
        assertEquals(OffsetDateTime.parse("2026-03-29T20:00:00+02:00").toInstant(), repeatPlanFrom(occurrence).toInstant())
    }

    @Test
    fun theBackgroundJobComesTheEveningBeforeTheNext() {
        assertEquals(t("20:00").toInstant(), repeatWorkAt(repeat(), t("10:00"), zone)?.toInstant())
        // Friday after the evening check: Sunday evening for Monday.
        assertEquals(t("20:00", day = 13).toInstant(), repeatWorkAt(repeat(), t("09:00", day = 11), zone)?.toInstant())
        assertNull(repeatWorkAt(repeat(days = emptySet()), t("10:00"), zone))
    }

    // --- which journey it takes ---

    private fun ride(leaves: OffsetDateTime, minutes: Long, cancelled: Boolean = false) = Leg(
        "RE1", "regional", false, berlinHbf.name, potsdam.name, leaves, leaves, leaves.plusMinutes(minutes), leaves.plusMinutes(minutes),
        null, null, potsdam.name, cancelled, fromPlace = berlinHbf, toPlace = potsdam, tripId = "re1-$leaves", realtime = true,
    )
    private fun journey(hm: String, minutes: Long = 30, cancelled: Boolean = false) = Journey(listOf(ride(t(hm), minutes, cancelled)))

    @Test
    fun departAtTakesTheFirstThatLeavesFromThatTime() {
        val found = listOf(journey("07:35"), journey("07:42"), journey("07:52"))
        assertEquals(t("07:42"), repeatJourney(found, t("07:40"), RepeatAnchor.Depart)?.departure)
    }

    @Test
    fun arriveByTakesTheLastThatArrivesInTime() {
        val found = listOf(journey("07:02"), journey("07:12"), journey("07:22"))
        // Arrive by 07:45: the 07:12 (07:42) is the last in time; the 07:22 arrives 07:52.
        assertEquals(t("07:12"), repeatJourney(found, t("07:45"), RepeatAnchor.Arrive)?.departure)
    }

    @Test
    fun aCancelledJourneyIsNotTaken() {
        val found = listOf(journey("07:42", cancelled = true), journey("07:52"))
        assertEquals(t("07:52"), repeatJourney(found, t("07:40"), RepeatAnchor.Depart)?.departure)
        assertNull(repeatJourney(listOf(journey("07:42", cancelled = true)), t("07:40"), RepeatAnchor.Depart))
    }

    // --- stored and shown ---

    @Test
    fun storedAndReadBack() {
        val r = repeat(anchor = RepeatAnchor.Arrive, skip = LocalDate.of(2026, 12, 10), upTo = LocalDate.of(2026, 12, 9))
        assertEquals(listOf(r), plannedRepeatsOf(plannedRepeatsJson(listOf(r))))
        assertEquals(emptyList<PlannedRepeat>(), plannedRepeatsOf("not json"))
        assertEquals(routeId(berlinHbf, potsdam), r.id)
    }

    @Test
    fun aPlannedTripKeepsItsRepeat() {
        val trip = PlannedTrip("p1", journey("07:42"), "Berlin Hbf", "Potsdam Hbf", t("07:42"), 10, repeatId = repeat().id)
        assertEquals(repeat().id, plannedTripsOf(plannedTripsJson(listOf(trip))).single().repeatId)
    }

    private val short: (DayOfWeek) -> String = { listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")[it.value - 1] }

    @Test
    fun daysRead() {
        assertEquals("Mo–Fr", repeatDaysText(weekdays, short, everyDay = "täglich"))
        assertEquals("täglich", repeatDaysText(DayOfWeek.values().toSet(), short, everyDay = "täglich"))
        assertEquals("Sa, So", repeatDaysText(setOf(SUNDAY, SATURDAY), short, everyDay = "täglich"))
        assertEquals("Mo, Mi, Fr", repeatDaysText(setOf(MONDAY, WEDNESDAY, FRIDAY), short, everyDay = "täglich"))
        assertEquals("Mo–Mi, Fr", repeatDaysText(setOf(MONDAY, TUESDAY, WEDNESDAY, FRIDAY), short, everyDay = "täglich"))
        assertTrue(repeatDaysText(emptySet(), short, everyDay = "täglich").isEmpty())
    }

    @Test
    fun theJobIsPlannedOnceAndARetryStays() {
        val now = t("10:00").toInstant().toEpochMilli()
        val evening = t("20:00")
        assertEquals(evening.toInstant().toEpochMilli(), repeatJobAt(evening, null, now))
        // Due already (the evening has come): at once, unless a job is planned (a retry in an hour).
        val past = t("09:00")
        assertEquals(now, repeatJobAt(past, null, now))
        assertEquals(now + 3_600_000, repeatJobAt(past, now + 3_600_000, now))
        assertNull(repeatJobAt(null, now, now))
    }

    @Test
    fun goingAfterAllPlansThatDayAgain() {
        val skipped = repeat(skip = LocalDate.of(2026, 12, 10), upTo = LocalDate.of(2026, 12, 10))
        val back = repeatUnskipped(skipped)
        assertNull(back.skip)
        assertEquals(LocalDate.of(2026, 12, 9), back.plannedUpTo)
        assertEquals(t("07:40", day = 10).toInstant(), nextRepeatOccurrence(back, t("21:00"), zone)?.toInstant())
        // A day planned before the one left out stays planned.
        assertEquals(LocalDate.of(2026, 12, 8), repeatUnskipped(repeat(skip = LocalDate.of(2026, 12, 10), upTo = LocalDate.of(2026, 12, 8))).plannedUpTo)
    }
}
