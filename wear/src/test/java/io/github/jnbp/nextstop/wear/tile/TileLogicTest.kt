package io.github.jnbp.nextstop.wear.tile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure parts of the tiles: when to leave for an appointment, freshness, ring, timeline entries, headline, band. */
class TileLogicTest {
    private val minute = 60_000L
    private val begin = 1_000 * minute

    @Test
    fun theLastJourneyInTimeIsExactWhenALaterOneIsTooLate() {
        // Leave at -60, -40, -20 minutes; arrive at -30, -10, +10.
        val leave = appointmentLeave(
            listOf(begin - 60 * minute, begin - 40 * minute, begin - 20 * minute),
            listOf(begin - 30 * minute, begin - 10 * minute, begin + 10 * minute),
            begin,
        )
        assertEquals(AppointmentLeave(1, begin - 40 * minute, LeaveKind.Exact), leave)
    }

    @Test
    fun allJourneysEarlyGiveAnEstimateFromTheFastest() {
        // Both arrive early: the fastest takes 20 minutes, so leave 25 minutes before the start.
        val leave = appointmentLeave(
            listOf(begin - 100 * minute, begin - 90 * minute),
            listOf(begin - 70 * minute, begin - 70 * minute),
            begin,
        )
        assertEquals(AppointmentLeave(1, begin - 25 * minute, LeaveKind.Estimate), leave)
    }

    @Test
    fun theEstimateIsNeverBeforeTheLatestJourneyFound() {
        val leave = appointmentLeave(listOf(begin - 30 * minute), listOf(begin - 2 * minute), begin)
        assertEquals(AppointmentLeave(0, begin - 30 * minute, LeaveKind.Estimate), leave)
    }

    @Test
    fun noneInTimeTakesTheFirstAsLate() {
        val leave = appointmentLeave(listOf(begin - 5 * minute, begin - 10 * minute), listOf(begin + 20 * minute, begin + 15 * minute), begin)
        assertEquals(AppointmentLeave(1, begin - 10 * minute, LeaveKind.Late), leave)
        assertNull(appointmentLeave(emptyList(), emptyList(), begin))
    }

    @Test
    fun tilesRefreshOftenOnlyCloseToTheStepOfATrip() {
        assertEquals(30_000L, tripFreshness(2 * minute))
        assertEquals(60_000L, tripFreshness(10 * minute))
        assertTrue(TILE_IDLE_FRESHNESS_MILLIS >= 5 * minute)
    }

    @Test
    fun theRingShrinksToTheStep() {
        assertEquals(1f, ringFraction(20 * minute), 0.001f)
        assertEquals(0.5f, ringFraction(5 * minute), 0.001f)
        assertEquals(0f, ringFraction(-minute), 0.001f)
    }

    @Test
    fun entriesStartWhereACountdownShowsAnotherMinute() {
        val now = 500 * minute
        val starts = entryStarts(now, now + 5 * minute, listOf(now + 3 * minute + 30_000L))
        assertEquals(now, starts.first())
        assertTrue(starts.size in 3..6)
        assertEquals(starts.sorted(), starts)
        assertTrue(starts.all { it >= now && it < now + 5 * minute })
        assertEquals(listOf(now), entryStarts(now, now, listOf(now + minute)))
        assertTrue(entryStarts(now, now + 60 * minute, List(20) { now + it * 7_000L }).size <= TILE_ENTRIES_MAX)
    }

    @Test
    fun theHeadlineFollowsTheStep() {
        assertEquals(TripHeadline.Change, tripHeadline(arrived = false, getOff = false, walk = false, cycle = false, change = true))
        assertEquals(TripHeadline.Board, tripHeadline(arrived = false, getOff = false, walk = false, cycle = false, change = false))
        assertEquals(TripHeadline.GetOff, tripHeadline(arrived = false, getOff = true, walk = false, cycle = false, change = true))
        assertEquals(TripHeadline.Arrived, tripHeadline(arrived = true, getOff = true, walk = false, cycle = false, change = false))
        assertEquals(TripHeadline.Cycle, tripHeadline(arrived = false, getOff = false, walk = true, cycle = true, change = false))
    }

    @Test
    fun aLongBandEndsInAnEllipsis() {
        assertEquals(listOf("U8", "S5"), bandLines(listOf("U8", "S5")))
        assertEquals(listOf("U8", "S5", "M4", "…"), bandLines(listOf("U8", "S5", "M4", "100", "200")))
    }

    @Test
    fun theComplicationShowsOnlyAWayATileSearchedMomentsAgo() {
        val kept = begin
        assertTrue(keptWayUsable(kept, kept))
        assertTrue(keptWayUsable(kept, kept + KEPT_WAY_MAX_AGE_MILLIS))
        assertEquals(false, keptWayUsable(kept, kept + KEPT_WAY_MAX_AGE_MILLIS + 1))
        // A clock set back is never a fresh search.
        assertEquals(false, keptWayUsable(kept, kept - minute))
    }

    @Test
    fun aTileTitleTakesTheFirstWordingThatFits() {
        // r37wear: the full name where it fits, else the short one, never cut where a shorter one fits.
        assertEquals("Karlshorst", tileTitle(listOf("Karlshorst", "Karlshorst")))
        assertEquals("An Berlin Hbf", tileTitle(listOf("An S+U Berlin Hauptbahnhof", "An Berlin Hbf")))
        // Nothing fits: the shortest, which the tile ends in an ellipsis.
        assertEquals("An Lange Strasse Nord Ost", tileTitle(listOf("An Lange Strasse Nord Ost West", "An Lange Strasse Nord Ost")))
        assertEquals("", tileTitle(emptyList()))
        // The wording of the automatic tile for a habit fits on its own.
        assertTrue("Wie meistens".length <= TILE_TITLE_MAX_CHARS)
    }

    @Test
    fun moreOfTheNearbyTileAlwaysOpensTheStartPage() {
        // r48tile: with a stop and without one (no position yet).
        assertEquals(BoardTap.StartPage, boardEdgeTap(toStartPage = true, hasStop = true))
        assertEquals(BoardTap.StartPage, boardEdgeTap(toStartPage = true, hasStop = false))
    }

    @Test
    fun moreOfTheOtherBoardTilesAndAllRowsKeepTheirTarget() {
        assertEquals(BoardTap.Board, boardEdgeTap(toStartPage = false, hasStop = true))
        assertEquals(BoardTap.NearbyList, boardEdgeTap(toStartPage = false, hasStop = false))
        // "Erneut" after a failed load is not "Mehr": it stays on the board, on the nearby tile too.
        assertEquals(BoardTap.Board, boardEdgeTap(toStartPage = true, hasStop = true, retry = true))
        // The rows never follow the edge button to the start page.
        assertEquals(BoardTap.Board, boardRowsTap(hasStop = true))
        assertEquals(BoardTap.NearbyList, boardRowsTap(hasStop = false))
    }
}
