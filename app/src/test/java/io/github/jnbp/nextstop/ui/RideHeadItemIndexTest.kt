package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** rv160: the summary row scrolls the detail's lazy list to the head of the ride with the notice. */
class RideHeadItemIndexTest {
    @Test
    fun countsEveryItemAndTheEarlierStartRowOfAChange() {
        val items = listOf(
            DetailItem.Top,
            DetailItem.Walk(0, endsTrip = false),
            DetailItem.RideHead(1),
            DetailItem.RideInfo(1),
            DetailItem.RideFoot(1),
            DetailItem.Change(1, 3, 2),
            DetailItem.RideHead(3),
            DetailItem.RideInfo(3),
            DetailItem.Foot,
        )
        assertEquals(2, rideHeadItemIndex(items, 1))
        // The change is two rows (its own and that of the earlier start).
        assertEquals(7, rideHeadItemIndex(items, 3))
        assertNull(rideHeadItemIndex(items, 0))
        assertNull(rideHeadItemIndex(items, 9))
    }
}
