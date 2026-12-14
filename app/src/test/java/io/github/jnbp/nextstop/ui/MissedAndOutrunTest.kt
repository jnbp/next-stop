package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.journeyReachable
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r43: at "Sprint" a journey of 15:23 (bus, two changes of 2 minutes, 16:14) showed beside a
 * knapp one of the same bus arriving 16:09, and beside one labelled "Sprint" whose change was
 * missed by the live times ("zu spät"); "+2" offered both at "Knapp". A replica of the search
 * window 15:13 to 15:23 with made-up stops.
 */
class MissedAndOutrunTest {
    private val r = Replica

    private fun names(list: List<Journey>) = list.map { r.name(it) }

    @Test
    fun onlyTheMissedChangeIsUnreachable() {
        assertFalse(journeyReachable(r.missed1606))
        for (journey in r.all - r.missed1606) assertTrue(r.name(journey), journeyReachable(journey))
    }

    @Test
    fun atSprintTheOutrunAndTheMissedOnesGo() {
        val sprint = journeySelection(r.all, TransferComfort.VeryRisky)
        // r44 rule 4: the relaxed 16:26 (as many changes and no less walking) goes beside the knapp 16:09.
        assertEquals(listOf("N16:04", "D16:40", "K16:09"), names(sprint.shown!!))
        // At "Knapp" "+N" offers nothing: Sprint would show nothing more.
        assertEquals(0, journeySelection(r.all, TransferComfort.Risky).nextCount)
    }

    @Test
    fun theDirectOneStaysAtEveryLevel() {
        for (level in TransferComfort.values()) assertTrue(level.name, "D16:40" in names(journeySelection(r.all, level).shown!!))
    }

    @Test
    fun theSettingShowsTheMissedOneButItIsNobodysRival() {
        val shown = names(journeySelection(r.all, TransferComfort.VeryRisky, showMissed = true).shown!!)
        assertTrue("Missed16:06" in shown)
        assertFalse("S16:14" in shown)
        // Without the knapp one the missed one, arriving earlier, would have outrun the sprint one.
        val two = names(journeySelection(listOf(r.missed1606, r.sprint1614), TransferComfort.VeryRisky, showMissed = true).shown!!)
        assertEquals(listOf("Missed16:06", "S16:14"), two)
        assertEquals(listOf("S16:14"), names(journeySelection(listOf(r.missed1606, r.sprint1614), TransferComfort.VeryRisky).shown!!))
    }

    @Test
    fun theOpenOrFollowedOneAlwaysShows() {
        val shown = names(journeySelection(r.all, TransferComfort.VeryRisky, keep = setOf(r.missed1606.id)).shown!!)
        assertTrue("Missed16:06" in shown)
        // r50: also at a level it is tighter than (before, it stayed only where its level showed
        // it, and a selected column vanished from the chart at another level).
        assertTrue("Missed16:06" in names(journeySelection(r.all, TransferComfort.Normal, keep = setOf(r.missed1606.id)).shown!!))
        assertTrue("Missed16:06" !in names(journeySelection(r.all, TransferComfort.Normal).shown!!))
    }

    @Test
    fun theSlowerContinuationsOfOneBusGoByTheRuleItself() {
        // Equal changes, the same bus: the one rule alone leaves the first of them (r43).
        val four = listOf(r.relaxed1626, r.relaxed1627, r.relaxed1634, r.relaxed1636)
        assertEquals(listOf("R16:26"), names(io.github.jnbp.nextstop.data.withoutOutrunTighter(four)))
    }

    @Test
    fun neverAnEmptyChart() {
        val selection = journeySelection(listOf(r.missed1606), TransferComfort.VeryRisky)
        assertEquals(listOf("Missed16:06"), names(selection.shown!!))
        assertTrue(selection.onlyMissed)
        assertFalse(journeySelection(r.all, TransferComfort.VeryRisky).onlyMissed)
        // At a level the missed one is tighter than it shows too, greyed (r43 review: an empty chart without "+N").
        for (level in listOf(TransferComfort.Relaxed, TransferComfort.Normal, TransferComfort.Risky)) {
            val tighter = journeySelection(listOf(r.missed1606), level)
            assertEquals(level.name, listOf("Missed16:06"), names(tighter.shown!!))
            assertTrue(tighter.onlyMissed)
            assertEquals(0, tighter.nextCount)
        }
        // A sprint one that can be done is left: at every looser level it shows (as a tighter
        // extra, with its level word), not the missed one and not an empty chart.
        for (level in listOf(TransferComfort.Relaxed, TransferComfort.Normal, TransferComfort.Risky)) {
            val tighter = journeySelection(listOf(r.missed1606, r.sprint1614), level)
            assertEquals(level.name, listOf("S16:14"), names(tighter.shown!!))
            assertFalse(tighter.onlyMissed)
            assertEquals(TransferComfort.VeryRisky, tighter.tighterShown)
            assertEquals(0, tighter.nextCount)
        }
        // The first tighter level that has one: at "Normal" with a knapp one, the knapp one.
        val normal = journeySelection(listOf(r.missed1606, r.sprint1614, r.knapp1609), TransferComfort.Normal)
        assertEquals(TransferComfort.Risky, normal.tighterShown)
        assertTrue("K16:09" in names(normal.shown!!))
        assertFalse("Missed16:06" in names(normal.shown!!))
        // Where the level shows its own, nothing else.
        assertEquals(null, journeySelection(r.all, TransferComfort.Normal).tighterShown)
    }

    @Test
    fun theSelectionHandsOnWhatItHidForTheHysteresis() {
        val sprint = journeySelection(r.all, TransferComfort.VeryRisky)
        assertTrue(r.sprint1614.id in sprint.outrun)
        assertEquals(sprint.shown, journeySelection(r.all, TransferComfort.VeryRisky, hiddenBefore = sprint.outrun).shown)
    }

    @Test
    fun plusNCountsOnlyWhatTheNextLevelShows() {
        val relaxed = journeySelection(r.all, TransferComfort.Relaxed)
        assertEquals(TransferComfort.Normal, relaxed.nextLevel)
        assertEquals(1, relaxed.nextCount)
        val normal = journeySelection(r.all, TransferComfort.Normal)
        assertEquals(1, normal.nextCount)
        // With the missed ones shown they still count for nothing.
        assertEquals(0, journeySelection(r.all, TransferComfort.Risky, showMissed = true).nextCount)
    }
}

/** The search window 15:13 to 15:23 of r43, every time in minutes after 15:00; made-up stops only. */
private object Replica {
    val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T15:00:00+01:00")
    fun at(minutes: Long, seconds: Long = 0) = start.plusMinutes(minutes).plusSeconds(seconds)
    private fun stop(id: String, lat: Double) = Stop("90000000$id", "Stop $id", lat, 13.0, null)
    private fun ride(line: String, product: String, from: Stop, to: Stop, leaves: Long, arrives: Long, late: Long = 0) = Leg(
        line, product, false, from.name, to.name, at(leaves + late), at(leaves), at(arrives + late), at(arrives),
        null, null, null, false, fromPlace = from, toPlace = to, tripId = "$line-$leaves",
    )
    private fun walk(to: Stop, leavesSeconds: Long, arrives: Long) = Leg(
        null, "walk", true, home.name, to.name, start.plusSeconds(leavesSeconds), start.plusSeconds(leavesSeconds), at(arrives), at(arrives),
        null, null, null, false, fromPlace = home, toPlace = to,
    )
    val home = stop("0", 51.99)
    private val s1 = stop("1", 52.00)
    private val s2 = stop("2", 52.01)
    private val s3 = stop("3", 52.02)
    private val s4 = stop("4", 52.03)
    private val s5 = stop("5", 52.04)
    private val s6 = stop("6", 52.06)
    private val s7 = stop("7", 52.07)
    private val s8 = stop("8", 52.08)
    private val dest = stop("9", 52.05)

    // 15:13: walk, bus X2 at 15:16 to Stop 2 (15:22), then on.
    private fun early(vararg rest: Leg) = Journey(listOf(walk(s1, 13 * 60, 16), ride("X2", "bus", s1, s2, 16, 22)) + rest)
    val normal1604 = early(ride("S1", "suburban", s2, s3, 27, 40), ride("U1", "subway", s3, dest, 50, 64))
    val relaxed1626 = early(ride("S2", "suburban", s2, s4, 35, 50), ride("U2", "subway", s4, dest, 62, 86))
    val relaxed1627 = early(ride("S3", "suburban", s2, s5, 36, 51), ride("U3", "subway", s5, dest, 63, 87))
    val relaxed1634 = early(ride("S5", "suburban", s2, s6, 40, 55), ride("U5", "subway", s6, dest, 70, 94))
    val relaxed1636 = early(ride("S6", "suburban", s2, s7, 42, 57), ride("U6", "subway", s7, dest, 72, 96))

    // 15:23: walk (timed by each search to the second), bus 184-like X1 at 15:23.
    private fun head(walkStartSeconds: Long, busTo: Stop, busArrives: Long) =
        listOf(walk(s1, walkStartSeconds, 23), ride("X1", "bus", s1, busTo, 23, busArrives))
    // 43': a change missed by the live times (the regional train 13 late, the S-Bahn leaves before it is there).
    val missed1606 = Journey(head(20 * 60 + 10, s2, 30) + listOf(ride("RE4", "regional", s2, s3, 52, 56, late = 13), ride("S41", "suburban", s3, s4, 59, 61), ride("U4", "subway", s4, dest, 63, 66)))
    // 46' Knapp, 16:09.
    val knapp1609 = Journey(head(20 * 60 + 20, s2, 30) + listOf(ride("S26", "suburban", s2, s5, 33, 50), ride("U7", "subway", s5, dest, 58, 69)))
    // 51' Sprint, 16:14: the bus further, two changes of 2 minutes; its walk began 25 seconds later.
    val sprint1614 = Journey(head(20 * 60 + 45, s6, 45) + listOf(ride("U6", "subway", s6, s8, 47, 60), ride("U7", "subway", s8, dest, 62, 74)))
    // A direct bus at 15:18 to 16:40.
    val direct1640 = Journey(listOf(walk(s1, 15 * 60, 18), ride("X9", "bus", s1, dest, 18, 100)))

    val all = listOf(normal1604, relaxed1626, relaxed1627, relaxed1634, relaxed1636, direct1640, missed1606, knapp1609, sprint1614)
    val names = mapOf(
        normal1604 to "N16:04", relaxed1626 to "R16:26", relaxed1627 to "R16:27", relaxed1634 to "R16:34", relaxed1636 to "R16:36",
        direct1640 to "D16:40", missed1606 to "Missed16:06", knapp1609 to "K16:09", sprint1614 to "S16:14",
    )
    fun name(j: Journey) = names.entries.firstOrNull { it.key.id == j.id }?.value ?: "?"
}
