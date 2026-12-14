package io.github.jnbp.nextstop.wear.tile

import android.content.Context
import androidx.wear.tiles.TileService
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.ui.OpenRequest

/**
 * The tile "To a favourite" in the capsule style (r34tiles): the next connection from where the
 * watch (or the phone) is to the destination chosen in the app (or the favourite marked as
 * home): departure and arrival big, the band of its lines, its minutes, the level and the next
 * one after it. "Starten" starts the live trip of the connection shown (TileJourneys, as the
 * "Start" of the results); a tap on it opens all connections; without a destination the button
 * opens the page to choose one.
 */
class FavoriteTileService : CapsuleTileService() {
    override suspend fun drawn(now: Long): Drawn {
        val context: Context = this
        val target = WatchStore.tileTarget(context) ?: return Drawn(emptyList(), TILE_IDLE_FRESHNESS_MILLIS) {
            Face(
                getString(R.string.favorite_tile_label),
                message(getString(R.string.favorite_tile_empty)),
                getString(R.string.choose),
                openClick(context, "choose", OpenRequest.TileTarget),
            )
        }
        val way = TileData.way(context, target, results = 3, now = now)
        val title = targetTitle(context, target)
        val comfort = WatchStore.comfort.value
        return Drawn((way as? Way.Found)?.journeys.orEmpty().map { it.departure }, TILE_IDLE_FRESHNESS_MILLIS) { at ->
            favoriteFace(context, title, target, way, comfort, at)
        }
    }

    companion object {
        /** Asks the system to draw the tile again, after its destination changed. */
        fun requestUpdate(context: Context) {
            try {
                TileService.getUpdater(context).requestUpdate(FavoriteTileService::class.java)
            } catch (e: Exception) {
                // No tile host: nothing to update.
            }
        }
    }
}
