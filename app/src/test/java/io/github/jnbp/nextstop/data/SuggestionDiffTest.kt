package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** rv81: the part a suggested way changes against the plan. Made-up stops. */
class SuggestionDiffTest {
    private val base: OffsetDateTime = OffsetDateTime.parse("2026-11-20T10:00:00+01:00")
    private fun at(minutes: Long) = base.plusMinutes(minutes)
    private fun stop(name: String) = Stop("id-$name", name, 51.3 + name.length * 0.01, 9.4, null)
    private fun ride(line: String, from: String, to: String, leaves: Long, arrives: Long, trip: String) = Leg(
        line, "suburban", false, from, to, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = stop(from), toPlace = stop(to), tripId = trip,
    )
    private fun walk(from: String, to: String, leaves: Long, arrives: Long) =
        Leg(null, "walking", true, from, to, at(leaves), null, at(arrives), null, null, null, null, false, fromPlace = stop(from), toPlace = stop(to))

    private val plan = Journey(
        listOf(walk("Haus", "Hafen", 0, 5), ride("RE2", "Hafen", "Mitte", 6, 20, "re"), walk("Mitte", "Mitte Süd", 20, 24), ride("S9", "Mitte Süd", "Birkenweg", 26, 40, "s9"), walk("Birkenweg", "Ziel", 40, 44)),
    )

    @Test
    fun theCommonStartAndEndFoldTheChangeStaysBetween() {
        val faster = Journey(plan.legs.take(2) + listOf(ride("U4", "Mitte", "Birkenweg", 22, 34, "u4"), walk("Birkenweg", "Ziel", 34, 38)))
        val diff = suggestionDiff(plan, faster)
        assertEquals(2, diff.before.size)
        assertEquals(listOf("Mitte Süd", "Birkenweg"), diff.dropped.map { it.to })
        assertEquals("S9", diff.givenUp?.line)
        assertEquals("U4", diff.taken?.line)
        // The last walk leaves at another time but between the same places: common.
        assertEquals(1, diff.after.size)
        assertEquals(3, diff.common.size)
    }

    @Test
    fun gettingOffEarlierIsAChange() {
        val early = Journey(plan.legs.take(1) + listOf(ride("RE2", "Hafen", "Nordtor", 6, 14, "re"), ride("U4", "Nordtor", "Birkenweg", 16, 33, "u4"), walk("Birkenweg", "Ziel", 33, 37)))
        val diff = suggestionDiff(plan, early)
        assertEquals(1, diff.before.size)
        // The RE 2 is kept in part (left earlier): the S 9 is given up for the U4.
        assertEquals("S9", diff.givenUp?.line)
        assertEquals("U4", diff.taken?.line)
        assertEquals("Nordtor", diff.added.first().to)
    }

    @Test
    fun theSameWayChangesNothing() {
        val diff = suggestionDiff(plan, plan)
        assertEquals(plan.legs.size, diff.before.size)
        assertNull(diff.taken)
        assertNull(diff.givenUp)
    }
}
