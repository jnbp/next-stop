package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.DelayDisplay
import io.github.jnbp.nextstop.data.EtaExtra
import io.github.jnbp.nextstop.data.EtaExtraKind
import io.github.jnbp.nextstop.data.Leg
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv139: the line under getting off in the blue box of the live trip: the main time (the
 * countdown's, as the notification shows it) first, the GPS estimate after it.
 */
class LiveArrivalLineTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T$clock+01:00")

    // A made-up ride, nine minutes late at its end: planned 18:33, live 18:42.
    private val ride = Leg(
        "S9", "suburban", false, "Example A", "Example B", at("18:10:00"), at("18:10:00"), at("18:42:00"), at("18:33:00"), null, "6", null, false,
        realtime = true,
    )

    private fun getOff(time: OffsetDateTime = at("18:42:00"), estimated: Boolean = false) =
        TripStep(StepKind.GetOff, time, ride, "Example B", estimated = estimated)

    private fun texts(line: ArrivalLine) = arrivalTexts(
        line,
        at = { "an $it" },
        delayText = { "%+d′".format(it) },
        extraText = { extra ->
            when (extra.kind) {
                EtaExtraKind.ByGps -> "laut GPS ca. ${extra.time!!.clock()}"
                EtaExtraKind.LiveLags -> "Echtzeit ${extra.time!!.clock()} hängt hinterher"
                else -> extra.kind.name
            }
        },
    )

    @Test
    fun gpsDiffersMainTimeFirstWithItsDelay() {
        val line = arrivalLine(getOff(), EtaExtra(EtaExtraKind.ByGps, at("18:39:10")), DelayDisplay.RealtimeAndDelay)!!
        // The time the countdown counts to and the notification shows ("Aussteigen 18:42 +9′").
        assertEquals(at("18:42:00"), line.shown.clock)
        assertEquals(9L, line.shown.delay)
        assertEquals(ArrivalTexts("an 18:42 +9′", "laut GPS ca. 18:39"), texts(line))
    }

    @Test
    fun gpsWithinAMinuteShowsTheMainTimeAlone() {
        val later = arrivalLine(getOff(), EtaExtra(EtaExtraKind.ByGps, at("18:43:50")), DelayDisplay.RealtimeAndDelay)!!
        assertNull(later.extra)
        assertEquals(ArrivalTexts("an 18:42 +9′", null), texts(later))
        val earlier = arrivalLine(getOff(at("18:42:30")), EtaExtra(EtaExtraKind.ByGps, at("18:41:05")), DelayDisplay.RealtimeAndDelay)!!
        assertNull(earlier.extra)
        // Two minutes apart by the clock: both.
        val apart = arrivalLine(getOff(), EtaExtra(EtaExtraKind.ByGps, at("18:40:00")), DelayDisplay.RealtimeAndDelay)!!
        assertEquals("laut GPS ca. 18:40", texts(apart).extra)
    }

    @Test
    fun noGpsEstimateShowsTheMainTimeAlone() {
        val line = arrivalLine(getOff(), null, DelayDisplay.RealtimeAndDelay)!!
        assertEquals(ArrivalTexts("an 18:42 +9′", null), texts(line))
    }

    @Test
    fun aReasonStaysEvenWithinAMinute() {
        // The own estimate leads ("~", no delay); why stays, though its time is close.
        val line = arrivalLine(getOff(at("18:41:00"), estimated = true), EtaExtra(EtaExtraKind.LiveLags, at("18:42:00")), DelayDisplay.RealtimeAndDelay)!!
        assertTrue(line.estimated)
        assertNull(line.shown.delay)
        assertEquals(ArrivalTexts("an ~18:41", "Echtzeit 18:42 hängt hinterher"), texts(line))
    }

    @Test
    fun theDelaySettingIsTheNotificationsOne() {
        // "Planzeit + Verspätung": the timetable time with "+9′", as stepShownTime gives the notification.
        val planned = arrivalLine(getOff(), null, DelayDisplay.PlannedAndDelay)!!
        assertEquals("an 18:33 +9′", texts(planned).main)
        // "Nur Echtzeit": the live time alone.
        val only = arrivalLine(getOff(), null, DelayDisplay.RealtimeOnly)!!
        assertEquals("an 18:42", texts(only).main)
    }

    @Test
    fun aDepartureBannerKeepsItsOwnWords() {
        val board = TripStep(StepKind.Board, at("18:10:00"), ride, "Example A")
        assertNull(arrivalLine(board, EtaExtra(EtaExtraKind.ByGps, at("18:39:00")), DelayDisplay.RealtimeAndDelay))
        // Its clock times are the step's time, the one the countdown counts to.
        assertEquals(at("18:10:00"), board.time)
    }

    @Test
    fun largeFontKeepsTheMainTimeAndCutsTheGpsPartFirst() {
        // Room enough: the GPS part takes what is left.
        assertEquals(400, arrivalExtraRoom(available = 600, mainWidth = 200, minExtra = 44))
        // A large font: only a stub would be left, so the GPS part goes; the main time stays whole.
        assertEquals(0, arrivalExtraRoom(available = 320, mainWidth = 300, minExtra = 44))
        // Wider than the line itself: still nothing for the GPS part.
        assertEquals(0, arrivalExtraRoom(available = 200, mainWidth = 260, minExtra = 44))
        // Just enough.
        assertEquals(44, arrivalExtraRoom(available = 344, mainWidth = 300, minExtra = 44))
    }

    @Test
    fun sameAsMainOnlyForPlainTimes() {
        assertTrue(sameAsMain(EtaExtra(EtaExtraKind.ByGps, at("18:41:00")), at("18:42:00")))
        assertFalse(sameAsMain(EtaExtra(EtaExtraKind.LiveOff, at("18:42:00")), at("18:42:00")))
        assertFalse(sameAsMain(EtaExtra(EtaExtraKind.Diversion, null), at("18:42:00")))
    }

    @Test
    fun everyDelaySettingShowsWhatTheNotificationShows() {
        // rv139 review: the banner takes the notification's own function (stepShownTime), for a
        // live time and for the app's estimate alike, so the two never differ.
        val steps = listOf(getOff(), getOff(at("18:45:00"), estimated = true))
        for (display in DelayDisplay.entries) for (step in steps) {
            assertEquals("$display ${step.estimated}", stepShownTime(display, step), arrivalLine(step, null, display)!!.shown)
        }
    }

    @Test
    fun theAppsEstimateStandsAloneInTheNotificationToo() {
        // rv139 review: a getting off the app estimated (~18:45) while the provider says 9 late: no
        // timetable time 18:33 in "Planzeit + Verspätung" and no "+9′" beside it, as on the watch.
        val step = getOff(at("18:45:00"), estimated = true)
        for (display in DelayDisplay.entries) {
            val shown = stepShownTime(display, step)
            assertEquals(at("18:45:00"), shown.clock)
            assertNull(shown.delay)
            assertNull(shown.struck)
        }
        // A step to board that is overdue keeps the provider's delay.
        val board = TripStep(StepKind.Board, at("18:13:00"), ride.copy(departure = at("18:13:00")), "Example A", estimated = true)
        assertEquals(3L, stepShownTime(DelayDisplay.RealtimeAndDelay, board).delay)
    }
}
