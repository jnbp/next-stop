package io.github.jnbp.nextstop.wear.ui

import io.github.jnbp.nextstop.wear.data.ChangeMap
import io.github.jnbp.nextstop.wear.data.ChangeRating
import io.github.jnbp.nextstop.wear.data.PlanRide
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the time line shows the walk chip of a change, and what it says (r43wwalk). */
class ChangeWalkChipTest {
    private val way = ChangeMap(52.0, 13.0, 52.001, 13.0, meters = 140, minutes = 3)

    private fun change(walkBefore: Int = 0, changeWalk: Int? = null, map: ChangeMap? = null, bike: Boolean = false) = PlanRide(
        "S7", "suburban", null, "Sample Street", "Test Park", 0L, 60_000L,
        walkBefore = walkBefore, rating = ChangeRating.Tight, gap = 2, changeWalk = changeWalk, mapBefore = map, bikeBefore = bike,
    )

    @Test
    fun noChipWithoutMinutesOrWay() {
        // A change across the platform, or one the phone sent nothing of: only the rating line.
        assertNull(changeWalkChip(0, null, cycling = false))
        assertNull(planChangeWalkChip(change()))
    }

    @Test
    fun minutesWithoutAWayMakeAChipWithoutMap() {
        val chip = changeWalkChip(4, null, cycling = false)!!
        assertEquals(4, chip.minutes)
        assertFalse(chip.map)
        assertNull(chip.meters)
    }

    @Test
    fun aKnownWayMakesAChipWithMapAndTheLongerMinutes() {
        val chip = changeWalkChip(2, way, cycling = false)!!
        assertTrue(chip.map)
        assertEquals(3, chip.minutes)
        assertEquals(140, chip.meters)
        assertEquals(5, changeWalkChip(5, way, cycling = false)!!.minutes)
    }

    @Test
    fun aWayWithoutMinutesStillShowsWithItsStraightMetres() {
        // The watch's own plan of a change between two stop positions: no walk leg, only the ends.
        val chip = planChangeWalkChip(change(map = ChangeMap(52.0, 13.0, 52.001, 13.0)))!!
        assertTrue(chip.map)
        assertEquals(0, chip.minutes)
        assertEquals(111, chip.meters)
    }

    @Test
    fun thePlanTakesThePhonesMinutesOfTheChange() {
        // A walk the provider stretched over the wait: the minutes the change needs, as the change card says.
        assertEquals(2, planChangeWalkChip(change(walkBefore = 9, changeWalk = 2))!!.minutes)
        assertEquals(9, planChangeWalkChip(change(walkBefore = 9))!!.minutes)
        assertTrue(planChangeWalkChip(change(walkBefore = 3, bike = true))!!.cycling)
    }

    @Test
    fun theMinutesOfTheChangeSurviveThePhoneJson() {
        val sent = JSONArray().put(change(walkBefore = 9, changeWalk = 2).toJson())
        assertEquals(2, PlanRide.parseList(sent).single().changeWalk)
        assertNull(PlanRide.parseList(JSONArray().put(change(walkBefore = 9).toJson())).single().changeWalk)
    }
}
