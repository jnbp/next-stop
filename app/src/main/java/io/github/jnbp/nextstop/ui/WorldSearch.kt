package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.Departure
import io.github.jnbp.nextstop.data.RoutingSource
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransitSource
import io.github.jnbp.nextstop.data.foreignOffsets
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.ZoneId

/*
 * rv106: Next Stop worldwide. The search for places knows what it is about besides the user's
 * own position ([searchAnchorFor]), and a departures board abroad says that its times are the
 * stop's local time ([BoardZoneHint]).
 */

/**
 * The place a search of [mode] is about besides the user's position: the destination while the
 * start is searched, the start while the destination (or a stop on the way) is, the middle of
 * the map ([mapCenter]) for a search on the map; null for the others. RoutingSource takes it
 * only where it lies far abroad of the user (see searchRegionWith).
 */
internal fun searchAnchorFor(mode: SearchMode, origin: Stop?, destination: Stop?, mapCenter: Pair<Double, Double>?): Pair<Double, Double>? =
    when (mode) {
        SearchMode.Origin -> destination?.position
        SearchMode.Destination, SearchMode.Via -> origin?.position
        SearchMode.MapPlace -> mapCenter
        else -> null
    }

/** Hands [anchor] to the search of [source] while the panel is shown, and takes it back after. */
@Composable
internal fun SearchAnchorEffect(source: TransitSource, anchor: Pair<Double, Double>?) {
    DisposableEffect(source, anchor) {
        val routing = source as? RoutingSource
        routing?.searchAnchor = anchor
        onDispose { if (routing?.searchAnchor == anchor) routing?.searchAnchor = null }
    }
}

/**
 * The offsets of the times of a departures board that are not the phone's time ("UTC+9"), each
 * once; empty where the board is on the phone's clock (at home, always).
 */
internal fun boardForeignOffsets(departures: List<Departure>, device: ZoneId): List<String> =
    foreignOffsets(departures.mapNotNull { it.time ?: it.plannedTime }.take(BOARD_ZONE_SAMPLE), device)

// The first rows tell the stop's offset; a board does not cross a change of the clocks often.
private const val BOARD_ZONE_SAMPLE = 6

/** "Zeiten in Ortszeit der Haltestelle (UTC+9)" under a board abroad; nothing on the phone's time. */
@Composable
internal fun BoardZoneHint(departures: List<Departure>, modifier: Modifier = Modifier) {
    val offsets = remember(departures) { boardForeignOffsets(departures, ZoneId.systemDefault()) }
    if (offsets.isEmpty()) return
    Text(
        text = stringResource(R.string.rv106_board_local_time, offsets.joinToString(", ")),
        color = AppColors.Muted,
        fontSize = 11.sp,
        modifier = modifier.testTag(UiTags.BOARD_ZONE_HINT).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}
