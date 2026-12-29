package io.github.jnbp.nextstop.wear.tile

import android.content.Context
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.ui.OpenRequest

/*
 * The new tiles of the draft (r34tiles): "Live-Fahrt", "Nach Hause", "In der Nähe", "Nächster
 * Termin" and "Automatisch". Each loads its data once per request (TileData) and answers with a
 * timeline whose faces count down by themselves (entryStarts); a new request comes only after
 * the freshness interval (every 30 to 60 s while a trip runs, else at least five minutes) or
 * when the trip or the places change (see TileUpdates). The system asks only for tiles that
 * are added and shown.
 */

/** What a tile draws: the faces from [faceAt], new minutes at [targets], new data after [freshness] ms. */
internal class Drawn(val targets: List<Long>, val freshness: Long, val faceAt: (Long) -> Face)

/** The common part of the capsule tiles: loads the state, then draws the timeline of [drawn]. */
abstract class CapsuleTileService : Material3TileService() {
    internal abstract suspend fun drawn(now: Long): Drawn

    /** The width of the round screen of the tile request being drawn, in dp. */
    internal var screenDp: Float = DEFAULT_SCREEN_DP

    override suspend fun MaterialScope.tileResponse(requestParams: RequestBuilders.TileRequest): TileBuilders.Tile {
        WatchStore.load(this@CapsuleTileService)
        // The size of the screen: the gap of the ring, the capsules that fit (r36wear).
        val device = requestParams.deviceConfiguration
        screenDp = minOf(device.screenWidthDp, device.screenHeightDp).toFloat().takeIf { it > 0f } ?: DEFAULT_SCREEN_DP
        val now = System.currentTimeMillis()
        val drawn = drawn(now)
        val starts = entryStarts(now, now + drawn.freshness, drawn.targets)
        return timelineTile(RESOURCES_VERSION, starts, drawn.freshness, drawn.faceAt, screenDp)
    }

    private companion object {
        const val RESOURCES_VERSION = "1"
    }
}

/** A: the next step of the trip, big, with the ring; without a trip a way to start one. */
class LiveTripTileService : CapsuleTileService() {
    override suspend fun drawn(now: Long): Drawn {
        val context: Context = this
        val title = getString(R.string.r34_live_tile_label)
        val trip = WatchStore.trip.value
        if (!TileData.tripRunning(trip, now)) return Drawn(emptyList(), TILE_IDLE_FRESHNESS_MILLIS) { noTripFace(context, title) }
        return Drawn(listOf(trip.time), tripFreshness(trip.time - now)) { at -> tripFace(context, title, trip, at, screenDp) }
    }
}

/** B: when to leave for home (or the destination chosen for this tile), "Starten" starts the live trip. */
class HomeTileService : CapsuleTileService() {
    override suspend fun drawn(now: Long): Drawn {
        val context: Context = this
        val target = WatchStore.homeTileTarget(context) ?: return Drawn(emptyList(), TILE_IDLE_FRESHNESS_MILLIS) {
            Face(
                getString(R.string.r34_home_tile_label),
                message(getString(R.string.favorite_tile_empty)),
                getString(R.string.choose),
                openClick(context, "choose", OpenRequest.HomeTileTarget),
            )
        }
        val way = TileData.way(context, target, results = 2, now = now)
        val title = targetTitle(context, target)
        val comfort = WatchStore.comfort.value
        return Drawn((way as? Way.Found)?.journeys.orEmpty().map { it.departure }, TILE_IDLE_FRESHNESS_MILLIS) { at ->
            wayFace(context, title, target, way, comfort, at)
        }
    }
}

/** C: the nearest stop with three departures; they open its board, "Mehr" the start page of the app (r48tile). */
class NearbyTileService : CapsuleTileService() {
    override suspend fun drawn(now: Long): Drawn {
        val context: Context = this
        val board = TileData.nearby(context, now)
        val title = getString(R.string.r34_nearby_tile_label)
        return Drawn(boardTargets(board), TILE_IDLE_FRESHNESS_MILLIS) { at -> boardFace(context, title, board, at, showStop = true, screenDp = screenDp, moreToStartPage = true) }
    }
}

/** D: the next appointment with a place (from the phone, with its calendar shared) and when to leave. */
class AppointmentTileService : CapsuleTileService() {
    override suspend fun drawn(now: Long): Drawn {
        val context: Context = this
        val way = TileData.appointment(context, now)
        val title = getString(R.string.r34_appointment_tile_label)
        return Drawn(emptyList(), TILE_IDLE_FRESHNESS_MILLIS) { at -> appointmentFace(context, title, way, at) }
    }
}

/** "Automatisch": what the phone's automatic widget would show, decided by the twin of its choice (data/AutoChoice.kt). */
class AutoTileService : CapsuleTileService() {
    override suspend fun drawn(now: Long): Drawn {
        val context: Context = this
        val shown = TileData.auto(context, now)
        val freshness = if (shown is AutoShown.Trip) tripFreshness(shown.trip.time - now) else TILE_IDLE_FRESHNESS_MILLIS
        return Drawn(autoTargets(shown), freshness) { at -> autoFace(context, shown, at, screenDp) }
    }
}

/**
 * E (r35stoer): the disruptions on the user's own ways, as the phone found them and sent them
 * with its places (SyncedWayNotices); nothing is loaded here. New data comes with the places
 * (TileUpdates) or after a quarter of an hour at the latest.
 */
class DisruptionTileService : CapsuleTileService() {
    override suspend fun drawn(now: Long): Drawn {
        val context: Context = this
        val view = wayNoticeView(WatchStore.places.value.wayNotices, now)
        val title = getString(R.string.r35stoer_tile_label)
        return Drawn(emptyList(), WAY_NOTICE_TILE_FRESHNESS_MILLIS) { wayNoticeFace(context, title, view) }
    }
}

/** Asks the system to draw the tiles anew; nothing happens for tiles that are not added. */
object TileUpdates {
    /** The trip or the places of the phone changed: every tile that shows them. */
    fun onTripOrPlacesChanged(context: Context) = request(
        context,
        NextTileService::class.java,
        LiveTripTileService::class.java,
        AutoTileService::class.java,
        AppointmentTileService::class.java,
        HomeTileService::class.java,
        DisruptionTileService::class.java,
    )

    /** The destination of the tile "Nach Hause" was chosen anew. */
    fun onHomeTargetChanged(context: Context) = request(context, HomeTileService::class.java)

    /** The look of the app was switched (WatchSettingKeys.CLASSIC_DESIGN): every tile is drawn again. */
    fun onDesignChanged(context: Context) {
        onTripOrPlacesChanged(context)
        request(context, NearbyTileService::class.java, FavoriteTileService::class.java)
    }

    private fun request(context: Context, vararg services: Class<out TileService>) {
        for (service in services) {
            try {
                TileService.getUpdater(context).requestUpdate(service)
            } catch (e: Exception) {
                // No tile host (an emulator without tiles): nothing to update.
            }
        }
    }
}
