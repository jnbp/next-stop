package io.github.jnbp.nextstop.ui

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Inflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The addresses of shared links: without a setting they lead to the project website, a setting of
 * the user's own wins, and the fragment has the form the pages read ("#3<language><base64url of
 * the JSON raw-deflated with the link dictionary>", readLinkFragment in web/shared/core.js).
 */
class SiteLinkTest {
    private val json = """[29910672,0,[],[],["S+U Alexanderplatz"]]"""

    @Test
    fun emptySettingIsTheProjectWebsite() {
        assertEquals("https://nextstop.bapo.me", DEFAULT_SITE_ADDRESS)
        assertEquals(DEFAULT_SITE_ADDRESS, siteAddress(""))
        assertEquals(DEFAULT_SITE_ADDRESS, siteAddress("   "))
        assertEquals("https://pages.example.org/", siteAddress(" https://pages.example.org/ "))
    }

    @Test
    fun defaultLinksLeadToLiveAndRoutePages() {
        val encoded = base64Url(deflateRaw(json, LINK_DICTIONARY))
        assertEquals("https://nextstop.bapo.me/live/#30$encoded", siteLink(siteAddress(""), "live", json))
        // Route links are v4, with the dictionary of v4.
        val encoded4 = base64Url(deflateRaw(json, LINK_DICTIONARY_4))
        assertEquals("https://nextstop.bapo.me/route/#40$encoded4", siteLink(siteAddress(""), "route", json))
        assertEquals("https://nextstop.bapo.me/route/#30$encoded", siteLink(siteAddress(""), "route", json, version = 3))
    }

    @Test
    fun ownAddressWinsInEveryWrittenForm() {
        val expected = "https://pages.example.org/route/#40" + base64Url(deflateRaw(json, LINK_DICTIONARY_4))
        listOf(
            "pages.example.org",
            "https://pages.example.org",
            "https://pages.example.org/",
            "https://pages.example.org/live/",
            "https://pages.example.org/route",
        ).forEach { typed -> assertEquals(typed, expected, siteLink(siteAddress(typed), "route", json)) }
        assertEquals("https://example.org/next/live/#30" + base64Url(deflateRaw(json, LINK_DICTIONARY)), siteLink("example.org/next", "live", json))
    }

    @Test
    fun noWebAddressMakesNoLink() {
        assertNull(siteLink("not a host", "live", json))
        assertNull(siteLink("next stop", "route", json))
    }

    @Test
    fun fragmentReadsBackAsThePagesDo() {
        val link = siteLink(siteAddress(""), "live", json, "de")!!
        val fragment = link.substringAfter('#')
        assertEquals("3d", fragment.take(2))
        assertEquals(json, inflateRaw(Base64.getUrlDecoder().decode(fragment.drop(2))))
    }

    private fun inflateRaw(bytes: ByteArray): String {
        val inflater = Inflater(true)
        try {
            inflater.setDictionary(LINK_DICTIONARY.toByteArray(Charsets.UTF_8))
            inflater.setInput(bytes)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (!inflater.finished()) {
                val n = inflater.inflate(buffer)
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                out.write(buffer, 0, n)
            }
            return out.toString(Charsets.UTF_8.name())
        } finally {
            inflater.end()
        }
    }
}
