package io.github.jnbp.nextstop.ui

/*
 * Where the floating "centre on me" button of the map stands (#165): at the bottom right, just
 * above whatever lies over the bottom of the map (a sheet, a card, the bars), and gone where
 * that reaches up to what covers the top (a sheet pulled fully up). Pure sums, no Android.
 */

/**
 * The top of the button (pixels of the screen) above [bottomEdge], the top edge of what covers
 * the bottom of the map ([height] where nothing does or it is unknown), [gap] clear of it, the
 * button [button] tall; null where there is no room left below [topCover] (what covers the top,
 * NaN for nothing) plus [gap]: the button fades out then.
 */
fun locateButtonTop(bottomEdge: Float, topCover: Float, height: Float, button: Float, gap: Float): Float? {
    val edge = if (bottomEdge.isFinite() && bottomEdge > 0f && bottomEdge <= height) bottomEdge else height
    val top = edge - gap - button
    val ceiling = (if (topCover.isFinite() && topCover > 0f) topCover else 0f) + gap
    return if (top < ceiling) null else top
}

/**
 * True while the map is still under its loading ground (#165): the map is to be seen
 * ([visible]) but has not begun to come in ([entering], see MapLoading), or comes back from a
 * rest under its plain ground ([resting], [waking]). The floating button waits for the map
 * meanwhile, so it never stands on the grey logo.
 */
fun mapStillCovered(visible: Boolean, entering: Boolean, resting: Boolean, waking: Boolean): Boolean =
    visible && (!entering || resting || waking)

/**
 * Whether what is drawn over the map in Compose (the own position, saved places, the buttons of
 * the map) may show: once the map came in for the first time ([mapIn]) and only while it is not
 * under its loading ground ([covered], see [mapStillCovered]): its style loaded and its place
 * drawn. A map made anew or woken when coming back to a page covers them again until then.
 */
fun mapMarksShown(mapIn: Boolean, covered: Boolean): Boolean = mapIn && !covered

/** The quiet pause between the map coming in at the start and the floating button following it. */
const val LOCATE_SETTLE_MILLIS = 400L

/** The longest the floating button waits for a position at the start; then it comes anyway, to ask for one. */
const val LOCATE_WAIT_MILLIS = 4_000L

/**
 * How much longer the floating button waits at the start of the app, [sinceMapMillis] after the
 * map began to come in: at least the pause [LOCATE_SETTLE_MILLIS] (at the animator [scale];
 * none without animations), and until a position is known ([ownKnown], also a last known one),
 * none can come ([noFix]: no permission, location off, no fix) or [LOCATE_WAIT_MILLIS] have
 * passed. 0 when it may come in.
 */
fun locateStartWait(sinceMapMillis: Long, ownKnown: Boolean, noFix: Boolean, scale: Float): Long {
    val since = sinceMapMillis.coerceAtLeast(0L)
    val pause = (scaledMillis(LOCATE_SETTLE_MILLIS, scale) - since).coerceAtLeast(0L)
    if (ownKnown || noFix) return pause
    return maxOf(pause, LOCATE_WAIT_MILLIS - since).coerceAtLeast(0L)
}

/** The entries of LocalMapCover: what covers the top of the map, its bottom, its left side. */
const val COVER_TOP = 0
const val COVER_BOTTOM = 1
const val COVER_START = 2

/**
 * The edge of an element (its bounds on the screen) that it covers the map up to, as [index]
 * names it: the lower edge for what covers the top, the upper edge for what covers the bottom,
 * the right edge for a panel on the left.
 */
fun coverEdgeOf(index: Int, left: Float, top: Float, right: Float, bottom: Float): Float = when (index) {
    COVER_TOP -> bottom
    COVER_BOTTOM -> top
    else -> right
}
