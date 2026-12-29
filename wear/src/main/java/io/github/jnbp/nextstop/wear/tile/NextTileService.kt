package io.github.jnbp.nextstop.wear.tile

import io.github.jnbp.nextstop.wear.data.watchCountdownMinutes
import android.content.Context
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.StepKind
import io.github.jnbp.nextstop.wear.data.TripSnapshot
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.getOffSoon
import io.github.jnbp.nextstop.wear.data.minutesUntil
import io.github.jnbp.nextstop.wear.data.compactStopName
import io.github.jnbp.nextstop.wear.data.lineTowards
import io.github.jnbp.nextstop.wear.data.towardsWordings
import io.github.jnbp.nextstop.wear.data.shownPlaceName
import io.github.jnbp.nextstop.wear.data.watchShowsClock
import io.github.jnbp.nextstop.wear.ui.clock
import io.github.jnbp.nextstop.wear.ui.spanText

/**
 * The tile "Next departure" in the capsule style (r34tiles): while a trip runs its next step as
 * the tile "Live-Fahrt" shows it, else the next three departures of the first favourite stop
 * the phone sent as capsules; "Mehr" opens the stop's board. Counts down by itself (a timeline,
 * see CapsuleTileService); new data every 30 to 60 s while a trip runs, else after five minutes
 * or when the trip or the places change.
 */
class NextTileService : CapsuleTileService() {
    override suspend fun drawn(now: Long): Drawn {
        val context: Context = this
        val trip = WatchStore.trip.value
        if (TileData.tripRunning(trip, now)) {
            val title = getString(R.string.your_trip)
            return Drawn(listOf(trip.time), tripFreshness(trip.time - now)) { at -> tripFace(context, title, trip, at, screenDp) }
        }
        val stop = WatchStore.tileStop() ?: return Drawn(emptyList(), TILE_IDLE_FRESHNESS_MILLIS) {
            Face(getString(R.string.tile_label), message(getString(R.string.tile_empty)), getString(R.string.open), openClick(context, "app", null))
        }
        val board = TileData.board(context, stop, null, now)
        // r37wear: the short name where the one as shown is too long for the title.
        val title = tileTitle(listOf(shownPlaceName(stop), compactStopName(stop.name)))
        return Drawn(boardTargets(board), TILE_IDLE_FRESHNESS_MILLIS) { at -> boardFace(context, title, board, at, showStop = false, screenDp = screenDp) }
    }

    companion object {
        /** Asks the system to draw the tiles anew, after the phone or the watch changed the trip or the places. */
        fun requestUpdate(context: Context) = TileUpdates.onTripOrPlacesChanged(context)
    }
}

/** The trip in a few short lines: minutes and line, what to do, and the hint or the stops left. */
internal fun tripLines(context: Context, trip: TripSnapshot): List<String> {
    val minutes = minutesUntil(trip.time)
    // From an hour on the clock time instead of the minutes (#148b, as on the phone).
    val count = if (watchShowsClock(trip.time - System.currentTimeMillis())) clock(trip.time) else "$minutes'"
    val head = listOfNotNull(trip.line?.takeIf { (trip.kind == StepKind.Board && !trip.leave) || trip.kind == StepKind.GetOff }, count)
        .joinToString(" · ")
    val step = when (trip.kind) {
        // r58watch: the ride to board with where it goes ("U8 → Wittenau ab ...").
        StepKind.Board -> if (trip.leave) context.getString(R.string.step_leave, clock(trip.time)) else context.getString(R.string.step_board, tripRideTowards(context, trip), trip.place)
        StepKind.GetOff -> context.getString(R.string.step_get_off, trip.place)
        StepKind.WalkToEnd -> context.getString(if (trip.walk?.cycling == true) R.string.step_cycle else R.string.step_walk, trip.place)
        StepKind.Arrived -> context.getString(R.string.arrived)
    }
    val extra = when {
        // r38wlist: from an hour on the clock time alone, as every countdown of the watch.
        trip.kind == StepKind.GetOff && trip.stopsLeft == 1 && watchCountdownMinutes(trip.time, System.currentTimeMillis()) == null ->
            context.getString(if (trip.change) R.string.r38wlist_change_at else R.string.r38wlist_get_off_at, clock(trip.time))
        trip.kind == StepKind.GetOff && trip.stopsLeft == 1 && !getOffSoon(trip.time, System.currentTimeMillis()) ->
            context.getString(
                // A change says so, as on the trip screen.
                if (trip.change) R.string.change_in_at else R.string.get_off_in_at,
                spanText(context, minutesUntil(trip.time)),
                clock(trip.time),
            )
        trip.kind == StepKind.GetOff && trip.stopsLeft == 1 -> context.getString(R.string.next_stop_get_off)
        trip.kind == StepKind.GetOff && trip.stopsLeft > 1 -> context.getString(R.string.stops_left, trip.stopsLeft)
        else -> trip.hint ?: tripPlatformText(context, trip)
    }
    return listOfNotNull(head, step, extra)
}

/**
 * The ride of the step with where it goes ("U8 → Wittenau", r58watch; the direction short, see
 * compactStopName), for a step to board; the line alone where the phone sent no direction.
 */
internal fun tripRideTowards(context: Context, trip: TripSnapshot): String =
    lineTowards(trip.line, tripTowards(context, trip))

/** "→ Wittenau" for the ride of the step (r58watch); null where no direction is known. */
internal fun tripTowards(context: Context, trip: TripSnapshot): String? =
    towardsWordings(trip.direction).lastOrNull()?.let { context.getString(R.string.towards_arrow, it) }

/**
 * The platform of the step in words ("Gl. 2", "Stg. B", a named one as it is; with [long] "Gleis 2",
 * "Pos. B" for the Live-Fahrt tile), without the line in brackets a provider adds ("1 (U7)",
 * r36wear); null where none is plausible.
 */
internal fun tripPlatformText(context: Context, trip: TripSnapshot, long: Boolean = false): String? =
    tilePlatform(trip.platform, trip.line, trip.product)?.let { (shown, word) ->
        when (word) {
            TilePlatformWord.None -> shown
            TilePlatformWord.Bay -> context.getString(if (long) R.string.r36wear_tile_bay else R.string.platform_bay, shown)
            TilePlatformWord.Track -> context.getString(if (long) R.string.r36wear_tile_track else R.string.platform, shown)
        }
    }
