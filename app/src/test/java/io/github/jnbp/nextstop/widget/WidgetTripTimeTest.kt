package io.github.jnbp.nextstop.widget

import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.ui.StepKind
import io.github.jnbp.nextstop.ui.TripStep
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The widget's time of the followed trip (WidgetTripTime.kt): the app's own estimate says "ca."
 * as on the phone and never looks like a delay of the provider (struck timetable time, "+N").
 */
class WidgetTripTimeTest {
    private val now = OffsetDateTime.parse("2026-01-01T10:00:00+01:00")

    // A ride the provider says is 4 min late (10:20 instead of 10:16).
    private val late = Leg(
        "X1", "bus", false, "Testweg", "Testplatz", now, now, now.plusMinutes(20), now.plusMinutes(16),
        null, null, null, false, realtime = true,
    )

    private fun step(estimated: Boolean, minutes: Long = 23, kind: StepKind = StepKind.GetOff) =
        TripStep(kind, now.plusMinutes(minutes), late, "Testplatz", estimated = estimated)

    @Test
    fun theOwnEstimateSaysAbout() {
        assertTrue(widgetCountAbout(step(true), 23))
        assertFalse(widgetCountAbout(step(false), 20))
    }

    @Test
    fun nowAndArrivedSayNoAbout() {
        assertFalse(widgetCountAbout(step(true, 0), 0))
        assertFalse(widgetCountAbout(step(true, kind = StepKind.Arrived), 5))
    }

    @Test
    fun theProviderDelayIsStruckAndCountedOnlyForItsOwnTime() {
        assertEquals(now.plusMinutes(16), widgetStruckPlanned(step(false, 20)))
        assertEquals(4L, widgetStepDelay(step(false, 20)))
    }

    @Test
    fun theOwnEstimateIsNeverStruckOrCountedAsDelay() {
        assertNull(widgetStruckPlanned(step(true)))
        assertEquals(0L, widgetStepDelay(step(true)))
    }

    @Test
    fun aboutFitsTheNarrowForms() {
        // The small tile (44 dp) holds "ca." on its own line; the compact row loses little room.
        assertTrue(widgetTextWidth("ca.", 10f, 1.3f) < 44f - 8f)
        assertTrue(widgetTextWidth("ca.", 12f, 1.3f) + 3f < 30f)
    }

    @Test
    fun aboutInTheTileOnlyWhereTheMinutesStillFit() {
        // The small tile (44 dp, minutes 16 sp): "ca." fits up to a font scale of 1.3, not at 2.0.
        assertTrue(widgetTileAboutFits(44f, 16f, badge = false, scale = 1f))
        assertTrue(widgetTileAboutFits(44f, 16f, badge = false, scale = 1.3f))
        assertFalse(widgetTileAboutFits(44f, 16f, badge = false, scale = 2f))
        // The big tile (62 dp, minutes 20 sp and the line badge): to 1.3 as well, not at 2.0.
        assertTrue(widgetTileAboutFits(62f, 20f, badge = true, scale = 1.3f))
        assertFalse(widgetTileAboutFits(62f, 20f, badge = true, scale = 2f))
    }

    @Test
    fun everyStepKindAndTheBoardingOverdue() {
        // Board (wait / overdue, the app's estimate), GetOff (ride), WalkToEnd (walk): "ca." with
        // minutes to go; Arrived never. The provider's time never says "ca.".
        for (kind in listOf(StepKind.Board, StepKind.GetOff, StepKind.WalkToEnd)) {
            assertTrue("$kind", widgetCountAbout(step(true, kind = kind), 5))
            assertFalse("$kind", widgetCountAbout(step(false, kind = kind), 5))
            assertNull("$kind", widgetStruckPlanned(step(true, kind = kind)))
            assertEquals("$kind", 0L, widgetStepDelay(step(true, kind = kind)))
        }
        // The walk has no timetable time of a ride to strike, nor a delay.
        assertNull(widgetStruckPlanned(step(false, kind = StepKind.WalkToEnd)))
        assertEquals(0L, widgetStepDelay(step(false, kind = StepKind.WalkToEnd)))
        assertFalse(widgetCountAbout(step(true, kind = StepKind.Arrived), 0))
    }
}
