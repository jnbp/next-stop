package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv132 (the owner's live trip, RE54 then ICE: in the chart of Plan B the pills "RE54 · 7′" and the
 * striped "RE54" at the top of the columns lay on the blue line of now and looked cut; the walkthrough
 * of 11.12.: a pill "S2 · 5′" half on the thin bar of a short S2 looked clipped). In Plan B the ways
 * start now, so the first stretch of every column begins at the line of now, and the pill of a short
 * first ride, centred on it, reached up into the departure time above the column.
 */
class ChartTopPillsTest {
    private fun block(top: Float, height: Float, low: Boolean = height < 13f) = ChipBlock(top, height, low)

    /** The rows of the chart a chip must stay clear of: no part of it above [ceiling]. */
    @Test
    fun aChipNeverReachesAboveTheTopOfItsColumn() {
        // A short first ride of 4 dp right at the top of the column (34 dp: the departure time above it).
        val chips = columnLineChips(listOf(block(34f, 4f), block(44f, 60f)), listOf(SeamChip(38f, 12f), null), ceiling = 34f)
        val place = chips[0].place!!
        assertTrue("chip at ${place.top}", place.top >= 34f)
    }

    @Test
    fun aChipLiesWhollyOnAThinBarOrClearOfIt() {
        // The S2 of 5 minutes drawn as a thin bar (3 dp), the change of 5′ to the S8 right under it:
        // one chip "S2 · 5′". It used to lie half on the bar (the bar along its upper third).
        val bar = block(100f, 2f)
        val chips = columnLineChips(listOf(block(40f, 40f), bar, block(112f, 40f)), listOf(SeamChip(84f, 12f), SeamChip(103f, 12f), null))
        assertEquals(LineChipForm.WithBelow, chips[1].form)
        val place = chips[1].place!!
        val barBottom = 100f + CHIP_THIN_BAR
        val centred = kotlin.math.abs((place.top + place.bottom) / 2f - (100f + CHIP_THIN_BAR / 2f)) <= 1f
        val clear = place.top >= barBottom + SEAM_CHIP_AIR - 0.001f || place.bottom <= 100f - SEAM_CHIP_AIR + 0.001f
        assertTrue("chip ${place.top}..${place.bottom} over the bar 100..$barBottom", centred || clear)
    }

    @Test
    fun aChipOfItsOwnStaysCentredOnItsThinBar() {
        val chips = columnLineChips(listOf(block(40f, 40f), block(120f, 2f), block(200f, 40f)), listOf(SeamChip(84f, 12f), SeamChip(150f, 12f), null))
        assertEquals(LineChipForm.Own, chips[1].form)
        val place = chips[1].place!!
        assertEquals(121f, (place.top + place.bottom) / 2f, 1f)
    }

    @Test
    fun theLineOfNowGivesWayToTheDepartureTimesAboveTheColumns() {
        // Plan B: the columns start at 34 dp (the room of their departure time above), now at 34 dp too.
        assertFalse(nowLineClear(34f, band = 34f, below = 2f, count = 3) { 34f + it * 20f })
        // Now within the room of the time above a column that leaves in a few minutes.
        assertFalse(nowLineClear(40f, band = 34f, below = 2f, count = 2) { if (it == 0) 70f else 200f })
        // Now well above every column, or below the top of each (inside the blocks): drawn.
        assertTrue(nowLineClear(30f, band = 34f, below = 2f, count = 2) { if (it == 0) 70f else 200f })
        assertTrue(nowLineClear(90f, band = 34f, below = 2f, count = 2) { if (it == 0) 70f else 200f })
        assertTrue(nowLineClear(40f, band = 34f, below = 2f, count = 0) { 0f })
    }
}
