package io.github.jnbp.nextstop.wear.data

import android.content.Context
import io.github.jnbp.nextstop.wear.complication.Complications
import io.github.jnbp.nextstop.wear.complication.NextComplicationService
import io.github.jnbp.nextstop.wear.tile.FavoriteTileService
import io.github.jnbp.nextstop.wear.tile.NextTileService

/**
 * What the watch does with one data item of the phone (rv117: taken out of [WatchDataService]
 * unchanged, so the watch's UI walkthrough feeds its made-up trips through this very path and
 * not a copy of it): the places, the watch's settings, the wake-up alarm and the trip.
 */
object PhoneItems {
    /** Takes the item at [path] that phone [node] wrote ([json]); true when the trip or the places changed. */
    fun take(context: Context, path: String, node: String?, json: String): Boolean {
        when (path) {
            Protocol.PATH_PLACES -> {
                WatchStore.savePlaces(context, json)
                // Favourite stop and home may be others now.
                Complications.onPlacesChanged(context)
                return true
            }
            Protocol.PATH_WATCH_SETTINGS -> {
                // The phone edited the watch's settings: the tile "To a favourite" may have a new destination.
                if (WatchStore.takePhoneSettings(context, json)) {
                    FavoriteTileService.requestUpdate(context)
                    Complications.onHomeChanged(context)
                }
            }
            // The wake-up alarm of the phone rings (again) or stopped.
            Protocol.PATH_WAKE -> WakeRing.take(context, json)
            Protocol.PATH_TRIP -> {
                val snapshot = TripSnapshot.parse(json).copy(node = node)
                val before = WatchStore.trip.value
                val changed = WatchStore.takePhoneTrip(context, snapshot)
                // Only for a trip of the phone the watch took (not a stale or an ended one).
                val taken = WatchStore.trip.value == snapshot
                // A trip just started on the phone: the companion opens by itself, if so chosen.
                if (taken) CompanionAutoOpen.onPhoneTrip(context, before, snapshot)
                if (taken && snapshot.alert && WatchStore.takeAlert(context, snapshot.alertKey)) {
                    alertGetOff(context, snapshot.place, snapshot.change, snapshot.alertKey, snapshot)
                }
                // The alert of a ride the trip has moved on from goes (#183).
                clearOutlivedAlert(context, WatchStore.trip.value)
                // The map pictures of its walk and next change, before their card is shown.
                if (taken) TripMapPrefetch.onTrip(context, snapshot)
                return changed
            }
        }
        return false
    }

    /** After a batch of items that changed the trip or the places: the tiles and complications are drawn anew. */
    fun onChanged(context: Context) {
        NextTileService.requestUpdate(context)
        NextComplicationService.requestUpdate(context)
    }
}
