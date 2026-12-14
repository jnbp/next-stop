package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import io.github.jnbp.nextstop.data.MapArea
import io.github.jnbp.nextstop.data.mapHomeBox
import org.junit.Test

/**
 * rv99regions: the coverage map flies from the world to the region only once it is in view (the
 * setup builds its pages ahead and the map sat below the fold, so the flight ran unseen); a tap
 * on an area zooms gently there.
 */
class CoverageInViewTest {
    @Test
    fun aMapMostlyInViewCounts() {
        assertTrue(coverageInView(visibleWidth = 800f, visibleHeight = 560f, width = 800f, height = 560f))
        assertTrue(coverageInView(800f, 560f * COVERAGE_IN_VIEW_SHARE, 800f, 560f))
    }

    @Test
    fun aMapCutAtTheFoldDoesNotStartTheFlight() {
        // The setup on a phone: a little more than half of the map peeks above the buttons.
        assertFalse(coverageInView(800f, 312f, 800f, 559f))
        assertFalse(coverageInView(800f, 0f, 800f, 559f))
    }

    @Test
    fun aPageOfThePagerBesideTheOneShownDoesNotCount() {
        // Composed ahead beside the page on screen: nothing (or a sliver) of it is in the window.
        assertFalse(coverageInView(0f, 559f, 800f, 559f))
        assertFalse(coverageInView(200f, 559f, 800f, 559f))
    }

    @Test
    fun aMapTallerThanTheWindowStartsOnceHalfTheWindowShowsIt() {
        // A phone in landscape: the map 2000 x 1600 px, the window 1080 px tall; at most ~900 px of it in view.
        assertFalse(coverageInView(2000f, 900f, 2000f, 1600f))
        assertTrue(coverageInView(2000f, 900f, 2000f, 1600f, windowHeight = 1080f))
        assertTrue(coverageInView(2000f, 540f, 2000f, 1600f, windowHeight = 1080f))
        // Still not while it only peeks in, nor beside the page shown.
        assertFalse(coverageInView(2000f, 300f, 2000f, 1600f, windowHeight = 1080f))
        assertFalse(coverageInView(0f, 900f, 2000f, 1600f, windowHeight = 1080f))
        // A map that fits keeps its own rule: the setup's fold still holds it back.
        assertFalse(coverageInView(800f, 312f, 800f, 559f, windowHeight = 2400f))
    }

    @Test
    fun aMapNotMeasuredYetDoesNotCount() {
        assertFalse(coverageInView(0f, 0f, 0f, 0f))
    }

    @Test
    fun theZoomToATappedAreaIsGentleAndQuickerThanTheFlight() {
        assertTrue(COVERAGE_TAP_MILLIS > COVERAGE_ZOOM_MILLIS)
        assertTrue(COVERAGE_TAP_MILLIS < COVERAGE_FLY_MILLIS)
        assertEquals(700, COVERAGE_TAP_MILLIS)
    }

    @Test
    fun aTapOnACityStateComesCloserThanTheMapsRestingPlace() {
        // About Berlin: 0.8 by 0.4 degrees.
        val city = MapArea("DE", "berlin", listOf(doubleArrayOf(13.1, 52.35, 13.8, 52.35, 13.8, 52.7, 13.1, 52.7)))
        val tap = coverageTapBox(city)
        val home = mapHomeBox(city)
        assertEquals(2.0, tap.north - tap.south, 1e-9)
        assertEquals(4.0, tap.east - tap.west, 1e-9)
        assertTrue(tap.north - tap.south < home.north - home.south)
        // Centred on the area.
        assertEquals(13.45, (tap.west + tap.east) / 2, 1e-9)
    }

    @Test
    fun aTapOnACountryFramesItWithAMargin() {
        val country = MapArea("PL", null, listOf(doubleArrayOf(14.0, 49.0, 24.0, 49.0, 24.0, 55.0, 14.0, 55.0)))
        val tap = coverageTapBox(country)
        assertEquals(12.0, tap.north - tap.south, 1e-9)
        assertEquals(20.0, tap.east - tap.west, 1e-9)
        // A big country: nearly itself.
        val big = MapArea("XX", null, listOf(doubleArrayOf(0.0, 0.0, 40.0, 0.0, 40.0, 20.0, 0.0, 20.0)))
        assertEquals(44.0, coverageTapBox(big).east - coverageTapBox(big).west, 1e-9)
    }
}
