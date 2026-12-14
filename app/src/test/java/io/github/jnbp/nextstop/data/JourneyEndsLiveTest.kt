package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The times at both ends of a journey are live as its rides are: a walk before the first ride
 * (or after the last) is timed from that ride, whatever flag the provider put on the walk.
 * Made-up stops only.
 */
class JourneyEndsLiveTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T18:44:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)

    private fun walk(from: String, to: String, leaves: Long, arrives: Long, realtime: Boolean) = Leg(
        null, "", true, from, to, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, realtime = realtime,
    )
    private fun ride(line: String, from: String, to: String, leaves: Long, arrives: Long, realtime: Boolean) = Leg(
        line, "suburban", false, from, to, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, realtime = realtime,
    )

    @Test
    fun aLeadingWalkIsLiveAsTheTrainItWalksTo() {
        // The same live S1 after the same walk: one provider flags the walk live, another not.
        val flagged = Journey(listOf(walk("Musterweg 1", "S Alexanderplatz", 0, 7, true), ride("S1", "S Alexanderplatz", "S Teststation", 7, 58, true)))
        val unflagged = Journey(
            listOf(
                walk("Musterweg 1", "S Alexanderplatz", 0, 7, false),
                ride("S1", "S Alexanderplatz", "S Teststation", 7, 40, true),
                ride("M13", "S Teststation", "Stop Z", 45, 56, true),
            ),
        )
        assertTrue(journeyDepartureLive(flagged))
        assertTrue(journeyDepartureLive(unflagged))
    }

    @Test
    fun aTrailingWalkIsLiveAsTheRideBeforeIt() {
        val journey = Journey(listOf(ride("S1", "S Alexanderplatz", "S Teststation", 0, 20, true), walk("S Teststation", "Musterweg 1", 20, 28, false)))
        assertTrue(journeyArrivalLive(journey))
    }

    @Test
    fun aWalkBeforeATimetableRideIsNotLive() {
        val journey = Journey(listOf(walk("Musterweg 1", "S Alexanderplatz", 0, 7, true), ride("S1", "S Alexanderplatz", "S Teststation", 7, 40, false), walk("S Teststation", "Stop Z", 40, 45, true)))
        assertFalse(journeyDepartureLive(journey))
        assertFalse(journeyArrivalLive(journey))
    }

    @Test
    fun ridesAndWalksAloneKeepTheirOwnFlag() {
        assertTrue(journeyDepartureLive(Journey(listOf(ride("S1", "S Alexanderplatz", "S Teststation", 0, 20, true)))))
        assertFalse(journeyArrivalLive(Journey(listOf(ride("S1", "S Alexanderplatz", "S Teststation", 0, 20, false)))))
        val onFoot = Journey(listOf(walk("Musterweg 1", "Stop Z", 0, 20, false)))
        assertFalse(journeyDepartureLive(onFoot))
        assertFalse(journeyArrivalLive(onFoot))
    }
}
