package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The text a shared live or route link is sent with (see linkShareText). */
class LinkShareTextTest {
    private val url = "https://example.org/l#v3.abc"

    @Test
    fun theLeadStandsOnItsOwnLineWithABlankLineBeforeTheLink() {
        assertEquals(
            "Ich bin unterwegs nach Ostkreuz.\n\nMeine Fahrt live verfolgen:\n$url",
            linkShareText("Ich bin unterwegs nach Ostkreuz.", "Meine Fahrt live verfolgen:", url),
        )
    }

    @Test
    fun withoutALeadOnlyTheLabelAndTheLink() {
        assertEquals("So kommst du nach Ostkreuz, mit Echtzeit:\n$url", linkShareText(null, "So kommst du nach Ostkreuz, mit Echtzeit:", url))
        assertEquals("Follow my trip live:\n$url", linkShareText("  ", "Follow my trip live:", url))
    }

    @Test
    fun theTextAroundTheLinkStaysShort() {
        val text = linkShareText("Ich bin unterwegs nach Hauptbahnhof.", "Meine Fahrt live verfolgen:", "")
        assertTrue(text.length < 100)
    }
}
