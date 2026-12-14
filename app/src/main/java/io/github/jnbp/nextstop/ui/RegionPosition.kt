package io.github.jnbp.nextstop.ui

import android.content.Context
import android.os.SystemClock
import io.github.jnbp.nextstop.data.regionPosition
import io.github.jnbp.nextstop.ui.companion.RecentOwnPosition
import io.github.jnbp.nextstop.widget.lastKnownLocation

/*
 * rv89: the one position the regions go by (the step "Deine Region", the page "Regionen & Daten",
 * the line on the start page): the app's own fresh fix, else the last fix any app got. Nothing
 * is asked of the phone for it (getLastKnownLocation only), so it may be read every few seconds
 * while a page is on screen. The rule: regionPosition in data/RegionOverview.kt.
 */
internal object RegionPosition {
    /** How often a page on screen looks again (a fix that comes later, a permission given later). */
    const val LOOK_MILLIS = 5_000L

    fun read(context: Context): Pair<Double, Double>? {
        val now = SystemClock.elapsedRealtime()
        val last = lastKnownLocation(context)
        val lastAge = last?.let { (SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos) / 1_000_000 }
        return regionPosition(
            own = RecentOwnPosition.position,
            ownAgeMillis = now - RecentOwnPosition.atMillis,
            lastKnown = last?.let { it.latitude to it.longitude },
            lastKnownAgeMillis = lastAge,
        )
    }
}
