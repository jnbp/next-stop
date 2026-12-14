package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * rv96: "Übernehmen" in Plan B before the trip works also where the overview list no longer holds
 * the journey under its id (its live times moved, the list was loaded again): the list's own copy
 * of it is changed, or the chosen way is added. Made-up stops only.
 */
class PlanBDetailTakeTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T10:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)

    private fun ride(line: String, from: String, to: String, leaves: Long, arrives: Long, trip: String?, late: Long = 0) =
        Leg(
            line, "suburban", false, "Stop $from", "Stop $to", at(leaves + late), at(leaves), at(arrives + late), at(arrives),
            null, null, null, false, tripId = trip, realtime = true,
        )

    // A walk has no planned times: its live times are part of the journey's id.
    private fun walk(leaves: Long, arrives: Long) = Leg(
        null, "walking", true, "Stop D", "Stop D2", at(leaves), null, at(arrives), null, null, null, null, false,
    )

    private val shown = Journey(listOf(ride("U1", "A", "D", 0, 10, "t1"), walk(10, 12), ride("S1", "D2", "Z", 15, 30, "t2")))
    // The same journey loaded again: two minutes late now, so its walk moved and its id is another.
    private val reloaded = Journey(listOf(ride("U1", "A", "D", 0, 10, "t1", late = 2), walk(12, 14), ride("S1", "D2", "Z", 15, 30, "t2", late = 2)))
    private val other = Journey(listOf(ride("U3", "A", "Z", 5, 40, "t9")))
    private val order = compareBy<Journey> { it.departure.toInstant() }

    @Test
    fun theListsOwnCopyIsFoundByItsRuns() {
        assertEquals(true, shown.id != reloaded.id)
        assertSame(reloaded, adaptBase(listOf(other, reloaded), shown))
        assertSame(shown, adaptBase(listOf(shown, other), shown))
        // Without trip ids: by line, stop and planned minute.
        val bare = Journey(shown.legs.map { it.copy(tripId = null) })
        val bareAgain = Journey(reloaded.legs.map { it.copy(tripId = null) })
        assertSame(bareAgain, adaptBase(listOf(bareAgain), bare))
        assertNull(adaptBase(listOf(other), shown))
    }

    @Test
    fun theChosenWayReplacesItsJourneyOrIsAdded() {
        val changed = Journey(listOf(shown.legs[0], walk(10, 12), ride("S5", "D2", "Z", 13, 28, "t5")))
        assertEquals(listOf(changed.id, other.id), withAdapted(listOf(reloaded, other), reloaded.id, changed, order).map { it.id })
        // Not in the list at all: added, in its place by the order.
        assertEquals(listOf(changed.id, other.id), withAdapted(listOf(other), null, changed, order).map { it.id })
        assertEquals(listOf(changed.id), withAdapted(emptyList(), shown.id, changed, order).map { it.id })
    }

    @Test
    fun theSameRunsChangedAtAnotherStopAreAnotherJourney() {
        // rv96 review: the U1 and the S1 also meet at C; the list (loaded again) holds both
        // variants under new ids: the one changing at D is the shown journey's copy.
        val atC = Journey(listOf(ride("U1", "A", "C", 0, 7, "t1", late = 2), walk(9, 11), ride("S1", "C2", "Z", 12, 30, "t2", late = 2)))
        assertSame(reloaded, adaptBase(listOf(atC, reloaded), shown))
        assertNull(adaptBase(listOf(atC), shown))
    }
}
