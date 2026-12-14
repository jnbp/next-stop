package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.ui.theme.MapStyleChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapStylesTest {
    @Test
    fun mainStylesStayAsTheyWere() {
        assertEquals("https://tiles.openfreemap.org/styles/positron", mapStyleUrl(MapStyleChoice.Light, appDark = true))
        assertEquals("https://tiles.openfreemap.org/styles/liberty", mapStyleUrl(MapStyleChoice.Colorful, appDark = false))
        assertEquals("https://tiles.openfreemap.org/styles/dark", mapStyleUrl(MapStyleChoice.Dark, appDark = false))
        assertEquals(mapStyleUrl(MapStyleChoice.Light, false), mapStyleUrl(MapStyleChoice.Auto, appDark = false))
        assertEquals(mapStyleUrl(MapStyleChoice.Dark, false), mapStyleUrl(MapStyleChoice.Auto, appDark = true))
    }

    @Test
    fun furtherStyles() {
        assertEquals("https://tiles.openfreemap.org/styles/fiord", mapStyleUrl(MapStyleChoice.Fiord, appDark = false))
        // 3D is Liberty, whose buildings stand up once the camera is tilted.
        assertEquals(mapStyleUrl(MapStyleChoice.Colorful, false), mapStyleUrl(MapStyleChoice.ThreeD, appDark = true))
        assertEquals(listOf(MapStyleChoice.Fiord, MapStyleChoice.ThreeD), MORE_MAP_STYLES)
    }

    @Test
    fun darkInkOnDarkMaps() {
        assertTrue(isDarkMapStyle(mapStyleUrl(MapStyleChoice.Dark, false)))
        assertTrue(isDarkMapStyle(mapStyleUrl(MapStyleChoice.Fiord, false)))
        assertFalse(isDarkMapStyle(mapStyleUrl(MapStyleChoice.Light, false)))
        assertFalse(isDarkMapStyle(mapStyleUrl(MapStyleChoice.ThreeD, false)))
        assertFalse(isDarkMapStyle(mapStyleUrl(MapStyleChoice.Colorful, false)))
    }

    @Test
    fun onlyTheThreeDMapIsTilted() {
        MapStyleChoice.entries.forEach { choice ->
            val tilt = mapBaseTilt(choice)
            if (choice == MapStyleChoice.ThreeD) assertTrue(tilt in 55.0..60.0) else assertEquals(0.0, tilt, 0.0)
            // A camera MapLibre may take (see cameraOk), so the guards let the slant through.
            assertTrue(cameraOk(48.14, 11.58, 15.0, 0.0, tilt))
        }
    }

    @Test
    fun storedNamesStay() {
        // Stored by name (AppPrefs): the old four keep their names, the new ones are added at the end.
        assertEquals(listOf("Light", "Colorful", "Dark", "Auto", "Fiord", "ThreeD"), MapStyleChoice.entries.map { it.name })
    }

    @Test
    fun automaticKeepsPositronAndDarkByDefault() {
        assertEquals(MapStyleChoice.Light, resolveMapStyle(MapStyleChoice.Auto, appDark = false))
        assertEquals(MapStyleChoice.Dark, resolveMapStyle(MapStyleChoice.Auto, appDark = true))
        assertEquals(LIGHT_MAP_STYLE_URL, mapStyleUrl(resolveMapStyle(MapStyleChoice.Auto, false), false))
    }

    @Test
    fun automaticUsesThePickedLightAndDarkStyles() {
        val light = MapStyleChoice.Colorful
        val dark = MapStyleChoice.Fiord
        assertEquals(light, resolveMapStyle(MapStyleChoice.Auto, false, light, dark))
        assertEquals(dark, resolveMapStyle(MapStyleChoice.Auto, true, light, dark))
        // 3D as the light style brings its tilt along.
        assertEquals(MAP_3D_TILT, mapBaseTilt(resolveMapStyle(MapStyleChoice.Auto, false, MapStyleChoice.ThreeD, dark)), 0.0)
        assertEquals(0.0, mapBaseTilt(resolveMapStyle(MapStyleChoice.Auto, true, MapStyleChoice.ThreeD, dark)), 0.0)
    }

    @Test
    fun aChosenStyleIgnoresTheAutomaticPicks() {
        MapStyleChoice.entries.filter { it != MapStyleChoice.Auto }.forEach { choice ->
            assertEquals(choice, resolveMapStyle(choice, true, MapStyleChoice.Colorful, MapStyleChoice.Fiord))
            assertEquals(choice, resolveMapStyle(choice, false, MapStyleChoice.Colorful, MapStyleChoice.Fiord))
        }
    }

    @Test
    fun picksFromTheWrongSideFallBack() {
        // Never a light map in the dark look, never "automatic" itself.
        assertEquals(MapStyleChoice.Dark, resolveMapStyle(MapStyleChoice.Auto, true, autoDark = MapStyleChoice.Light))
        assertEquals(MapStyleChoice.Light, resolveMapStyle(MapStyleChoice.Auto, false, autoLight = MapStyleChoice.Fiord))
        assertEquals(MapStyleChoice.Light, resolveMapStyle(MapStyleChoice.Auto, false, autoLight = MapStyleChoice.Auto))
        AUTO_DARK_MAP_STYLES.forEach { assertTrue(isDarkMapStyle(mapStyleUrl(it, true))) }
        AUTO_LIGHT_MAP_STYLES.forEach { assertFalse(isDarkMapStyle(mapStyleUrl(it, false))) }
    }

    @Test
    fun statusBarFollowsTheMapUnderIt() {
        fun over(choice: MapStyleChoice, appDark: Boolean) =
            statusBarOnDark(appDark, mapUnder = true, mapDark = isDarkMapStyle(mapStyleUrl(resolveMapStyle(choice, appDark), appDark)))
        // A dark map in a light app: light icons; a light map in a dark app: dark icons.
        assertTrue(over(MapStyleChoice.Dark, appDark = false))
        assertTrue(over(MapStyleChoice.Fiord, appDark = false))
        assertFalse(over(MapStyleChoice.Light, appDark = true))
        assertFalse(over(MapStyleChoice.ThreeD, appDark = true))
        assertTrue(over(MapStyleChoice.Auto, appDark = true))
        assertFalse(over(MapStyleChoice.Auto, appDark = false))
        // Off the map the app decides.
        assertTrue(statusBarOnDark(appDark = true, mapUnder = false, mapDark = false))
        assertFalse(statusBarOnDark(appDark = false, mapUnder = false, mapDark = true))
    }
}
