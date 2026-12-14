package io.github.jnbp.nextstop.wear.ui

import io.github.jnbp.nextstop.wear.data.ChangeRating
import io.github.jnbp.nextstop.wear.data.PlanRide
import org.junit.Assert.assertEquals
import org.junit.Test

/** The overview opens at "You are here" (r31wear): which row that is, and its item in the list. */
class HereRowTest {
    private val minute = 60_000L
    private val t0 = 1_800_000_000_000L
    private val first = PlanRide("U9", "subway", null, "Example Square", "Sample Street", t0 + 5 * minute, t0 + 15 * minute, walkBefore = 5)
    private val second = PlanRide(
        "S7", "suburban", null, "Sample Street", "Test Park", t0 + 21 * minute, t0 + 40 * minute,
        walkBefore = 2, rating = ChangeRating.Comfortable, spare = 4,
    )

    // Connector 0, ride 0, connector 1, ride 1, end walk, arrival.
    private val rows = overviewTimeline(listOf(first, second), planWalkEnd = 3, arrival = t0 + 43 * minute, destination = "Mock Hall")

    @Test
    fun onBoardTheRideOfNow() {
        assertEquals(3, hereRow(rows, current = 1, atConnector = false, planSize = 2))
    }

    @Test
    fun atTheStopOrOnTheWayThereItsConnector() {
        assertEquals(2, hereRow(rows, current = 1, atConnector = true, planSize = 2))
        assertEquals(0, hereRow(rows, current = 0, atConnector = true, planSize = 2))
    }

    @Test
    fun aRideWithoutConnectorAtItsStopIsTheRideItself() {
        val direct = overviewTimeline(listOf(first.copy(walkBefore = 0)), planWalkEnd = 0, arrival = first.arrival, destination = "Test Park")
        assertEquals(0, hereRow(direct, current = 0, atConnector = true, planSize = 1))
    }

    @Test
    fun afterTheLastRideTheWayToTheEndElseTheArrival() {
        assertEquals(4, hereRow(rows, current = 2, atConnector = false, planSize = 2))
        val noWalk = overviewTimeline(listOf(first), planWalkEnd = 0, arrival = first.arrival, destination = "Test Park")
        assertEquals(noWalk.lastIndex, hereRow(noWalk, current = 1, atConnector = false, planSize = 1))
    }

    @Test
    fun noRowsOrNoRideOfNowGiveNone() {
        assertEquals(-1, hereRow(emptyList(), current = 0, atConnector = false, planSize = 0))
        assertEquals(-1, hereRow(rows, current = -1, atConnector = false, planSize = 2))
    }

    @Test
    fun theItemComesAfterTheHeaderAndTheLeadItems() {
        assertEquals(4, overviewItemOf(3, leadItems = 0))
        assertEquals(5, overviewItemOf(3, leadItems = 1))
        assertEquals(-1, overviewItemOf(-1, leadItems = 1))
        // As the pill of the time travel reads the item in the middle back.
        assertEquals(rows[3], timelineAt(rows, overviewItemOf(3, leadItems = 1) - 1))
    }
}
