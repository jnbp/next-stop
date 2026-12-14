package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.HURRY_EARLIER_DEFAULT_MINUTES
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.SETTINGS_RESET_KEYS
import io.github.jnbp.nextstop.data.SharedSelection
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.accessWalkSeconds
import io.github.jnbp.nextstop.data.hurryEarlierOf
import io.github.jnbp.nextstop.data.hurryPace
import io.github.jnbp.nextstop.data.hurrySearchStart
import io.github.jnbp.nextstop.data.settingsKeysToReset
import io.github.jnbp.nextstop.data.storedHurryEarlier
import io.github.jnbp.nextstop.data.watchShownFrom
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv134 (owner): "Frühere Verbindungen zeigen". A search from now also shows the journeys whose
 * walk to the first ride was due up to N minutes ago while they can still be made at a brisk pace
 * (Knapp) or running (Sprint); never one not even running makes. Made-up stops and lines; times
 * in minutes after 18:00, a walk of 10 minutes to the first ride.
 */
class HurryEarlierTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-05T18:00:00+01:00")
    private fun at(minutes: Long, seconds: Long = 0) = start.plusMinutes(minutes).plusSeconds(seconds)
    private fun stop(id: String, lat: Double) = Stop("90000031$id", "Halt $id", lat, 13.0, null)
    private val door = stop("0", 52.00)
    private val first = stop("1", 52.006)
    private val change = stop("2", 52.03)
    private val last = stop("4", 52.08)
    private val dest = stop("5", 52.082)

    private fun ride(line: String, product: String, from: Stop, to: Stop, leaves: Long, arrives: Long, trip: String = "$line-$leaves", cancelled: Boolean = false) = Leg(
        line, product, false, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, cancelled, fromPlace = from, toPlace = to, tripId = trip, realtime = true,
    )
    private fun walk(from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        null, "walk", true, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false, fromPlace = from, toPlace = to,
    )

    /** Leave at [u] - 10 on foot, the U-Bahn at [u] (16'), the tram 9 minutes later (20'), 2' on foot. */
    private fun way(u: Long, cancelled: Boolean = false) = Journey(
        listOf(walk(door, first, u - 10, u), ride("UA", "subway", first, change, u, u + 16, cancelled = cancelled), ride("MA", "tram", change, last, u + 25, u + 45), walk(last, dest, u + 45, u + 47)),
    )

    // Walk due 18:13 (U at 18:23), 18:21 (U at 18:31), 18:31 (U at 18:41).
    private val early = way(23)
    private val next = way(31)
    private val later = way(41)
    private val list = listOf(early, next, later)
    private val search = "search"

    private fun request(now: OffsetDateTime, hurry: Int = HURRY_EARLIER_DEFAULT_MINUTES, drop: Boolean = true, journeys: List<Journey> = list) =
        SelectionRequest(journeys, TransferComfort.Normal, now = now, search = search, dropLeft = drop, hurryMinutes = hurry)
    private fun ids(result: SessionResult) = result.selection.shown.orEmpty().map { it.id }

    // ---- The rule ----

    @Test
    fun theWalkToTheFirstRide() {
        assertEquals(600L, accessWalkSeconds(early))
        // From a stop: no walk, nothing to hurry for (its start is the ride itself).
        val fromStop = Journey(early.legs.drop(1))
        assertNull(accessWalkSeconds(fromStop))
        assertNull(hurryPace(fromStop, at(24), 10))
    }

    @Test
    fun knappWhileABriskPaceMakesItThenSprintThenNothing() {
        // The walk is due now: an ordinary column, none to hurry for.
        assertNull(hurryPace(early, at(13), 3))
        // 18:14, one minute late (within the grace of journeyBegun it shows anyway, marked): 9 minutes for 10 at the usual pace, 8 at a brisk one: Knapp.
        assertEquals(TransferComfort.Risky, hurryPace(early, at(14), 3))
        assertEquals(TransferComfort.Risky, hurryPace(early, at(15), 3))
        // 18:15:01: less than 8 minutes left, still at least 6 running: Sprint.
        assertEquals(TransferComfort.VeryRisky, hurryPace(early, at(15, 1), 3))
        assertEquals(TransferComfort.VeryRisky, hurryPace(early, at(16), 3))
        // 18:17:01: not even running (6 minutes) makes it: none, whatever the setting.
        assertNull(hurryPace(early, at(17, 1), 10))
        // Off, or the walk due longer ago than the setting.
        assertNull(hurryPace(early, at(14), 0))
        assertNull(hurryPace(early, at(16), 2))
        assertEquals(TransferComfort.VeryRisky, hurryPace(early, at(16), 3))
        // The first ride has left, or it is cancelled: none.
        assertNull(hurryPace(early, at(24), 10))
        assertNull(hurryPace(way(23, cancelled = true), at(14), 3))
    }

    @Test
    fun theSearchWindowStartsEarlyEnough() {
        val now = at(14)
        assertNull(hurrySearchStart(now, 0))
        assertEquals(at(11), hurrySearchStart(now, 3))
        assertEquals(at(4), hurrySearchStart(now, 25))
        // A journey whose walk was due within the setting starts at or after the time asked.
        assertFalse(early.departure.isBefore(hurrySearchStart(now, 3)))
    }

    // ---- The setting ----

    @Test
    fun theSettingDefaultsToThreeForEveryoneAndIsReset() {
        assertEquals(3, HURRY_EARLIER_DEFAULT_MINUTES)
        // Nothing stored (also everyone who had the app before): the default.
        assertEquals(3, storedHurryEarlier(null))
        assertEquals(0, storedHurryEarlier(0))
        assertEquals(7, storedHurryEarlier(7))
        assertEquals(10, storedHurryEarlier(25))
        assertEquals(0, hurryEarlierOf(-2))
        assertTrue("hurryEarlierMinutes" in SETTINGS_RESET_KEYS)
        assertEquals(listOf("hurryEarlierMinutes"), settingsKeysToReset(listOf("home", "hurryEarlierMinutes")))
    }

    // ---- The selection ----

    @Test
    fun aJourneyToHurryForShowsFirstMarkedButIsNoPick() {
        val session = SelectionSession()
        val result = session.select(request(at(14, 30)), 0L)
        assertEquals(listOf(early.id, next.id, later.id), ids(result))
        assertEquals(mapOf(early.id to TransferComfort.Risky), result.selection.hurry)
        assertEquals(TransferComfort.Risky, result.selection.missView.hurry[early.id])
        // The chart's pick is the first journey that has not begun.
        assertEquals(next.id, defaultJourney(result.selection.shown.orEmpty(), null, at(14, 30))?.id)
        // At 18:14 its walk was due a minute ago: an ordinary column still (journeyBegun's grace), marked all the same.
        val atFourteen = SelectionSession().select(request(at(14)), 0L)
        assertEquals(early.id, ids(atFourteen).first())
        assertEquals(TransferComfort.Risky, atFourteen.selection.hurry[early.id])
    }

    @Test
    fun itTurnsSprintThenGoesByItself() {
        val session = SelectionSession()
        session.select(request(at(14, 30)), 0L)
        val sprint = session.select(request(at(16)), 120_000L)
        assertEquals(TransferComfort.VeryRisky, sprint.selection.hurry[early.id])
        assertTrue(early.id in ids(sprint))
        val gone = session.select(request(at(18)), 240_000L)
        assertFalse(early.id in ids(gone))
        assertTrue(gone.selection.hurry.isEmpty())
        // And it stays out.
        assertFalse(early.id in ids(session.select(request(at(19)), 300_000L)))
    }

    @Test
    fun itGoesWithinSecondsNotAtTheNextMinute() {
        // rv134 review: the selection is worked out anew as the pages' clock moves (15 s) while a
        // column to hurry for is shown; at the minute only otherwise.
        assertEquals(selectionTick(at(17), false), selectionTick(at(17, 15), false))
        assertNotEquals(selectionTick(at(17), true), selectionTick(at(17, 15), true))
        assertNotEquals(selectionTick(at(17), false), selectionTick(at(17), true))
        val session = SelectionSession()
        session.select(request(at(16), hurry = 10), 0L)
        assertEquals(TransferComfort.VeryRisky, session.select(request(at(17), hurry = 10), 60_000L).selection.hurry[early.id])
        // 18:17:15: 5 3/4 minutes left, running takes 6: gone in that same minute.
        assertFalse(early.id in ids(session.select(request(at(17, 15), hurry = 10), 75_000L)))
    }

    @Test
    fun offPickedTimeOrNeverReachableAsBefore() {
        // Off: what has begun is no column (rv99, rv103).
        assertEquals(listOf(next.id, later.id), ids(SelectionSession().select(request(at(14, 30), hurry = 0), 0L)))
        // Earlier than the setting allows.
        assertEquals(listOf(next.id, later.id), ids(SelectionSession().select(request(at(16), hurry = 2), 0L)))
        // Not even running makes it.
        assertEquals(listOf(next.id, later.id), ids(SelectionSession().select(request(at(18), hurry = 10), 0L)))
        // A search at a picked time (no dropLeft): everything shows as before, nothing marked.
        val timed = SelectionSession().select(request(at(14, 30), drop = false), 0L)
        assertEquals(listOf(early.id, next.id, later.id), ids(timed))
        assertTrue(timed.selection.hurry.isEmpty())
    }

    @Test
    fun aJourneyToHurryForComingWithAPageLaterShowsToo() {
        val session = SelectionSession()
        session.select(request(at(14, 30), journeys = listOf(next, later)), 0L)
        val more = session.select(request(at(14, 30), journeys = list), 1_000L)
        // New in the list (another page) shows at once, marked.
        assertTrue(early.id in ids(more))
        assertEquals(TransferComfort.Risky, more.selection.hurry[early.id])
    }

    @Test
    fun theSettingTurnedOffTakesItAway() {
        val session = SelectionSession()
        assertTrue(early.id in ids(session.select(request(at(14, 30)), 0L)))
        assertFalse(early.id in ids(session.select(request(at(14, 30), hurry = 0), 1_000L)))
    }

    // ---- The marks of the chart and the list ----

    @Test
    fun theChartAndTheListMarkIt() {
        assertEquals(ChartLevelWord.Hurry(TransferComfort.Risky), chartWordWithHurry(ChartLevelWord.Level(TransferComfort.Normal), TransferComfort.Risky, cancelled = false, missed = false))
        assertEquals(ChartLevelWord.Hurry(TransferComfort.VeryRisky), chartWordWithHurry(null, TransferComfort.VeryRisky, cancelled = false, missed = false))
        // Without a mark, cancelled or missed: the word as before.
        assertEquals(ChartLevelWord.Level(TransferComfort.Normal), chartWordWithHurry(ChartLevelWord.Level(TransferComfort.Normal), null, cancelled = false, missed = false))
        assertEquals(ChartLevelWord.Missed, chartWordWithHurry(ChartLevelWord.Missed, TransferComfort.Risky, cancelled = false, missed = true))
        assertNull(chartWordWithHurry(null, TransferComfort.Risky, cancelled = true, missed = false))
        assertNotEquals(hurryWordRes(TransferComfort.Risky), hurryWordRes(TransferComfort.VeryRisky))
        // The mark stays where the levels are no choice (the words then name none), and with another level standing in.
        val view = JourneyMissView(hurry = mapOf(early.id to TransferComfort.Risky), earlierStarts = mapOf(next.id to later))
        assertEquals(TransferComfort.Risky, view.forLevels(false).hurry[early.id])
        val selection = SelectionSession().select(request(at(14, 30)), 0L).selection
        assertEquals(selection.hurry, selection.forLevel(TransferComfort.Relaxed).hurry)
        assertEquals(selection.hurry, selection.withEarlierStartRoom().hurry)
    }

    @Test
    fun theWatchGetsNoColumnToHurryFor() {
        val shown = SelectionSession().select(request(at(14, 30)), 0L).selection.shown.orEmpty()
        val shared = SharedSelection("a", "b", TransferComfort.Normal, 0L, shown, emptyMap())
        assertEquals(listOf(next.id, later.id), watchShownFrom(shared, 3, at(14, 30)).map { it.id })
    }
}
