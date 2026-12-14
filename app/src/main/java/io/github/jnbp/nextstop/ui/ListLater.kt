package io.github.jnbp.nextstop.ui

/**
 * rv154: later connections at the end of the connections list. The chart loaded them at its
 * end, the list had no end that asked for anything: it stopped with what the search brought.
 */
class ListLater(val loading: Boolean, val result: EdgeResult?, val load: () -> Boolean)

/** What the end of the list shows: a row to ask for more, a spinner, a retry, or that there is no more. */
enum class ListEnd { More, Loading, Failed, End }

/**
 * Whether the list is scrolled near its end: within half a screen of it ([viewport] pixels), so
 * the next page is on its way before the very end. A list that cannot scroll is at its end.
 */
fun listNearEnd(value: Int, max: Int, viewport: Int): Boolean = max - value <= maxOf(viewport / 2, 1)

/**
 * The asking at the end of the list. Being near the end while the user scrolls asks once per
 * end (the last connection shown); never by itself, for the battery. A list that starts near
 * its end asks with the first scroll. A tap on the row at the end asks too. A page that shows nothing new at the end (all hidden by the transfer level, or none
 * new) is followed by the next at once, up to [EDGE_CHAIN_PAGES] pages (see [edgeFollowUp]).
 * A failure and the end of what the source has are said in the row until the end changes.
 */
class ListLaterPager {
    // The end (its last connection) that asked by a scroll: the same end asks again only by a tap.
    private var firedEdge: String? = null
    private var before: Set<String>? = null
    private var edge: String? = null
    private var note: EdgeNote? = null
    private var noteEdge: String? = null

    /** Pages asked after the first one of this ask, without one showing anything new. */
    var chained = 0
        private set

    /** Whether an ask is on its way (a page or a chain of them). */
    val asking: Boolean get() = before != null

    /** The list was laid out or scrolled; true when this asks for the next page. */
    fun scrolled(nearEnd: Boolean, userScrolling: Boolean, shown: List<String>): Boolean {
        val last = shown.lastOrNull()
        // Another end (a new search, a refresh): what was said about the old one is gone.
        if (note != null && last != noteEdge) note = null
        if (!nearEnd || !userScrolling || last == null || last == firedEdge || asking || note == EdgeNote.End) return false
        firedEdge = last
        start(shown)
        return true
    }

    /** A tap on the row at the end; true when this asks for the next page. */
    fun tapped(shown: List<String>): Boolean {
        if (asking || shown.isEmpty()) return false
        start(shown)
        return true
    }

    private fun start(shown: List<String>) {
        before = shown.toHashSet()
        edge = shown.last()
        chained = 0
        note = null
    }

    /** Nothing was asked after all (no search to page): the ask is forgotten. */
    fun notAsked() {
        before = null
        edge = null
    }

    /** A page ended with [outcome], the list now [shown]; true when the next page is to be asked at once. */
    fun pageEnded(outcome: PageOutcome, shown: List<String>): Boolean {
        val asked = before ?: return false
        val newShown = newAtEdge(asked, edge ?: return false, shown, later = true)
        val next = edgeFollowUp(outcome, newShown, pulled = true, chained = chained)
        if (next.again) {
            chained++
            return true
        }
        before = null
        edge = null
        note = next.note?.takeIf { it == EdgeNote.Failed || it == EdgeNote.End }
        noteEdge = shown.lastOrNull()
        return false
    }

    /** What the row at the end shows while a page is [loading] or not. */
    fun end(loading: Boolean): ListEnd = when {
        loading || asking -> ListEnd.Loading
        note == EdgeNote.Failed -> ListEnd.Failed
        note == EdgeNote.End -> ListEnd.End
        else -> ListEnd.More
    }
}
