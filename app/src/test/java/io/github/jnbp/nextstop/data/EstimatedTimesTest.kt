package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv110: the mark of an estimated time, and when the page of a journey can show one (made-up stops). */
class EstimatedTimesTest {
    private val base: OffsetDateTime = OffsetDateTime.parse("2026-11-13T16:00:00+01:00")
    private fun at(minutes: Int) = base.plusMinutes(minutes.toLong())

    private fun call(name: String, planned: Int, delay: Int?) = Stopover(
        name = name,
        arrival = at(planned + (delay ?: 0)),
        departure = at(planned + (delay ?: 0)),
        delaySeconds = delay?.let { it * 60 },
        plannedArrival = at(planned),
        plannedDeparture = at(planned),
    )

    private fun ride(stops: List<Stopover> = emptyList(), arrivalEstimated: Boolean = false, walking: Boolean = false) = Leg(
        line = if (walking) null else "M41",
        product = if (walking) "walking" else "bus",
        walking = walking,
        from = "Alpha",
        to = "Omega",
        departure = at(15),
        plannedDeparture = at(15),
        arrival = at(30),
        plannedArrival = at(30),
        departurePlatform = null,
        arrivalPlatform = null,
        direction = null,
        cancelled = false,
        stopovers = stops,
        arrivalEstimated = arrivalEstimated,
    )

    @Test
    fun theMarkStandsRightBeforeTheClock() {
        assertEquals("~09:20", estimatedClockText("09:20"))
        assertEquals("~23:59", estimatedClockText("23:59"))
        assertEquals("~", ESTIMATED_MARK)
    }

    @Test
    fun anEstimatedTimeIsReadOutWithAboutAsBeforeTheMark() {
        assertEquals("ca. 09:20", spokenEstimatedTimes(estimatedClockText("09:20"), "ca."))
        assertEquals("an ca. 09:20 · Gleis 2", spokenEstimatedTimes("an ~09:20 · Gleis 2", "ca."))
        assertEquals("ab 09:00 · an ca. 09:20", spokenEstimatedTimes("ab 09:00 · an ~09:20", "ca."))
        // Without the mark, or the sign not before a time: the very same text.
        assertEquals("ab 09:00", spokenEstimatedTimes("ab 09:00", "ca."))
        assertEquals("a ~ b", spokenEstimatedTimes("a ~ b", "ca."))
    }

    @Test
    fun aJourneyWithPlausibleLiveTimesShowsNoEstimate() {
        val steady = listOf(call("Alpha", 15, 2), call("Beta", 18, 2), call("Gamma", 21, 2), call("Omega", 30, 2))
        assertFalse(journeyShowsEstimates(Journey(legs = listOf(ride(steady)))))
        assertFalse(journeyShowsEstimates(Journey(legs = listOf(ride()))))
    }

    @Test
    fun anEstimatedArrivalOrStopShowsOne() {
        assertTrue(journeyShowsEstimates(Journey(legs = listOf(ride(arrivalEstimated = true)))))
        // A late bus that would catch up faster than it can: the app estimates those stops (see plausibleStops).
        val catchingUp = listOf(
            call("Alpha", 15, 24), call("Beta", 16, 24), call("Gamma", 18, 24), call("Delta", 19, 24),
            call("Epsilon", 21, 22), call("Zeta", 22, 21), call("Eta", 24, 19), call("Omega", 26, 17),
        )
        assertTrue(journeyShowsEstimates(Journey(legs = listOf(ride(catchingUp)))))
    }

    @Test
    fun aWalkCountsOnlyByItsOwnFlag() {
        assertFalse(journeyShowsEstimates(Journey(legs = listOf(ride(walking = true)))))
        assertTrue(journeyShowsEstimates(Journey(legs = listOf(ride(walking = true, arrivalEstimated = true)))))
    }
}
