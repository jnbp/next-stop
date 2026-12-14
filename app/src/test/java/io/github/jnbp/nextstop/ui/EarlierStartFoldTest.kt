package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.HideRule
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.earlierStartCatch
import io.github.jnbp.nextstop.data.earlierStartWaitsLong
import io.github.jnbp.nextstop.data.isEarlierRunTwin
import io.github.jnbp.nextstop.data.journeyComfort
import io.github.jnbp.nextstop.data.watchSelection
import java.time.OffsetDateTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r59: the twin of an earlier start (docs/journey-selection.md 3.9). Made-up stops and lines,
 * modelled on the chart of the report: an underground line every four minutes to a tram, the
 * earlier run with nine minutes to change (relaxed), the later one with five (Normal), both on
 * the same tram to the same arrival. Times in minutes after 14:00.
 */
class EarlierStartFoldTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-05T14:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String, lat: Double) = Stop("90000013$id", "Halt $id", lat, 13.0, null)
    private val door = stop("0", 52.00)
    private val first = stop("1", 52.002)
    private val change = stop("2", 52.03)
    private val otherChange = stop("3", 52.05)
    private val last = stop("4", 52.08)
    private val dest = stop("5", 52.082)

    private fun ride(line: String, product: String, from: Stop, to: Stop, leaves: Long, arrives: Long, late: Long = 0, trip: String = "$line-$leaves") = Leg(
        line, product, false, from.name, to.name, at(leaves + late), at(leaves), at(arrives + late), at(arrives),
        null, null, null, false, fromPlace = from, toPlace = to, tripId = trip, realtime = true,
    )
    private fun walk(from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        null, "walk", true, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false, fromPlace = from, toPlace = to,
    )

    /** Two minutes on foot, the underground at [u] (16' to the change), the tram at [tram] (20'), two minutes on foot. */
    private fun way(u: Long, tram: Long = 55, line: String = "UA", late: Long = 0, at: Stop = change) = Journey(
        listOf(walk(door, first, u - 2, u), ride(line, "subway", first, at, u, u + 16, late = late), ride("MA", "tram", at, last, tram, tram + 20), walk(last, dest, tram + 20, tram + 22)),
    )
    private val relaxed = way(30)
    private val normal = way(34)
    private fun ids(list: List<Journey>?) = list.orEmpty().map { it.id }.toSet()
    private fun select(list: List<Journey>, level: TransferComfort = TransferComfort.Normal, fold: Boolean = true, keep: Set<String> = emptySet(), now: Long = 20) =
        journeySelection(list, level, keep = keep, now = at(now), foldSameWays = fold)

    @Test
    fun theFixturesAreTheChartOfTheReport() {
        assertEquals(TransferComfort.Relaxed, journeyComfort(relaxed))
        assertEquals(TransferComfort.Normal, journeyComfort(normal))
        assertEquals(relaxed.arrival, normal.arrival)
        assertTrue(isEarlierRunTwin(relaxed, normal))
        assertFalse(isEarlierRunTwin(normal, relaxed))
    }

    @Test
    fun atNormalTheEarlierStartIsFoldedIntoTheLaterOneWhichNamesIt() {
        val sel = select(listOf(relaxed, normal))
        assertEquals(setOf(normal.id), ids(sel.shown))
        assertEquals(HideRule.EarlierStart, sel.hideRules[relaxed.id])
        assertEquals(normal.id, sel.hiders[relaxed.id])
        assertEquals(relaxed.id, sel.earlierStarts[normal.id]?.id)
        val view = sel.missView
        assertEquals(relaxed.departure, view.earlierStart(normal.id)?.departure)
        assertEquals(2, view.hintLines)
        // The level anchor of a chart that stood at the earlier start: its column.
        assertEquals(normal.id, levelAnchor(relaxed, sel.shown.orEmpty(), sel.hiders)?.id)
    }

    @Test
    fun onlyAtNormal() {
        for (level in listOf(TransferComfort.Risky, TransferComfort.VeryRisky)) {
            val sel = select(listOf(relaxed, normal), level)
            assertEquals(level.name, setOf(relaxed.id, normal.id), ids(sel.shown))
            assertTrue(sel.earlierStarts.isEmpty())
            assertEquals(0, sel.missView.hintLines)
        }
        // At "Entspannt" the later one is tighter than the level: the earlier start is the column.
        val sel = select(listOf(relaxed, normal), TransferComfort.Relaxed)
        assertEquals(setOf(relaxed.id), ids(sel.shown))
        assertTrue(sel.earlierStarts.isEmpty())
    }

    @Test
    fun aStartThatHasLeftStaysFoldedButIsNamedByNoHint() {
        // rv59: the earlier start set off (its walk began at 14:28) while the later one is still
        // to leave. It stays folded (no column that can no longer be taken pops up when it
        // leaves), and the later column names nothing: "entspannt ab 14:28" would be over.
        val sel = select(listOf(relaxed, normal), now = 29)
        assertEquals(setOf(normal.id), ids(sel.shown))
        assertEquals(HideRule.EarlierStart, sel.hideRules[relaxed.id])
        assertTrue(sel.earlierStarts.isEmpty())
        assertNull(sel.missView.earlierStart(normal.id))
    }

    @Test
    fun notWithTheSettingOff() {
        val sel = select(listOf(relaxed, normal), fold = false)
        assertEquals(setOf(relaxed.id, normal.id), ids(sel.shown))
        assertTrue(sel.earlierStarts.isEmpty())
    }

    @Test
    fun onlyTheExactCase() {
        // Another line to the same tram: another way, both stay.
        val otherLine = way(30, line = "UB")
        assertFalse(isEarlierRunTwin(otherLine, normal))
        assertEquals(setOf(otherLine.id, normal.id), ids(select(listOf(otherLine, normal)).shown))
        // The same line to another stop to change at.
        assertFalse(isEarlierRunTwin(way(30, at = otherChange), normal))
        // Another tram (another arrival).
        val earlierTram = way(30, tram = 51)
        assertFalse(isEarlierRunTwin(earlierTram, normal))
        assertTrue(select(listOf(earlierTram, normal)).earlierStarts.isEmpty())
        // A ride more before the same two.
        val bus = Journey(listOf(ride("B1", "bus", door, first, 20, 26)) + relaxed.legs.drop(1))
        assertFalse(isEarlierRunTwin(bus, normal))
        // A direct ride has no earlier start to fold.
        val direct = Journey(listOf(ride("MA", "tram", first, last, 30, 75)))
        assertFalse(isEarlierRunTwin(direct, direct))
    }

    @Test
    fun theOpenOrPickedEarlierStartStaysAColumn() {
        val sel = select(listOf(relaxed, normal), keep = setOf(relaxed.id))
        assertEquals(setOf(relaxed.id, normal.id), ids(sel.shown))
        assertNull(sel.missView.earlierStart(normal.id))
    }

    @Test
    fun ofTwoEarlierStartsTheLaterOneIsNamed() {
        val earliest = way(26)
        val sel = select(listOf(earliest, relaxed, normal))
        assertEquals(setOf(normal.id), ids(sel.shown))
        assertEquals(relaxed.id, sel.earlierStarts[normal.id]?.id)
    }

    @Test
    fun theNextLevelDoesNotCountTheFoldedStartAsNew() {
        // A journey with three minutes to change (Knapp) half an hour on: what Knapp adds.
        val knapp = way(66, tram = 85)
        assertEquals(TransferComfort.Risky, journeyComfort(knapp))
        val sel = select(listOf(relaxed, normal, knapp))
        assertEquals(setOf(normal.id), ids(sel.shown))
        assertEquals(TransferComfort.Risky, sel.nextLevel)
        // Knapp shows the earlier start as a column again, but adds only the one journey.
        assertEquals(setOf(relaxed.id, normal.id, knapp.id), ids(select(listOf(relaxed, normal, knapp), TransferComfort.Risky).shown))
        assertEquals(1, sel.nextCount)
        // From "Entspannt" Normal adds its column (and folds the one shown into it).
        assertEquals(1, select(listOf(relaxed, normal), TransferComfort.Relaxed).nextCount)
    }

    @Test
    fun theHoleGuardShowsTheEarlierStartWhereItsColumnWouldLeaveAGap() {
        // A direct tram at 14:00 and nothing until the pair: 14:02 to 14:32 without the earlier start, 26 to 14:28 with it.
        val direct = Journey(listOf(walk(door, first, 2, 4), ride("MB", "tram", first, last, 4, 60), walk(last, dest, 60, 62)))
        val far = way(54, tram = 75)
        val farRelaxed = way(50, tram = 75)
        val sel = select(listOf(direct, farRelaxed, far), now = 0)
        // 14:02 to 14:52 is a hole; the start of 14:48 is the only journey hidden inside it.
        assertEquals(setOf(direct.id, farRelaxed.id, far.id), ids(sel.shown))
        assertTrue(farRelaxed.id in sel.filled)
        // A column of its own is no hint.
        assertTrue(sel.earlierStarts.isEmpty())
    }

    @Test
    fun liveTimesNeitherMakeColumnsJumpNorTheChartChangeItsHeight() {
        val session = SelectionSession()
        fun at(millis: Long, list: List<Journey>) =
            session.select(SelectionRequest(list, TransferComfort.Normal, now = at(20 + millis / 60_000L)), millis).selection
        val one = at(0L, listOf(relaxed, normal))
        assertEquals(setOf(normal.id), ids(one.shown))
        assertEquals(2, one.missView.hintLines)
        // The earlier run two minutes late: seven minutes to change, "Normal" as the later one. Nothing to name, the room stays.
        val lateEarlier = way(30, late = 2)
        assertEquals(TransferComfort.Normal, journeyComfort(lateEarlier))
        val two = at(30_000L, listOf(lateEarlier, normal))
        assertEquals(1, two.shown.orEmpty().size)
        assertTrue(two.earlierStarts.isEmpty())
        assertEquals(2, two.missView.hintLines)
        // On time again: named again, the same single column all along.
        val three = at(60_000L, listOf(way(30), normal))
        assertEquals(1, three.shown.orEmpty().size)
        assertEquals(1, three.earlierStarts.size)
        // The later run two minutes late: three minutes to change, Knapp. Its column stays (held, with
        // its new word); the earlier start comes beside it only after it has been due for 20 s.
        val lateLater = way(34, late = 2)
        assertEquals(TransferComfort.Risky, journeyComfort(lateLater))
        val four = at(90_000L, listOf(way(30), lateLater))
        assertEquals(1, four.shown.orEmpty().size)
        assertEquals(2, four.missView.hintLines)
        val five = at(111_000L, listOf(way(30), lateLater))
        assertEquals(2, five.shown.orEmpty().size)
        // Another level starts afresh: no room kept at Knapp.
        val knapp = session.select(SelectionRequest(listOf(way(30), way(34)), TransferComfort.Risky, now = at(22)), 120_000L).selection
        assertEquals(0, knapp.missView.hintLines)
        assertEquals(2, knapp.shown.orEmpty().size)
    }

    @Test
    fun theWatchFoldsAsThePhone() {
        val normalLevel = watchSelection(listOf(relaxed, normal), TransferComfort.Normal, 6, at(20))
        assertEquals(setOf(normal.id), ids(normalLevel.shown))
        assertEquals(relaxed.id, normalLevel.earlierStarts[normal.id]?.id)
        // rv59: the phone's setting "Gleiche Wege zusammenfassen" off: no fold for the watch either.
        val off = watchSelection(listOf(relaxed, normal), TransferComfort.Normal, 6, at(20), foldSameWays = false)
        assertEquals(setOf(relaxed.id, normal.id), ids(off.shown))
        assertTrue(off.earlierStarts.isEmpty())
        val knapp = watchSelection(listOf(relaxed, normal), TransferComfort.Risky, 6, at(20))
        assertEquals(2, knapp.shown.size)
        assertTrue(knapp.earlierStarts.isEmpty())
    }

    @Test
    fun theCaptureNamesTheFoldAndReplaysIt() {
        val args = SelectionCaptureArgs(TransferComfort.Normal, now = at(20))
        val text = selectionCaptureJson(listOf(relaxed, normal), args, "Start", "Ziel")
        val journeys = JSONObject(text).getJSONArray("journeys")
        val byId = (0 until journeys.length()).map { journeys.getJSONObject(it) }.associateBy { it.getString("id") }
        assertEquals("pass:EarlierStart:" + normal.id, byId.getValue(relaxed.id).getString("decision"))
        assertEquals(relaxed.id, byId.getValue(normal.id).getString("earlierStart"))
        val replay = selectionCaptureReplay(text)!!
        assertEquals(1, replay.first.shown.orEmpty().size)
        assertEquals(1, replay.first.earlierStarts.size)
        assertTrue(replay.second.values.any { it.startsWith("pass:EarlierStart:") })
    }

    @Test
    fun aLongWaitAtTheChangeIsNoRelaxedStart() {
        // rv59 (review finding 4): the underground 18 minutes earlier waits 23 minutes for the
        // tram, a long wait (sand); that is no "entspannt ab", so it stays a column of its own.
        val waiting = way(16)
        assertTrue(isEarlierRunTwin(waiting, normal))
        assertTrue(earlierStartWaitsLong(waiting))
        assertFalse(earlierStartWaitsLong(relaxed))
        assertFalse(earlierStartWaitsLong(normal))
        val sel = select(listOf(waiting, normal), now = 10)
        assertEquals(setOf(waiting.id, normal.id), ids(sel.shown))
        assertNull(sel.hideRules[waiting.id])
        assertNull(sel.earlierStarts[normal.id])
        // With a relaxed start that does not wait long beside it, that one is folded as before.
        val both = select(listOf(waiting, relaxed, normal), now = 10)
        assertEquals(relaxed.id, both.earlierStarts[normal.id]?.id)
        assertNull(both.hideRules[waiting.id])
    }

    @Test
    fun hintAndLinkNameTheRideToCatch() {
        // rv59 (review finding 3): chart, list, details and watch name the same clock time, the
        // departure of the first ride (14:30), not the start of the walk before it (14:28).
        assertEquals(at(30), earlierStartCatch(relaxed))
        assertEquals(at(28), relaxed.departure)
        val direct = Journey(listOf(Leg(null, "walk", true, "a", "b", at(5), at(5), at(9), at(9), null, null, null, false)))
        assertEquals(at(5), earlierStartCatch(direct))
    }
}
