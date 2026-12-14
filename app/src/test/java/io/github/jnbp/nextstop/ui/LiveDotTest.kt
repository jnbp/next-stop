package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The live dot of vehicles placed by live data: its beat, where it sits on a badge, and when
 * the hint about vehicle positions belongs on the map.
 */
class LiveDotTest {
    @Test
    fun pulseRestartsEveryBeat() {
        assertEquals(0f, livePulsePhase(0), 1e-6f)
        assertEquals(0.5f, livePulsePhase(LIVE_PULSE_MILLIS / 2), 1e-6f)
        assertEquals(0f, livePulsePhase(LIVE_PULSE_MILLIS * 7), 1e-6f)
        assertEquals(livePulsePhase(123), livePulsePhase(123 + LIVE_PULSE_MILLIS * 3), 1e-6f)
    }

    @Test
    fun pulseGrowsAndFades() {
        assertEquals(0f, livePulseReach(0f), 1e-6f)
        assertEquals(LIVE_PULSE_REACH_DP, livePulseReach(1f), 1e-6f)
        assertEquals(LIVE_PULSE_OPACITY, livePulseOpacity(0f), 1e-6f)
        assertEquals(0f, livePulseOpacity(1f), 1e-6f)
        var reach = -1f
        var opacity = 2f
        for (step in 0..20) {
            val phase = step / 20f
            assertTrue(livePulseReach(phase) >= reach)
            assertTrue(livePulseOpacity(phase) <= opacity)
            reach = livePulseReach(phase)
            opacity = livePulseOpacity(phase)
        }
        // Subtle: never wider than the reach the distance field of the map holds.
        assertTrue(livePulseReach(5f) <= LIVE_PULSE_REACH_DP)
    }

    @Test
    fun badgeImageIdPerColourAndKind() {
        assertEquals("ns-badge-1D9E75", badgeImageId("#1d9e75", live = false))
        assertEquals("ns-badge-1D9E75-live", badgeImageId("#1D9E75", live = true))
        assertTrue(badgeImageId("#FF0000", live = true) != badgeImageId("#00FF00", live = true))
    }

    @Test
    fun dotIsSmallAndReachesJustBeyondTheCorner() {
        // About 30 % smaller than the first dot (3 dp with a 1.5 dp outline), with a thin outline.
        assertTrue(LIVE_DOT_RADIUS_DP + LIVE_DOT_OUTLINE_DP <= 4.5f * 0.75f)
        assertTrue(LIVE_DOT_OUTLINE_DP <= 1f)
        val overhang = liveDotOverhangDp()
        assertTrue(overhang > 0f)
        assertTrue(overhang < LIVE_DOT_RADIUS_DP + LIVE_DOT_OUTLINE_DP)
    }

    @Test
    fun hintOnlyWithVehiclesOnTheMap() {
        assertTrue(vehicleHintWanted(hintOn = true, vehiclesShown = true, vehicleCount = 3))
        assertFalse(vehicleHintWanted(hintOn = false, vehiclesShown = true, vehicleCount = 3))
        assertFalse(vehicleHintWanted(hintOn = true, vehiclesShown = false, vehicleCount = 3))
        assertFalse(vehicleHintWanted(hintOn = true, vehiclesShown = true, vehicleCount = 0))
    }

    @Test
    fun theHintChangesSteadily() {
        // Shows after a short moment, goes only after a longer one (a reload of the vehicles is quicker).
        assertEquals(HINT_SHOW_AFTER_MILLIS, hintSwitchDelayMillis(wanted = true, sinceChangeMillis = 60_000L))
        assertEquals(HINT_HIDE_AFTER_MILLIS, hintSwitchDelayMillis(wanted = false, sinceChangeMillis = 60_000L))
        assertTrue(HINT_HIDE_AFTER_MILLIS > HINT_SHOW_AFTER_MILLIS)
        // Never changes again within two seconds of the last change.
        assertEquals(1_500L, hintSwitchDelayMillis(wanted = true, sinceChangeMillis = 500L))
        assertTrue(hintSwitchDelayMillis(wanted = false, sinceChangeMillis = 0L) >= HINT_STEADY_MILLIS)
    }

    @Test
    fun leavingTheMapHidesTheHintAtOnce() {
        // #141: off the map's pages (another tab) no waiting, also right after it showed.
        assertEquals(0L, hintSwitchDelayMillis(wanted = false, sinceChangeMillis = 0L, mapLeft = true))
        // Coming back to the map shows it as before.
        assertEquals(HINT_SHOW_AFTER_MILLIS, hintSwitchDelayMillis(wanted = true, sinceChangeMillis = 60_000L, mapLeft = true))
    }

    @Test
    fun pulseComesInWithItsBadgeAtTheZoomCrossing() {
        // rv137 review: the ring beats at the share the badges have popped in by, never stronger.
        assertEquals(0f, livePulseTierOpacity(LIVE_PULSE_OPACITY, 0f), 1e-6f)
        assertEquals(LIVE_PULSE_OPACITY * 0.5f, livePulseTierOpacity(LIVE_PULSE_OPACITY, 0.5f), 1e-6f)
        assertEquals(LIVE_PULSE_OPACITY, livePulseTierOpacity(LIVE_PULSE_OPACITY, 1f), 1e-6f)
        assertEquals(LIVE_PULSE_OPACITY, livePulseTierOpacity(LIVE_PULSE_OPACITY, 1.3f), 1e-6f)
    }
}
