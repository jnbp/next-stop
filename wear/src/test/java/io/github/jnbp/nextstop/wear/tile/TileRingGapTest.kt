package io.github.jnbp.nextstop.wear.tile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ring of the Live-Fahrt tile leaves a gap around the edge button; the platform without its line (r36wear). */
class TileRingGapTest {
    @Test
    fun theGapCoversTheButtonOnSmallAndLargeScreens() {
        for (screen in listOf(192f, 205f, 227f, 240f)) {
            val gap = ringGapHalfDegrees(screen, 5f)
            assertTrue("gap $gap on $screen", gap in 30f..60f)
            // The ring's ends lie beside the button's side with the clearance.
            val radius = screen / 2f - 2.5f
            val endX = radius * kotlin.math.sin(Math.toRadians(gap.toDouble())).toFloat()
            val buttonHalf = screen / 2f - screen * EDGE_BUTTON_SIDE_FRACTION
            assertTrue("end $endX beside $buttonHalf on $screen", endX >= buttonHalf + RING_BUTTON_CLEARANCE_DP)
        }
    }

    @Test
    fun aTinyScreenHasNoNegativeGap() {
        assertTrue(ringGapHalfDegrees(0f, 5f) >= 0f)
    }

    @Test
    fun theLineInBracketsGoes() {
        assertEquals("1" to TilePlatformWord.Track, tilePlatform("1 (U7)", "U7", "subway"))
        assertEquals("3" to TilePlatformWord.Bay, tilePlatform("3", "M10", "tram"))
        assertEquals("3 (Ost)" to TilePlatformWord.None, tilePlatform("3 (Ost)", "S1", "suburban"))
        assertNull(tilePlatform(null, "U7", "subway"))
    }
}

/** Only whole capsules on a tile (r36wear): two on a small round screen, three on a large one. */
class TileCapsulesFitTest {
    @Test
    fun twoBesideTheStopOnASmallScreen() {
        assertEquals(2, capsulesThatFit(192f, lines = 1, max = 3))
    }

    @Test
    fun threeBesideTheStopOnALargeScreen() {
        assertEquals(3, capsulesThatFit(227f, lines = 1, max = 3))
    }

    @Test
    fun withoutTheStopStillTwoOnASmallScreen() {
        assertEquals(2, capsulesThatFit(192f, lines = 0, max = 3))
    }

    @Test
    fun theAgeOfKeptDeparturesTakesItsLine() {
        assertTrue(capsulesThatFit(192f, lines = 2, max = 3) < capsulesThatFit(192f, lines = 1, max = 3))
    }

    @Test
    fun atLeastOneAndNeverMoreThanAsked() {
        assertEquals(1, capsulesThatFit(120f, lines = 2, max = 3))
        assertEquals(3, capsulesThatFit(400f, lines = 0, max = 3))
        assertEquals(0, capsulesThatFit(400f, lines = 0, max = 0))
    }

    @Test
    fun theCapsulesShownFitTheMainPart() {
        for (screen in listOf(192f, 205f, 227f, 240f)) {
            for (lines in 0..2) {
                val count = capsulesThatFit(screen, lines, max = 3)
                val used = lines * (TILE_LINE_DP + TILE_PART_GAP_DP) + count * TILE_CAPSULE_DP + (count - 1) * TILE_PART_GAP_DP
                assertTrue("$count on $screen with $lines lines", count == 1 || used <= tileMainHeightDp(screen))
            }
        }
    }
}
