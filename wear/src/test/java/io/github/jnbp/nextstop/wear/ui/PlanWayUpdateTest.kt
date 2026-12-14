package io.github.jnbp.nextstop.wear.ui

import io.github.jnbp.nextstop.wear.data.ChangeMap
import io.github.jnbp.nextstop.wear.data.ChangeRating
import io.github.jnbp.nextstop.wear.data.PlanRide
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A change without a walk leg (r43wway): its chip says the phone's minutes, and the plan sent
 * again once the way is known replaces the straight line of its map. Made-up places only.
 */
class PlanWayUpdateTest {
    private fun change(map: ChangeMap) = PlanRide(
        "S7", "suburban", null, "Sample Street", "Test Park", 0L, 60_000L,
        walkBefore = 0, rating = ChangeRating.Tight, gap = 4, changeWalk = 3, mapBefore = map,
    )

    private fun sent(ride: PlanRide): PlanRide = PlanRide.parseList(JSONArray().put(ride.toJson())).single()

    @Test
    fun theChipSaysMinutesNotMetres() {
        val straight = sent(change(ChangeMap(52.0, 13.0, 52.001, 13.0, meters = 120, minutes = 3)))
        val chip = planChangeWalkChip(straight)!!
        assertEquals(3, chip.minutes)
        assertTrue(chip.map)
    }

    @Test
    fun theUpdateReplacesTheStraightLine() {
        val straight = sent(change(ChangeMap(52.0, 13.0, 52.001, 13.0, meters = 120, minutes = 3)))
        assertTrue(straight.mapBefore!!.path.isEmpty())
        val way = listOf(52.0 to 13.0, 52.0005 to 13.0003, 52.001 to 13.0)
        val routed = sent(change(ChangeMap(52.0, 13.0, 52.001, 13.0, path = way, meters = 150, minutes = 3)))
        assertEquals(way, routed.mapBefore!!.path)
        assertEquals(3, planChangeWalkChip(routed)!!.minutes)
    }
}
