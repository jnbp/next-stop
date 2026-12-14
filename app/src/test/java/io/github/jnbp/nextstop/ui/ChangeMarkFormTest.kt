package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a change shows between the blocks of a chart column, and where its chip lies (see ChangeMarks.kt). */
class ChangeMarkFormTest {
    @Test
    fun plainMinutesWhereTheGapHasRoom() {
        assertEquals(ChangeMarkForm.Minutes, changeMarkForm(minutes = 18, risky = false, room = 2))
        assertEquals(ChangeMarkForm.Minutes, changeMarkForm(minutes = 3, risky = true, room = 2))
        assertEquals(ChangeMarkForm.Minutes, changeMarkForm(minutes = -2, risky = true, room = 2))
        assertEquals(ChangeMarkForm.Minutes, changeMarkForm(minutes = 0, risky = true, room = 2))
    }

    @Test
    fun aChipOnTheSeamWhereItHasNone() {
        // Every change shows its minutes, risky or not, "0′" and a missed one too: as a chip, never beside the blocks.
        for (room in 0..1) {
            assertEquals(ChangeMarkForm.Chip, changeMarkForm(minutes = 1, risky = true, room = room))
            assertEquals(ChangeMarkForm.Chip, changeMarkForm(minutes = 3, risky = true, room = room))
            assertEquals(ChangeMarkForm.Chip, changeMarkForm(minutes = 5, risky = false, room = room))
            assertEquals(ChangeMarkForm.Chip, changeMarkForm(minutes = 0, risky = true, room = room))
            assertEquals(ChangeMarkForm.Chip, changeMarkForm(minutes = -2, risky = true, room = room))
        }
        assertEquals(setOf(ChangeMarkForm.Minutes, ChangeMarkForm.Chip), ChangeMarkForm.values().toSet())
    }

    @Test
    fun howFarAChipMayReachIntoABlock() {
        // A block of 40 dp with a name of 12 dp in its middle: 14 dp free at each edge, less the air.
        assertEquals(13f, seamChipReach(40f, 12f), 0.001f)
        // A block just high enough for its name gives nothing.
        assertEquals(0f, seamChipReach(13f, 12f), 0.001f)
        assertEquals(0f, seamChipReach(10f, 12f), 0.001f)
        // Without a name: half of it, so a thin bar is never hidden whole.
        assertEquals(4f, seamChipReach(8f, 0f), 0.001f)
    }

    @Test
    fun centredOnTheSeamBetweenTwoTallBlocks() {
        // The blocks touch at 100; both have room: the chip lies half in each.
        val chip = seamChipPlace(100f, 100f, upperReach = 13f, lowerReach = 13f)
        assertEquals(SeamChip(94f, 12f), chip)
        // A gap of 2 minutes of 3 dp: still on the middle of the seam.
        assertEquals(SeamChip(95.5f, 12f), seamChipPlace(100f, 103f, 13f, 13f))
    }

    @Test
    fun shiftedOffTheNameOfAShortBlock() {
        // The upper block is short (2 dp free above the seam): the chip moves down just as far as needed.
        val down = seamChipPlace(100f, 100f, upperReach = 2f, lowerReach = 20f)
        assertEquals(SeamChip(98f, 12f), down)
        // The lower block is the short one: up.
        val up = seamChipPlace(100f, 100f, upperReach = 20f, lowerReach = 1f)
        assertEquals(SeamChip(89f, 12f), up)
        assertEquals(101f, up.bottom, 0.001f)
        // A short block with no room at all: the chip lies wholly in the other one, at the seam.
        assertEquals(SeamChip(100f, 12f), seamChipPlace(100f, 100f, 0f, 30f))
    }

    @Test
    fun smallerWhereBothBlocksAreShortAndNeverOverAName() {
        // 5 dp and 6 dp free: a chip of 11 dp fills the room, no name touched.
        val chip = seamChipPlace(100f, 100f, upperReach = 5f, lowerReach = 6f)
        assertEquals(SeamChip(95f, 11f), chip)
        // With the gap between them: 3 + 4 + 4.
        assertEquals(SeamChip(96f, 11f), seamChipPlace(100f, 103f, 4f, 4f))
        // Whatever the room, the chip stays within what the blocks give while that is at least the least chip.
        for (upper in 0..14) for (lower in 0..14) for (gap in 0..6) {
            val placed = seamChipPlace(50f, 50f + gap, upper.toFloat(), lower.toFloat())
            assertTrue(placed.height in SEAM_CHIP_LEAST..SEAM_CHIP_HEIGHT)
            if (upper + lower + gap >= SEAM_CHIP_LEAST) {
                assertTrue("$upper $lower $gap", placed.top >= 50f - upper - 0.001f && placed.bottom <= 50f + gap + lower + 0.001f)
            }
        }
    }

    @Test
    fun theLeastChipInTheMiddleWhereThereIsNoRoomForIt() {
        // Two low blocks with names, 2 dp free each: the least chip takes 3 dp off both, the same on each side.
        val chip = seamChipPlace(100f, 100f, upperReach = 2f, lowerReach = 2f)
        assertEquals(SeamChip(95f, 10f), chip)
        // Uneven room: the excess is shared, the chip is neither clipped nor smaller than the least.
        val uneven = seamChipPlace(100f, 100f, upperReach = 0f, lowerReach = 4f)
        assertEquals(10f, uneven.height, 0.001f)
        assertEquals(97f, uneven.top, 0.001f)
    }
}
