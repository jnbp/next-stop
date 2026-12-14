package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A "knapp" journey beside a looser one on the same lines and with the same arrival is left out (#130). Made-up stops only. */
class TightTwinsTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T10:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String) = Stop("90000000$id", "Stop $id", 52.0, 13.0, null)
    private fun ride(from: Stop, to: Stop, leaves: Long, arrives: Long, line: String = "U1", trip: String = "t$leaves", cancelled: Boolean = false) = Leg(
        line, "subway", false, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, cancelled, fromPlace = from, toPlace = to, tripId = trip,
    )

    private val a = stop("1")
    private val hub = stop("2")
    private val b = stop("3")

    // The same second ride: one comes early to the change, the other leaves later and has no time to spare.
    private val roomy = Journey(listOf(ride(a, hub, 0, 10), ride(hub, b, 20, 30, line = "U2", trip = "x")))
    private val tight = Journey(listOf(ride(a, hub, 7, 17), ride(hub, b, 20, 30, line = "U2", trip = "x")))

    @Test
    fun fixtureIsTightBesideALooserOne() {
        assertTrue(journeyComfort(tight).ordinal >= TransferComfort.Risky.ordinal)
        assertTrue(journeyComfort(roomy).ordinal < journeyComfort(tight).ordinal)
    }

    // r44: withoutTightTwins is gone (it also took the later-leaving journey with fewer changes,
    // spec 1.5). A twin is decided by the final pass like any journey: a later start onto the same
    // second ride is a choice of its own at a level that shows it.
    @Test
    fun theTightTwinIsDecidedByTheFinalPass() {
        val pass = selectionPass(listOf(roomy, tight), TransferComfort.VeryRisky, SelectionRules(rule3 = false))
        assertEquals(listOf(roomy, tight), pass.shown)
    }

    @Test
    fun aSwappedJourneyIsNeverHidden() {
        val swapped = tight.copy(userSwap = true)
        val later = Journey(listOf(ride(a, hub, 8, 18), ride(hub, b, 20, 29, line = "U2", trip = "y")))
        val pass = selectionPass(listOf(swapped, later), TransferComfort.VeryRisky, SelectionRules(rule3 = true))
        assertTrue(swapped in pass.shown)
    }
}
