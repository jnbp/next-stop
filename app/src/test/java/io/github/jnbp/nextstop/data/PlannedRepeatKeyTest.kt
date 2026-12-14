package io.github.jnbp.nextstop.data

import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.TUESDAY
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv88plan review: a recurring trip plans each day once (the key: recurring trip and day), never
 * plans what was left out, changed or stopped while its search ran, and offers "Doch fahren" only
 * while that day's trip is still ahead. Public stations only.
 */
class PlannedRepeatKeyTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val berlinHbf = Stop("de-DELFI_de:11000:900003201", "Berlin Hbf", 52.5251, 13.3694, null)
    private val potsdam = Stop("de-DELFI_de:12054:900230999", "Potsdam Hbf", 52.3917, 13.0668, null)

    // 14 Dec 2026 is a Monday.
    private fun t(hm: String, day: Int): OffsetDateTime = OffsetDateTime.parse("2026-12-%02dT$hm:00+01:00".format(day))
    private val mon = LocalDate.of(2026, 12, 14)
    private val tue = LocalDate.of(2026, 12, 15)

    private fun repeat(time: String = "23:00", skip: LocalDate? = null, upTo: LocalDate? = null) =
        PlannedRepeat(berlinHbf, potsdam, setOf(MONDAY, TUESDAY), LocalTime.parse(time), RepeatAnchor.Depart, skip, upTo)

    private fun trip(day: LocalDate?, id: String = "p1", repeatId: String? = repeat().id): PlannedTrip {
        val leave = t("23:00", day?.dayOfMonth ?: 15)
        val ride = Leg("RE1", "regional", false, "Berlin Hbf", "Potsdam Hbf", leave, leave, leave.plusMinutes(25), leave.plusMinutes(25), "13", null, "Potsdam Hbf", false)
        return PlannedTrip(id, Journey(listOf(ride)), "Berlin Hbf", "Potsdam Hbf", leave, 10, repeatId = repeatId, repeatDay = day)
    }

    @Test
    fun theDayOfARepeatIsStored() {
        assertEquals(tue, plannedTripsOf(plannedTripsJson(listOf(trip(tue)))).single().repeatDay)
        assertNull(plannedTripsOf(plannedTripsJson(listOf(trip(null, repeatId = null)))).single().repeatDay)
    }

    @Test
    fun goingAfterAllDoesNotPlanADayPlannedAlreadyTwice() {
        // Monday left out; on Monday evening Tuesday was planned. "Doch fahren" at 21:00 opens the
        // days from Monday on again: Monday is due, and Tuesday counts as planned by its key.
        val back = repeatUnskipped(repeat(skip = mon, upTo = tue))
        val now = t("21:00", 14)
        assertEquals(mon, repeatDue(back, now, zone)?.toLocalDate())
        val trips = listOf(trip(tue))
        assertFalse(repeatDayPlanned(trips, back.id, mon))
        assertTrue(repeatDayPlanned(trips, back.id, tue))
        // Another recurring trip's Tuesday, or one planned by hand, is not this one's.
        assertFalse(repeatDayPlanned(trips, "other", tue))
        assertFalse(repeatDayPlanned(listOf(trip(tue, repeatId = null)), back.id, tue))
    }

    @Test
    fun whatChangedDuringTheSearchIsNotPlanned() {
        val before = repeat(time = "07:40")
        val now = t("21:00", 14)
        val due = repeatDue(before, now, zone) ?: error("Tuesday is due on Monday evening")
        assertTrue(repeatStillDue(before, due, now, zone))
        // "Diesmal nicht" meanwhile, the time changed, or the repeat stopped.
        assertFalse(repeatStillDue(before.copy(skip = tue), due, now, zone))
        assertFalse(repeatStillDue(before.copy(time = LocalTime.of(8, 10)), due, now, zone))
        assertFalse(repeatStillDue(null, due, now, zone))
    }

    @Test
    fun goingAfterAllOnlyWhileThatTripIsAhead() {
        val skipped = repeat(skip = mon)
        assertEquals(mon, repeatSkipShown(skipped, t("21:00", 14), zone))
        assertNull(repeatSkipShown(skipped, t("23:30", 14), zone))
        assertNull(repeatSkipShown(repeat(), t("21:00", 14), zone))
    }
}
