package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv135: the watch walkthrough of 11.12. (27-tile-nearby, 04-start-planned). */
class WatchPolishTest {
    @Test
    fun theWordForNowStaysInsideTheTilesDisc() {
        for (word in listOf("Now", "now", "Jetzt", "jetzt")) {
            val sp = discLabelSp(word, 34f, 14f)
            assertTrue("$word at $sp sp", discLabelWidth(word) * sp <= 34f * DISC_LABEL_SHARE)
            assertTrue("$word at $sp sp", sp < 14f)
        }
        // "Now" was 14 sp in the disc of 34 dp, wider than the disc's middle.
        assertTrue(discLabelWidth("Now") * 14f > 34f * DISC_LABEL_SHARE)
        // The compact disc too.
        assertTrue(discLabelWidth("Now") * discLabelSp("Now", 26f, 12f) <= 26f * DISC_LABEL_SHARE)
    }

    @Test
    fun shortMinutesKeepTheirSizeAndAClockStaysReadable() {
        assertEquals(14f, discLabelSp("4'", 34f, 14f))
        assertEquals(14f, discLabelSp("12'", 34f, 14f))
        val clock = discLabelSp("18:42", 34f, 14f)
        assertTrue(clock >= 9.5f && clock <= 11f)
        assertEquals(DISC_LABEL_LEAST, discLabelSp("MMMMMMMM", 34f, 14f))
    }

    @Test
    fun theHeaderGivesWayToThePullDisc() {
        assertEquals(0f, headerVeil(0f, refreshing = false))
        assertEquals(0.5f, headerVeil(0.5f, refreshing = false))
        assertEquals(1f, headerVeil(0f, refreshing = true))
        assertEquals(1f, headerVeil(3f, refreshing = false))
    }
}
