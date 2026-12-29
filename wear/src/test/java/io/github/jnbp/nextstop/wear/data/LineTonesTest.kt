package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The tones of the expressive look (LineTones.kt): readable on every line colour, and the pieces of the ring. */
class LineTonesTest {
    private val lines = listOf("U1", "U2", "U3", "U4", "U5", "U6", "U7", "U8", "U9").map { lineArgb(it, "subway") } +
        listOf("S1", "S2", "S3", "S41", "S5", "S7", "S8", "S9").map { lineArgb(it, "suburban") } +
        listOf("tram", "bus", "ferry", "regional", "express", "coach", "other").map { lineArgb(null, it) } +
        listOf(0xFF000000L, 0xFFFFFFFFL, 0xFF808080L)

    @Test
    fun theInkReadsOnEveryTone() {
        for (argb in lines) {
            val tones = lineTones(argb)
            val name = argb.toString(16)
            assertTrue("$name main", contrastRatio(tones.onMain, tones.main) >= 4.5)
            assertTrue("$name deep", contrastRatio(0xFFFFFFFFL, tones.deep) >= 7.0)
            assertTrue("$name soft on mid", contrastRatio(tones.soft, tones.mid) >= 4.5)
            assertTrue("$name on black", contrastRatio(tones.main, 0xFF000000L) >= 4.5)
        }
    }

    @Test
    fun aLightLineKeepsItsOwnColour() {
        assertEquals(0xFFEB7405L, lineTones(0xFFEB7405L).main)
    }

    @Test
    fun aDarkLineKeepsItsHue() {
        val own = hslOf(0xFF992746L)
        val main = hslOf(lineTones(0xFF992746L).main)
        assertEquals(own.first, main.first, 2.0)
        assertTrue(main.third > own.third)
    }

    @Test
    fun coloursSurviveTheWayThroughHsl() {
        for (argb in lines) {
            val (h, s, l) = hslOf(argb)
            val back = argbOfHsl(h, s, l)
            for (shift in listOf(16, 8, 0)) {
                assertEquals(((argb shr shift) and 0xFF).toDouble(), ((back shr shift) and 0xFF).toDouble(), 1.0)
            }
        }
    }

    @Test
    fun aPieceOfTheRingPerStretch() {
        // Five stops, half the way: two stretches behind, the third not begun.
        val pieces = ringPieces(5, 0.5f, most = 24)
        assertEquals(4, pieces.size)
        assertEquals(listOf(1f, 1f, 0f, 0f), pieces.map { it.done })
        assertEquals(0f, pieces.first().start)
        assertEquals(1f, pieces.last().end)
        // A bit further: the third half gone.
        assertEquals(0.5f, ringPieces(5, 0.625f, most = 24)[2].done, 0.001f)
    }

    @Test
    fun oneRingWhereTheStopsAreUnknownOrTooMany() {
        assertEquals(listOf(RingPiece(0f, 1f, 0.3f)), ringPieces(0, 0.3f, most = 24))
        assertEquals(1, ringPieces(40, 0.3f, most = 24).size)
        assertEquals(1f, ringPieces(3, 7f, most = 24).last().done)
    }

    @Test
    fun aCookieStaysInsideItsCircle() {
        for (step in 0..360) {
            val r = cookieRadius(Math.toRadians(step.toDouble()), 9, 0.055)
            assertTrue(r <= 1.0 + 1e-9 && r > 0.85)
        }
    }
}
