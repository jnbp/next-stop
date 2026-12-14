package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * r58watch: where a ride goes, as the phone has always written it ("direction" of the step, of
 * the ride after a change and of every ride of the plan, see PhoneBridge), reaches the line the
 * watch draws; a state without it (no headsign from the provider, null or the key left out) is
 * read all the same and draws no line. The protocol carries no version: every key is optional.
 */
class DirectionProtocolTest {
    private fun trip(step: String, next: String, plan: String) = """
        {"active":true,"kind":"GetOff","place":"Stop B","time":1,"arrival":9,"destination":"Stop Z","line":"S1","product":"suburban"$step,
         "next":{"line":"U8","product":"subway","stop":"Stop B","platform":"2","time":5,"walkMinutes":4$next},
         "plan":[
           {"line":"S1","product":"suburban","from":"Stop A","to":"Stop B","dep":3,"arr":4,"walkBefore":0},
           {"line":"U8","product":"subway","from":"Stop B","to":"Stop C","dep":5,"arr":6,"walkBefore":4$plan}],
         "planIndex":0}
    """.trimIndent()

    @Test
    fun theDirectionOfTheStepTheNextRideAndThePlanIsRead() {
        val snapshot = TripSnapshot.parse(trip(""","direction":"S Stop Y"""", ""","direction":"U Stop North"""", ""","direction":"U Stop North""""))
        assertEquals("S Stop Y", snapshot.direction)
        assertEquals("U Stop North", snapshot.next?.direction)
        assertEquals("U Stop North", snapshot.plan[1].direction)
        assertEquals(listOf("U Stop North", "Stop North"), towardsWordings(snapshot.next?.direction, home = null))
    }

    @Test
    fun itSurvivesTheStoreOfTheWatch() {
        val snapshot = TripSnapshot.parse(trip(""","direction":"S Stop Y"""", ""","direction":"U Stop North"""", ""","direction":"U Stop North""""))
        val again = TripSnapshot.parse(snapshot.toJson())
        assertEquals(snapshot.direction, again.direction)
        assertEquals(snapshot.next?.direction, again.next?.direction)
        assertEquals(snapshot.plan.map { it.direction }, again.plan.map { it.direction })
    }

    @Test
    fun aStateWithoutOneIsReadAndDrawsNoLine() {
        for (none in listOf("", ""","direction":null""")) {
            val snapshot = TripSnapshot.parse(trip(none, none, none))
            assertNull(snapshot.direction)
            assertNull(snapshot.next?.direction)
            assertNull(snapshot.plan[1].direction)
            assertEquals("U8", snapshot.next?.line)
            assertEquals(emptyList<String>(), towardsWordings(snapshot.next?.direction, home = null))
            assertEquals("U8", lineTowards(snapshot.next?.line, null))
        }
    }
}
