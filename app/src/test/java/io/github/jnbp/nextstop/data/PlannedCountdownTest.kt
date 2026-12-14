package io.github.jnbp.nextstop.data

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv88plan: the countdown of the next planned trip (start page, widget, watch) from the local
 * clock, and the state its last background check left (pünktlich, +N, Plan B, fällt aus).
 * Public stations only.
 */
class PlannedCountdownTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private fun t(hm: String, day: Int = 9): OffsetDateTime = OffsetDateTime.parse("2026-12-%02dT$hm:00+01:00".format(day))

    private val words = CountdownWords(
        now = "jetzt los",
        inMinutes = "los in %1\$d min",
        inHours = "los in %1\$d h",
        inHoursMinutes = "los in %1\$d h %2\$d min",
        at = "los um %1\$s",
        atTomorrow = "los morgen um %1\$s",
        atDay = "los %1\$s um %2\$s",
    )
    private val clock: (LocalTime) -> String = { "%02d:%02d".format(it.hour, it.minute) }
    private val weekday: (DayOfWeek) -> String = { it.name.take(2) }
    private fun text(leave: OffsetDateTime, now: OffsetDateTime, upTo: Long = PLANNED_COUNTDOWN_IN_MINUTES) =
        plannedCountdownText(plannedCountdown(leave, now, zone, upTo), words, clock, weekday)

    // --- the countdown ---

    @Test
    fun minutesUnderAnHour() {
        assertEquals("los in 25 min", text(t("08:05"), t("07:40")))
        // Seconds count down to the whole minute below, as the widgets' minutes do.
        assertEquals("los in 24 min", text(t("08:05"), t("07:40").plusSeconds(30)))
    }

    @Test
    fun hoursAndMinutes() {
        assertEquals("los in 1 h 20 min", text(t("09:00"), t("07:40")))
        assertEquals("los in 2 h", text(t("09:40"), t("07:40")))
    }

    @Test
    fun underAMinuteOrPastIsNow() {
        assertEquals("jetzt los", text(t("07:40"), t("07:40").minusSeconds(40)))
        assertEquals("jetzt los", text(t("07:40"), t("07:45")))
    }

    @Test
    fun farAheadTheClockTime() {
        assertEquals("los um 18:10", text(t("18:10"), t("07:40")))
        assertEquals("los morgen um 07:12", text(t("07:12", day = 10), t("21:00")))
        assertEquals("los FR um 07:12", text(t("07:12", day = 11), t("21:00")))
    }

    @Test
    fun theWidgetTurnsToTheClockSooner() {
        assertEquals("los in 59 min", text(t("08:39"), t("07:40"), upTo = 60))
        assertEquals("los um 08:40", text(t("08:40"), t("07:40"), upTo = 60))
    }

    @Test
    fun tomorrowIsByTheLocalDateAcrossMidnight() {
        // 23:50 to 00:20 is only half an hour: minutes, not "tomorrow".
        assertEquals("los in 30 min", text(t("00:20", day = 10), t("23:50")))
        assertEquals("los morgen um 05:00", text(t("05:00", day = 10), t("23:50")))
    }

    @Test
    fun startIsOfferedFromAnHourBefore() {
        assertTrue(plannedStartOffered(t("08:40"), t("07:40")))
        assertFalse(plannedStartOffered(t("08:41"), t("07:40")))
        assertFalse(plannedStartOffered(t("07:00"), t("07:40")))
    }

    // --- the state of the last check ---

    private val look = PlannedLook(leaveAt = t("07:36"), firstDelay = 0)

    @Test
    fun noStateBeforeTheFirstCheck() {
        assertNull(plannedTripState(look, hasPlanB = false, checked = false))
    }

    @Test
    fun onTimeAndLate() {
        assertEquals(PlannedTripState(PlannedStateKind.OnTime), plannedTripState(look, false, true))
        assertEquals(PlannedTripState(PlannedStateKind.Late, 4), plannedTripState(look.copy(firstDelay = 4), false, true))
    }

    @Test
    fun aCancelledRideOrBrokenChangeFailsUnlessThereIsAPlanB() {
        assertEquals(PlannedTripState(PlannedStateKind.Fails), plannedTripState(look.copy(cancelled = setOf(1)), false, true))
        assertEquals(PlannedTripState(PlannedStateKind.Broken), plannedTripState(look.copy(broken = 1), false, true))
        assertEquals(PlannedTripState(PlannedStateKind.PlanB), plannedTripState(look.copy(cancelled = setOf(0)), true, true))
        assertEquals(PlannedTripState(PlannedStateKind.PlanB), plannedTripState(look.copy(broken = 1, firstDelay = 3), true, true))
    }

    @Test
    fun aDelayOfACancelledFirstRideIsNoDelay() {
        assertEquals(PlannedTripState(PlannedStateKind.Fails), plannedTripState(look.copy(cancelled = setOf(0), firstDelay = 5), false, true))
    }

    @Test
    fun stateWords() {
        val w = PlannedStateWords(onTime = "pünktlich", late = "+%1\$d", planB = "Plan B verfügbar", fails = "Verbindung fällt aus", broken = "Umstieg klappt nicht")
        assertEquals("pünktlich", plannedStateText(PlannedTripState(PlannedStateKind.OnTime), w))
        assertEquals("+4", plannedStateText(PlannedTripState(PlannedStateKind.Late, 4), w))
        assertEquals("Plan B verfügbar", plannedStateText(PlannedTripState(PlannedStateKind.PlanB), w))
        assertEquals("Verbindung fällt aus", plannedStateText(PlannedTripState(PlannedStateKind.Fails), w))
        assertEquals("Umstieg klappt nicht", plannedStateText(PlannedTripState(PlannedStateKind.Broken), w))
    }

    // --- which trip the widget and the watch show ---

    private val berlinHbf = Stop("de-DELFI_de:11000:900003201", "Berlin Hbf", 52.5251, 13.3694, null)
    private val potsdam = Stop("de-DELFI_de:12054:900230999", "Potsdam Hbf", 52.3917, 13.0668, null)
    private fun trip(id: String, leaves: String, day: Int = 9, offered: Boolean = false): PlannedTrip {
        val ride = Leg(
            "RE1", "regional", false, berlinHbf.name, potsdam.name, t(leaves, day), t(leaves, day), t(leaves, day).plusMinutes(30), t(leaves, day).plusMinutes(30),
            null, null, potsdam.name, false, fromPlace = berlinHbf, toPlace = potsdam, tripId = "re1-$id", realtime = true,
        )
        return PlannedTrip(id, Journey(listOf(ride)), berlinHbf.name, potsdam.name, t(leaves, day), 10, offered = offered)
    }

    @Test
    fun theNextPlannedTripWithinTheHorizon() {
        val trips = listOf(trip("a", "06:00"), trip("b", "09:00"), trip("c", "12:00"))
        assertEquals("b", nextPlannedTrip(trips, t("07:00"), horizonMinutes = 24 * 60)?.id)
        assertNull(nextPlannedTrip(trips, t("07:00"), horizonMinutes = 90))
        // An offered start is no longer counted down.
        assertEquals("c", nextPlannedTrip(listOf(trip("b", "09:00", offered = true), trip("c", "12:00")), t("07:00"), 24 * 60)?.id)
    }
}
