package io.github.jnbp.nextstop.ui

import kotlin.math.abs
import kotlin.math.sign

/*
 * Loading earlier and later journeys at the edges of the chart: when an edge counts as
 * reached, when reaching or pulling at it loads a page (once, not for every frame), and what
 * the edge says when a page brought nothing to show. Pure, so it is tested on its own.
 */

/** How the last request for a further page at one edge ended. */
enum class PageOutcome {
    /** New journeys came. */
    Added,

    /** The page only had journeys that are shown already; the next page may have more. */
    Nothing,

    /** No level could be asked; the same page is asked for again by the next pull. */
    Failed,

    /** No further page: none to ask for, or asking again would bring the same one. */
    End,
}

/** One finished request at an edge, numbered so the same outcome twice still counts as new. */
data class EdgeResult(val outcome: PageOutcome, val seq: Int)

/** What the chart shows at an edge: whether a page is on its way, and how the last one ended. */
data class EdgeStatus(
    val loadingEarlier: Boolean = false,
    val loadingLater: Boolean = false,
    val earlier: EdgeResult? = null,
    val later: EdgeResult? = null,
)

/**
 * The short note at an edge after a page that showed nothing new. [HiddenSwipe] is the one for
 * an edge merely scrolled to: it asks to swipe on, not to pull again.
 */
enum class EdgeNote { Nothing, Hidden, HiddenSwipe, Failed, End }

/**
 * The end of the row is reached when its last column in view ([lastVisibleKey]) is one of
 * the last two journeys ([lastId], [beforeLastId]), so the next page is on its way before the
 * very end. Keys, not indices: indices are stale for a frame after a page came in. Nor whether
 * the row can scroll on: for that frame it still tells of the row as it was before the page,
 * which would count a page put in front as the start reached once more.
 */
fun chartAtEnd(lastVisibleKey: Any?, lastId: String?, beforeLastId: String?): Boolean {
    if (lastId == null || lastVisibleKey == null) return false
    return lastVisibleKey == lastId || (beforeLastId != null && lastVisibleKey == beforeLastId)
}

/** The start is reached when the first journey ([firstId]) is the first column in view (see [chartAtEnd]). */
fun chartAtStart(firstVisibleKey: Any?, firstId: String?): Boolean =
    firstId != null && firstVisibleKey == firstId

/**
 * When one edge of the chart loads a page. Reaching it loads once, by a drag or a fling alike;
 * the frames spent there after it load nothing more. A new edge (a page came in and its last
 * journey is in view at once) counts as reached again. A pull at the edge (see [EdgePull])
 * loads the next page, once per gesture, also when reaching the edge already did in it.
 * With [onlyWhileScrolling] (earlier journeys) the edge loads up front once and then only
 * while the user scrolls, so the chart never walks into the past by itself.
 */
class EdgeTrigger(private val onlyWhileScrolling: Boolean) {
    private var wasAt = false
    private var lastEdge: String? = null
    private var gestureFired = false

    /** The edge as it is now; true when that loads a page. */
    fun edge(at: Boolean, scrolling: Boolean, edgeId: String?, primed: Boolean = true): Boolean {
        val reached = at && (!wasAt || edgeId != lastEdge)
        wasAt = at
        lastEdge = edgeId
        if (!scrolling) gestureFired = false
        val fire = reached && (!onlyWhileScrolling || scrolling || !primed) && !(scrolling && gestureFired)
        if (fire && scrolling) gestureFired = true
        return fire
    }

    /** A pull at the edge (see [EdgePull]); true when that loads a page. */
    fun pull(scrolling: Boolean): Boolean {
        if (gestureFired) return false
        if (scrolling) gestureFired = true
        return true
    }
}

/**
 * Counts a pull at an edge of the row: the part of a drag the row could not take (it is at an
 * edge already). Once it adds up to [threshold] (pixels) it counts as one pull, once per
 * gesture: [drag] gives 1 for a pull at the start (a positive amount, towards the start), -1
 * at the end, and 0 otherwise. [release] at the end of the gesture.
 */
class EdgePull(private val threshold: Float) {
    private var sum = 0f
    private var fired = false

    fun drag(unconsumed: Float): Int {
        if (unconsumed == 0f || unconsumed.isNaN()) return 0
        if (sum != 0f && sign(sum) != sign(unconsumed)) release()
        sum += unconsumed
        if (fired || abs(sum) < threshold) return 0
        fired = true
        return if (sum > 0f) 1 else -1
    }

    fun release() {
        sum = 0f
        fired = false
    }
}

/**
 * How a request for a further page ended: [found] levels answered, [failed] failed (an empty
 * answer is no failure), [added] journeys were new, and the references to the next pages were
 * [before] the request and are [after] it.
 */
fun pageOutcome(found: Int, failed: Int, added: Int, before: Map<*, String>, after: Map<*, String>): PageOutcome = when {
    added > 0 -> PageOutcome.Added
    found == 0 && failed > 0 -> PageOutcome.Failed
    after.isEmpty() || after == before -> PageOutcome.End
    else -> PageOutcome.Nothing
}

/** How many of the journeys [after] a page (by id) were not there [before] it. */
fun addedCount(before: Collection<String>, after: Collection<String>): Int {
    val known = before.toHashSet()
    return after.count { it !in known }
}

/** How many pages in a row an edge asks for by itself while none of them shows anything new there. */
const val EDGE_CHAIN_PAGES = 3

/**
 * Whether a page brought a journey that shows at its edge: one of [now] (the ids shown after it,
 * in their order) that was not among [before] (the ids shown when it was asked) and lies past
 * [edgeBefore], the journey at that edge then: after it for the [later] edge, before it otherwise.
 * A new journey put somewhere in the middle of the row is no news at the edge. With that journey
 * gone (a filter, the clock) any new one counts.
 */
fun newAtEdge(before: Set<String>, edgeBefore: String, now: List<String>, later: Boolean): Boolean {
    val at = now.indexOf(edgeBefore)
    for (i in now.indices) {
        if (now[i] in before) continue
        if (at < 0 || (later && i > at) || (!later && i < at)) return true
    }
    return false
}

/**
 * rv72: how long an edge waits for the selection with a page before judging it (ms). The chart
 * selection is worked out off the main thread and a list with a page is gathered with others
 * (SELECTION_PACE_MILLIS, see selectionWaitMillis), so the columns on screen when the page comes
 * are those of before: judged by them, a page with new columns looked like hidden journeys only,
 * three pages were asked in a row and the edge said "Nur ausgeblendete Verbindungen" (0.3.0, early
 * in the morning).
 */
const val EDGE_SELECTION_WAIT_MILLIS = 3_000L

/** rv72: whether an edge waits for the selection before judging a page (see EDGE_SELECTION_WAIT_MILLIS): one that added journeys and shows none new yet. */
fun edgeWaitsForSelection(outcome: PageOutcome, newShownNow: Boolean): Boolean = outcome == PageOutcome.Added && !newShownNow

/** What follows a page at an edge: ask for the next one at once ([again]), and the [note] to show. */
data class EdgeFollowUp(val again: Boolean, val note: EdgeNote?)

/**
 * What follows a page at an edge that ended with [outcome], where [newShown] tells whether it
 * showed a new journey there (see [newAtEdge]). A page that only brought journeys the filters of
 * the view hide, or none that were new, is followed by the next one at once, up to
 * [EDGE_CHAIN_PAGES] pages in a row ([chained] were asked so far), so a scroll to the end simply
 * goes on loading. Only after that it says so: for a [pulled] edge (a pull the user made on
 * purpose, see [pullOnPurpose]) it asks for another pull; for an edge merely reached by a scroll
 * or fling only hidden journeys are said, with a hint to swipe on. A failure and the end of what
 * there is to ask for are always said.
 */
fun edgeFollowUp(outcome: PageOutcome, newShown: Boolean, pulled: Boolean, chained: Int): EdgeFollowUp = when (outcome) {
    PageOutcome.Added, PageOutcome.Nothing -> when {
        outcome == PageOutcome.Added && newShown -> EdgeFollowUp(false, null)
        chained < EDGE_CHAIN_PAGES -> EdgeFollowUp(true, null)
        !pulled -> EdgeFollowUp(false, if (outcome == PageOutcome.Added) EdgeNote.HiddenSwipe else null)
        outcome == PageOutcome.Added -> EdgeFollowUp(false, EdgeNote.Hidden)
        else -> EdgeFollowUp(false, EdgeNote.Nothing)
    }
    PageOutcome.Failed -> EdgeFollowUp(false, EdgeNote.Failed)
    PageOutcome.End -> EdgeFollowUp(false, EdgeNote.End)
}

/**
 * Whether a pull at an edge (see [EdgePull]) is one the user made on purpose, so the edge may
 * ask for another pull after it: only a drag that began with the row at that edge already
 * ([startedAtEdge]; a swipe that runs into the edge pulls past it before the edge counts as
 * reached), and only when it asks for a page itself, not while one asked for there is on its
 * way ([pageOnItsWay]): swiping on at the edge while the pages come is scrolling, not a pull.
 */
fun pullOnPurpose(startedAtEdge: Boolean, pageOnItsWay: Boolean): Boolean = startedAtEdge && !pageOnItsWay

/**
 * The [note] an edge shows after its chain of pages ([edgeFollowUp]), once the app has been
 * away meanwhile ([away]: left with Home while the pages came, and the row not scrolled at that
 * edge since): the hint to swipe on is no longer about anything the user just did, so it is
 * left out; a failure and the end are still said.
 */
fun edgeNoteAfter(note: EdgeNote?, away: Boolean): EdgeNote? = if (away && note == EdgeNote.HiddenSwipe) null else note

/**
 * Whether the row scrolls because the user moves it: from the start of a drag through the
 * fling that follows it, until the row has come to rest ([rested], a moment after the scroll
 * ended) or the app left the screen ([away]). Scrolls the app runs itself (bringing the pick
 * into view, opening at a picked time) and a fling the app takes up again when it comes back
 * to the front are not the user's: they never load earlier journeys (see [EdgeTrigger]).
 */
class UserScroll {
    private var dragging = false

    /** True while the scroll in progress is the user's. */
    var active = false
        private set

    fun dragStarted() {
        dragging = true
        active = true
    }

    /** The finger left the row; the fling that may follow still counts as the user's. */
    fun dragEnded() {
        dragging = false
    }

    /** The row stood still for a moment: the next scroll is the user's only with a new drag. */
    fun rested() {
        if (!dragging) active = false
    }

    /** The app went to the background: what was moving then is not the user's on return. */
    fun away() {
        dragging = false
        active = false
    }
}

/**
 * How far to scroll the row of the chart so that a picked column cut at its end edge comes
 * fully into view ([overflow] pixels are cut) and the row still starts at a column's edge:
 * [misalign] is how far its first column is scrolled past the start already, [pitch] a column
 * with its gap. Rounded up to whole columns, but never so far that the picked column (its start
 * [room] pixels in) would be cut at the other edge. 0 when nothing is cut.
 */
fun snappedRevealDelta(overflow: Int, misalign: Int, pitch: Int, room: Int): Int {
    if (overflow <= 0) return 0
    if (pitch <= 0) return minOf(overflow, room)
    val columns = (misalign + overflow + pitch - 1) / pitch
    return minOf(columns * pitch - misalign, room).coerceAtLeast(0)
}
