package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.RegionPackState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv99regions: findings of the UI walkthrough of 10 December 2026 on the regions and the setup. */
class RegionsTidyTest {
    @Test
    fun aCountryOfOneRegionWithoutAPackSaysSoOnce() {
        // France: "Kein Stationspaket" under the name; its body does not say it again.
        assertTrue(regionBodyRepeatsCountryLine(named = false, pack = RegionPackState.None, loading = false))
    }

    @Test
    fun theBodyKeepsItsPackLineWhereItAddsSomething() {
        // A region of a country of several: its own line is the only one.
        assertFalse(regionBodyRepeatsCountryLine(named = true, pack = RegionPackState.None, loading = false))
        // Something to load, delete or watch loading.
        assertFalse(regionBodyRepeatsCountryLine(named = false, pack = RegionPackState.Available, loading = false))
        assertFalse(regionBodyRepeatsCountryLine(named = false, pack = RegionPackState.Installed, loading = false))
        assertFalse(regionBodyRepeatsCountryLine(named = false, pack = RegionPackState.None, loading = true))
    }

    @Test
    fun morePillShowsOnlyBeforeThePageWasScrolled() {
        val peek = 120
        assertTrue(setupMoreVisible(measured = true, canScrollForward = true, scrolled = 0, peek = peek))
        // The page's own peek down and back keeps it.
        assertTrue(setupMoreVisible(true, true, peek, peek))
        // Scrolled by the user (or by "more" itself): it fades out and never covers a row.
        assertFalse(setupMoreVisible(true, true, peek + 1, peek))
        assertFalse(setupMoreVisible(true, true, 900, peek))
        // Nothing more below, or not measured yet.
        assertFalse(setupMoreVisible(true, false, 0, peek))
        assertFalse(setupMoreVisible(false, true, 0, peek))
    }
}
