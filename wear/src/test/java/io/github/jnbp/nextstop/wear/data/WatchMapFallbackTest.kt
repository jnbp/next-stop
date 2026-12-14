package io.github.jnbp.nextstop.wear.data

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv186: when the watch draws its map picture itself, and that it never loops on an absent phone. */
class WatchMapFallbackTest {

    /**
     * One map on screen as rememberMapImage drives it, without the UI: [phoneAnswers] is what the
     * phone answers to each request, [ownDraws] whether the watch's own picture comes. Runs until
     * a picture is there or the map would only wait for the user; [tries] at most.
     */
    private class MapRun(phoneConnected: Boolean, val phoneAnswers: List<MapImageStatus>, val ownDraws: Boolean) {
        val source = MapPictureSource(phoneConnected)
        var ownTries = 0
        var picture = false
        var waitsForUser = false

        fun run(tries: Int = 20): MapRun {
            repeat(tries) {
                if (picture || waitsForUser) return this
                val phone = if (source.askPhone()) phoneAnswers[(source.phoneRequests - 1).coerceAtMost(phoneAnswers.lastIndex)] else null
                phone?.let { source.phoneAnswered(it) }
                if (phone == MapImageStatus.Ready) {
                    picture = true
                    return this
                }
                if (source.drawOwn(phone)) {
                    ownTries++
                    if (ownDraws) {
                        picture = true
                        return this
                    }
                }
                if (!source.retryByItself()) waitsForUser = true
            }
            return this
        }
    }

    @Test
    fun without_a_phone_the_phone_is_never_asked_and_the_watch_draws_at_once() {
        val run = MapRun(phoneConnected = false, phoneAnswers = listOf(MapImageStatus.NoPhone), ownDraws = true).run()
        assertEquals(0, run.source.phoneRequests)
        assertEquals(1, run.ownTries)
        assertTrue(run.picture)
    }

    @Test
    fun without_a_phone_and_without_network_nothing_loops() {
        val run = MapRun(phoneConnected = false, phoneAnswers = listOf(MapImageStatus.NoPhone), ownDraws = false).run(tries = 50)
        assertEquals(0, run.source.phoneRequests)
        assertEquals("one try of its own, then only the user's Try again", 1, run.ownTries)
        assertTrue(run.waitsForUser)
        assertEquals(MapImageStatus.NotDrawn, run.source.failedStatus(null))
    }

    @Test
    fun a_phone_that_fails_once_is_not_asked_again_and_the_watch_draws_at_once() {
        for (failure in listOf(MapImageStatus.NoPhone, MapImageStatus.NoAnswer, MapImageStatus.NotDrawn)) {
            val run = MapRun(phoneConnected = true, phoneAnswers = listOf(failure), ownDraws = true).run()
            assertEquals("$failure", 1, run.source.phoneRequests)
            assertEquals("$failure", 1, run.ownTries)
            assertTrue("$failure", run.picture)
            assertFalse("$failure", run.source.usesPhone)
            assertFalse("$failure", run.source.askPhone())
        }
    }

    @Test
    fun a_phone_that_fails_once_and_no_network_on_the_watch_stops_after_one_round() {
        val run = MapRun(phoneConnected = true, phoneAnswers = listOf(MapImageStatus.NoAnswer), ownDraws = false).run(tries = 50)
        assertEquals(1, run.source.phoneRequests)
        assertEquals(1, run.ownTries)
        assertTrue(run.waitsForUser)
        assertEquals(MapImageStatus.NoAnswer, run.source.failedStatus(MapImageStatus.NoAnswer))
        assertEquals(MapImageStatus.NotDrawn, run.source.failedStatus(MapImageStatus.NoPhone))
    }

    @Test
    fun with_the_phone_drawing_the_watch_never_draws() {
        val run = MapRun(phoneConnected = true, phoneAnswers = listOf(MapImageStatus.Ready), ownDraws = true).run()
        assertEquals(1, run.source.phoneRequests)
        assertEquals(0, run.ownTries)
        assertTrue(run.picture)
        assertTrue(run.source.usesPhone)
        assertTrue(run.source.retryByItself())
    }

    @Test
    fun a_closed_map_asks_and_draws_nothing_more() {
        val source = MapPictureSource(phoneConnected = true)
        source.close()
        assertFalse(source.askPhone())
        assertEquals(0, source.phoneRequests)
        assertFalse(source.drawOwn(null))
        assertFalse(source.drawOwn(MapImageStatus.NoPhone))
        assertFalse(source.retryByItself())
        source.userAsked(phoneConnected = true)
        assertFalse(source.askPhone())
    }

    @Test
    fun try_again_looks_for_the_phone_once_more() {
        val source = MapPictureSource(phoneConnected = false)
        assertFalse(source.askPhone())
        source.userAsked(phoneConnected = true)
        assertTrue(source.askPhone())
        assertEquals(1, source.phoneRequests)
        source.phoneAnswered(MapImageStatus.NoAnswer)
        source.userAsked(phoneConnected = false)
        assertFalse(source.askPhone())
        assertEquals(1, source.phoneRequests)
    }

    @Test
    fun the_watch_draws_only_after_a_failed_answer() {
        assertTrue(watchDrawsMapItself(MapImageStatus.NoPhone))
        assertTrue(watchDrawsMapItself(MapImageStatus.NoAnswer))
        assertTrue(watchDrawsMapItself(MapImageStatus.NotDrawn))
        assertFalse(watchDrawsMapItself(MapImageStatus.Ready))
        assertFalse(watchDrawsMapItself(MapImageStatus.Waiting))
        assertFalse(watchDrawsMapItself(MapImageStatus.Drawing))
        assertEquals(MapImageStatus.Ready, statusAfterOwnDrawing(MapImageStatus.NoPhone, drawn = true))
        assertEquals(MapImageStatus.NoAnswer, statusAfterOwnDrawing(MapImageStatus.NoAnswer, drawn = false))
    }

    @Test
    fun the_own_picture_has_the_phones_size_and_style() {
        // As WatchMapImages.View.of on the phone: the logical size is the pixels over the ratio.
        assertEquals(200, ownLogicalSide(400, 2.0))
        assertEquals(300, ownLogicalSide(450, 1.5))
        assertEquals(1, ownLogicalSide(0, 2.0))
        assertEquals(WATCH_DARK_MAP_STYLE_URL, ownMapStyleUrl(dark = true))
        assertEquals("https://tiles.openfreemap.org/styles/positron", ownMapStyleUrl(dark = false))
    }

    @Test
    fun the_dark_style_is_the_phones() {
        val watch = File("src/main/assets/watch-map-dark.json")
        val phone = File("../app/src/main/assets/watch-map-dark.json")
        if (!watch.exists() || !phone.exists()) return
        assertArrayEquals(phone.readBytes(), watch.readBytes())
    }
}
