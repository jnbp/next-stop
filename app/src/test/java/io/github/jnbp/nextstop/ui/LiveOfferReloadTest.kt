package io.github.jnbp.nextstop.ui

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv112 review: a tap on the freshness line of Plan B in the Live-Fahrt cuts the wait of the connections loop short. */
class LiveOfferReloadTest {
    @Test
    fun withoutATapTheLoopWaitsItsTime() = runBlocking {
        LiveOfferReload.settleAndAwait(0) // a round through, nothing asked
        val start = System.nanoTime()
        LiveOfferReload.settleAndAwait(150)
        assertTrue((System.nanoTime() - start) / 1_000_000 >= 140)
        assertFalse(LiveOfferReload.reloading.value)
    }

    @Test
    fun aTapDuringARoundStartsTheNextAtOnceAndKeepsLoading() = runBlocking {
        LiveOfferReload.settleAndAwait(0)
        LiveOfferReload.ask() // while the round's search runs: it began before the tap
        assertTrue(LiveOfferReload.reloading.value)
        val start = System.nanoTime()
        LiveOfferReload.settleAndAwait(5_000)
        assertTrue((System.nanoTime() - start) / 1_000_000 < 1_000)
        assertTrue(LiveOfferReload.reloading.value)
        // The next round answered the tap: settled, and waiting again.
        LiveOfferReload.settleAndAwait(0)
        assertFalse(LiveOfferReload.reloading.value)
    }
}
