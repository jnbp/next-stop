package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.PackJob
import io.github.jnbp.nextstop.data.PackJobState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv130: the bar of a region pack that loads (see PackProgressBar). */
class PackProgressBarTest {
    @Test
    fun theFractionOfAKnownSize() {
        assertEquals(0f, packProgressFraction(0, 100)!!, 0f)
        assertEquals(0.25f, packProgressFraction(25, 100)!!, 1e-6f)
        assertEquals(1f, packProgressFraction(150, 100)!!, 0f)
    }

    @Test
    fun noFractionBeforeTheSizeIsKnown() {
        assertNull(packProgressFraction(0, 0))
        assertNull(packProgressFraction(10, -1))
    }

    @Test
    fun indeterminateOnlyWhileDownloadingWithoutASize() {
        assertTrue(packProgressIndeterminate(PackJob("x", PackJobState.Downloading)))
        assertFalse(packProgressIndeterminate(PackJob("x", PackJobState.Downloading, loaded = 1, total = 10)))
        assertFalse(packProgressIndeterminate(PackJob("x", PackJobState.Queued)))
        assertFalse(packProgressIndeterminate(PackJob("x", PackJobState.Paused)))
    }
}
