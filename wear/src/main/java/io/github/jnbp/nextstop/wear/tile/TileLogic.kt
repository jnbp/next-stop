package io.github.jnbp.nextstop.wear.tile

import io.github.jnbp.nextstop.wear.complication.countdownSegments

/*
 * The pure decisions of the tiles (r34tiles): the time to leave for an appointment, how often a
 * tile asks for data, its ring and the entries of its timeline. The automatic choice itself is
 * data/AutoChoice.kt. Tested in TileLogicTest.
 */

/** How sure the time to leave for an appointment is. */
enum class LeaveKind {
    /** The last connection found that arrives in time; a later one found arrives too late. */
    Exact,

    /** All connections found arrive early: the start less the time of the fastest and a buffer. */
    Estimate,

    /** None arrives in time: the first one. */
    Late,
}

/** When to leave for an appointment: the journey [index] to show and the [time] to leave. */
data class AppointmentLeave(val index: Int, val time: Long, val kind: LeaveKind)

/** The buffer before an appointment when the time to leave is only estimated. */
const val LEAVE_BUFFER_MILLIS = 5 * 60_000L

/**
 * When to leave for an appointment at [begin], from journeys leaving now ([departures] and
 * [arrivals] in the same order). The search of the watch only finds journeys from now on, so the
 * last one in time is exact only when a later one found misses the start; else it is estimated
 * from the fastest one found (never earlier than the latest in time). Null without journeys.
 */
fun appointmentLeave(departures: List<Long>, arrivals: List<Long>, begin: Long, buffer: Long = LEAVE_BUFFER_MILLIS): AppointmentLeave? {
    val indices = departures.indices.filter { it < arrivals.size }
    if (indices.isEmpty()) return null
    val inTime = indices.filter { arrivals[it] <= begin }
    if (inTime.isEmpty()) {
        val first = indices.minByOrNull { departures[it] } ?: return null
        return AppointmentLeave(first, departures[first], LeaveKind.Late)
    }
    val latest = inTime.maxByOrNull { departures[it] } ?: return null
    if (indices.any { departures[it] > departures[latest] }) return AppointmentLeave(latest, departures[latest], LeaveKind.Exact)
    val fastest = inTime.minByOrNull { arrivals[it] - departures[it] } ?: latest
    val estimate = begin - (arrivals[fastest] - departures[fastest]) - buffer
    return AppointmentLeave(fastest, maxOf(estimate, departures[latest]), LeaveKind.Estimate)
}

/**
 * True when journeys a tile searched at [keptAt] may still be shown at [now] by the complication
 * "Automatisch", which searches none itself (r35compl): at most [maxAge] old, as they leave from
 * where the watch was then.
 */
fun keptWayUsable(keptAt: Long, now: Long, maxAge: Long = KEPT_WAY_MAX_AGE_MILLIS): Boolean =
    now >= keptAt && now - keptAt <= maxAge

/** How long the complication "Automatisch" shows the journeys a tile searched (r35compl). */
const val KEPT_WAY_MAX_AGE_MILLIS = 20 * 60_000L

/** A tile without a running trip asks for new data at most this often (battery). */
const val TILE_IDLE_FRESHNESS_MILLIS = 5 * 60_000L

/** How often a tile with the running trip asks for new data: every 30 s close to the step, else every minute. */
fun tripFreshness(millisToStep: Long): Long = if (millisToStep <= TRIP_CLOSE_MILLIS) 30_000L else 60_000L

private const val TRIP_CLOSE_MILLIS = 3 * 60_000L

/** The ring of the trip tile is full this long and more before the step. */
const val TILE_RING_WINDOW_MILLIS = 10 * 60_000L

/** The part of the ring left [millisLeft] before the step: 1 from [window] on, 0 at the step. */
fun ringFraction(millisLeft: Long, window: Long = TILE_RING_WINDOW_MILLIS): Float =
    if (window <= 0L) 0f else (millisLeft.toFloat() / window).coerceIn(0f, 1f)

/**
 * The starts of the entries of a tile's timeline between [now] and [until]: [now], and every time
 * one of the countdowns to [targets] shows another minute (see countdownSegments), at most [max]
 * entries. Between two updates the tile then counts down by itself, without a request.
 */
fun entryStarts(now: Long, until: Long, targets: List<Long>, max: Int = TILE_ENTRIES_MAX): List<Long> {
    if (until <= now) return listOf(now)
    val changes = targets.flatMap { target -> countdownSegments(now, until, target).map { it.start } }
        .filter { it in (now + 1) until until }
    return (listOf(now) + changes).distinct().sorted().take(max.coerceAtLeast(1))
}

/** The most entries in one timeline of a tile. */
const val TILE_ENTRIES_MAX = 8

/** The words above the line on the trip tile. */
enum class TripHeadline { Board, Change, GetOff, Walk, Cycle, Arrived }

/** The headline of a step whose state is given by [change] (a change between rides), [getOff], [walk], [cycle] and [arrived]. */
fun tripHeadline(arrived: Boolean, getOff: Boolean, walk: Boolean, cycle: Boolean, change: Boolean): TripHeadline = when {
    arrived -> TripHeadline.Arrived
    getOff -> TripHeadline.GetOff
    cycle -> TripHeadline.Cycle
    walk -> TripHeadline.Walk
    change -> TripHeadline.Change
    else -> TripHeadline.Board
}

/** At most [max] lines of a journey for its band; the rest as one "…". */
fun bandLines(lines: List<String>, max: Int = BAND_LINES_MAX): List<String> =
    if (lines.size <= max) lines else lines.take(max - 1) + "…"

/** The most chips in a band of lines on a tile. */
const val BAND_LINES_MAX = 4


/*
 * The gap of the ring around the edge button (r36wear): the ring ran behind the button at the
 * bottom ("Öffnen"), which hugs the edge of the screen. The button of Material 3 is
 * [EDGE_BUTTON_HEIGHT_DP] high, [EDGE_BUTTON_BOTTOM_DP] above the edge, and leaves at most
 * [EDGE_BUTTON_SIDE_FRACTION] of the width free on each side; the ring keeps
 * [RING_BUTTON_CLEARANCE_DP] away from it.
 */
const val EDGE_BUTTON_HEIGHT_DP = 46f
const val EDGE_BUTTON_BOTTOM_DP = 3f
const val EDGE_BUTTON_SIDE_FRACTION = 0.22f
const val RING_BUTTON_CLEARANCE_DP = 5f

/**
 * Half the gap the ring of a round screen [screenDp] wide leaves around the edge button, in
 * degrees on each side of six o'clock (for a ring [ringDp] thick with round ends). A point of the
 * ring is clear of the button when it is above the button's top or beside its side, each with the
 * clearance; the gap ends at the first clear point.
 */
fun ringGapHalfDegrees(screenDp: Float, ringDp: Float): Float {
    val half = screenDp / 2f
    val radius = half - ringDp / 2f
    if (radius <= 0f) return 0f
    // Above the top: the ring's inner side at least the clearance above the button's top.
    val topY = screenDp - EDGE_BUTTON_BOTTOM_DP - EDGE_BUTTON_HEIGHT_DP - RING_BUTTON_CLEARANCE_DP
    val aboveCos = ((half - topY + ringDp / 2f) / radius).coerceIn(-1f, 1f)
    val aboveTop = 180f - Math.toDegrees(kotlin.math.acos(aboveCos.toDouble())).toFloat()
    // Beside the side: the ring's centre line at least the clearance (and its round end) beside it.
    val side = half - screenDp * EDGE_BUTTON_SIDE_FRACTION + RING_BUTTON_CLEARANCE_DP + ringDp / 2f
    val besideSide = Math.toDegrees(kotlin.math.asin((side / radius).coerceIn(-1f, 1f).toDouble())).toFloat()
    return minOf(aboveTop, besideSide).coerceIn(0f, 90f)
}

/** How a platform is said on a tile (r36wear): "Gleis 1" for a track, "Pos. 1" for a bay, a named one as it is. */
enum class TilePlatformWord { Track, Bay, None }

/**
 * The platform of a ride of [line] ([product]) for a tile, without the line in brackets that
 * providers add ("1 (U7)" is "1"), and the word to put before it; null where none is plausible.
 */
fun tilePlatform(platform: String?, line: String?, product: String?): Pair<String, TilePlatformWord>? {
    val (shown, numbered) = io.github.jnbp.nextstop.wear.data.plausibleWatchPlatform(
        io.github.jnbp.nextstop.wear.data.platformWithoutLine(platform, line),
        product,
    ) ?: return null
    val word = when {
        !numbered -> TilePlatformWord.None
        io.github.jnbp.nextstop.wear.data.isBayProduct(product) -> TilePlatformWord.Bay
        else -> TilePlatformWord.Track
    }
    return shown to word
}

/*
 * How many departures fit a tile as capsules (r36wear): a third one was cut to a sliver above the
 * edge button on a small round screen. The main part of the primary layout of Material 3 is the
 * screen less its top margin ([TILE_TOP_MARGIN_FRACTION] of the screen), the title and the space
 * under it ([TILE_TITLE_DP]), the edge button with its margins ([TILE_EDGE_DP]) and a reserve
 * ([TILE_SAFETY_DP]); a capsule is [TILE_CAPSULE_DP] high, a line of text [TILE_LINE_DP].
 */
const val TILE_TOP_MARGIN_FRACTION = 0.1f
const val TILE_TITLE_DP = 26f
const val TILE_EDGE_DP = EDGE_BUTTON_HEIGHT_DP + EDGE_BUTTON_BOTTOM_DP + 4f
const val TILE_SAFETY_DP = 4f
const val TILE_CAPSULE_DP = 30f
const val TILE_LINE_DP = 18f
const val TILE_PART_GAP_DP = 3f

/** The height of the main part of a capsule tile on a round screen [screenDp] wide, in dp. */
fun tileMainHeightDp(screenDp: Float): Float =
    screenDp - screenDp * TILE_TOP_MARGIN_FRACTION - TILE_TITLE_DP - TILE_EDGE_DP - TILE_SAFETY_DP

/**
 * How many capsules (at most [max], at least one) fit wholly beside [lines] lines of text (the
 * stop, the age of kept departures) in the main part of a tile on a screen [screenDp] wide.
 */
fun capsulesThatFit(screenDp: Float, lines: Int, max: Int): Int {
    val room = tileMainHeightDp(screenDp) - lines * (TILE_LINE_DP + TILE_PART_GAP_DP)
    var count = 0
    while (count < max && (count + 1) * TILE_CAPSULE_DP + count * TILE_PART_GAP_DP <= room) count++
    return count.coerceAtLeast(minOf(1, max))
}

/**
 * The title of a tile from [wordings], the fullest first (r37wear: "Wie meistens um d…"): the
 * first that fits the title of a round tile, [TILE_TITLE_MAX_CHARS] at most, else the shortest
 * one (the tile ends it in an ellipsis). A tile cannot measure its text, so the letters count.
 */
fun tileTitle(wordings: List<String>, max: Int = TILE_TITLE_MAX_CHARS): String {
    val shown = wordings.map { it.trim() }.filter { it.isNotEmpty() }
    return shown.firstOrNull { it.length <= max } ?: shown.minByOrNull { it.length } ?: ""
}

/** The letters the title of a tile shows before it ends in an ellipsis on a small round watch. */
const val TILE_TITLE_MAX_CHARS = 18

/** What a tap on a tile with departures (a board) opens in the app. */
enum class BoardTap { StartPage, Board, NearbyList }

/**
 * r48tile: where the edge button of a board tile leads. "Mehr" of the tile "In der Nähe"
 * ([toStartPage]) always to the start page of the app, with or without a stop; on the others,
 * and where the button reads "Erneut" after a failed load ([retry]), to the board of the stop
 * shown, like the rows ([boardRowsTap]).
 */
fun boardEdgeTap(toStartPage: Boolean, hasStop: Boolean, retry: Boolean = false): BoardTap =
    if (toStartPage && !retry) BoardTap.StartPage else boardRowsTap(hasStop)

/** Where the rows of a board tile lead: to the board of the stop shown, without a stop to the stops nearby. */
fun boardRowsTap(hasStop: Boolean): BoardTap = if (hasStop) BoardTap.Board else BoardTap.NearbyList
