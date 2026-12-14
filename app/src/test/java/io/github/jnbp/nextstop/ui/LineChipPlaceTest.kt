package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the chip of the line of a low ride block lies, and when it shares one with a change. */
class LineChipPlaceTest {
    private fun block(top: Float, height: Float, low: Boolean = height < 13f) = ChipBlock(top, height, low)

    @Test
    fun aLowBlockGetsAChipCentredOnIt() {
        // A block of 6 dp between two tall ones, the changes with their minutes far off in wide gaps.
        val chips = columnLineChips(
            listOf(block(0f, 40f), block(80f, 6f), block(130f, 40f)),
            listOf(SeamChip(54f, 12f), SeamChip(102f, 12f), null),
        )
        assertEquals(LineChipForm.None, chips[0].form)
        assertNull(chips[0].place)
        assertEquals(LineChip(LineChipForm.Own, SeamChip(77f, 12f)), chips[1])
        assertEquals(LineChipForm.None, chips[2].form)
    }

    @Test
    fun whereItWouldLieOnTheChangeBelowTheTwoShareOneChip() {
        // The low block ends at 86, the next ride starts at 87: the chip of the change sits on the seam.
        val seam = SeamChip(82f, 12f)
        val chips = columnLineChips(listOf(block(0f, 40f), block(80f, 6f), block(87f, 40f)), listOf(SeamChip(54f, 12f), seam, null))
        assertEquals(LineChipForm.WithBelow, chips[1].form)
        val place = chips[1].place!!
        // One chip, between the middle of the block (83) and the middle of the seam chip (88).
        assertEquals(12f, place.height, 0f)
        assertEquals(85.5f, place.top + place.height / 2f, 0.001f)
    }

    @Test
    fun whereOnlyTheChangeAboveIsInTheWayItSharesThatOne() {
        val seam = SeamChip(70f, 12f)
        val chips = columnLineChips(listOf(block(0f, 75f), block(76f, 6f)), listOf(seam, null))
        assertEquals(LineChipForm.WithAbove, chips[1].form)
        assertEquals(77.5f, chips[1].place!!.let { it.top + it.height / 2f }, 0.001f)
    }

    @Test
    fun betweenTwoChangesItSharesTheOneBelowAndKeepsClearOfTheOneAbove() {
        // Tall, low, tall, all touching: a chip on each seam (reaching into the tall blocks).
        val upper = SeamChip(30f, 12f)
        val lower = SeamChip(44f, 12f)
        val chips = columnLineChips(listOf(block(0f, 40f), block(40f, 5f), block(45f, 40f)), listOf(upper, lower, null))
        assertEquals(LineChipForm.WithBelow, chips[1].form)
        val place = chips[1].place!!
        assertTrue(place.top >= upper.bottom + SEAM_CHIP_AIR)
    }

    @Test
    fun twoLowBlocksInARowNeverLieOnEachOther() {
        // Three short rides one after the other, a minute apart: a seam chip between each two.
        val blocks = listOf(block(0f, 4f), block(6f, 4f), block(12f, 4f))
        val marks = listOf(SeamChip(-1f, 12f), SeamChip(5f, 12f), null)
        val chips = columnLineChips(blocks, marks)
        // The first shares the change below it, the second the one below it, the third has none left to share.
        assertEquals(listOf(LineChipForm.WithBelow, LineChipForm.WithBelow, LineChipForm.Own), chips.map { it.form })
        val places = chips.map { it.place!! }
        for (index in 1 until places.size) assertTrue(places[index].top >= places[index - 1].bottom + SEAM_CHIP_AIR)
    }

    @Test
    fun aMarkIsSharedWithOneBlockOnly() {
        // Two low blocks around one seam chip: the upper one takes it, the lower one gets its own below.
        val seam = SeamChip(4f, 12f)
        val chips = columnLineChips(listOf(block(0f, 8f), block(9f, 8f)), listOf(seam, null))
        assertEquals(LineChipForm.WithBelow, chips[0].form)
        assertEquals(LineChipForm.Own, chips[1].form)
        assertTrue(chips[1].place!!.top >= chips[0].place!!.bottom + SEAM_CHIP_AIR)
    }

    @Test
    fun blocksWithTheirNameGetNone() {
        val chips = columnLineChips(listOf(block(0f, 13f), block(20f, 30f)), listOf(SeamChip(10f, 12f), null))
        assertEquals(listOf(LineChipForm.None, LineChipForm.None), chips.map { it.form })
    }
}
