package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * r37wlive: where to board, the sunny side and the way of every ride of the plan, and the way to
 * the destination, as the phone writes them (PhoneBridge.planJson), read by the watch; a phone
 * without them (older app) leaves the defaults.
 */
class PlanExtrasProtocolTest {
    private val way = """{"fromLat":52.5,"fromLon":13.4,"toLat":52.501,"toLon":13.402,"meters":180,"minutes":3}"""
    private val trip = """
        {"active":true,"kind":"Board","place":"Stop A","time":1,"arrival":9,"destination":"Stop Z",
         "plan":[
           {"line":"S1","product":"suburban","from":"Stop A","to":"Stop B","dep":3,"arr":4,"walkBefore":0,"boardPart":2,"boardEstimated":true,"sunSide":"Left"},
           {"line":"U2","product":"subway","from":"Stop B","to":"Stop C","dep":5,"arr":6,"walkBefore":3,"sunSide":"Right","mapBefore":$way}],
         "planWalkEnd":4,"planMapEnd":$way,"planIndex":0}
    """.trimIndent()

    @Test
    fun theExtrasOfThePhoneAreRead() {
        val snapshot = TripSnapshot.parse(trip)
        val (first, second) = snapshot.plan
        assertEquals(2, first.boardPart)
        assertEquals(true, first.boardEstimated)
        assertEquals(true, first.sunLeft)
        assertNull(first.mapBefore)
        assertEquals(-1, second.boardPart)
        assertEquals(false, second.sunLeft)
        assertEquals(180, second.mapBefore?.meters)
        assertEquals(3, snapshot.planMapEnd?.minutes)
        assertEquals(BoardMark(2, true, true), boardMarkOf(snapshot.copy(planIndex = 1), 0))
        assertEquals(BoardMark(-1, false, false), boardMarkOf(snapshot.copy(planIndex = 0, kind = StepKind.GetOff), 1))
    }

    @Test
    fun theExtrasSurviveTheStore() {
        val again = TripSnapshot.parse(TripSnapshot.parse(trip).toJson())
        assertEquals(TripSnapshot.parse(trip).plan, again.plan)
        assertNotNull(again.planMapEnd)
    }

    @Test
    fun anOlderPhoneLeavesTheDefaults() {
        val old = TripSnapshot.parse(
            trip.replace(""","boardPart":2,"boardEstimated":true,"sunSide":"Left"""", "")
                .replace(""","sunSide":"Right","mapBefore":$way""", "")
                .replace(""","planMapEnd":$way""", ""),
        )
        old.plan.forEach {
            assertEquals(-1, it.boardPart)
            assertFalse(it.boardEstimated)
            assertNull(it.sunLeft)
            assertNull(it.mapBefore)
        }
        assertNull(old.planMapEnd)
        assertNull(boardMarkOf(old.copy(kind = StepKind.GetOff), 1))
    }
}
