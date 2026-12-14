package io.github.jnbp.nextstop.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv163: the lines and the station signs fade by the zoom over a short range again; only the
 * vehicles switch by a step at their tiers (and pop, see VehicleTierPop).
 */
class ZoomTiersTest {
    private fun assertStep(json: String, vararg zooms: Double) {
        assertTrue(json, json.startsWith("[\"step\", [\"zoom\"]"))
        assertFalse(json, json.contains("interpolate"))
        for (zoom in zooms) assertTrue("$zoom in $json", json.contains(", $zoom, "))
    }

    /** A soft fade: linear over the zoom through [zooms], every ramp between 0.5 and 0.8 levels long. */
    private fun assertFade(json: String, vararg zooms: Double) {
        assertTrue(json, json.startsWith("[\"interpolate\", [\"linear\"], [\"zoom\"]"))
        assertFalse(json, json.contains("\"step\""))
        for (zoom in zooms) assertTrue("$zoom in $json", json.contains(", $zoom, ") || json.contains(", $zoom]"))
    }

    @Test
    fun theLinesFadeAtTheirTiers() {
        assertFade(networkOpacity().toString(), 8.0, 8.6, CITY_ZOOM - 0.35, CITY_ZOOM + 0.35)
        assertFade(tramLineOpacity().toString(), 8.0, 8.6, 13.6, 14.4)
        assertFade(tileTramLineOpacity().toString(), 11.0, 11.6, 14.0, 14.6, 16.5, 17.0)
        assertFade(longDistanceOpacity().toString(), 4.0, 4.6, 6.0, 6.6, 8.2, 8.9)
    }

    @Test
    fun theStationSignsFadeAtTheirTiers() {
        assertFade(stopSignOpacity().toString(), CITY_ZOOM, CITY_ZOOM + 0.6)
        assertFade(namedSignOpacity().toString(), CITY_ZOOM, CITY_ZOOM + 0.6, STOP_NAME_ZOOM - 0.6, STOP_NAME_ZOOM)
        assertFade(stopNameOpacity().toString(), STOP_NAME_ZOOM, STOP_NAME_ZOOM + 0.6)
        assertFade(noticeOpacity(1f).toString(), MAP_NOTICE_ZOOM, MAP_NOTICE_ZOOM + 0.6)
        assertFade(selectedPositionOpacity(1f).toString(), SELECTED_POSITION_ZOOM, SELECTED_POSITION_ZOOM + 0.5)
    }

    @Test
    fun theVehiclesStillSwitch() {
        assertStep(vehicleDotOpacityForTest().toString(), VEHICLE_DOT_MIN_ZOOM)
    }

    @Test
    fun aFadeOutSwitchesInItsMiddle() {
        assertEquals(CITY_ZOOM, fadeOutSwitchZoom(CITY_ZOOM - 0.5, CITY_ZOOM + 0.5), 1e-9)
        assertEquals(14.0, fadeOutSwitchZoom(13.6, 14.4), 1e-9)
    }

    /** No sign pops by the zoom any more (rv163): the sign tier pop is gone, nothing sizes the stop layers per frame. */
    @Test
    fun theSignsNoLongerPop() {
        val dir = listOf(File("app/src/main/java/io/github/jnbp/nextstop/ui"), File("src/main/java/io/github/jnbp/nextstop/ui")).first { it.isDirectory }
        val text = dir.listFiles()!!.filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        assertFalse(text.contains("setSignTierPop("))
        assertFalse(text.contains("StopSignTierPop("))
    }

    @Test
    fun thePulseGoesWithItsBadgesTextSize() {
        val json = pulseOffsetExpression().toString()
        assertTrue(json, json.startsWith("[\"interpolate\", [\"linear\"]"))
        assertTrue(json, json.contains("[\"get\", \"poff\"]"))
        assertTrue(json, json.contains("[\"get\", \"op\"]"))
        assertFalse(json, json.contains("[\"zoom\"]"))
    }
}
