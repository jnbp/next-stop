package io.github.jnbp.nextstop.wear.data

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapAheadTest {
    private fun view(side: Int = 456) = MapImageRequest(52.5219, 13.4132, zoom = 15.0, width = side, height = side, pixelRatio = 2.0, dark = true)

    /** [this] view moved by [screens] of its width to the east. */
    private fun MapImageRequest.moved(screens: Double) = copy(longitude = WebMercator.longitude(x + screens * unitsWide))

    @Test
    fun aRestingViewIsSatisfiedByItsPictureAhead() {
        // On every size of watch, or the same picture would be asked for over and over.
        for (side in listOf(384, 416, 450, 456, 480, 512)) {
            val view = view(side)
            assertTrue("$side", view.ahead(null, null).frame.hasRoomFor(view))
        }
    }

    @Test
    fun aPictureLedOnStillLeavesRoomBehind() {
        for (side in listOf(384, 456, 480)) {
            val now = view(side).moved(3.0)
            val led = now.ahead(view(side).x, view(side).y)
            assertTrue("$side", led.x > now.x)
            assertTrue("$side", led.frame.hasRoomFor(now))
        }
    }

    @Test
    fun theNextIsAskedForBeforeTheEdgeIsInSight() {
        val view = view()
        val frame = view.ahead(null, null).frame
        assertTrue(frame.hasRoomFor(view.moved(0.1)))
        val near = view.moved(0.25)
        assertTrue(frame.covers(near))
        assertFalse(frame.hasRoomFor(near))
        // The first, small picture is followed by a larger one at once.
        assertFalse(view.withMargin().frame.hasRoomFor(view))
    }

    @Test
    fun theFadeStaysWithinTheMargin() {
        val view = view()
        val frame = view.ahead(null, null).frame
        val margin = (1 - view.unitsWide / frame.unitsWide) / 2
        assertTrue(frame.softEdge(view) < margin)
        assertTrue(frame.softEdge(null) > 0f)
    }

    @Test
    fun earlierPicturesLieUnderTheViewWhileInSight() {
        val earlier = view().withMargin().frame
        assertTrue(earlier.trailsUnder(view().moved(0.8)))
        assertFalse(earlier.trailsUnder(view().moved(1.5)))
        assertFalse(earlier.trailsUnder(view().copy(zoom = 16.0)))
        assertFalse(earlier.trailsUnder(view().copy(dark = false)))
    }

    @Test
    fun aStopSpringsUpAndStands() {
        assertEquals(0f, stopEntrance(-5), 0f)
        assertEquals(0f, stopEntrance(0), 0f)
        assertEquals(1f, stopEntrance(STOP_ENTER_MILLIS), 0f)
        val sizes = (1..STOP_ENTER_MILLIS).map { stopEntrance(it) }
        assertTrue(sizes.all { it in 0f..1.1f })
        assertTrue(sizes.max() > 1.02f)
        // No jump at the end.
        assertEquals(1f, stopEntrance(STOP_ENTER_MILLIS - 1), 0.01f)
    }

    @Test
    fun whatIsInSightStaysOnTopOfWhatComes() {
        val first = view().withMargin().frame
        val second = view().ahead(null, null).frame
        val third = view().moved(0.5).ahead(null, null).frame
        // The newest at the bottom, the oldest on top.
        assertEquals(listOf(2, 1, 0), pictureOrder(listOf(first, second, third), listOf(false, false, false)))
        // A new zoom lies over the pictures of the old one.
        val closer = view().copy(zoom = 15.5).withMargin().frame
        assertEquals(listOf(0, 1, 2), pictureOrder(listOf(first, second, closer), listOf(false, false, false)))
    }

    @Test
    fun aQuickPictureNeverCoversASharpOne() {
        val sharp = view().withMargin().frame
        val quick = view().moved(0.9).frame
        assertEquals(listOf(1, 0), pictureOrder(listOf(sharp, quick), listOf(false, true)))
        assertEquals(listOf(0, 1), pictureOrder(listOf(quick, sharp), listOf(true, false)))
        assertEquals(emptyList<Int>(), pictureOrder(emptyList(), emptyList()))
    }

    @Test
    fun thePictureFarthestOutOfSightGoes() {
        val frames = listOf(view(), view().moved(-2.0), view().moved(0.4), view().moved(0.2)).map { it.withMargin().frame }
        assertEquals(1, pictureToDrop(frames, view()))
        // Never the newest.
        assertEquals(0, pictureToDrop(frames.take(2), view().moved(5.0)))
    }

    @Test
    fun aWideViewIsNotAskedForWithEveryStep() {
        // A view reaching 4.5 km in a city: the fifty stops found end 900 m away.
        val area = StopArea(52.52, 13.40, known = 900.0, asked = 4_500.0)
        assertTrue(area.does(52.52, 13.40, 4_500.0))
        assertTrue(area.does(52.523, 13.40, 4_500.0))
        // Moved to where no stops are known yet.
        assertFalse(area.does(52.53, 13.40, 4_500.0))
        // Zoomed in where stops are known, and where they are not.
        assertTrue(area.does(52.52, 13.40, 600.0))
        assertFalse(area.does(52.535, 13.40, 600.0))
    }

    @Test
    fun aPictureAheadIsGivenUpWhenItsTimeIsOver() = runBlocking {
        assertEquals("there", unlessEnded({ "there" }) { awaitCancellation() })
        assertEquals(null, unlessEnded<String>({ awaitCancellation() }) { })
    }

    @Test
    fun largePicturesAreKeptInSmallerNumber() {
        val kept = KeptPictures<Pair<String, Int>>(6, frameOf = { view().frame }, maxPixels = 100, pixelsOf = { it.second })
        listOf("a" to 40, "b" to 40, "c" to 40).forEach(kept::keep)
        assertEquals(2, kept.size)
        // One alone stays, however large.
        kept.keep("d" to 500)
        assertEquals(1, kept.size)
    }
}
