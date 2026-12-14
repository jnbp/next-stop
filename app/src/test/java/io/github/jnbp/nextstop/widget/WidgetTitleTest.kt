package io.github.jnbp.nextstop.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetTitleTest {
    @Test
    fun aQuestionMarkEmojiBeforeTheTitleGoes() {
        assertEquals("Zahnarzt", widgetEventTitle("❓ Zahnarzt"))
        assertEquals("Zahnarzt", widgetEventTitle("❓️ Zahnarzt"))
    }

    @Test
    fun pictographsAndJoinedEmojiAtBothEndsGo() {
        assertEquals("Kino", widgetEventTitle("🎬 Kino 🍿"))
        assertEquals("Team", widgetEventTitle("👩‍💻🏽 Team"))
        assertEquals("Urlaub", widgetEventTitle("🇩🇪 Urlaub"))
    }

    @Test
    fun theWordsInBetweenStay() {
        assertEquals("Essen ☕ mit Anna?", widgetEventTitle("Essen ☕ mit Anna?"))
        assertEquals("(Probe) 18:00", widgetEventTitle("(Probe) 18:00"))
        assertEquals("Meeting", widgetEventTitle("Meeting"))
    }

    @Test
    fun onlyEmojiLeavesNothing() {
        assertEquals("", widgetEventTitle("🎉"))
    }
}
