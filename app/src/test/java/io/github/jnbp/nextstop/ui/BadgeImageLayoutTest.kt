package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv132 (the owner's live trip: the badge "RE54" on the map looked cut, its live dot at the corner
 * clipped): the badge image of a vehicle holds everything drawn in it with a clear pixel to every
 * edge (the dot with its white outline included, anti-aliasing counted), and the dot lies in the
 * fixed corner the map never stretches, at every density.
 */
class BadgeImageLayoutTest {
    private val densities = listOf(1f, 1.5f, 2f, 2.625f, 2.75f, 3f, 3.5f, 4f)

    @Test
    fun nothingDrawnTouchesTheEdgeOfTheImage() {
        for (density in densities) for (live in listOf(false, true)) {
            val at = badgeImageLayout(density, live)
            val what = "density $density, live $live"
            // The box (anti-aliased at its edges: half a pixel each way at most).
            assertTrue("$what: box left ${at.bodyLeft}", at.bodyLeft >= 1f)
            assertTrue("$what: box top ${at.bodyTop}", at.bodyTop >= 1f)
            assertTrue("$what: box right ${at.bodyRight} of ${at.width}", at.bodyRight <= at.width - 1f)
            assertTrue("$what: box bottom ${at.bodyBottom} of ${at.height}", at.bodyBottom <= at.height - 1f)
            if (live) {
                // The dot with its outline (anti-aliased only within the pixels it touches): the last
                // column and the top row of the image stay clear.
                assertTrue("$what: dot right ${at.dotX + at.dotOuter} of ${at.width}", at.dotX + at.dotOuter <= at.width - 1f)
                assertTrue("$what: dot top edge ${at.dotY - at.dotOuter}", at.dotY - at.dotOuter >= 1f)
            }
        }
    }

    @Test
    fun theDotLiesInTheCornerTheMapNeverStretches() {
        for (density in densities) {
            val at = badgeImageLayout(density, live = true)
            assertTrue("density $density: dot left ${at.dotX - at.dotOuter} vs stretch end ${at.stretchRight}", at.dotX - at.dotOuter >= at.stretchRight)
            assertTrue("density $density: dot bottom ${at.dotY + at.dotOuter} vs stretch start ${at.stretchTop}", at.dotY + at.dotOuter <= at.stretchTop)
            assertTrue(at.stretchLeft < at.stretchRight && at.stretchTop < at.stretchBottom)
        }
    }

    @Test
    fun theTextIsFittedIntoTheBoxAloneSoBadgesWithAndWithoutTheDotMatch() {
        for (density in densities) {
            val plain = badgeImageLayout(density, live = false)
            val live = badgeImageLayout(density, live = true)
            assertEquals(plain.bodyRight - plain.bodyLeft, live.bodyRight - live.bodyLeft, 0f)
            assertEquals(plain.bodyBottom - plain.bodyTop, live.bodyBottom - live.bodyTop, 0f)
        }
    }
}
