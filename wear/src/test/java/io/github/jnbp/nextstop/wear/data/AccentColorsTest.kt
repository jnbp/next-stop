package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccentColorsTest {
    @Test
    fun byDefaultTheWatchTakesThePhonesScheme() {
        assertEquals(AccentChoice.Phone, accentChoice(null))
        assertEquals(AccentChoice.Phone, accentChoice("Rainbow"))
        assertEquals(AccentChoice.Custom, accentChoice("Custom"))
        // The phone in its own Next Stop scheme: the watch keeps the icon's blue.
        assertEquals(NEXT_STOP_BLUE, watchAccentArgb(AccentChoice.Phone, PHONE_ACCENT_NEXT_STOP, null))
        assertEquals(0xFF7C3AEDL, watchAccentArgb(AccentChoice.Phone, "#FF7C3AED", null))
        // Nothing heard from the phone yet, or nonsense: the Next Stop blue.
        assertEquals(NEXT_STOP_BLUE, watchAccentArgb(AccentChoice.Phone, null, null))
        assertEquals(NEXT_STOP_BLUE, watchAccentArgb(AccentChoice.Phone, "blue", null))
    }

    @Test
    fun theWatchCanOverrideThePhone() {
        assertEquals(NEXT_STOP_BLUE, watchAccentArgb(AccentChoice.NextStop, "#FF7C3AED", "#FF16A34A"))
        assertEquals(0xFF16A34AL, watchAccentArgb(AccentChoice.Custom, "#FF7C3AED", "#FF16A34A"))
        assertEquals(WATCH_ACCENT_PRESETS.first(), watchAccentArgb(AccentChoice.Custom, null, null))
    }

    @Test
    fun colourTextRoundTrips() {
        assertEquals("#FF16A34A", argbText(0xFF16A34AL))
        assertEquals(0xFF16A34AL, parseArgb(argbText(0xFF16A34AL)))
        assertEquals(0xFF16A34AL, parseArgb("16A34A"))
        assertEquals(null, parseArgb("#12345"))
    }

    @Test
    fun textOnTheAccentFollowsThePhonesRule() {
        assertEquals(0xFFFFFFFFL, inkOnArgb(NEXT_STOP_BLUE))
        assertEquals(0xFF16130AL, inkOnArgb(0xFFC8F16BL))
        // The badges keep their subway exceptions and use the same rule for the rest.
        assertEquals(inkOnArgb(0xFF66AA22L), onLineArgb(0xFF66AA22L))
    }

    @Test
    fun theAccentAlwaysReadsOnBlack() {
        assertEquals(NEXT_STOP_BLUE_ON_DARK, accentOnDarkArgb(NEXT_STOP_BLUE))
        assertEquals(NEXT_STOP_TINT, accentTintArgb(NEXT_STOP_BLUE))
        for (preset in WATCH_ACCENT_PRESETS) {
            assertTrue(argbText(preset), contrastRatio(accentOnDarkArgb(preset), 0xFF000000L) >= 7.0)
            // White text on the tint of secondary buttons.
            assertTrue(argbText(preset), contrastRatio(accentTintArgb(preset), 0xFFFFFFFFL) >= 7.0)
        }
    }
}
