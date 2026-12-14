package io.github.jnbp.nextstop.wear.data

import android.util.Log
import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Receives what the phone writes, also while the app on the watch is closed: stores it,
 * updates the tiles and the complications, and vibrates once per ride when the phone says the
 * next stop is the one to get off.
 *
 * The settings of a batch are taken first, so a trip that comes with "open the companion"
 * switched on in the same batch already sees the setting. Each item is taken on its own: one
 * that fails does not take the others (or the process) with it.
 */
class WatchDataService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        // rv128 review: the watch walkthrough runs without the phone (see WatchStore.phoneIsolated).
        if (WatchStore.phoneIsolated) return
        // The map pictures go to the open map only (MapImages listens for them); nothing to store.
        if (events.all { it.dataItem.uri.path?.startsWith(Protocol.PATH_MAP_IMAGE) == true }) return
        WatchStore.load(this)
        // Copied out of the buffer, which is released after this call: path, node and text.
        val items = events.mapNotNull { event ->
            if (event.type != DataEvent.TYPE_CHANGED) return@mapNotNull null
            val item = event.dataItem
            val path = item.uri.path ?: return@mapNotNull null
            if (path.startsWith(Protocol.PATH_MAP_IMAGE)) return@mapNotNull null
            val json = try {
                DataMapItem.fromDataItem(item).dataMap.getString(Protocol.KEY_JSON)
            } catch (e: RuntimeException) {
                null
            } ?: return@mapNotNull null
            Triple(path, item.uri.host, json)
        }.sortedBy { (path, _, _) -> if (path == Protocol.PATH_WATCH_SETTINGS) 0 else 1 }
        var changed = false
        for ((path, node, json) in items) {
            try {
                if (PhoneItems.take(this, path, node, json)) changed = true
            } catch (e: RuntimeException) {
                Log.w(LOG_TAG, "data item $path not taken: ${e.javaClass.simpleName}")
            }
        }
        if (changed) PhoneItems.onChanged(this)
    }

    /** The test of the phone's developer options: open the companion now (see [Protocol.MSG_COMPANION_TEST]). */
    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path != Protocol.MSG_COMPANION_TEST) return
        WatchStore.load(this)
        CompanionAutoOpen.test(this)
    }

    /**
     * The phone with Next Stop came back in reach (or went). Only while a trip of the phone is
     * shown: it is asked to write the trip again at once, so the watch need not wait for the
     * next state (and does not take the trip as stale meanwhile). Without a trip nothing is
     * sent: a trip started meanwhile comes with the Data Layer by itself.
     */
    override fun onCapabilityChanged(capabilityInfo: CapabilityInfo) {
        if (capabilityInfo.name != Protocol.CAPABILITY_PHONE || capabilityInfo.nodes.isEmpty()) return
        if (WatchStore.phoneIsolated) return
        WatchStore.load(this)
        val shown = WatchStore.trip.value
        if (!shown.active || !shown.fromPhone) return
        runBlocking {
            withTimeoutOrNull(SYNC_TIMEOUT_MILLIS) {
                WatchStore.sendToPhone(applicationContext, Protocol.MSG_SYNC, ByteArray(0))
            }
        }
    }

    private companion object {
        const val SYNC_TIMEOUT_MILLIS = 10_000L
    }
}
