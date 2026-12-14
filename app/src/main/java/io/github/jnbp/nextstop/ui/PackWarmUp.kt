package io.github.jnbp.nextstop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import io.github.jnbp.nextstop.data.OsmStations
import kotlin.math.roundToInt

/**
 * rv82: the station data of the region the user is in (the tiles of its OpenStreetMap pack
 * around the position, where the app has the pack) is read once the app is open and the map
 * rests, not by the first search there (which waited for it, rv79) nor only once the map is
 * zoomed in at the place. Reading from the device only, no network; only while the app is on
 * screen ([AppVisibility]). Once per area of about ten kilometres ([warmUpCell]); tiles read
 * before are not read again (see OsmStations.ensureRegions).
 */
@Composable
internal fun PackWarmUp(osmLoaded: Boolean, position: Pair<Double, Double>?) {
    val cell = position?.let { warmUpCell(it) }
    LaunchedEffect(osmLoaded, cell) {
        val at = position ?: return@LaunchedEffect
        if (!osmLoaded) return@LaunchedEffect
        AppVisibility.awaitVisible()
        // As the map's own reading: in the first seconds of the map only once it rests (see MapQuiet).
        if (MapQuiet.fresh()) MapQuiet.awaitRest(PACK_WARM_UP_AFTER_SHOWN_MILLIS)
        OsmStations.ensureRegions(listOf(at))
    }
}

/** The area of about ten kilometres a position lies in, for one warm-up each (see PackWarmUp). */
internal fun warmUpCell(position: Pair<Double, Double>): Pair<Int, Int> =
    (position.first * 10).roundToInt() to (position.second * 10).roundToInt()

// As OSM_PACKS_AFTER_SHOWN_MILLIS of the map's reading.
private const val PACK_WARM_UP_AFTER_SHOWN_MILLIS = 3_000L
