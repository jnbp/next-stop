package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.WaitTone
import io.github.jnbp.nextstop.ui.theme.NEXT_STOP_DARK
import io.github.jnbp.nextstop.ui.theme.NEXT_STOP_LIGHT
import io.github.jnbp.nextstop.ui.theme.PaletteInks
import io.github.jnbp.nextstop.ui.theme.TEXT_CONTRAST
import io.github.jnbp.nextstop.ui.theme.accentInks
import io.github.jnbp.nextstop.ui.theme.contrastRatio
import io.github.jnbp.nextstop.ui.theme.overArgb
import io.github.jnbp.nextstop.ui.theme.readablePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r59: the look of the chip of a change on the seam of two blocks (see ChangeMarks.kt). */
class SeamChipLookTest {
    @Test
    fun theLevelColourOnlyWhereTheLevelMatters() {
        assertTrue(seamChipLevelInk(WaitTone.Tight, missed = false))
        assertTrue(seamChipLevelInk(WaitTone.Sprint, missed = false))
        assertFalse(seamChipLevelInk(WaitTone.Comfortable, missed = false))
        assertFalse(seamChipLevelInk(WaitTone.Neutral, missed = false))
        assertFalse(seamChipLevelInk(WaitTone.LongWait, missed = false))
        // A missed change is red whatever its tone was.
        for (tone in WaitTone.values()) assertTrue(seamChipLevelInk(tone, missed = true))
    }

    @Test
    fun aGroundOnlyWhereTheChipLiesOnABlock() {
        // The seam from 100 to 114 dp: a chip of 12 dp inside it stands on the chart's own ground.
        assertFalse(seamChipNeedsGround(SeamChip(101f, 12f), 100f, 114f))
        assertFalse(seamChipNeedsGround(SeamChip(100f, 14f), 100f, 114f))
        // Two blocks that touch, or a gap lower than the chip: it reaches into a block.
        assertTrue(seamChipNeedsGround(SeamChip(94f, 12f), 100f, 100f))
        assertTrue(seamChipNeedsGround(SeamChip(98f, 12f), 100f, 104f))
        assertTrue(seamChipNeedsGround(SeamChip(103f, 12f), 100f, 114f))
    }

    // The level colours of Theme.kt (light, dark): Sprint and Knapp.
    private val sprint = intArrayOf(0xFF7D0F4F.toInt(), 0xFFF07AC8.toInt())
    private val knapp = intArrayOf(0xFFA3141F.toInt(), 0xFFFF6F66.toInt())

    // Block colours a line can have: black, white, and the loudest of each hue.
    private val blocks = intArrayOf(
        0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFE2001A.toInt(), 0xFF0065AE.toInt(), 0xFFFFD500.toInt(),
        0xFF007734.toInt(), 0xFF7D4F9A.toInt(), 0xFFF0A000.toInt(), 0xFF00A0E3.toInt(), 0xFFCC0A22.toInt(),
    )

    private fun palettes(): List<Pair<String, PaletteInks>> {
        val out = arrayListOf("light" to NEXT_STOP_LIGHT, "dark" to NEXT_STOP_DARK)
        for (accent in intArrayOf(0xFFE2001A.toInt(), 0xFF00A651.toInt(), 0xFFFFD500.toInt(), 0xFF7B1FA2.toInt(), 0xFF00838F.toInt(), 0xFF5D4037.toInt())) {
            for (dark in listOf(false, true)) {
                val backdrop = if (dark) NEXT_STOP_DARK.ground else NEXT_STOP_LIGHT.ground
                out += ("accent " + Integer.toHexString(accent) + (if (dark) " dark" else " light")) to readablePalette(accentInks(accent, dark), backdrop)
            }
        }
        return out
    }

    @Test
    fun theNumberReadsOnTheCardAndOnTheSoftGroundOverAnyBlock() {
        for ((name, palette) in palettes()) {
            val at = if (palette.dark) 1 else 0
            val soft = seamChipGroundArgb(palette.card)
            for ((what, ink) in listOf("muted" to palette.muted, "Knapp" to knapp[at], "Sprint" to sprint[at])) {
                val shown = seamChipInkArgb(ink, palette.card)
                assertTrue("$name $what on the card", contrastRatio(palette.card, shown) >= TEXT_CONTRAST)
                for (block in blocks) {
                    val ground = overArgb(soft, block)
                    assertTrue("$name $what over " + Integer.toHexString(block) + ": " + contrastRatio(ground, shown), contrastRatio(ground, shown) >= TEXT_CONTRAST)
                }
            }
        }
    }

    @Test
    fun theInksOfTheAppsOwnPalettesStayOrMoveALittle() {
        // Light: nothing has to give way, the numbers have the colours of the level bar.
        assertEquals(NEXT_STOP_LIGHT.muted, seamChipInkArgb(NEXT_STOP_LIGHT.muted, NEXT_STOP_LIGHT.card))
        assertEquals(knapp[0], seamChipInkArgb(knapp[0], NEXT_STOP_LIGHT.card))
        assertEquals(sprint[0], seamChipInkArgb(sprint[0], NEXT_STOP_LIGHT.card))
        // Dark: the muted ink and Sprint stay; the red of Knapp is a shade lighter for the soft ground over a white block.
        assertEquals(NEXT_STOP_DARK.muted, seamChipInkArgb(NEXT_STOP_DARK.muted, NEXT_STOP_DARK.card))
        assertEquals(sprint[1], seamChipInkArgb(sprint[1], NEXT_STOP_DARK.card))
        val red = seamChipInkArgb(knapp[1], NEXT_STOP_DARK.card)
        for (shift in intArrayOf(16, 8, 0)) assertTrue(Math.abs(((red shr shift) and 0xFF) - ((knapp[1] shr shift) and 0xFF)) <= 0x20)
    }

    @Test
    fun theSoftGroundIsTheCardALittleSeeThrough() {
        val soft = seamChipGroundArgb(0xFFFFFFFF.toInt())
        assertEquals(0x00FFFFFF, soft and 0x00FFFFFF)
        assertEquals(235, soft ushr 24)
    }

    @Test
    fun theMinutesBetweenTheBlocksFollowTheRuleOfTheChip() {
        // rv59: one change never green in one place and grey in another.
        for ((name, palette) in palettes()) {
            val at = if (palette.dark) 1 else 0
            val level = mapOf(WaitTone.Comfortable to 0xFF1B7F3B.toInt(), WaitTone.Neutral to 0xFF2E6BD0.toInt(), WaitTone.LongWait to 0xFF8A6D00.toInt(), WaitTone.Tight to knapp[at], WaitTone.Sprint to sprint[at])
            for ((tone, ink) in level) for (missed in listOf(false, true)) {
                val shown = changeMarkInkArgb(tone, missed, ink, palette.muted, palette.card)
                val expected = seamChipInkArgb(if (missed || tone == WaitTone.Tight || tone == WaitTone.Sprint) ink else palette.muted, palette.card)
                assertEquals("$name $tone missed=$missed", expected, shown)
            }
        }
        // The app's light palette: calm changes in its muted ink as it is.
        assertEquals(NEXT_STOP_LIGHT.muted, changeMarkInkArgb(WaitTone.Comfortable, false, 0xFF1B7F3B.toInt(), NEXT_STOP_LIGHT.muted, NEXT_STOP_LIGHT.card))
    }

    @Test
    fun theNameOfALineReadsOnItsChipWithoutAnOutline() {
        // rv59: the line chip of a low block lost its outline; its name must read on the card and on the soft ground over any block.
        val lines = blocks + intArrayOf(0xFF52B447.toInt(), 0xFFF3791D.toInt(), 0xFF9F4C97.toInt(), 0xFF00A5DF.toInt(), 0xFFBE1414.toInt(), 0xFF8C6DAB.toInt())
        for ((name, palette) in palettes()) {
            val soft = seamChipGroundArgb(palette.card)
            for (line in lines) {
                val shown = lineChipInkArgb(line, palette.card)
                assertTrue("$name line " + Integer.toHexString(line) + " on the card", contrastRatio(palette.card, shown) >= TEXT_CONTRAST)
                for (block in blocks) assertTrue("$name line " + Integer.toHexString(line) + " over " + Integer.toHexString(block), contrastRatio(overArgb(soft, block), shown) >= TEXT_CONTRAST)
            }
        }
        // A line colour that reads already keeps its colour.
        assertEquals(0xFF0065AE.toInt(), lineChipInkArgb(0xFF0065AE.toInt(), NEXT_STOP_LIGHT.card))
    }
}
