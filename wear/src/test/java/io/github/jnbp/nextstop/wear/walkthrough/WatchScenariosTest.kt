package io.github.jnbp.nextstop.wear.walkthrough

import io.github.jnbp.nextstop.wear.data.LivePhase
import io.github.jnbp.nextstop.wear.data.Protocol
import io.github.jnbp.nextstop.wear.data.StepKind
import io.github.jnbp.nextstop.wear.data.SyncedPlaces
import io.github.jnbp.nextstop.wear.data.TripSnapshot
import io.github.jnbp.nextstop.wear.data.autoStageOf
import io.github.jnbp.nextstop.wear.data.choosePhoneTrip
import io.github.jnbp.nextstop.wear.data.endsShownTrip
import io.github.jnbp.nextstop.wear.data.plannedShown
import io.github.jnbp.nextstop.wear.data.ridesOf
import io.github.jnbp.nextstop.wear.data.startedOnPhone
import io.github.jnbp.nextstop.wear.data.watchPlanBItemsShown
import io.github.jnbp.nextstop.wear.walkthrough.WatchScenarios.Live
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv117: the made-up phone data of the watch walkthrough is taken by the watch as meant. */
class WatchScenariosTest {
    private val now = 1_765_000_000_000L

    /** As PhoneItems.take reads a trip item: parsed, with the node it came from. */
    private fun taken(item: WatchScenarios.Item, node: String = WatchScenarios.NODE): TripSnapshot {
        assertEquals(Protocol.PATH_TRIP, item.path)
        return TripSnapshot.parse(item.json).copy(node = node)
    }

    @Test
    fun everyLiveStateIsARunningTripOfThePhone() {
        Live.entries.forEach { state ->
            val trip = taken(WatchScenarios.live(state, now))
            assertTrue("$state active", trip.active)
            assertTrue("$state from the phone", trip.fromPhone)
            assertFalse("$state not stale now", trip.stale(now))
            // The walkthrough writes the state again before each step; within a step it must hold.
            assertFalse("$state not stale 2.5 min later", trip.stale(now + 150_000L))
            assertTrue("$state its own key", trip.tripKey!!.startsWith(WatchScenarios.KEY_PREFIX))
            assertEquals("$state two rides", 2, ridesOf(trip))
        }
    }

    @Test
    fun eachStateShowsItsOwnPhase() {
        val expected = mapOf(
            Live.ToStart to LivePhase.ToStart,
            Live.Boarding to LivePhase.Boarding,
            Live.OnBoard to LivePhase.OnBoard,
            Live.Change to LivePhase.Change,
            Live.Delayed to LivePhase.OnBoard,
            Live.Rescue to LivePhase.Change,
            Live.WalkToEnd to LivePhase.WalkToEnd,
            Live.Arrived to LivePhase.Arrived,
            Live.PlanB to LivePhase.OnBoard,
            Live.GetOff to LivePhase.OnBoard,
        )
        expected.forEach { (state, phase) -> assertEquals("$state", phase, autoStageOf(taken(WatchScenarios.live(state, now)), now).phase) }
    }

    @Test
    fun theStatesCarryWhatTheirStepsLookFor() {
        val delayed = taken(WatchScenarios.live(Live.Delayed, now))
        assertEquals(6, delayed.delayMinutes)
        assertTrue("an estimated time", delayed.estimated)
        assertNotNull("the rescue offer survives the wire", taken(WatchScenarios.live(Live.Rescue, now)).rescue)
        // rv144watchplanb: so does the phone's Plan B, shown under the change ahead.
        val planB = taken(WatchScenarios.live(Live.PlanB, now))
        assertEquals(3, planB.planB?.ways?.size)
        assertNotNull("Plan B under the change ahead", io.github.jnbp.nextstop.wear.data.planBShownOf(planB))
        assertEquals(6, io.github.jnbp.nextstop.wear.data.planBBest(planB.planB!!.ways))
        val onBoard = taken(WatchScenarios.live(Live.OnBoard, now))
        assertEquals(StepKind.GetOff, onBoard.kind)
        assertNotNull("the change ahead", onBoard.next)
        val plan = watchPlanBItemsShown(onBoard.kind, LivePhase.OnBoard, 0, ridesOf(onBoard), atChange = false, changeAhead = true)
        assertTrue("Plan B has choices on board", plan.isNotEmpty())
    }

    @Test
    fun theEndEndsTheMadeUpTripAndNoOtherPhoneDoes() {
        val shown = taken(WatchScenarios.live(Live.OnBoard, now))
        assertTrue(endsShownTrip(shown, taken(WatchScenarios.ended(now)), now))
        // A real phone paired with the emulator that has no trip leaves the made-up one alone.
        val phoneWithout = TripSnapshot.NONE.copy(fromPhone = true, node = "phone-node", updated = now)
        assertFalse(endsShownTrip(shown, phoneWithout, now))
        assertFalse(taken(WatchScenarios.ended(now)).active)
        assertEquals(shown, choosePhoneTrip(listOf(shown, taken(WatchScenarios.ended(now - 60_000L))), now))
    }

    @Test
    fun placesWithAndWithoutAPlannedTrip() {
        val plain = SyncedPlaces.parse(WatchScenarios.places(now).json)
        assertEquals(2, plain.favorites.size)
        assertEquals(1, plain.saved.size)
        assertNull(plain.planned)
        val planned = SyncedPlaces.parse(WatchScenarios.places(now, planned = true, plannedInMinutes = 42).json).planned
        assertNotNull(planned)
        assertNotNull("shown on the start page", plannedShown(planned, now))
        assertEquals(now + 42 * 60_000L, planned!!.leaveMillis)
    }

    @Test
    fun pairedStatusIsRead() {
        assertEquals(PairedContract.Status.Started(1234L, "berlin-change"), PairedContract.parse("started 1234 berlin-change\n"))
        assertEquals(PairedContract.Status.Started(99L, PairedContract.DEFAULT_SCENARIO), PairedContract.parse("started 99"))
        assertEquals(PairedContract.Status.Skipped("no receiver on the phone"), PairedContract.parse("skipped no receiver on the phone"))
        assertTrue(PairedContract.parse(null) is PairedContract.Status.Skipped)
        assertTrue(PairedContract.parse("") is PairedContract.Status.Skipped)
        assertTrue(PairedContract.parse("cat: No such file or directory") is PairedContract.Status.Skipped)
        assertTrue(PairedContract.parse("started soon") is PairedContract.Status.Skipped)
    }

    @Test
    fun onlyThePhonesOwnFreshTripCounts() {
        val phone = TripSnapshot(active = true, fromPhone = true, kind = StepKind.Board, tripKey = "token-1", updated = now, node = "phone-node", arrival = now + 3_600_000L, simulated = true)
        assertTrue(PairedContract.isPhoneTrip(phone, startedAt = now - 10_000L, now = now))
        assertFalse("a real trip of the phone (rv116)", PairedContract.isPhoneTrip(phone.copy(simulated = false), now - 10_000L, now))
        assertFalse("left over from before", PairedContract.isPhoneTrip(phone.copy(updated = now - 600_000L), startedAt = now, now = now - 600_000L + 1))
        assertFalse("made up by the walkthrough", PairedContract.isPhoneTrip(taken(WatchScenarios.live(Live.OnBoard, now)), now - 10_000L, now))
        assertFalse("not running", PairedContract.isPhoneTrip(phone.copy(active = false), now - 10_000L, now))
        assertFalse("a trip of the watch", PairedContract.isPhoneTrip(phone.copy(fromPhone = false), now - 10_000L, now))
    }

    @Test
    fun theTripCountsAsJustStartedOnThePhone() {
        // rv122: fed a few seconds into the step, the trip is one the phone has just begun (it was at
        // the very edge of the window, 5 minutes, so the watch's auto-open never took it as new).
        val trip = taken(WatchScenarios.live(Live.ToStart, now))
        assertTrue(startedOnPhone(TripSnapshot.NONE, trip, now + 30_000L))
        // The next states are the same trip: no second opening.
        assertFalse(startedOnPhone(trip, taken(WatchScenarios.live(Live.Boarding, now + 20_000L)), now + 30_000L))
    }
}
