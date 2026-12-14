package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapBrightnessTest {
    /** A window with its own brightness ([value]) and every value written to it ([writes]). */
    private class FakeWindow(var value: Float = WINDOW_BRIGHTNESS_NONE) {
        val writes = mutableListOf<Float>()
        val controller = MapBrightnessController(read = { value }, write = { value = it; writes += it })
    }

    @Test
    fun onlyTheSettingOnAMapInFrontAndAwakeRaises() {
        assertTrue(mapBrightnessWanted(on = true, onMap = true, resumed = true, ambient = false))
        assertFalse(mapBrightnessWanted(on = false, onMap = true, resumed = true, ambient = false))
        assertFalse(mapBrightnessWanted(on = true, onMap = false, resumed = true, ambient = false))
        assertFalse(mapBrightnessWanted(on = true, onMap = true, resumed = false, ambient = false))
        assertFalse(mapBrightnessWanted(on = true, onMap = true, resumed = true, ambient = true))
    }

    @Test
    fun enteringRaisesOnceAndLeavingRestores() {
        val window = FakeWindow()
        window.controller.update(true)
        assertEquals(MAP_WINDOW_BRIGHTNESS, window.value)
        assertTrue(window.controller.raised)
        // Again (a recomposition): no second write, the brightness from before is kept.
        window.controller.update(true)
        assertEquals(listOf(MAP_WINDOW_BRIGHTNESS), window.writes)
        window.controller.release()
        assertEquals(WINDOW_BRIGHTNESS_NONE, window.value)
        assertFalse(window.controller.raised)
    }

    @Test
    fun theBrightnessIsHighButNotFull() {
        assertTrue(MAP_WINDOW_BRIGHTNESS >= 0.7f && MAP_WINDOW_BRIGHTNESS < 1f)
    }

    @Test
    fun ambientGivesBackTheWindowsOwnValueAndWakingRaisesAgain() {
        // A window with a brightness of its own (not the system's): that one comes back.
        val window = FakeWindow(value = 0.35f)
        window.controller.update(mapBrightnessWanted(on = true, onMap = true, resumed = true, ambient = false))
        assertEquals(MAP_WINDOW_BRIGHTNESS, window.value)
        window.controller.update(mapBrightnessWanted(on = true, onMap = true, resumed = true, ambient = true))
        assertEquals(0.35f, window.value)
        window.controller.update(mapBrightnessWanted(on = true, onMap = true, resumed = true, ambient = false))
        assertEquals(MAP_WINDOW_BRIGHTNESS, window.value)
        // The app to the background: back as well.
        window.controller.update(mapBrightnessWanted(on = true, onMap = true, resumed = false, ambient = false))
        assertEquals(0.35f, window.value)
    }

    @Test
    fun theSettingOffNeverTouchesTheWindow() {
        val window = FakeWindow()
        window.controller.update(mapBrightnessWanted(on = false, onMap = true, resumed = true, ambient = false))
        window.controller.release()
        assertTrue(window.writes.isEmpty())
        assertEquals(WINDOW_BRIGHTNESS_NONE, window.value)
    }

    @Test
    fun switchingTheSettingOffOnTheMapRestoresAtOnce() {
        val window = FakeWindow()
        window.controller.update(mapBrightnessWanted(on = true, onMap = true, resumed = true, ambient = false))
        window.controller.update(mapBrightnessWanted(on = false, onMap = true, resumed = true, ambient = false))
        assertEquals(WINDOW_BRIGHTNESS_NONE, window.value)
        // Leaving afterwards writes nothing more.
        window.controller.release()
        assertEquals(listOf(MAP_WINDOW_BRIGHTNESS, WINDOW_BRIGHTNESS_NONE), window.writes)
    }

    @Test
    fun twoMapsAtOnceShareTheRaiseAndTheWindowsOwnValueComesBack() {
        // A page change from one map to another: the new one is there before the old one goes.
        val window = FakeWindow(value = 0.35f)
        val first = Any()
        val second = Any()
        window.controller.update(first, true)
        window.controller.update(second, true)
        assertEquals(listOf(MAP_WINDOW_BRIGHTNESS), window.writes)
        // The old one goes: the new one keeps the raise.
        window.controller.release(first)
        assertEquals(MAP_WINDOW_BRIGHTNESS, window.value)
        // The new one goes too: the window's own value, not the raised one.
        window.controller.release(second)
        assertEquals(0.35f, window.value)
        assertFalse(window.controller.raised)
        // In the other order as well.
        window.controller.update(first, true)
        window.controller.update(second, true)
        window.controller.release(second)
        window.controller.release(first)
        assertEquals(0.35f, window.value)
        assertEquals(listOf(MAP_WINDOW_BRIGHTNESS, 0.35f, MAP_WINDOW_BRIGHTNESS, 0.35f), window.writes)
    }

    @Test
    fun offByDefault() {
        assertFalse(settingFlag(emptyMap(), WatchSettingKeys.MAP_BRIGHTEN, default = false))
        val on = withSetting(emptyMap(), WatchSettingKeys.MAP_BRIGHTEN, "true", 1L)
        assertTrue(settingFlag(parseSettings(settingsJson(on)), WatchSettingKeys.MAP_BRIGHTEN, default = false))
    }
}
