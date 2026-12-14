package io.github.jnbp.nextstop.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import androidx.compose.runtime.compositionLocalOf
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.PickerMode
import io.github.jnbp.nextstop.data.walkMapStartsOpen
import io.github.jnbp.nextstop.data.FootPaths
import io.github.jnbp.nextstop.data.hasMeasuredChangeWay
import io.github.jnbp.nextstop.data.FootWay
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.OsmStations
import io.github.jnbp.nextstop.data.StationPaths
import io.github.jnbp.nextstop.data.wayParts
import io.github.jnbp.nextstop.data.SAME_SPOT_METERS
import io.github.jnbp.nextstop.data.WalkTargetKind
import io.github.jnbp.nextstop.data.routeMeters
import io.github.jnbp.nextstop.data.plainStopName
import io.github.jnbp.nextstop.data.walkDetails
import io.github.jnbp.nextstop.data.railChange
import io.github.jnbp.nextstop.data.shownWalkMinutes
import io.github.jnbp.nextstop.data.walkMinutesFor
import io.github.jnbp.nextstop.data.stopSpotMeters
import io.github.jnbp.nextstop.data.ChangeMapEnds
import io.github.jnbp.nextstop.data.OsmPlatform
import io.github.jnbp.nextstop.data.changeMapEnds
import io.github.jnbp.nextstop.data.changeMovesPlace
import io.github.jnbp.nextstop.data.ChangeMapKind
import io.github.jnbp.nextstop.data.changeMapKind
import io.github.jnbp.nextstop.ui.theme.AppColors

/*
 * The small maps of walks (see WalkMiniMap) as they stand in the journey detail and in the
 * companion: folded away behind a visible "Show map" button, unfolded as the setting
 * "Minikarte für Fußwege" says (#202). A folded map takes no picture of the map.
 */

/** The setting which small maps of walks start unfolded (#202); the next one by default. */
object WalkMapSetting {
    var mode by mutableStateOf(PickerMode.NextOpen)
        private set
    private var loaded = false

    /** The stored setting, read once per process. */
    fun load(context: Context): PickerMode {
        if (!loaded) {
            loaded = true
            mode = AppPrefs(context).walkMapsMode
        }
        return mode
    }

    fun update(context: Context, value: PickerMode) {
        loaded = true
        mode = value
        AppPrefs(context).walkMapsMode = value
    }
}

/**
 * Whether the walk of the small maps below is the next one (#202): on the detail page the first
 * walk, in the Live-Fahrt the next walk or change not yet over (see nextWalkKey). Null where the
 * page does not say: there "Nur nächste ausgeklappt" leaves the map folded.
 */
val LocalWalkMapNext = compositionLocalOf<Boolean?> { null }

/**
 * Whether a small map starts unfolded, by the setting and whether its walk is the next one
 * ([LocalWalkMapNext]); each map keeps its own state after that, until its walk becomes the next
 * one or stops being it, or the setting changes.
 */
@Composable
fun rememberWalkMapOpen(): androidx.compose.runtime.MutableState<Boolean> {
    val context = LocalContext.current
    val start = walkMapStartsOpen(WalkMapSetting.load(context), LocalWalkMapNext.current)
    return remember(start) { mutableStateOf(start) }
}

/**
 * The button that unfolds or folds a small map: a map icon, "Show map" or "Hide map" and
 * a chevron that turns; its width follows the label softly ([animateSize]; without, it takes
 * the width of its label at once, for measuring what it will need, see BlueWalkActions).
 */
@Composable
fun MapFoldButton(
    open: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    ground: Color = AppColors.Chip,
    ink: Color = AppColors.Ink,
    animateSize: Boolean = true,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(ground)
            .clickable(onClick = onToggle)
            .defaultMinSize(minHeight = 40.dp)
            .then(if (animateSize) Modifier.animateContentSize(Motion.settle()) else Modifier)
            .padding(start = 10.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        GlyphIcon(Glyph.Map, color = ink, size = 16.dp)
        Text(
            text = stringResource(if (open) R.string.walk_map_hide else R.string.walk_map_show),
            color = ink,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            maxLines = 1,
        )
        Chevron(open = open, color = ink)
    }
}

/**
 * [content] unfolded while [open], folding in and out softly (expand and fade in, shrink and fade
 * out); at once with animations off (animator scale 0, battery saver, reduced motion). Also the
 * fold of the connection tiles and of "Andere Wege ab hier" (#221).
 */
@Composable
fun MapFold(open: Boolean, content: @Composable () -> Unit) {
    val animate = rememberAnimationsOn()
    AnimatedVisibility(
        visible = open,
        enter = if (animate) expandVertically(Motion.settle()) + fadeIn(Motion.fadeIn()) else EnterTransition.None,
        exit = if (animate) shrinkVertically(Motion.settle()) + fadeOut(Motion.fadeOut()) else ExitTransition.None,
    ) {
        content()
    }
}

/**
 * A small map with its own fold button above it, for places without a walk card. The button
 * stands [indent] in from the start, in line with the text it belongs to; the map takes the
 * full width.
 */
@Composable
fun FoldedMap(modifier: Modifier = Modifier, indent: Dp = 0.dp, map: @Composable () -> Unit) {
    var open by rememberWalkMapOpen()
    Column(modifier = modifier.fillMaxWidth()) {
        MapFoldButton(open = open, onToggle = { open = !open }, modifier = Modifier.padding(start = indent))
        MapFold(open = open) {
            Box(modifier = Modifier.padding(top = 8.dp)) { map() }
        }
    }
}

/**
 * True when the change from [arriving] to [next] (with its walk leg [walk], null for none) shows
 * a small map in the blue change card: the walk's own or that of the change (see BlueChangeEntry).
 * For "Nur nächste ausgeklappt" (#202), to find the next walk with a map.
 */
fun changeHasMiniMap(arriving: Leg, next: Leg, walk: Leg?): Boolean = when {
    walk != null -> changeWalkMapKind(arriving, next, walk, java.time.Duration.between(walk.departure, walk.arrival).toMinutes()) != ChangeMapKind.None
    hasSpotWalkMap(arriving, next) -> true
    arriving.boardingSpot == null && arriving.alightingSpot == null && hasBoardingPositionMap(next) -> true
    else -> !hasBoardingPositionMap(next) && hasChangeMap(arriving, next)
}

/** True when [walk] has a way to draw as a small map: two points at least. */
fun hasWalkMap(walk: Leg): Boolean {
    val path = FootPaths.pathFor(walk)
    val target = walk.walkTarget?.position
    val points = if (target != null && path.lastOrNull() != target) path.size + 1 else path.size
    return points >= 2
}

/**
 * True when the change from [arriving] to [next] is a walk between two stop positions of
 * buses or trams without a walk leg of its own, far enough apart to show (see [SpotWalkMap]).
 */
fun hasSpotWalkMap(arriving: Leg, next: Leg): Boolean {
    if (arriving.walking || next.walking) return false
    val meters = stopSpotMeters(arriving, next) ?: return false
    return meters > SAME_SPOT_METERS
}

/**
 * The ends of the change from [arriving] to [next] for its small map (see [changeMapEnds]),
 * with the platform of a rail ride from OpenStreetMap where its way and stop position are not known.
 */
fun changeEndsOf(arriving: Leg, next: Leg): ChangeMapEnds? = changeMapEnds(
    arriving,
    next,
    alightPlatform = OsmStations.ridePlatforms(arriving, boarding = false).firstOrNull()?.let(::platformMiddle),
    boardPlatform = OsmStations.ridePlatforms(next, boarding = true).firstOrNull()?.let(::platformMiddle),
)

private fun platformMiddle(platform: OsmPlatform): Pair<Double, Double> =
    (platform.a.first + platform.b.first) / 2 to (platform.a.second + platform.b.second) / 2

/**
 * True when the change from [arriving] to [next], without a walk leg of its own, gets the small
 * map of [ChangeWalkMap]: the next ride is boarded elsewhere (see [changeMovesPlace]), as from a
 * bus stop in the street to a platform of the same name, and no map of two stop positions of
 * buses or trams ([hasSpotWalkMap]) shows it already.
 */
fun hasChangeMap(arriving: Leg, next: Leg): Boolean {
    if (arriving.walking || next.walking || hasSpotWalkMap(arriving, next)) return false
    if (OsmStations.samePlatform(arriving, next)) return false
    return changeMovesPlace(arriving, next, changeEndsOf(arriving, next))
}

/**
 * The small map of the change from [arriving] to [next] with the walk leg [walk] between them
 * (null for none, [walkMinutes] long), by [changeMapKind]: the walk's own, else the two stop
 * positions, else the change as known. Null where it shows none.
 */
fun changeWalkMapKind(arriving: Leg, next: Leg, walk: Leg?, walkMinutes: Long): ChangeMapKind = changeMapKind(
    arriving,
    next,
    changeEndsOf(arriving, next),
    walkMinutes = walkMinutes,
    walkHasMap = walk != null && hasWalkMap(walk),
    samePlatform = OsmStations.samePlatform(arriving, next),
)

/**
 * The way the small map of [kind] draws for the change from [arriving] to [next] with the walk
 * leg [walk] (see [ChangeMapOf]), else the walk's own way between them: what "Karte öffnen"
 * of that change hands to the big map (rv159, see WalkWayHandoff).
 */
fun changeCardWay(kind: ChangeMapKind, arriving: Leg, next: Leg, walk: Leg?): WalkWay? = when (kind) {
    ChangeMapKind.Walk -> walk?.let { legWalkWay(it, arriving to next) }
    ChangeMapKind.Spots -> spotsWay(arriving, next)
    ChangeMapKind.Change -> stationChangeWay(arriving, next)
    ChangeMapKind.None -> null
} ?: walk?.let { legWalkWay(it, arriving to next) }

/** Shows [way] on the big map, handed over as it is (see WalkWayHandoff); [fallback] alone where there is none. */
fun openWalkWay(way: WalkWay?, fallback: Leg?, onFocusWalk: (Leg) -> Unit) {
    (way?.let { WalkWayHandoff.hand(it) } ?: fallback)?.let(onFocusWalk)
}

/** The small map of [kind] for the change from [arriving] to [next] with the walk leg [walk] (see changeWalkMapKind). */
@Composable
fun ChangeMapOf(kind: ChangeMapKind, arriving: Leg, next: Leg, walk: Leg?, onFocusWalk: (Leg) -> Unit) {
    when (kind) {
        ChangeMapKind.Walk -> if (walk != null) WalkMap(walk, onFocusWalk, change = arriving to next)
        ChangeMapKind.Spots -> SpotWalkMap(arriving, next, onFocusWalk)
        ChangeMapKind.Change -> ChangeWalkMap(arriving, next, onFocusWalk)
        ChangeMapKind.None -> Unit
    }
}

/**
 * The small map of a change without a walk of its own between any two rides (see
 * [hasChangeMap]): from where [arriving] is left to where [next] is boarded, by the stop
 * positions, platforms or stops known (see [changeEndsOf]), along the real way on foot once it
 * is known, the straight line until then. A tap shows it on the full map.
 */
@Composable
fun ChangeWalkMap(arriving: Leg, next: Leg, onFocusWalk: (Leg) -> Unit) {
    // Drawn again once the real way on foot or the way through the station came in.
    val footVersion by FootPaths.version.collectAsState()
    val pathsVersion by StationPaths.version.collectAsState()
    val way = remember(arriving, next, footVersion, pathsVersion) { stationChangeWay(arriving, next) }
    AskWalkWay(way)
    WalkWayMiniMap(way, onFocusWalk)
}

/**
 * The small map of [walk] (see [WalkMiniMap]); a tap shows the walk on the full map. The last
 * walk of a journey ([toDestination], see walkEndsAtDestination) ends in the destination flag.
 */
@Composable
fun WalkMap(walk: Leg, onFocusWalk: (Leg) -> Unit, toDestination: Boolean = false, change: Pair<Leg, Leg>? = null) {
    // Drawn again once the real way on foot or the way through the station came in.
    val footVersion by FootPaths.version.collectAsState()
    val pathsVersion by StationPaths.version.collectAsState()
    val way = remember(walk, change, footVersion, pathsVersion) { legWalkWay(walk, change) }
    AskWalkWay(way)
    WalkWayMiniMap(way, onFocusWalk, destination = toDestination)
}

/**
 * The small map of a change between two stop positions of buses or trams without a walk of
 * its own: where [arriving] stops, where [next] leaves (each in the colour of its line, with
 * its "Pos." number) and the way on foot between them. A tap shows it on the full map.
 */
@Composable
fun SpotWalkMap(arriving: Leg, next: Leg, onFocusWalk: (Leg) -> Unit) {
    // Drawn again once the real way on foot came in.
    val footVersion by FootPaths.version.collectAsState()
    val way = remember(arriving, next, footVersion) { spotsWay(arriving, next) }
    AskWalkWay(way)
    WalkWayMiniMap(way, onFocusWalk)
}

/**
 * True when [ride], a bus or tram ride, starts at a known stop position of a stop with at least
 * three of them in OSM: worth a small map of the stop with the position to go to.
 */
fun hasBoardingPositionMap(ride: Leg): Boolean {
    if (ride.walking || (ride.product != "bus" && ride.product != "tram")) return false
    val spot = ride.boardingSpot ?: return false
    val anchor = ride.fromPlace?.position ?: spot.position
    return OsmStations.areasOf(ride.fromPlace?.id, ride.fromPlace?.name ?: ride.from, anchor).sumOf { it.positions.size } >= 3
}

/**
 * The small map of the stop where [ride] is boarded, for a stop of many stop positions (see
 * [hasBoardingPositionMap]): all its positions faint, the one of the ride highlighted in the
 * colour of its line with its number and lines, and the way there on foot from [from] (where
 * the previous ride ended, the user, else the stop's own point). A tap shows that way on the
 * full map. Nothing where the position is not known.
 */
@Composable
fun BoardingPositionMap(ride: Leg, from: Pair<Double, Double>?, onFocusWalk: (Leg) -> Unit) {
    // Drawn again once the real way on foot came in.
    val footVersion by FootPaths.version.collectAsState()
    val way = remember(ride, from, footVersion) { boardingWay(ride, from) }
    AskWalkWay(way)
    WalkWayMiniMap(way, onFocusWalk)
}




/**
 * The small note on a walk drawn as the straight line because no real way on foot is known
 * for it ("Luftlinie"), so the line is not taken for the way to go.
 */
@Composable
fun StraightLineNote(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.walk_straight_line),
        color = AppColors.Muted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(AppColors.Chip)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/**
 * "Zu Pos. 9 gehen · ca. 2 min" for [ride] before it is boarded, at a stop of many stop
 * positions (see [hasBoardingPositionMap]): from where the ride before it in [journey] ends,
 * else from the stop's own point, by the way on foot where known. Nothing otherwise.
 */
@Composable
fun BoardingPositionHint(ride: Leg, journey: io.github.jnbp.nextstop.data.Journey?, color: Color, modifier: Modifier = Modifier) {
    if (!hasBoardingPositionMap(ride)) return
    val spot = ride.boardingSpot ?: return
    val label = spot.label ?: return
    val legs = journey?.legs.orEmpty()
    val previous = legs.indexOfFirst { it === ride }.takeIf { it > 0 }?.let { legs[it - 1] }
    val from = previous?.takeIf { !it.walking }?.let { it.path.lastOrNull() ?: it.toPlace?.position } ?: ride.fromPlace?.position
    val footVersion by FootPaths.version.collectAsState()
    // The way on foot is asked for here as well: the trip map draws it to the position.
    LaunchedEffect(from, spot) { from?.let { FootPaths.wantWay(it, spot.position) } }
    val minutes = remember(from, spot, footVersion) {
        from?.let { boardingWay(ride, it)?.let { way -> walkMinutesFor(routeMeters(way.path)) } } ?: 0L
    }
    Text(
        text = if (minutes > 0) {
            stringResource(R.string.go_to_pos_minutes, label, minutes.toInt())
        } else {
            stringResource(R.string.go_to_pos, label)
        },
        color = color,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        maxLines = 1,
        modifier = modifier,
    )
}

/** Asks for the way on foot of [way] at once, whatever page its small map is on (not for a change whose measured way is known). */
@Composable
private fun AskWalkWay(way: WalkWay?) {
    if (way == null) return
    if (way.kind == WalkWayKind.Leg) {
        LaunchedEffect(way.walk) { if (wantsFootWay(way)) FootPaths.wantWalk(way.walk) }
    } else {
        val ends = remember(way) { footWayEnds(way) }
        LaunchedEffect(ends) { ends?.let { FootPaths.wantWay(it.first, it.second) } }
    }
}

/**
 * The small map of [way] (see WalkShape: the same way, ends and details as the big map shows
 * for it) and the line of text below it; a tap shows it on the big map. A walk to the
 * destination ([destination]) ends in its badge.
 */
@Composable
internal fun WalkWayMiniMap(way: WalkWay?, onFocusWalk: (Leg) -> Unit, destination: Boolean = false) {
    if (way == null) return
    val shape = remember(way) { walkShapeOf(way) }
    val broken = rememberBrokenLifts(shape.details)
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth()) {
        WalkMiniMap(
            path = shape.path,
            target = shape.target,
            targetLabel = shape.targetLabel?.let { walkEndLabelText(it) },
            onClick = { onFocusWalk(WalkWayHandoff.hand(way)) },
            startLabel = shape.startLabel?.let { walkEndLabelText(it) },
            startColor = shape.startRide?.let { lineColor(it).toArgb() },
            targetColor = shape.targetRide?.let { lineColor(it).toArgb() },
            startLines = shape.startLines,
            targetLines = shape.targetLines,
            straight = way.straight,
            details = shape.details,
            brokenLifts = broken,
            targetIsPosition = shape.targetIsPosition,
            destination = destination,
            segments = shape.segments,
        )
        val summary = remember(shape, broken) {
            walkSummaryText(context, shape.details, shape.summaryPos, shape.minutes, broken, targetName = shape.targetName, wayParts = shape.wayParts)
        }
        WalkSummaryLine(summary, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
    }
}

/** The text of [label] on a map: "4", "Gl. 5", or the entrance's word. */
@Composable
internal fun walkEndLabelText(label: WalkEndLabel): String = when (label) {
    is WalkEndLabel.Text -> label.text
    is WalkEndLabel.Track -> stringResource(R.string.r30w_track, label.ref)
    WalkEndLabel.Entrance -> stringResource(R.string.walk_minimap_entrance)
}
