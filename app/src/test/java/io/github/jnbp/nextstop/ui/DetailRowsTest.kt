package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The plan of the connection detail in the Live-Fahrt look (#129). Example journey (made up):
 * walk 4 min, S-Bahn, walk 6 min, bus, walk 3 min.
 */
class DetailRowsTest {
    private val walking = listOf(true, false, true, false, true)
    private val minutes = listOf(4L, 20L, 6L, 12L, 3L)

    @Test
    fun storedStyleFallsBackToTheTimeline() {
        assertEquals(DetailStyle.Timeline, DetailStyle.fromStored(null))
        assertEquals(DetailStyle.Timeline, DetailStyle.fromStored("Unknown"))
        assertEquals(DetailStyle.Classic, DetailStyle.fromStored("Classic"))
    }

    @Test
    fun foldedRideShowsItsEndsAndTheMiddleInOneRow() {
        assertEquals(
            listOf(DetailStopRow.Stop(0), DetailStopRow.Folded(1, 6), DetailStopRow.Stop(7)),
            detailStopRows(8, known = true, expanded = false, failed = false),
        )
        assertEquals((0..7).map { DetailStopRow.Stop(it) }, detailStopRows(8, known = true, expanded = true, failed = false))
    }

    @Test
    fun oneStopBetweenIsShownNotFolded() {
        assertEquals((0..2).map { DetailStopRow.Stop(it) }, detailStopRows(3, known = true, expanded = false, failed = false))
    }

    @Test
    fun unknownStopsShowLoadingOrFailedOnlyWhenUnfolded() {
        val ends = listOf(DetailStopRow.Stop(0), DetailStopRow.Stop(1))
        assertEquals(ends, detailStopRows(2, known = false, expanded = false, failed = false))
        assertEquals(
            listOf(DetailStopRow.Stop(0), DetailStopRow.Note(StopsNote.Loading), DetailStopRow.Stop(1)),
            detailStopRows(2, known = false, expanded = true, failed = false),
        )
        assertEquals(StopsNote.Failed, (detailStopRows(2, known = false, expanded = true, failed = true)[1] as DetailStopRow.Note).kind)
        assertEquals(StopsNote.None, (detailStopRows(2, known = true, expanded = true, failed = false)[1] as DetailStopRow.Note).kind)
    }

    @Test
    fun everyElementOfTheJourneyHasItsItemInOrder() {
        // r45fb: six stops, four between them fold (one to three are listed).
        val items = detailItems(walking, minutes, stayAfter = null) { detailStopRows(6, known = true, expanded = false, failed = false) }
        val keys = items.map { it.key }
        assertEquals(
            listOf(
                "top", "walk0",
                "pre1", "head1", "info1", "stop1:s0", "stop1:mid", "stop1:end", "foot1",
                "change2",
                "pre3", "head3", "info3", "stop3:s0", "stop3:mid", "stop3:end", "foot3",
                "walk4", "end",
            ),
            keys,
        )
        // Keys are unique, as the lazy list needs.
        assertEquals(keys.size, keys.toSet().size)
        val change = items.filterIsInstance<DetailItem.Change>().single()
        assertEquals(2, change.walkIndex)
        assertEquals(2, change.keepLegs)
    }

    @Test
    fun stopRowsKnowTheEndsOfTheirRail() {
        val stops = detailItems(walking, minutes, stayAfter = null) { detailStopRows(4, known = true, expanded = false, failed = false) }
            .filterIsInstance<DetailItem.RideStop>().filter { it.legIndex == 1 }
        assertTrue(stops.first().first)
        assertFalse(stops.first().last)
        assertTrue(stops.last().last)
        assertFalse(stops[1].first || stops[1].last)
    }

    @Test
    fun twoRidesInARowGetTheirChangeWithoutAWalk() {
        val items = detailItems(listOf(false, false), listOf(10L, 10L), stayAfter = null) { listOf(DetailStopRow.Stop(0), DetailStopRow.Stop(1)) }
        val change = items.filterIsInstance<DetailItem.Change>().single()
        assertEquals(0, change.arrivingIndex)
        assertEquals(1, change.nextIndex)
        assertEquals(null, change.walkIndex)
    }

    @Test
    fun aStayBetweenTwoRidesTakesThePlaceOfTheirChange() {
        val items = detailItems(walking, minutes, stayAfter = 3) { listOf(DetailStopRow.Stop(0), DetailStopRow.Stop(1)) }
        assertTrue(items.none { it is DetailItem.Change })
        val keys = items.map { it.key }
        assertEquals(keys.indexOf("foot1") + 1, keys.indexOf("stay"))
        // The walk of the change stays, after the stay.
        assertEquals(keys.indexOf("stay") + 1, keys.indexOf("walk2"))
        assertTrue(keys.indexOf("walk2") < keys.indexOf("head3"))
    }

    @Test
    fun aStayBeforeTheLastWalkStandsBeforeIt() {
        val items = detailItems(walking, minutes, stayAfter = 4) { listOf(DetailStopRow.Stop(0), DetailStopRow.Stop(1)) }
        val keys = items.map { it.key }
        assertEquals(keys.indexOf("walk4") - 1, keys.indexOf("stay"))
        assertEquals(1, keys.count { it == "stay" })
    }

    @Test
    fun aWalkOnlyJourneyHasNoRides() {
        val items = detailItems(listOf(true), listOf(12L), stayAfter = null) { emptyList() }
        assertEquals(listOf("top", "walk0", "end"), items.map { it.key })
    }

    // #186: only the stops where the traveller gets on or off show a ⋮; the stops between open
    // their menu from the row itself, on a tap or a long press (never a long press alone).
    @Test
    fun onlyTheEndsShowTheDots() {
        assertEquals(StopMenuOpening.Dots, stopMenuOpening(0, 5))
        assertEquals(StopMenuOpening.Dots, stopMenuOpening(5, 5))
        for (index in 1..4) assertEquals(StopMenuOpening.Row, stopMenuOpening(index, 5))
        // A ride of two stops: both ends.
        assertEquals(StopMenuOpening.Dots, stopMenuOpening(1, 1))
    }

    @Test
    fun upToThreeStopsBetweenAreListedFourAndMoreFold() {
        // r45fb: as in the Live-Fahrt.
        assertEquals((0..4).map { DetailStopRow.Stop(it) }, detailStopRows(5, known = true, expanded = false, failed = false))
        assertEquals(
            listOf(DetailStopRow.Stop(0), DetailStopRow.Folded(1, 4), DetailStopRow.Stop(5)),
            detailStopRows(6, known = true, expanded = false, failed = false),
        )
    }

    @Test
    fun ridesWithoutTheirStopsAreFoundByTheirRides() {
        val t = java.time.OffsetDateTime.parse("2026-11-23T19:13:00+01:00")
        fun ride(stops: Int, cancelled: Boolean = false) = io.github.jnbp.nextstop.data.Leg(
            line = "U9", product = "subway", walking = false, from = "A", to = "B",
            departure = t, plannedDeparture = t, arrival = t.plusMinutes(9), plannedArrival = t.plusMinutes(9),
            departurePlatform = null, arrivalPlatform = null, direction = "C", cancelled = cancelled,
            tripId = "run-1",
            stopovers = (0 until stops).map { io.github.jnbp.nextstop.data.Stopover("S$it", t, t) },
        )
        assertTrue(rideStopsMissing(listOf(ride(0))))
        assertFalse(rideStopsMissing(listOf(ride(7))))
        assertFalse(rideStopsMissing(listOf(ride(0, cancelled = true))))
        // The same rides loaded again (other objects, other times live) are the same key.
        assertEquals(rideStopsKey(listOf(ride(0))), rideStopsKey(listOf(ride(7))))
    }

    // r64: the detail asks on every opening, not once in the life of the app.
    @Test
    fun stopsAreAskedForOnEveryOpeningButNotWhileARequestRuns() {
        val now = 1_000_000L
        assertTrue(stopsFetchDue(null, now))
        assertFalse(stopsFetchDue(StopsFetch(StopsFetchState.Pending, now - 5_000), now))
        // A request that hangs is asked again.
        assertTrue(stopsFetchDue(StopsFetch(StopsFetchState.Pending, now - 31_000), now))
        // The stops came and were lost with a new search: asked again at once.
        assertTrue(stopsFetchDue(StopsFetch(StopsFetchState.Answered, now - 1_000, complete = true), now))
        // A provider that sent none for a ride, or failed, is asked again after a minute.
        assertFalse(stopsFetchDue(StopsFetch(StopsFetchState.Answered, now - 1_000, complete = false), now))
        assertFalse(stopsFetchDue(StopsFetch(StopsFetchState.Failed, now - 1_000), now))
        assertTrue(stopsFetchDue(StopsFetch(StopsFetchState.Failed, now - 61_000), now))
    }

    // r64: a ride whose stops are not known yet says so between its ends at once, not only once unfolded.
    @Test
    fun aFoldedRideWithoutItsStopsShowsTheLoadingRowAtOnce() {
        val note = unknownStopsNote(spans = true, fetch = null, failed = false)
        assertEquals(StopsNote.Loading, note)
        assertEquals(
            listOf(DetailStopRow.Stop(0), DetailStopRow.Note(StopsNote.Loading), DetailStopRow.Stop(1)),
            detailStopRows(2, known = false, expanded = false, failed = false, unknown = note),
        )
        // The loading row and the folded count are one item: the one turns into the other in place.
        val loading = detailItems(listOf(false), listOf(13L), stayAfter = null) { detailStopRows(2, known = false, expanded = false, failed = false, unknown = note) }
        val known = detailItems(listOf(false), listOf(13L), stayAfter = null) { detailStopRows(7, known = true, expanded = false, failed = false) }
        assertEquals(loading.map { it.key }, known.map { it.key })
        assertEquals(listOf("top", "pre0", "head0", "info0", "stop0:s0", "stop0:mid", "stop0:end", "foot0", "end"), known.map { it.key })
    }

    @Test
    fun theRowBetweenFollowsTheRequest() {
        val now = 1_000L
        assertEquals(StopsNote.Loading, unknownStopsNote(true, StopsFetch(StopsFetchState.Pending, now), failed = false))
        assertEquals(StopsNote.Failed, unknownStopsNote(true, StopsFetch(StopsFetchState.Failed, now), failed = true))
        // Answered without the stops of this ride: not available, no row that waits for ever.
        assertEquals(StopsNote.Failed, unknownStopsNote(true, StopsFetch(StopsFetchState.Answered, now, complete = false), failed = false))
        // Answered with all of them once, now missing again (a new search): asked again, so loading.
        assertEquals(StopsNote.Loading, unknownStopsNote(true, StopsFetch(StopsFetchState.Answered, now, complete = true), failed = false))
        // A ride that likely has no stops between, or a preview that asks nothing: no row.
        assertEquals(null, unknownStopsNote(false, null, failed = false))
        assertEquals(null, unknownStopsNote(true, null, failed = true))
    }

    @Test
    fun aRideOfAFewMinutesLikelyHasStopsBetween() {
        val t = java.time.OffsetDateTime.parse("2026-11-23T09:18:00+01:00")
        fun ride(minutes: Long, walking: Boolean = false, cancelled: Boolean = false) = io.github.jnbp.nextstop.data.Leg(
            line = if (walking) null else "S1", product = "suburban", walking = walking, from = "A", to = "B",
            departure = t, plannedDeparture = t, arrival = t.plusMinutes(minutes), plannedArrival = t.plusMinutes(minutes),
            departurePlatform = null, arrivalPlatform = null, direction = "C", cancelled = cancelled,
        )
        assertTrue(rideMayHaveStopsBetween(ride(13)))
        assertTrue(rideMayHaveStopsBetween(ride(3)))
        assertFalse(rideMayHaveStopsBetween(ride(2)))
        assertFalse(rideMayHaveStopsBetween(ride(13, walking = true)))
        assertFalse(rideMayHaveStopsBetween(ride(13, cancelled = true)))
    }

    // r64: a refresh without stops that left before the stops arrived keeps them.
    @Test
    fun aLateRefreshWithoutStopsKeepsThoseLoadedMeanwhile() {
        val t = java.time.OffsetDateTime.parse("2026-11-23T09:18:00+01:00")
        fun journey(stops: Int) = io.github.jnbp.nextstop.data.Journey(
            legs = listOf(
                io.github.jnbp.nextstop.data.Leg(
                    line = "S1", product = "suburban", walking = false, from = "A", to = "B",
                    departure = t, plannedDeparture = t, arrival = t.plusMinutes(13), plannedArrival = t.plusMinutes(13),
                    departurePlatform = null, arrivalPlatform = null, direction = "C", cancelled = false,
                    stopovers = (0 until stops).map { io.github.jnbp.nextstop.data.Stopover("S$it", t, t) },
                ),
            ),
        )
        val fresh = journey(0).legs[0]
        assertEquals(7, keptStopovers(current = journey(7), old = journey(0), index = 0, fresh = fresh).size)
        assertEquals(7, keptStopovers(current = journey(0), old = journey(7), index = 0, fresh = fresh).size)
        assertEquals(0, keptStopovers(current = journey(0), old = journey(0), index = 0, fresh = fresh).size)
        // rv64: a new platform is the same ride; a replacement, or another run after a new routing, is not.
        assertEquals(7, keptStopovers(journey(7), journey(0), 0, fresh.copy(departurePlatform = "4")).size)
        assertEquals(0, keptStopovers(journey(7), journey(7), 0, fresh.copy(line = "Bus S1")).size)
        assertEquals(0, keptStopovers(journey(7), journey(7), 0, fresh.copy(plannedDeparture = t.plusMinutes(10))).size)
        assertEquals(0, keptStopovers(journey(7), journey(7), 0, fresh.copy(to = "D")).size)
    }

    /**
     * rv135 (walkthrough 11.12., "journey page: hide a notice"): the row of the notices heads the
     * lazy body and is never of zero height. Empty and of zero height, the lazy list (no padding
     * above) took it for scrolled out of view and stopped composing it, so a notice that came later
     * never showed.
     */
    @Test
    fun noticeRowHeadsTheBodyAndIsNeverOfZeroHeight() {
        assertEquals(DetailItem.Top, detailItems(walking, minutes, null) { detailStopRows(2, known = false, expanded = false, failed = false) }.first())
        assertTrue(DETAIL_TOP_MIN_HEIGHT.value > 0f)
    }
}
