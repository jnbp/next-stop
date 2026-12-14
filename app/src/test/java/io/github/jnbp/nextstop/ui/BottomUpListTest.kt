package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** rv91: the search drawn from below keeps its order for reading and puts the best row next to the field. */
class BottomUpListTest {
    private fun drawn(blocks: List<BottomUpBlock>): List<String> =
        bottomUpSlots(blocks).map { if (it.item == BOTTOM_UP_TITLE) "T${it.block}" else "${it.block}.${it.item}" }

    @Test
    fun bestRowIsLastDrawnSoRightAboveTheField() {
        val slots = bottomUpSlots(listOf(BottomUpBlock(false, 3), BottomUpBlock(true, 2)))
        assertEquals(BottomUpSlot(0, 0, 0), slots.last())
    }

    @Test
    fun groupsStackUpwardsWithTheirHeadingOnTop() {
        val blocks = listOf(BottomUpBlock(false, 2), BottomUpBlock(true, 2), BottomUpBlock(true, 1))
        assertEquals(listOf("T2", "2.0", "T1", "1.1", "1.0", "0.1", "0.0"), drawn(blocks))
    }

    @Test
    fun readingOrderIsTheOrderOfBefore() {
        val blocks = listOf(BottomUpBlock(false, 2), BottomUpBlock(true, 2), BottomUpBlock(true, 1))
        // Heading before its rows, block after block, best first: 0.0, 0.1, T1, 1.0, 1.1, T2, 2.0.
        val byReading = bottomUpSlots(blocks).sortedBy { it.reading }
            .map { if (it.item == BOTTOM_UP_TITLE) "T${it.block}" else "${it.block}.${it.item}" }
        assertEquals(listOf("0.0", "0.1", "T1", "1.0", "1.1", "T2", "2.0"), byReading)
        assertEquals((0 until 7).toList(), byReading.indices.toList())
        assertEquals((0 until 7).toSet(), bottomUpSlots(blocks).map { it.reading }.toSet())
    }

    @Test
    fun emptyBlocksAndTheirHeadingsAreLeftOut() {
        val blocks = listOf(BottomUpBlock(false, 0), BottomUpBlock(true, 0), BottomUpBlock(true, 1))
        assertEquals(listOf("T2", "2.0"), drawn(blocks))
        assertEquals(listOf(0, 1), bottomUpSlots(blocks).map { it.reading })
        assertEquals(emptyList<String>(), drawn(emptyList()))
    }

    @Test
    fun cornersFlipWithTheGroup() {
        assertEquals(2, bottomUpGroupIndex(0, 2))
        assertEquals(0, bottomUpGroupIndex(2, 2))
        assertEquals(0, bottomUpGroupIndex(0, 0))
    }

    @Test
    fun quickStopsFollowTheFirstRow() {
        // Rows: here(0), quick a, quick b, then rows 1 and 2.
        assertEquals(listOf(-1, 0, 1, -2, -3), (0 until 5).map { leadRowAt(it, 2) })
        assertEquals(listOf(-1, -2, -3), (0 until 3).map { leadRowAt(it, 0) })
    }

    // Review of rv91: the rows were keyed inside the branch of their group only, so an answer for a
    // group further up (drawn first) made every row below it anew, the best one too, and each came
    // in again with its rise. Keyed at the level of the loop, by what they show, they stay.
    private fun keys(blocks: List<BottomUpBlock>, ids: List<List<String>>): List<String> =
        bottomUpSlots(blocks).map { slot -> bottomUpKey(slot, if (slot.item == BOTTOM_UP_TITLE) null else ids[slot.block][slot.item]) }

    @Test
    fun rowsBelowKeepTheirKeysWhenAnswersComeInAbove() {
        val before = keys(
            listOf(BottomUpBlock(false, 2), BottomUpBlock(true, 0), BottomUpBlock(true, 1)),
            listOf(listOf("best", "second"), emptyList(), listOf("local")),
        )
        val after = keys(
            listOf(BottomUpBlock(false, 2), BottomUpBlock(true, 2), BottomUpBlock(true, 3)),
            listOf(listOf("best", "second"), listOf("p0", "p1"), listOf("new", "local", "later")),
        )
        // The best row is still last, next to the field, under the same key; so are the others that stayed.
        assertEquals(before.last(), after.last())
        assertEquals(true, after.containsAll(before))
        assertEquals(after.size, after.toSet().size)
    }

    @Test
    fun keysTellHeadingsRowsAndRowsWithoutIdApart() {
        val title = BottomUpSlot(1, BOTTOM_UP_TITLE, 3)
        val keys = listOf(
            bottomUpKey(title, null),
            bottomUpKey(BottomUpSlot(1, 0, 4), null),
            bottomUpKey(BottomUpSlot(1, 1, 5), null),
            bottomUpKey(BottomUpSlot(2, 0, 6), "x"),
            bottomUpKey(BottomUpSlot(3, 0, 7), "x"),
        )
        assertEquals(keys.size, keys.toSet().size)
    }
}
