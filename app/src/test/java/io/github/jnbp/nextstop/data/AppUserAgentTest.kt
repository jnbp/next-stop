package io.github.jnbp.nextstop.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The app's User-Agent for clients without a Context: names the app and a contact, never a test build. */
class AppUserAgentTest {
    @Test
    fun theFallbackNamesTheAppAndItsProjectPage() {
        assertTrue(AppUserAgent.FALLBACK.startsWith("NextStop"))
        assertTrue("https://github.com/jnbp/next-stop" in AppUserAgent.FALLBACK)
        assertFalse("test build" in AppUserAgent.FALLBACK)
    }

    @Test
    fun theOverlayAgentKeepsTheVersionAndContact() {
        val agent = overlayUserAgent("NextStop/0.3.0 (+https://github.com/jnbp/next-stop)")
        assertTrue(agent.startsWith("NextStop/0.3.0 ("))
        assertTrue("io.github.jnbp.nextstop" in agent && "+https://github.com/jnbp/next-stop" in agent)
    }
}
