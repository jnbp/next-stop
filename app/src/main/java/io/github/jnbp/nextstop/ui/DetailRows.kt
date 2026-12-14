package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stopover
import io.github.jnbp.nextstop.data.StopRowSpec
import io.github.jnbp.nextstop.ui.companion.JourneyRidePhase
import io.github.jnbp.nextstop.ui.companion.JourneyRow
import io.github.jnbp.nextstop.ui.companion.journeyRows
import io.github.jnbp.nextstop.ui.companion.journeyStopRows

/*
 * The plan of the connection detail in the look of the Live-Fahrt (#129), free of Compose and
 * of the data of the trip, so it can be tested: which items the lazy list holds in which order.
 * Every ride is split into items of its own (the head that stays pinned while its stops scroll,
 * its hints, one item per stop row, its foot), so a long ride is never composed at once.
 */

/** How the body of the connection detail looks (#129): the Live-Fahrt timeline (default) or the classic one. */
enum class DetailStyle {
    Timeline,
    Classic,
    ;

    companion object {
        /** The stored [name], the timeline for anything unknown. */
        fun fromStored(name: String?): DetailStyle = entries.firstOrNull { it.name == name } ?: Timeline
    }
}

/** One row of the stops of a ride in the detail: a stop, folded stops, or a note in place of them. */
sealed class DetailStopRow {
    abstract val key: String

    /** The stop at [index] of the ride's stops. */
    data class Stop(val index: Int) : DetailStopRow() {
        override val key: String get() = "s$index"
    }

    /**
     * The stops [from] to [to] folded into one row ("3 weitere Halte"). r64: the same key as a
     * [Note], so "Zwischenhalte werden geladen …" turns into "5 Zwischenhalte" in place.
     */
    data class Folded(val from: Int, val to: Int) : DetailStopRow() {
        val count: Int get() = to - from + 1
        override val key: String get() = MIDDLE_KEY
    }

    /** In place of the stops between the ends: loading, failed, or none there. */
    data class Note(val kind: StopsNote) : DetailStopRow() {
        override val key: String get() = MIDDLE_KEY
    }
}

/** What stands between the two ends of an unfolded ride whose stops are not shown. */
enum class StopsNote { Loading, Failed, None }

// r64: the key of the one row between the ends of a folded ride (folded stops or a note).
private const val MIDDLE_KEY = "mid"

/**
 * The stop rows of a ride with [count] stops in the detail: folded, the first and the last
 * stop with the middle in one row (as a later ride in the Live-Fahrt); [expanded] all of them.
 * Where the stops are not [known] yet (the search leaves them out) only the two ends, and once
 * unfolded the note that they load or [failed] between them; a ride without stops between its
 * ends says so when unfolded.
 */
fun detailStopRows(count: Int, known: Boolean, expanded: Boolean, failed: Boolean, unknown: StopsNote? = null): List<DetailStopRow> {
    if (count < 2) return (0 until count).map { DetailStopRow.Stop(it) }
    val last = count - 1
    if (!known || count == 2) {
        // r64: a folded ride whose stops are not known yet says so between its ends ([unknown]).
        if (!expanded) {
            if (!known && unknown != null) return listOf(DetailStopRow.Stop(0), DetailStopRow.Note(unknown), DetailStopRow.Stop(last))
            return listOf(DetailStopRow.Stop(0), DetailStopRow.Stop(last))
        }
        val note = when {
            known -> StopsNote.None
            failed -> StopsNote.Failed
            else -> unknown ?: StopsNote.Loading
        }
        return listOf(DetailStopRow.Stop(0), DetailStopRow.Note(note), DetailStopRow.Stop(last))
    }
    return journeyStopRows(count, -1f, JourneyRidePhase.Later, expanded).map { spec ->
        when (spec) {
            is StopRowSpec.Single -> DetailStopRow.Stop(spec.index)
            is StopRowSpec.Folded -> DetailStopRow.Folded(spec.from, spec.to)
        }
    }
}

/**
 * r45fb: whether a ride of [legs] lacks its stops between (the search leaves them out), so the
 * detail asks for them once it shows: a U-Bahn ride with five stops between no longer looks
 * direct. A cancelled ride is not asked for.
 */
fun rideStopsMissing(legs: List<Leg>): Boolean = legs.any { !it.walking && !it.cancelled && it.stopovers.size < 2 }

/** r45fb: the rides of [legs] as one key (run, line and planned departure), the same for a journey loaded again. */
fun rideStopsKey(legs: List<Leg>): String =
    legs.filter { !it.walking }.joinToString("|") { leg -> "${leg.tripId ?: leg.line.orEmpty()}@${leg.plannedDeparture ?: leg.departure}" }

/**
 * r64: whether [leg] likely passes stops between its ends, before they are known: a ride, not
 * cancelled, of at least [MIN_MINUTES_WITH_STOPS] planned minutes (two stops next to each other
 * are one or two minutes apart in a city). Such a ride shows a row between its ends at once.
 */
fun rideMayHaveStopsBetween(leg: Leg): Boolean {
    if (leg.walking || leg.cancelled) return false
    val minutes = java.time.Duration.between(leg.plannedDeparture ?: leg.departure, leg.plannedArrival ?: leg.arrival).toMinutes()
    return minutes >= MIN_MINUTES_WITH_STOPS
}

private const val MIN_MINUTES_WITH_STOPS = 3L

/** r64: how the request for the stops of a journey's rides went (see RideStopsFetch). */
enum class StopsFetchState { Pending, Answered, Failed }

/** r64: the last request for the stops of a journey's rides, at [at] (ms); [complete]: the answer had the stops of every ride. */
data class StopsFetch(val state: StopsFetchState, val at: Long, val complete: Boolean = false)

/**
 * r64: whether the detail asks for the stops of rides that lack them, after [last] (null: never
 * asked). Every opening asks, not once in the life of the app (r45fb): a new search brings the
 * same rides without their stops again. Not while a request runs (unless it hangs), and a
 * provider that sent none for a ride, or failed, is asked again only after a while.
 */
fun stopsFetchDue(last: StopsFetch?, now: Long): Boolean = when {
    last == null -> true
    last.state == StopsFetchState.Pending -> now - last.at >= STOPS_PENDING_STALE_MILLIS
    last.state == StopsFetchState.Answered && last.complete -> true
    else -> now - last.at >= STOPS_RETRY_MILLIS
}

/**
 * r64: what stands between the ends of a folded ride whose stops are not known: nothing for a
 * ride that likely has none ([spans] false) or where nothing is asked ([failed] without a request,
 * as in a preview); "werden geladen" while a request runs or is about to; "nicht verfügbar" once
 * it failed or the answer brought none for this ride.
 */
fun unknownStopsNote(spans: Boolean, fetch: StopsFetch?, failed: Boolean): StopsNote? = when {
    !spans -> null
    fetch == null -> if (failed) null else StopsNote.Loading
    fetch.state == StopsFetchState.Pending -> StopsNote.Loading
    // The stops came once and were lost with a new search: asked again as the page opens.
    fetch.state == StopsFetchState.Answered && fetch.complete && !failed -> StopsNote.Loading
    else -> StopsNote.Failed
}

/**
 * r64: the stops of the ride at [index] to keep where a fresh answer ([fresh], that ride as it
 * came) brings none: those of the journey as it is now ([current]), else those of [old], the
 * journey the request was made for. A refresh without stops that left before the stops arrived
 * no longer takes them away again. rv64: only while it is still the same ride (see sameRideForStops):
 * the stops of a ride that was replaced or routed anew are not put on the new one.
 */
fun keptStopovers(current: Journey, old: Journey, index: Int, fresh: Leg): List<Stopover> =
    listOfNotNull(current.legs.getOrNull(index), old.legs.getOrNull(index))
        .firstOrNull { it.stopovers.isNotEmpty() && sameRideForStops(it, fresh) }?.stopovers.orEmpty()

private const val STOPS_PENDING_STALE_MILLIS = 30_000L
private const val STOPS_RETRY_MILLIS = 60_000L

/** One item of the lazy list of the detail body. [key] tells the items apart for Compose. */
sealed class DetailItem {
    abstract val key: String

    /** The notices of the whole journey (changed connection, disruptions, lifts, fare zones). */
    data object Top : DetailItem() {
        override val key: String get() = "top"
    }

    /** The stay at a place on the way, [afterLegs] legs into the journey. */
    data class Stay(val afterLegs: Int) : DetailItem() {
        override val key: String get() = "stay"
    }

    /** A walk (or bike leg) at the start or the end, or one beside a stay. */
    data class Walk(val legIndex: Int, val endsTrip: Boolean) : DetailItem() {
        override val key: String get() = "walk$legIndex"
    }

    /** What comes before a ride outside its card: the way to its stop position or platform. */
    data class RidePre(val legIndex: Int) : DetailItem() {
        override val key: String get() = "pre$legIndex"
    }

    /** The head of a ride's card: badge, direction, times; pinned while its stops scroll. */
    data class RideHead(val legIndex: Int) : DetailItem() {
        override val key: String get() = "head$legIndex"
    }

    /** The hints of a ride under its head: cancelled, replacement, occupancy, where to board. */
    data class RideInfo(val legIndex: Int) : DetailItem() {
        override val key: String get() = "info$legIndex"
    }

    /** One stop row of a ride; [first] and [last] row of its rail. */
    data class RideStop(val legIndex: Int, val row: DetailStopRow, val first: Boolean, val last: Boolean) : DetailItem() {
        // r64: the stop of getting off keeps its key whatever the number of stops, so it does not
        // fade out and in a row lower when the stops between arrive (it glides instead).
        override val key: String get() = "stop$legIndex:" + if (last && !first && row is DetailStopRow.Stop) "end" else row.key
    }

    /** The foot of a ride's card (the link to the line's course while unfolded). */
    data class RideFoot(val legIndex: Int) : DetailItem() {
        override val key: String get() = "foot$legIndex"
    }

    /** The change between the rides at [arrivingIndex] and [nextIndex], with the walk at [walkIndex]. */
    data class Change(val arrivingIndex: Int, val nextIndex: Int, val walkIndex: Int?) : DetailItem() {
        val keepLegs: Int get() = arrivingIndex + 1
        override val key: String get() = "change$keepLegs"
    }

    /** The note at the foot that the times are live. */
    data object Foot : DetailItem() {
        override val key: String get() = "end"
    }
}

/**
 * rv160: the index in the lazy list of the detail body of the head of the ride [legIndex], for
 * [items] as emitted there: every item one row, a change one more (its earlier start, see
 * TimelineJourneyBody); null where the ride has no head.
 */
fun rideHeadItemIndex(items: List<DetailItem>, legIndex: Int): Int? {
    var row = 0
    for (item in items) {
        if (item is DetailItem.RideHead && item.legIndex == legIndex) return row
        row += if (item is DetailItem.Change) 2 else 1
    }
    return null
}

/**
 * The items of the detail body of a journey whose legs are on foot where [walking] says so,
 * with [walkMinutes] per leg and a stay at a place on the way after [stayAfter] legs (null for
 * none). Every two rides in a row have their change, as in the classic detail. [stopRows] gives the stop rows of the
 * ride at a leg index (see [detailStopRows]). The order is that of the Live-Fahrt (see
 * journeyRows), seen before the trip: walks, every ride as head, hints, stops and foot, and
 * between two rides their change; a change across the stay is the stay (and its walk) instead.
 */
fun detailItems(
    walking: List<Boolean>,
    walkMinutes: List<Long>,
    stayAfter: Int?,
    stopRows: (Int) -> List<DetailStopRow>,
): List<DetailItem> {
    val firstRide = walking.indexOfFirst { !it }.takeIf { it >= 0 }
    val changes = walking.indices.filter { !walking[it] }.zipWithNext().mapTo(HashSet()) { (arriving, _) -> arriving + 1 }
    val rows = journeyRows(walking, walkMinutes, changes, focus = firstRide, onBoard = false)
    val stay = stayAfter?.takeIf { it > 0 }
    var stayPlaced = stay == null
    val items = mutableListOf<DetailItem>(DetailItem.Top)
    fun placeStayBefore(start: Int) {
        if (!stayPlaced && stay != null && start >= stay) {
            items += DetailItem.Stay(stay)
            stayPlaced = true
        }
    }
    for (row in rows) {
        when (row) {
            is JourneyRow.Walk -> {
                placeStayBefore(row.legIndex)
                items += DetailItem.Walk(row.legIndex, row.endsTrip)
            }
            is JourneyRow.Ride -> {
                placeStayBefore(row.legIndex)
                items += DetailItem.RidePre(row.legIndex)
                items += DetailItem.RideHead(row.legIndex)
                items += DetailItem.RideInfo(row.legIndex)
                val stops = stopRows(row.legIndex)
                stops.forEachIndexed { k, stop ->
                    items += DetailItem.RideStop(row.legIndex, stop, first = k == 0, last = k == stops.lastIndex)
                }
                items += DetailItem.RideFoot(row.legIndex)
            }
            is JourneyRow.Change -> {
                if (!stayPlaced && stay != null && stay in (row.arrivingIndex + 1)..row.nextIndex) {
                    items += DetailItem.Stay(stay)
                    stayPlaced = true
                    row.walkIndex?.let { items += DetailItem.Walk(it, endsTrip = false) }
                } else {
                    items += DetailItem.Change(row.arrivingIndex, row.nextIndex, row.walkIndex)
                }
            }
        }
    }
    if (!stayPlaced && stay != null && stay < walking.size) items += DetailItem.Stay(stay)
    items += DetailItem.Foot
    return items
}

/** How the menu of a stop of a ride opens (#186). */
enum class StopMenuOpening {
    /** A visible ⋮ at the end of the row (and a tap on the row): where the traveller gets on or off. */
    Dots,

    /**
     * No ⋮, so their times stay at the edge: the stops between. The row itself is the control,
     * a tap opens the menu and so does a long press (never a long press alone, see rowMenu).
     */
    Row,
}

/** How the menu of the stop [index] of a ride with stops up to [lastIndex] opens: the dots at both ends, else the row. */
fun stopMenuOpening(index: Int, lastIndex: Int): StopMenuOpening =
    if (index == 0 || index == lastIndex) StopMenuOpening.Dots else StopMenuOpening.Row
