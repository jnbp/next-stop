package io.github.jnbp.nextstop.wear.tile

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.complication.TripState
import io.github.jnbp.nextstop.wear.complication.countdownMinutes
import io.github.jnbp.nextstop.wear.complication.timelineDepartures
import io.github.jnbp.nextstop.wear.complication.tripState
import io.github.jnbp.nextstop.wear.data.Journey
import io.github.jnbp.nextstop.wear.data.Place
import io.github.jnbp.nextstop.wear.data.StepKind
import io.github.jnbp.nextstop.wear.data.TransferComfort
import io.github.jnbp.nextstop.wear.data.TripSnapshot
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.lineArgb
import io.github.jnbp.nextstop.wear.data.PlaceKind
import io.github.jnbp.nextstop.wear.data.compactStopName
import io.github.jnbp.nextstop.wear.data.shownPlaceName
import io.github.jnbp.nextstop.wear.data.stopNameParts
import io.github.jnbp.nextstop.wear.ui.OpenRequest
import io.github.jnbp.nextstop.wear.ui.ageText
import io.github.jnbp.nextstop.wear.ui.clock

/*
 * The faces of the tiles of the draft "Kacheln für die Uhr" (r34tiles): A the live trip, B the
 * way home (and the tile "Zu einem Favoriten"), C nearby, D the next appointment, each drawn for
 * the time [at] of an entry of the tile's timeline.
 */

private const val WHITE = 0xFFFFFFFFL

/** A: the next step of [trip], big, with the ring of the time left to it; the edge opens the trip. */
internal fun tripFace(context: Context, title: String, trip: TripSnapshot, at: Long, screenDp: Float = DEFAULT_SCREEN_DP): Face {
    val state = tripState(trip)
    val walkToEnd = trip.kind == StepKind.WalkToEnd
    val cycling = trip.walk?.cycling == true
    val headline = tripHeadline(
        arrived = trip.kind == StepKind.Arrived,
        getOff = trip.kind == StepKind.GetOff,
        walk = state == TripState.Walk || (walkToEnd && !cycling),
        cycle = state == TripState.Cycle || (walkToEnd && cycling),
        change = state == TripState.Change,
    )
    val parts = ArrayList<androidx.wear.protolayout.LayoutElementBuilders.LayoutElement>()
    parts += small(context.getString(headlineText(headline)))
    val line = trip.line
    when (headline) {
        TripHeadline.Board, TripHeadline.Change ->
            parts += if (line != null) lineBadge(line, trip.product, trip.color, size = 17f) else tileText(tileStopName(trip.place, TILE_TITLE_MAX_CHARS), WHITE, 15f, bold = true)
        TripHeadline.Arrived -> parts += tileText(trip.destination, WHITE, 15f, bold = true, lines = 2)
        else -> parts += tileText(tileStopName(trip.place, TILE_TITLE_MAX_CHARS), WHITE, 15f, bold = true)
    }
    // The minutes as on the other tiles and in the app ("4′", r36wear).
    if (headline != TripHeadline.Arrived) parts += big(tileMinutes(context, trip.time, at), 32f)
    val detail = when {
        headline == TripHeadline.Arrived -> null
        trip.kind == StepKind.GetOff && trip.stopsLeft == 1 -> context.getString(R.string.next_stop_get_off)
        trip.kind == StepKind.GetOff && trip.stopsLeft > 1 -> context.getString(R.string.stops_left, trip.stopsLeft)
        // r58watch: where the ride goes comes first ("→ Wittenau · Gleis 2"), so it is never what the two lines cut.
        trip.kind == StepKind.Board -> listOfNotNull(
            tripTowards(context, trip).takeIf { headline == TripHeadline.Board || headline == TripHeadline.Change },
            tripPlatformText(context, trip, long = true),
            trip.hint,
        ).joinToString(" · ").ifEmpty { null }
        else -> trip.hint
    }
    detail?.let { parts += small(it, lines = 2) }
    val open = openClick(context, "trip", OpenRequest.Trip)
    val ring = if (headline == TripHeadline.Arrived) {
        null
    } else {
        TileRing(ringFraction(trip.time - at), line?.let { lineArgb(it, trip.product, trip.color) } ?: WatchStore.accent.value)
            .let { if (tileExpressive) TileRing(it.fraction, expressiveRingArgb(it.argb)) else it }
    }
    // rv116: the phone's simulated trip (developer options) is named so in place of the tile's title.
    val named = if (trip.simulated) context.getString(R.string.rv116_sim_label) else title
    // On the card the place comes first where it is what counts (where to get off, where to walk).
    val expressiveDetail = if (trip.kind == StepKind.Board) detail else listOfNotNull(tileStopName(trip.place, TILE_TITLE_MAX_CHARS), detail).joinToString(" · ")
    val main = if (tileExpressive && headline != TripHeadline.Arrived) {
        expressiveTrip(context, trip, expressiveDetail, at, screenDp)
    } else {
        stack(parts, gap = 2f)
    }
    return Face(named, main, context.getString(R.string.open), open, ring = ring)
}

private fun headlineText(headline: TripHeadline): Int = when (headline) {
    TripHeadline.Board -> R.string.r34_head_board
    TripHeadline.Change -> R.string.r34_head_change
    TripHeadline.GetOff -> R.string.r34_head_get_off
    TripHeadline.Walk -> R.string.r34_head_walk
    TripHeadline.Cycle -> R.string.r34_head_cycle
    TripHeadline.Arrived -> R.string.r34_head_arrived
}

/** A without a trip: "Keine Fahrt aktiv"; the edge goes home where a home is saved, else to the route search. */
internal fun noTripFace(context: Context, title: String): Face {
    val (home, _) = TileData.homeAndWork(WatchStore.places.value)
    val edge = if (home != null) context.getString(R.string.r34_go_home) else context.getString(R.string.r34_route)
    val click = openClick(context, "edge", if (home != null) OpenRequest.Results(home.place) else OpenRequest.Search)
    return Face(title, message(context.getString(R.string.r34_no_trip)), edge, click, contentClick = openClick(context, "app", null))
}

/** The first of [journeys] that has not left at [at] (the last one when all have). */
internal fun journeyAt(journeys: List<Journey>, at: Long): Journey? =
    journeys.firstOrNull { it.departure >= at - 30_000L } ?: journeys.lastOrNull()

/** "Los in 6 min", "Los jetzt", "Los 18:40" from an hour on. */
internal fun leaveWords(context: Context, departure: Long, at: Long): String {
    val minutes = countdownMinutes(departure, at)
    return when {
        minutes == null -> context.getString(R.string.r34_leave_at, clock(departure))
        minutes <= 0L -> context.getString(R.string.r34_leave_now)
        else -> context.getString(R.string.r34_leave_in, context.getString(R.string.r34_minutes, minutes.toInt()))
    }
}

/** The title of a tile to [target]: "Nach Hause" for home, "Zur Arbeit" for work, else its name. */
internal fun targetTitle(context: Context, target: Place): String {
    val all = WatchStore.places.value.let { it.favorites + it.saved }
    val known = all.firstOrNull { it.place.id == target.id }
    return when (known?.icon) {
        "Home" -> context.getString(R.string.r34_home_tile_label)
        "Work" -> context.getString(R.string.r34_to_work)
        // r37wear: a stop by its short name where the one as shown is too long for the title.
        else -> known?.label ?: tileTitle(listOfNotNull(shownPlaceName(target), compactStopName(target.name).takeIf { target.kind == PlaceKind.Stop }))
    }
}

/** The edge "Starten" and the content (all connections) of a tile to [target]. */
private fun startClicks(context: Context, target: Place) =
    openClick(context, "start", OpenRequest.StartJourney(target)) to openClick(context, "results", OpenRequest.Results(target))

/** B: when to leave, the lines, the arrival and the level; "Starten" starts the live trip. */
internal fun wayFace(context: Context, title: String, target: Place, way: Way, comfort: TransferComfort, at: Long): Face {
    val (start, results) = startClicks(context, target)
    val journey = (way as? Way.Found)?.let { journeyAt(it.journeys, at) }
        ?: return Face(title, message(wayProblem(context, way)), context.getString(R.string.open), results)
    val parts = listOf(
        big(leaveWords(context, journey.departure, at), 24f),
        lineBand(context, journey),
        levelLine(context, context.getString(R.string.r34_arrive, clock(journey.arrival)), comfort),
    )
    if (tileExpressive) {
        val main = expressiveWay(context, leaveWords(context, journey.departure, at), context.getString(R.string.r34_arrive, clock(journey.arrival)), journey, comfort)
        return Face(title, main, context.getString(R.string.r34_start), start, contentClick = results)
    }
    return Face(title, stack(parts, gap = 5f), context.getString(R.string.r34_start), start, contentClick = results)
}

private fun wayProblem(context: Context, way: Way): String = context.getString(
    if (way is Way.NoPosition) R.string.no_position_fix else R.string.load_failed,
)

/** The redesigned "Zu einem Favoriten": departure and arrival big, the lines, minutes, level and the next one after it. */
internal fun favoriteFace(context: Context, title: String, target: Place, way: Way, comfort: TransferComfort, at: Long): Face {
    val (start, results) = startClicks(context, target)
    val journeys = (way as? Way.Found)?.journeys.orEmpty()
    val journey = journeyAt(journeys, at)
        ?: return Face(title, message(wayProblem(context, way)), context.getString(R.string.open), results)
    val after = journeys.getOrNull(journeys.indexOf(journey) + 1)
    val minutes = ((journey.arrival - journey.departure) / 60_000L).toInt()
    val parts = listOf(
        big("${clock(journey.departure)} → ${clock(journey.arrival)}", 22f),
        lineBand(context, journey),
        levelLine(
            context,
            context.getString(R.string.r34_minutes, minutes),
            comfort,
            after?.let { context.getString(R.string.r34_then, clock(it.departure)) },
        ),
    )
    if (tileExpressive) {
        val facts = context.getString(R.string.r34_minutes, minutes)
        val main = expressiveWay(context, "${clock(journey.departure)} → ${clock(journey.arrival)}", facts, journey, comfort, after?.let { context.getString(R.string.r34_then, clock(it.departure)) })
        return Face(title, main, context.getString(R.string.r34_start), start, contentClick = results)
    }
    return Face(title, stack(parts, gap = 5f), context.getString(R.string.r34_start), start, contentClick = results)
}

/**
 * C (and the redesigned "Nächste Abfahrt"): the stop with its distance and three departures as
 * capsules. The rows open its board, and so does "Mehr"; with [moreToStartPage] (r48tile, the
 * tile "In der Nähe") "Mehr" opens the start page of the app instead.
 */
internal fun boardFace(
    context: Context,
    title: String,
    board: Board,
    at: Long,
    showStop: Boolean,
    screenDp: Float = DEFAULT_SCREEN_DP,
    moreToStartPage: Boolean = false,
): Face {
    val stop = board.stop
    fun click(tap: BoardTap) = when (tap) {
        BoardTap.StartPage -> openClick(context, "start-page", OpenRequest.StartPage)
        BoardTap.Board -> openClick(context, "board", if (stop != null) OpenRequest.Departures(stop) else OpenRequest.Nearby)
        BoardTap.NearbyList -> openClick(context, "nearby", OpenRequest.Nearby)
    }
    val rows = click(boardRowsTap(stop != null))
    if (stop == null) {
        val more = click(boardEdgeTap(moreToStartPage, hasStop = false))
        return Face(title, message(context.getString(R.string.no_position_fix)), context.getString(R.string.r34_more), more, contentClick = rows)
    }
    val parts = ArrayList<androidx.wear.protolayout.LayoutElementBuilders.LayoutElement>()
    // In the expressive look the stop is the title of the tile "In der Nähe", so one more departure fits.
    val stopInTitle = showStop && tileExpressive && title == context.getString(R.string.r34_nearby_tile_label)
    if (showStop && !stopInTitle) {
        val name = tileStopName(stop.name, TILE_TITLE_MAX_CHARS - STOP_METRES_CHARS)
        parts += tileText(listOfNotNull(name, board.metres?.let { "$it m" }).joinToString(" · "), WHITE, 13f, bold = true)
    }
    // Only capsules that fit wholly above the edge button (r36wear): two on a small round screen.
    val lines = (if (showStop && !stopInTitle) 1 else 0) + (if (board.pale && board.keptAt > 0L) 1 else 0)
    val fitting = capsulesThatFit(screenDp, lines, max = BOARD_CAPSULES)
    val shown = board.departures?.let { timelineDepartures(it, at, max = fitting) }
    when {
        shown == null -> parts += small(context.getString(R.string.load_failed), lines = 2)
        shown.isEmpty() -> parts += small(context.getString(R.string.no_departures), lines = 2)
        else -> shown.forEach { parts += departureCapsule(context, it, at, pale = board.pale, compact = true) }
    }
    // Offline: the departures kept from earlier, pale, with their age.
    if (board.pale && board.keptAt > 0L && !shown.isNullOrEmpty()) parts += small(ageText(context, board.keptAt, at))
    val edge = context.getString(if (shown == null) R.string.retry else R.string.r34_more)
    val more = click(boardEdgeTap(moreToStartPage, hasStop = true, retry = shown == null))
    val shownTitle = if (stopInTitle) {
        // The metres first: a long name ends in an ellipsis, the distance never does.
        listOfNotNull(board.metres?.let { "$it m" }, tileStopName(stop.name, TILE_TITLE_MAX_CHARS - STOP_METRES_CHARS)).joinToString(" · ")
    } else {
        title
    }
    return Face(shownTitle, stack(parts, gap = 3f), edge, more, contentClick = rows)
}

// Departures drawn as capsules on a tile at most (the compact ones; see capsulesThatFit).
private const val BOARD_CAPSULES = 3

/** D: the next appointment with its place, when to leave and the lines; "Route" opens the connections there. */
internal fun appointmentFace(context: Context, title: String, way: AppointmentWay?, at: Long): Face {
    val route = context.getString(R.string.r34_route)
    if (way == null) return Face(title, message(context.getString(R.string.r34_no_appointment)), route, openClick(context, "search", OpenRequest.Search))
    val place = way.place
    val click = if (place != null) openClick(context, "results", OpenRequest.Results(place)) else openClick(context, "search", OpenRequest.Search)
    val parts = ArrayList<androidx.wear.protolayout.LayoutElementBuilders.LayoutElement>()
    parts += tileText(way.appointment.title, WHITE, 15f, bold = true)
    parts += small("${appointmentTime(way.appointment.begin)} · ${way.appointment.location}")
    val leave = way.leave
    val journey = way.journey
    if (leave != null && journey != null) {
        val time = clock(leave.time)
        val words = when (leave.kind) {
            LeaveKind.Exact -> context.getString(R.string.r34_leave_exact, time)
            LeaveKind.Estimate -> context.getString(R.string.r34_leave_about, time)
            LeaveKind.Late -> context.getString(R.string.r34_leave_late, time)
        }
        parts += big(words, if (leave.kind == LeaveKind.Exact) 26f else 20f)
        parts += lineBand(context, journey)
    }
    if (tileExpressive) {
        val words = if (leave != null && journey != null) {
            val time = clock(leave.time)
            when (leave.kind) {
                LeaveKind.Exact -> context.getString(R.string.r34_leave_exact, time)
                LeaveKind.Estimate -> context.getString(R.string.r34_leave_about, time)
                LeaveKind.Late -> context.getString(R.string.r34_leave_late, time)
            }
        } else {
            null
        }
        val place = "${appointmentTime(way.appointment.begin)} · ${way.appointment.location}"
        return Face(title, expressiveAppointment(context, way.appointment.title, place, words, leave?.kind, journey), route, click)
    }
    return Face(title, stack(parts, gap = 3f), route, click)
}

/** "18:30" today, else the day and the time ("Fr. 18:30"). */
internal fun appointmentTime(begin: Long): String {
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(begin).atZone(zone)
    return if (day.toLocalDate() == LocalDate.now(zone)) clock(begin) else DAY_TIME.format(day)
}

private val DAY_TIME = DateTimeFormatter.ofPattern("EE HH:mm")

/** The automatic tile: the face of what [shown] is, titled with the reason. */
internal fun autoFace(context: Context, shown: AutoShown, at: Long, screenDp: Float = DEFAULT_SCREEN_DP): Face = when (shown) {
    is AutoShown.Trip -> tripFace(context, context.getString(R.string.r34_live_tile_label), shown.trip, at, screenDp)
    is AutoShown.Appointment -> appointmentFace(
        context,
        context.getString(R.string.r34_reason_appointment, clock(shown.way.appointment.begin)),
        shown.way,
        at,
    )
    is AutoShown.Commute -> wayFace(context, commuteReason(context, shown), shown.target.place, Way.Found(shown.journeys), WatchStore.comfort.value, at)
    is AutoShown.Habit -> wayFace(context, context.getString(R.string.r34twin_reason_habit), shown.target, Way.Found(shown.journeys), WatchStore.comfort.value, at)
    is AutoShown.Nearby -> boardFace(context, nearbyReason(context, shown), shown.board, at, showStop = true, screenDp = screenDp, moreToStartPage = true)
}

/** "Morgens zur Arbeit" or "Abends nach Hause" (decideAuto shows no other way between them). */
internal fun commuteReason(context: Context, shown: AutoShown.Commute): String =
    context.getString(if (shown.toWork) R.string.r34_reason_morning_work else R.string.r34_reason_evening_home)

/** "An <Stop>" at a stop or near home, else "In der Nähe". */
internal fun nearbyReason(context: Context, shown: AutoShown.Nearby): String {
    val stop = shown.board.stop?.takeIf { shown.here } ?: return context.getString(R.string.r34_nearby_tile_label)
    // r37wear: "An Berlin Hbf" where "An S+U Berlin Hauptbahnhof" is too long for the title.
    return tileTitle(listOf(stopNameParts(stop.name).title, compactStopName(stop.name)).map { context.getString(R.string.r34twin_reason_at_stop, it) })
}

/** The times at which a face of [shown] shows another minute. */
internal fun autoTargets(shown: AutoShown): List<Long> = when (shown) {
    is AutoShown.Trip -> listOf(shown.trip.time)
    is AutoShown.Appointment -> emptyList()
    is AutoShown.Commute -> shown.journeys.map { it.departure }
    is AutoShown.Habit -> shown.journeys.map { it.departure }
    is AutoShown.Nearby -> boardTargets(shown.board)
}

/** The times of the departures of [board] that can be shown. */
internal fun boardTargets(board: Board): List<Long> = board.departures.orEmpty().mapNotNull { it.time }.take(BOARD_TARGETS)

private const val BOARD_TARGETS = 6
