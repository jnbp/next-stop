package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** The progress on a trip card reads on every line colour (r31wear): dark on the U4's yellow, white on dark lines. */
class OnLineBarTest {
    @Test
    fun theU4GetsADarkBarOnAFaintDarkTrack() {
        val ink = onLineArgb(0xFFFFC101) // the U4
        assertEquals(0xFF000000L, ink)
        assertEquals(0x4D000000L, onLineTrackArgb(ink))
    }

    @Test
    fun aPaleLineGetsDarkInkADarkLineWhite() {
        assertEquals(0x4D16130AL, onLineTrackArgb(onLineArgb(0xFFF7EC6E)))
        assertEquals(0x4DFFFFFFL, onLineTrackArgb(onLineArgb(0xFF95276E)))
    }
}
