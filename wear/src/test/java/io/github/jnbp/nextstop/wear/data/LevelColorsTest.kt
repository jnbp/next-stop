package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** One colour per transfer level on the watch (r42wear2), as on the phone, readable on black. */
class LevelColorsTest {
    @Test
    fun theColoursOfThePhone() {
        assertEquals(0xFF5BD68AL, levelArgb(TransferComfort.Relaxed))
        assertEquals(0xFFAAB0BEL, levelArgb(TransferComfort.Normal))
        assertEquals(0xFFFF6F66L, levelArgb(TransferComfort.Risky))
        assertEquals(0xFFF07AC8L, levelArgb(TransferComfort.VeryRisky))
    }

    @Test
    fun eachLevelHasItsOwnColour() {
        assertEquals(TransferComfort.entries.size, TransferComfort.entries.map { levelArgb(it) }.toSet().size)
    }

    private fun channel(c: Double): Double = if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)

    private fun luminance(argb: Long): Double {
        val r = ((argb shr 16) and 0xFF) / 255.0
        val g = ((argb shr 8) and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }

    @Test
    fun readableOnTheDarkGroundsOfTheWatch() {
        // Against a dark card ground (about #2B2B2B): at least 4.5:1 for small text.
        val ground = luminance(0xFF2B2B2BL)
        for (level in TransferComfort.entries) {
            val ratio = (luminance(levelArgb(level)) + 0.05) / (ground + 0.05)
            assertTrue("$level $ratio", ratio >= 4.5)
        }
    }
}
