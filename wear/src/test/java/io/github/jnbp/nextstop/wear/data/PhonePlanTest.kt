package io.github.jnbp.nextstop.wear.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone's plan for the details of a result (r43wway2): read, merged into the watch's own, asked again. Made-up places only. */
class PhonePlanTest {
    private val straight = ChangeMap(52.0, 13.0, 52.001, 13.0)
    private val way = listOf(52.0 to 13.0, 52.0005 to 13.0003, 52.001 to 13.0)
    private val routed = ChangeMap(52.0, 13.0, 52.001, 13.0, path = way, meters = 150, minutes = 3)

    private fun ride(product: String, from: String, map: ChangeMap? = null, changeWalk: Int? = null, rating: ChangeRating? = null) =
        PlanRide("L1", product, null, from, "Test Park", 0L, 60_000L, rating = rating, mapBefore = map, changeWalk = changeWalk)

    private val own = JourneyPlan(
        listOf(ride("bus", "Sample Street"), ride("suburban", "Test Park", map = straight, rating = ChangeRating.Tight)),
        walkEnd = 2,
        mapEnd = straight,
    )

    private fun answer(rides: List<PlanRide>, pending: Boolean, mapEnd: ChangeMap? = routed) = JSONObject()
        .put("ok", true)
        .put("plan", JSONArray().apply { rides.forEach { put(it.toJson()) } })
        .put("pending", pending)
        .apply { mapEnd?.let { put("planMapEnd", it.toJson()) } }

    @Test
    fun readsThePhonesPlan() {
        val plan = parsePhonePlan(answer(listOf(ride("bus", "A"), ride("suburban", "B", map = routed, changeWalk = 3)), pending = true))!!
        assertEquals(2, plan.rides.size)
        assertEquals(way, plan.rides[1].mapBefore!!.path)
        assertEquals(3, plan.rides[1].changeWalk)
        assertEquals(way, plan.mapEnd!!.path)
        assertTrue(plan.pending)
        assertNull(parsePhonePlan(null))
        assertNull(parsePhonePlan(JSONObject().put("ok", false)))
        assertNull(parsePhonePlan(answer(emptyList(), pending = false)))
    }

    @Test
    fun thePhonesWaysAndMinutesReplaceTheStraightLines() {
        val phone = parsePhonePlan(answer(listOf(ride("bus", "Other"), ride("suburban", "Other", map = routed, changeWalk = 3)), pending = false))
        val merged = own.withPhoneWays(phone)
        assertEquals(way, merged.rides[1].mapBefore!!.path)
        assertEquals(3, merged.rides[1].changeWalk)
        assertEquals(way, merged.mapEnd!!.path)
        // The watch's names and ratings stay.
        assertEquals("Test Park", merged.rides[1].from)
        assertEquals(ChangeRating.Tight, merged.rides[1].rating)
        assertEquals(2, merged.walkEnd)
    }

    @Test
    fun theOwnMapStaysWhereThePhoneSentNone() {
        val phone = PhonePlan(listOf(ride("bus", "A"), ride("suburban", "B")), mapEnd = null, pending = false)
        val merged = own.withPhoneWays(phone)
        assertEquals(straight, merged.rides[1].mapBefore)
        assertEquals(straight, merged.mapEnd)
    }

    @Test
    fun otherRidesLeaveThePlanAsItIs() {
        assertSame(own, own.withPhoneWays(null))
        assertSame(own, own.withPhoneWays(PhonePlan(listOf(ride("bus", "A")), routed, false)))
        assertSame(own, own.withPhoneWays(PhonePlan(listOf(ride("bus", "A"), ride("tram", "B", map = routed)), routed, false)))
    }

    @Test
    fun asksAgainOnlyWhileAWayIsComingAndTheWindowIsOpen() {
        val pending = PhonePlan(own.rides, null, pending = true)
        assertTrue(askPhonePlanAgain(pending, 5_000))
        assertFalse(askPhonePlanAgain(pending, PHONE_PLAN_WINDOW_MILLIS))
        assertFalse(askPhonePlanAgain(pending.copy(pending = false), 5_000))
        assertFalse(askPhonePlanAgain(null, 0))
    }
}
