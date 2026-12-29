package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A new destination on board: the ways on are looked for from the arrival the trip shows, and
 * the one taken goes by the rules of every list of connections. Public stations, made-up times
 * after a real case: a long-distance train by position 11:36 at Junction, its live time still 11:40.
 */
class RetargetTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T${clock}:00+01:00")
    private fun stop(name: String) = Stop(name, name, 52.0 + (name.hashCode() % 50) * 0.01, 13.0, null)

    private fun ride(line: String, from: String, to: String, leaves: String, arrives: String, live: String = arrives, stops: List<Stopover> = emptyList()) = Leg(
        line, "suburban", false, from, to, at(leaves), at(leaves), at(live), at(arrives), null, null, null, false,
        realtime = true, fromPlace = stop(from), toPlace = stop(to), tripId = "$line@$leaves", stopovers = stops,
    )

    private fun walk(from: String, to: String, leaves: String, arrives: String) = Leg(
        null, "walking", true, from, to, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false,
        fromPlace = stop(from), toPlace = stop(to),
    )

    private fun call(name: String, clock: String) = Stopover(name, at(clock), at(clock), stop(name))

    private val train = ride("FLX1", "Far city", "Junction", "10:12", "11:34", live = "11:40", stops = listOf(call("Far city", "10:12"), call("Junction", "11:40")))
    private val trip = Journey(listOf(train, ride("S1", "Junction", "North", "11:55", "12:30")))
    private val shown = Journey(listOf(train.copy(arrival = at("11:36"), arrivalEstimated = true)) + trip.legs.drop(1))

    private val m46 = Journey(listOf(ride("B1", "Junction", "Bus end", "11:45", "11:55"), walk("Bus end", "Goal", "11:55", "12:01")))
    private val ring = Journey(
        listOf(
            ride("S41", "Junction", "Ring stop", "11:49", "11:52"),
            ride("U1", "Ring stop", "Change stop", "11:58", "12:00"),
            ride("U2", "Change stop", "Goal", "12:02", "12:06"),
        ),
    )

    @Test
    fun theSearchStartsFromTheArrivalShownNotFromTheLaggingLiveTime() {
        val before = retargetPoints(trip, at("11:20"), null).single()
        assertEquals(at("11:40"), before.time)
        val point = retargetPoints(trip, at("11:20"), null, timed = shown).single()
        assertEquals("Junction", point.place.name)
        assertEquals(at("11:36"), point.time)
        // The ride kept is the provider's: the estimate is never written into the trip.
        assertEquals(at("11:40"), point.kept.single().arrival)
    }

    @Test
    fun aTrainPastItsLiveArrivalButStillUnderWayIsLeftWhenItArrives() {
        val late = Journey(listOf(train.copy(arrival = at("11:46"))) + trip.legs.drop(1))
        val point = retargetPoints(trip, at("11:42"), null, timed = late).single()
        assertEquals("Junction", point.place.name)
        assertEquals(at("11:46"), point.time)
    }

    @Test
    fun theEarlierWayWithFewerChangesIsTaken() {
        val point = retargetPoints(trip, at("11:20"), null, timed = shown).single()
        assertEquals(m46, bestRetarget(listOf(point to listOf(ring, m46)))?.option)
        assertEquals(m46, bestRetarget(listOf(point to listOf(m46, ring)))?.option)
        // By the lagging time the M46 was not among the ways found: only the later one was left to take.
        assertEquals(ring, bestRetarget(listOf(point to listOf(ring)))?.option)
    }

    @Test
    fun aWayWhoseChangeCanNoLongerBeMadeIsTakenOnlyWithoutAnother() {
        val point = retargetPoints(trip, at("11:20"), null, timed = shown).single()
        val broken = Journey(listOf(ride("S45", "Junction", "Second stop", "11:42", "11:50"), ride("U6", "Second stop", "Goal", "11:48", "11:56")))
        assertEquals(m46, bestRetarget(listOf(point to listOf(broken, m46)))?.option)
        assertEquals(broken, bestRetarget(listOf(point to listOf(broken)))?.option)
        assertNull(bestRetarget(listOf(point to emptyList())))
    }

    @Test
    fun aTighterChangeThanTheChosenLevelIsTakenOnlyWithoutAnother() {
        val point = retargetPoints(trip, at("11:20"), null, timed = shown).single()
        val sprint = Journey(listOf(ride("S45", "Junction", "Second stop", "11:43", "11:48"), ride("U6", "Second stop", "Goal", "11:48", "11:56")))
        assertEquals(sprint, bestRetarget(listOf(point to listOf(sprint, m46)))?.option)
        assertEquals(m46, bestRetarget(listOf(point to listOf(sprint, m46)), TransferComfort.Relaxed)?.option)
        assertEquals(sprint, bestRetarget(listOf(point to listOf(sprint)), TransferComfort.Relaxed)?.option)
    }
}
