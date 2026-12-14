package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv104: notices of a ride stay between refreshes unless explicitly gone (see KnownNotices.kt). */
class KnownNoticesTest {
    private val start = OffsetDateTime.parse("2026-12-10T17:00:00+01:00")
    private val now = start.minusMinutes(10)
    private val north = Stop("900100", "North Square", 52.55, 13.35, null)
    private val middle = Stop("900200", "Middle Market", 52.50, 13.34, null)
    private val south = Stop("900300", "South Park", 52.45, 13.33, null)

    private val noStop = Warning("Kein Halt: Example Street", "The line does not stop at Example Street because of works.", id = "him-1")
    private val lift = Warning("Lift out of order", "Platform lift at Middle Market.", id = "lift-7", stop = middle)

    private fun ride(trip: String, line: String = "U9", warnings: List<Warning> = emptyList(), from: Stop = north, to: Stop = middle, leaves: Long = 0, arrives: Long = 8) = Leg(
        line, "subway", false, from.name, to.name, start.plusMinutes(leaves), start.plusMinutes(leaves), start.plusMinutes(arrives), start.plusMinutes(arrives),
        "1", "2", null, false, fromPlace = from, toPlace = to, tripId = trip, warnings = warnings,
    )

    private fun walk() = Leg(null, "", true, middle.name, middle.name, start.plusMinutes(8), null, start.plusMinutes(11), null, null, null, null, false)

    private fun journey(vararg legs: Leg) = Journey(legs.toList(), refreshToken = "token")

    @Test
    fun aRefreshWithoutRemarksKeepsTheKnownNoticeOfTheRide() {
        val shown = journey(ride("run-1", warnings = listOf(noStop)), walk(), ride("run-2", line = "S1", from = middle, to = south, leaves = 12, arrives = 20))
        val fresh = journey(ride("run-1"), walk(), ride("run-2", line = "S1", from = middle, to = south, leaves = 12, arrives = 20))
        val kept = withKnownNotices(fresh, shown, now)
        assertEquals(listOf(noStop), kept.legs[0].warnings)
        assertEquals(listOf(noStop), kept.warnings)
        assertTrue(kept.legs[2].warnings.isEmpty())
    }

    @Test
    fun anotherBackendStandingInKeepsTheNoticeAndAddsItsOwnOnce() {
        val shown = journey(ride("run-1", warnings = listOf(noStop)))
        // The VBB backend (its run ids tagged) answers with only a lift notice of a stop.
        val fresh = journey(ride("vbb~run-x", warnings = listOf(lift)))
        val kept = withKnownNotices(fresh, shown, now)
        assertEquals(listOf(lift, noStop), kept.legs[0].warnings)
    }

    @Test
    fun theSameBackendNamingOtherNoticesOfTheRideDropsTheOldOne() {
        val other = Warning("Bauarbeiten", "Another notice.", id = "him-2")
        val shown = journey(ride("run-1", warnings = listOf(noStop)))
        val fresh = journey(ride("run-1", warnings = listOf(other)))
        assertEquals(listOf(other), withKnownNotices(fresh, shown, now).legs[0].warnings)
    }

    @Test
    fun aStationNoticeAloneIsNoProofTheRideNoticeIsGone() {
        val shown = journey(ride("run-1", warnings = listOf(noStop)))
        val fresh = journey(ride("run-1", warnings = listOf(lift)))
        assertEquals(listOf(lift, noStop), withKnownNotices(fresh, shown, now).legs[0].warnings)
    }

    @Test
    fun aNoticeWhoseValidityEndedGoes() {
        val ended = noStop.copy(validUntil = now.minusMinutes(1))
        val shown = journey(ride("run-1", warnings = listOf(ended)))
        val fresh = journey(ride("run-1"))
        assertSame(fresh, withKnownNotices(fresh, shown, now))
    }

    @Test
    fun theSameNoticeIsNotDoubled() {
        val shown = journey(ride("run-1", warnings = listOf(noStop)))
        val fresh = journey(ride("vbb~run-x", warnings = listOf(noStop.copy(text = "Other words"))))
        assertEquals(1, withKnownNotices(fresh, shown, now).legs[0].warnings.size)
    }

    @Test
    fun anotherRideOrTimeTakesNothing() {
        val shown = journey(ride("run-1", warnings = listOf(noStop)))
        val later = journey(ride("run-3", leaves = 5, arrives = 13))
        val otherLine = journey(ride("run-4", line = "U7"))
        assertSame(later, withKnownNotices(later, shown, now))
        assertSame(otherLine, withKnownNotices(otherLine, shown, now))
    }

    @Test
    fun aListRefreshKeepsNoticesAcrossJourneysSharingTheRide() {
        val shown = listOf(journey(ride("run-1", warnings = listOf(noStop))))
        val fresh = listOf(
            journey(ride("run-1"), walk()),
            journey(ride("run-1"), ride("run-5", line = "S1", from = middle, to = south, leaves = 12, arrives = 20)),
        )
        val kept = withKnownNotices(fresh, shown, now)
        assertTrue(kept.all { it.legs[0].warnings == listOf(noStop) })
        assertSame(fresh, withKnownNotices(fresh, emptyList(), now))
    }

    @Test
    fun theSameNoticeFromAnotherBackendWithItsOwnIdIsNotDoubled() {
        // rv104 review: BVG and VBB name one notice with ids of their own; the words tell it.
        val shown = journey(ride("run-1", warnings = listOf(noStop)))
        val fresh = journey(ride("vbb~run-x", warnings = listOf(noStop.copy(id = "vbb-77", text = "Works at Example Street."))))
        assertEquals(1, withKnownNotices(fresh, shown, now).legs[0].warnings.size)
    }

    @Test
    fun aRideRunningAgainDropsWhatWasSaidWhileItWasCancelled() {
        // rv104 review: "Fahrt fällt aus" of a cancelled ride must not stay once it runs again.
        val gone = Warning("Fahrt fällt aus", "This run is cancelled.", id = "him-9")
        val shown = journey(ride("run-1", warnings = listOf(gone)).copy(cancelled = true))
        val fresh = journey(ride("run-1"))
        assertSame(fresh, withKnownNotices(fresh, shown, now))
    }

    @Test
    fun journeysSharingARideJoinWhatEachKnows() {
        val other = Warning("Bauarbeiten", "Another notice.", id = "him-2")
        val shown = listOf(journey(ride("run-1", warnings = listOf(noStop))), journey(ride("run-1", warnings = listOf(other)), walk()))
        val fresh = listOf(journey(ride("vbb~run-x")))
        assertEquals(listOf(noStop, other), withKnownNotices(fresh, shown, now)[0].legs[0].warnings)
    }
}
