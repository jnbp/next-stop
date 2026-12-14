package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv191: the soft fade of a new map picture, its setting, and the kept pictures of a map session. */
class MapFadeTest {
    private val old = Any()
    private val new = Any()

    @Test
    fun onlyAFreshNewPictureFadesWithTheSettingOnAndAwake() {
        assertTrue(mapFadeWanted(on = true, ambient = false, old = old, new = new, fresh = true))
        assertFalse(mapFadeWanted(on = false, ambient = false, old = old, new = new, fresh = true))
        assertFalse(mapFadeWanted(on = true, ambient = true, old = old, new = new, fresh = true))
        // A kept picture from the cache is known already: it simply shows.
        assertFalse(mapFadeWanted(on = true, ambient = false, old = old, new = new, fresh = false))
        // The first picture (nothing before) and the same one again do not fade.
        assertFalse(mapFadeWanted(on = true, ambient = false, old = null, new = new, fresh = true))
        assertFalse(mapFadeWanted(on = true, ambient = false, old = old, new = null, fresh = true))
        assertFalse(mapFadeWanted(on = true, ambient = false, old = new, new = new, fresh = true))
    }

    @Test
    fun theSettingIsOnByDefaultAndSyncsUnderItsKey() {
        assertEquals("mapFade", WatchSettingKeys.MAP_FADE)
        assertTrue(settingFlag(emptyMap(), WatchSettingKeys.MAP_FADE, default = MAP_FADE_DEFAULT))
        val off = withSetting(emptyMap(), WatchSettingKeys.MAP_FADE, "false", 1L)
        assertFalse(settingFlag(parseSettings(settingsJson(off)), WatchSettingKeys.MAP_FADE, default = MAP_FADE_DEFAULT))
    }

    private fun view(longitude: Double, zoom: Double = 16.0) = MapImageRequest(52.5, longitude, zoom, 400, 400, 2.0, false)

    /** The map as rememberMapImage asks: a kept picture covering the view is shown, else one is asked for (with its margin) and kept. */
    private class Session(capacity: Int) {
        val kept = KeptPictures<MapFrame>(capacity, frameOf = { it })
        var asked = 0
        fun show(view: MapImageRequest): MapFrame = kept.covering(view) ?: view.withMargin().frame.also { asked++; kept.keep(it) }
    }

    @Test
    fun panningAwayAndBackAsksNothingAgain() {
        val session = Session(capacity = 6)
        val home = session.show(view(13.40))
        session.show(view(13.43))
        session.show(view(13.46))
        assertEquals(3, session.asked)
        // Back to where the map started (and a little beside it): from the kept pictures, nothing asked.
        assertSame(home, session.show(view(13.40)))
        session.show(view(13.4001))
        session.show(view(13.43))
        assertEquals(3, session.asked)
    }

    @Test
    fun aKeptPictureOfAnotherZoomOrStyleDoesNotStandIn() {
        val session = Session(capacity = 6)
        session.show(view(13.40))
        session.show(view(13.40, zoom = 17.5))
        session.show(MapImageRequest(52.5, 13.40, 16.0, 400, 400, 2.0, true))
        assertEquals(3, session.asked)
    }

    @Test
    fun theKeptPicturesAreBoundedLeastRecentlyUsedFirst() {
        val session = Session(capacity = 2)
        val first = session.show(view(13.40))
        session.show(view(13.43))
        // Used again: the most recent now, so the next new one drops the other.
        assertSame(first, session.show(view(13.40)))
        session.show(view(13.46))
        assertEquals(2, session.kept.size)
        assertNotNull(session.kept.covering(view(13.40)))
        assertNull(session.kept.covering(view(13.43)))
    }

    @Test
    fun theQuickPicturesNeverStandForAView() {
        val kept = KeptPictures<Pair<MapFrame, Boolean>>(4, frameOf = { it.first }, usable = { !it.second })
        kept.keep(view(13.40).withMargin().frame to true)
        assertNull(kept.covering(view(13.40)))
        assertNull(kept.latest { true })
    }
}
