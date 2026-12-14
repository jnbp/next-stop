package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv96: "Wo bin ich?" is kept with the followed trip (an update or process death resumes it with
 * the pin) and goes along when a suggestion, Plan B or a repair is taken, as long as the pinned
 * ride is still part of the new journey. Made-up places.
 */
class TripProgressPinKeepTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T${clock}:00+01:00")
    private fun millis(clock: String) = at(clock).toInstant().toEpochMilli()

    private fun ride(line: String, from: String, to: String, leaves: String, arrives: String, trip: String?, towards: String = "Example Z") = Leg(
        line, "suburban", false, from, to, at(leaves), at(leaves), at(arrives), at(arrives), null, null, towards, false,
        realtime = true, tripId = trip,
    )

    private fun walk(from: String, to: String, leaves: String, arrives: String) = Leg(
        null, "walking", true, from, to, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false,
    )

    private val first = ride("S1", "Example A", "Example C", "10:00", "10:12", "s1-1000")
    private val second = ride("U2", "Example C", "Example E", "10:16", "10:24", "u2-1016")
    private val plan = Journey(listOf(first, walk("Example C", "Example C", "10:12", "10:14"), second))

    private fun pinOn(journey: Journey, leg: Int, kind: ProgressKind) =
        ProgressPin(journey.id, leg, kind, millis("10:05"), pinRideOf(journey.legs[leg]))

    @Test
    fun theMarkKeepsThePin() {
        val pin = pinOn(plan, 0, ProgressKind.OnBoard)
        val text = tripMarkJson(plan, millis("10:05"), pin)
        val journey = tripMarkOf(text)!!.second
        val read = tripMarkPinOf(text, journey)
        assertEquals(journey.id, read!!.journeyId)
        assertEquals(0, read.legIndex)
        assertEquals(ProgressKind.OnBoard, read.kind)
        assertEquals(pin.atMillis, read.atMillis)
        // No pin, or a pin of another journey, is not written.
        assertNull(tripMarkPinOf(tripMarkJson(plan, millis("10:05")), journey))
        assertNull(tripMarkPinOf(tripMarkJson(plan, millis("10:05"), pin.copy(journeyId = "other")), journey))
        // A mark of before (v1 without a pin) still reads.
        assertEquals(plan.legs.size, tripMarkOf(tripMarkJson(plan, millis("10:05")))!!.second.legs.size)
    }

    @Test
    fun aPinChangeWritesTheMarkAgain() {
        val pin = pinOn(plan, 0, ProgressKind.OnBoard)
        assertNotEquals(tripMarkPinKey(null), tripMarkPinKey(pin))
        assertNotEquals(tripMarkPinKey(pin), tripMarkPinKey(pin.copy(kind = ProgressKind.GotOff)))
        assertEquals(tripMarkPinKey(pin), tripMarkPinKey(pin.copy()))
    }

    @Test
    fun aTakenWayWithThePinnedRideKeepsThePin() {
        val pin = pinOn(plan, 0, ProgressKind.OnBoard)
        // Plan B: the same S1, then another way on from the change (a new journey id).
        val other = Journey(listOf(first, walk("Example C", "Example C", "10:12", "10:13"), ride("U7", "Example C", "Example F", "10:15", "10:30", "u7-1015")))
        assertNotEquals(plan.id, other.id)
        val carried = carriedPin(pin, other)!!
        assertEquals(other.id, carried.journeyId)
        assertEquals(0, carried.legIndex)
        assertEquals(ProgressKind.OnBoard, carried.kind)
        assertEquals(pin.atMillis, carried.atMillis)
    }

    @Test
    fun theRideIsFoundAtAnotherPlaceOfTheNewJourney() {
        // Not boarded the U2 yet; the repair adds a walk first and keeps the U2: its index moves.
        val pin = pinOn(plan, 2, ProgressKind.NotBoarded)
        val repaired = Journey(listOf(walk("Example B", "Example C", "10:05", "10:12"), second))
        assertEquals(1, carriedPin(pin, repaired)!!.legIndex)
    }

    @Test
    fun theSameRunFoundByLineAndTimeWithoutATripId() {
        val pin = pinOn(plan, 0, ProgressKind.OnBoard)
        val loose = Journey(listOf(first.copy(tripId = null), second.copy(tripId = null)))
        assertEquals(0, carriedPin(pin, loose)!!.legIndex)
        // The same vehicle boarded further on (a way searched from a stop of it).
        val further = Journey(listOf(ride("S1", "Example B", "Example D", "10:06", "10:15", null), ride("U9", "Example D", "Example F", "10:20", "10:30", null)))
        assertEquals(0, carriedPin(pin, further)!!.legIndex)
    }

    @Test
    fun aWayWithoutThePinnedRideDropsIt() {
        val pin = pinOn(plan, 0, ProgressKind.OnBoard)
        // Another S1 run (ten minutes later) and another line: nothing of the pinned ride.
        val later = Journey(listOf(ride("S1", "Example A", "Example C", "10:10", "10:22", "s1-1010"), second))
        assertNull(carriedPin(pin, later))
        val elsewhere = Journey(listOf(ride("S3", "Example A", "Example C", "10:00", "10:12", "s3-1000")))
        assertNull(carriedPin(pin, elsewhere))
        // A pin without its ride (from before) holds only on its own journey.
        assertNull(carriedPin(pin.copy(ride = null), later))
        assertEquals(pin, carriedPin(pin, plan))
    }

    @Test
    fun theFollowedTripCarriesThePinAlong() {
        val pins = MutableStateFlow<ProgressPin?>(pinOn(plan, 0, ProgressKind.OnBoard))
        val other = Journey(listOf(first, walk("Example C", "Example C", "10:12", "10:13"), ride("U7", "Example C", "Example F", "10:15", "10:30", "u7-1015")))
        followPin(pins, other)
        assertEquals(other.id, pins.value!!.journeyId)
        // No trip for a moment (a switch in between): the pin waits.
        followPin(pins, null)
        assertEquals(other.id, pins.value!!.journeyId)
        followPin(pins, Journey(listOf(ride("S3", "Example A", "Example C", "10:00", "10:12", "s3-1000"))))
        assertNull(pins.value)
    }

    @Test
    fun aPinChangeWakesTheNotificationAndTheWatch() = runBlocking {
        val pins = MutableStateFlow<ProgressPin?>(null)
        assertFalse(awaitChange(pins, 50))
        val waiting = launch { assertTrue(awaitChange(pins, 5_000)) }
        kotlinx.coroutines.delay(20)
        pins.value = pinOn(plan, 0, ProgressKind.GotOff)
        waiting.join()
    }
}
