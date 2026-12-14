package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.lazy.LazyListItemInfo
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * rv99 (walkthrough of 10.12.): the pinned head of a ride lay over the change below its card
 * ("Umstieg · 17′" hidden). The first row after the card takes the head up with it.
 */
class HeadCardEndTest {
    private class Item(override val index: Int, override val offset: Int, override val size: Int, override val contentType: Any?) : LazyListItemInfo {
        override val key: Any get() = index
    }
    private val head = "head"

    @Test
    fun theRowAfterTheCardTakesThePinnedHeadUp() {
        // The head pinned at 0, 100 px tall; its last stop and foot under it, the change 40 px up into it.
        val items = listOf(Item(3, 0, 100, head), Item(7, -30, 50, "stop"), Item(8, 20, 40, "foot"), Item(9, 60, 300, "change"))
        assertEquals(40f, cardEndLift(items, 3, 100, head))
        // The change still below the head: nothing.
        val below = listOf(Item(3, 0, 100, head), Item(8, 90, 40, "foot"), Item(9, 130, 300, "change"))
        assertEquals(0f, cardEndLift(below, 3, 100, head))
        // Only rows of the card in view: nothing.
        assertEquals(0f, cardEndLift(listOf(Item(3, 0, 100, head), Item(4, 50, 90, "stop")), 3, 100, head))
        // The next head pushes as before (#251), not this rule.
        assertEquals(0f, cardEndLift(listOf(Item(3, 0, 100, head), Item(8, 60, 40, "foot"), Item(10, 80, 90, head)), 3, 100, head))
        // A walk or the way to the next platform ends the card as a change does.
        assertEquals(10f, cardEndLift(listOf(Item(3, 0, 100, head), Item(5, 90, 60, "walk")), 3, 100, head))
    }
}
