package io.github.jnbp.nextstop.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.ChangePosition
import io.github.jnbp.nextstop.data.ChangePositions
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.OsmStations
import io.github.jnbp.nextstop.data.SAME_SPOT_METERS
import io.github.jnbp.nextstop.data.StationPaths
import io.github.jnbp.nextstop.data.Stopover
import io.github.jnbp.nextstop.data.samePlatformByNumbers
import io.github.jnbp.nextstop.data.stopSpotMeters
import io.github.jnbp.nextstop.data.stopSpotNeed
import io.github.jnbp.nextstop.ui.theme.AppColors

/** Whether boarding hints are shown at all; follows the setting and is set from it at start. */
val boardingHintsOn = mutableStateOf(true)

/** "Board in the middle" and the like, outside of Compose; softer for an estimate. */
fun carriageText(context: Context, position: ChangePosition): String = context.getString(carriageTextId(position))

/**
 * The hint for before boarding, with the line it leads to: "Board at the front – short way to
 * the S2". Outside of Compose. On the same platform, where to board does not matter: the
 * change itself says so (see [changeText]). [nextProduct] names a bus or tram as such.
 */
fun boardingText(context: Context, position: ChangePosition, nextLine: String?, nextProduct: String? = null): String? {
    if (position.samePlatform) return null
    val line = nextLine?.trim().orEmpty()
    if (line.isEmpty()) return carriageText(context, position)
    val way = when (nextProduct) {
        "bus" -> R.string.carriage_short_way_bus
        "tram" -> R.string.carriage_short_way_tram
        else -> R.string.carriage_short_way
    }
    return context.getString(way, carriageText(context, position), line)
}

/** "Same platform – change right here to the S85", outside of Compose. */
fun samePlatformText(context: Context, nextLine: String?): String {
    val line = nextLine?.trim().orEmpty()
    return if (line.isEmpty()) {
        context.getString(R.string.carriage_same_platform_change)
    } else {
        context.getString(R.string.carriage_same_platform_to, line)
    }
}

/**
 * What to know at the change itself from [arriving] to [next], outside of Compose: only the
 * same platform (by the platform numbers or the dataset). Where to board was said before.
 * Null otherwise, and for staying on board.
 */
fun changeText(context: Context, arriving: Leg, next: Leg, walkMinutes: Long = 0): String? {
    if (arriving.tripId != null && arriving.tripId == next.tripId) return null
    val line = shortLine(next.line)
    if (walkMinutes <= 0 && samePlatformByNumbers(arriving, next)) return samePlatformText(context, line)
    val position = changePositionOf(arriving, next) ?: return null
    return if (position.samePlatform) samePlatformText(context, line) else null
}

private fun carriageTextId(position: ChangePosition): Int = when {
    position.samePlatform -> R.string.carriage_same_platform
    position.estimated && position.part == 0 -> R.string.carriage_rear_estimated
    position.estimated && position.part == 2 -> R.string.carriage_front_estimated
    position.estimated -> R.string.carriage_middle_estimated
    position.part == 0 -> R.string.carriage_rear
    position.part == 2 -> R.string.carriage_front
    else -> R.string.carriage_middle
}

/** Loads the dataset of change positions for a composable; true once it can be asked. */
@Composable
private fun changePositionsReady(): Boolean {
    val context = LocalContext.current
    var ready by remember { mutableStateOf(ChangePositions.loaded) }
    LaunchedEffect(Unit) {
        if (!ready) {
            ChangePositions.load(context)
            ready = true
        }
    }
    return ready
}

/**
 * Loads the stations of OpenStreetMap for a composable (the app loads them at its start; this
 * only waits for that, or loads them where nothing else has yet): the generation of the data
 * once it can be asked, null before. A hint worked out before would stay without the map
 * estimate (see [geometryPosition]) for as long as its rides do not change.
 */
@Composable
private fun osmStationsGeneration(): Int? {
    val context = LocalContext.current
    var ready by remember { mutableStateOf(OsmStations.loaded) }
    LaunchedEffect(Unit) {
        if (!ready) {
            OsmStations.load(context)
            ready = true
        }
    }
    val generation by OsmStations.generations.collectAsState()
    return if (ready) generation else null
}

/**
 * Where to board [arriving] for a short change to [next], shown where the traveller boards
 * it: a drawn train with the zone to board in the colour of the line, and "Board in the
 * middle – short way to the S46". [arrivingBeyond] and [nextBefore] are the stops the two
 * vehicles call at after and before the change, where their runs are known (see
 * [changeQuery]). [onBlue] draws it for the blue banner of a trip. The dataset decides where
 * it has a record, else the map (see [boardingPositionOf]); an estimate is shown a little
 * quieter. Shows nothing where neither knows or the change is on the same platform (the
 * change says so), for a bus or tram to get off, for a change that is already missed by the
 * live times ([walkMinutes] on foot between the two, see boardingHintHolds), and while the setting is off.
 */
@Composable
fun CarriageHint(
    arriving: Leg,
    next: Leg,
    modifier: Modifier = Modifier,
    arrivingStops: List<Stopover> = arriving.stopovers,
    nextStops: List<Stopover> = next.stopovers,
    arrivingBeyond: Stopover? = null,
    nextBefore: Stopover? = null,
    onBlue: Boolean = false,
    walkMinutes: Long = 0,
) {
    if (!boardingHintsOn.value) return
    if (arriving.walking || next.walking || arriving.product in ROAD_PRODUCTS) return
    if (arriving.tripId != null && arriving.tripId == next.tripId) return
    // A change that is missed by the live times (or whose connection is cancelled) needs no place to board for it.
    if (!io.github.jnbp.nextstop.data.boardingHintShown(arriving, next, walkMinutes)) return
    if (samePlatformByNumbers(arriving, next)) return
    // The record of the dataset wins over the map: wait for both before deciding.
    if (!changePositionsReady()) return
    val osm = osmStationsGeneration() ?: return
    // A way of a change read since (platforms side by side, see BoardingWays) asks again.
    val ways by StationPaths.version.collectAsState()
    val position = remember(arriving, next, arrivingStops, nextStops, arrivingBeyond, nextBefore, osm, ways) {
        boardingPositionOf(arriving, next, arrivingStops, nextStops, arrivingBeyond, nextBefore)
    } ?: return
    if (position.samePlatform) return
    val context = LocalContext.current
    val text = boardingText(context, position, shortLine(next.line), next.product) ?: return
    HintRow(arriving = arriving, part = position.part, estimated = position.estimated, text = text, onBlue = onBlue, modifier = modifier)
}

/**
 * The hint of [CarriageHint] in a few words ("Board at the front"), for the one line of the
 * compact blue box of the companion; null wherever [CarriageHint] shows nothing.
 */
@Composable
internal fun shortCarriageHint(arriving: Leg, next: Leg): String? {
    val position = shortCarriagePosition(arriving, next) ?: return null
    return carriageText(LocalContext.current, position)
}

/** Where to board [arriving] for the change to [next], as [shortCarriageHint] decides it; null where it says nothing. */
@Composable
internal fun shortCarriagePosition(arriving: Leg, next: Leg, walkMinutes: Long = 0): ChangePosition? {
    if (!boardingHintsOn.value) return null
    if (arriving.walking || next.walking || arriving.product in ROAD_PRODUCTS) return null
    if (arriving.tripId != null && arriving.tripId == next.tripId) return null
    if (!io.github.jnbp.nextstop.data.boardingHintShown(arriving, next, walkMinutes)) return null
    if (samePlatformByNumbers(arriving, next)) return null
    if (!changePositionsReady()) return null
    val osm = osmStationsGeneration() ?: return null
    val ways by StationPaths.version.collectAsState()
    val position = remember(arriving, next, osm, ways) { boardingPositionOf(arriving, next) } ?: return null
    if (position.samePlatform) return null
    return position
}

/**
 * The small drawn train of [CarriageHint] alone, for the compact blue box of the companion
 * (#89): the third to board ([position]) of [arriving] filled, in the colours for the blue ground.
 */
@Composable
internal fun CarriageMark(arriving: Leg, position: ChangePosition) {
    TrainGraphic(
        part = position.part,
        segments = segmentsOf(arriving.product),
        line = AppColors.OnBlue,
        body = AppColors.OnBlue.copy(alpha = 0.14f),
        tint = Color.Transparent,
        zoneAlpha = if (position.estimated) 0.55f else 1f,
    )
}

/**
 * What to know at the change from [arriving] to [next] itself, with [walkMinutes] on foot
 * between them: "Same platform – change right here to the S85" where both platform numbers
 * at the station agree, the dataset says so or, without a record of it and with no walk
 * between, OpenStreetMap has both on one platform (see [samePlatformByMap]); between two
 * buses or trams whose stop positions OpenStreetMap knows, "Same stop" or how far the other stop position is (see
 * [stopSpotMeters]). Where to board was said at the ride before; nothing else is shown here.
 * Nothing for staying on board and while the setting is off.
 */
@Composable
fun ChangeHint(
    arriving: Leg,
    next: Leg,
    modifier: Modifier = Modifier,
    walkMinutes: Long = 0,
    arrivingStops: List<Stopover> = arriving.stopovers,
    nextStops: List<Stopover> = next.stopovers,
    arrivingBeyond: Stopover? = null,
    nextBefore: Stopover? = null,
    onBlue: Boolean = false,
) {
    if (!boardingHintsOn.value) return
    if (arriving.tripId != null && arriving.tripId == next.tripId) return
    val context = LocalContext.current
    val line = shortLine(next.line)
    // Between two stop positions of buses or trams: the same stop, or the way to the other one.
    val spotMeters = if (walkMinutes <= 0 && stopSpotNeed(arriving, next) != null) stopSpotMeters(arriving, next) else null
    if (spotMeters != null) {
        val text = if (spotMeters <= SAME_SPOT_METERS) {
            if (line.isNullOrBlank()) context.getString(R.string.change_same_stop) else context.getString(R.string.change_same_stop_to, line)
        } else {
            // Rounded to 10 m: the positions are not more precise than that.
            val meters = (((spotMeters + 5.0) / 10.0).toInt() * 10).coerceAtLeast(10)
            val number = next.boardingSpot?.label
            if (number == null) context.getString(R.string.change_stop_walk, meters) else context.getString(R.string.change_stop_walk_pos, meters, number)
        }
        HintRow(arriving = arriving, part = null, estimated = false, text = text, onBlue = onBlue, modifier = modifier, glyph = spotMeters <= SAME_SPOT_METERS)
        return
    }
    if (walkMinutes <= 0 && samePlatformByNumbers(arriving, next)) {
        HintRow(arriving = arriving, part = null, estimated = false, text = samePlatformText(context, line), onBlue = onBlue, modifier = modifier)
        return
    }
    val query = remember(arriving, next, arrivingStops, nextStops, arrivingBeyond, nextBefore) {
        changeQuery(arriving, next, arrivingStops, nextStops, arrivingBeyond, nextBefore)
    } ?: return
    if (!changePositionsReady()) return
    val position = remember(query) { ChangePositions.find(query)?.checkedFor(arriving, next) }
    // Without a record, one platform by the map: an island with both tracks (see samePlatformByMap).
    val osm = if (position == null && walkMinutes <= 0) osmStationsGeneration() else null
    val byMap = remember(arriving, next, osm) { osm != null && samePlatformByMap(arriving, next) != null }
    if (position?.samePlatform == true || (position == null && byMap)) {
        HintRow(arriving = arriving, part = null, estimated = false, text = samePlatformText(context, line), onBlue = onBlue, modifier = modifier)
    }
}

/**
 * One hint: the drawn train (none for [part] null, the same platform) and its text beside it.
 * An [estimated] hint is a little quieter: a paler ground and zone and a lighter text.
 */
@Composable
private fun HintRow(arriving: Leg, part: Int?, estimated: Boolean, text: String, onBlue: Boolean, modifier: Modifier, glyph: Boolean = true) {
    val line = if (arriving.cancelled) AppColors.Rail else lineColor(arriving)
    val ink = if (onBlue) AppColors.OnBlue else AppColors.Ink
    val ground = when {
        onBlue -> AppColors.OnBlue.copy(alpha = if (estimated) 0.10f else 0.16f)
        else -> line.copy(alpha = if (estimated) 0.06f else 0.10f)
    }
    Row(
        modifier = modifier
            .clearAndSetSemantics { contentDescription = text }
            .clip(RoundedCornerShape(12.dp))
            .background(ground)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (part != null) {
            TrainGraphic(
                part = part,
                segments = segmentsOf(arriving.product),
                line = if (onBlue) AppColors.OnBlue else line,
                body = if (onBlue) AppColors.OnBlue.copy(alpha = 0.14f) else AppColors.Card,
                tint = if (onBlue) Color.Transparent else line.copy(alpha = 0.22f),
                zoneAlpha = if (estimated) 0.55f else 1f,
            )
        } else if (glyph) {
            SamePlatformGlyph(color = if (onBlue) AppColors.OnBlue else line, quiet = if (onBlue) AppColors.OnBlue.copy(alpha = 0.7f) else AppColors.Muted)
        }
        Text(
            text = text,
            color = if (estimated) ink.copy(alpha = 0.85f) else ink,
            fontWeight = if (estimated) FontWeight.SemiBold else FontWeight.Bold,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            maxLines = LocalHintRowMaxLines.current,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * How many lines the text of a boarding hint may take before it is cut: two in the classic
 * views; the compact ride card lets it wrap on, it never cuts the hint (#236).
 */
val LocalHintRowMaxLines = androidx.compose.runtime.staticCompositionLocalOf { 2 }

/** How many segments the train of [product] is drawn with: an S-Bahn as four, other trains as three. */
private fun segmentsOf(product: String): Int = when (product) {
    "suburban" -> 4
    else -> 3
}

/**
 * A minimal train running to the right: one capsule with a softly rounded rear and a fully
 * rounded front, split by thin gaps into [segments]. The segments of the third at [part]
 * (0 rear, 1 middle, 2 front) are filled in [line], the others in a light [tint] of it over
 * [body]. [zoneAlpha] below 1 pales the whole train for an estimate.
 */
@Composable
private fun TrainGraphic(
    part: Int,
    segments: Int,
    line: Color,
    body: Color,
    tint: Color,
    zoneAlpha: Float,
) {
    Canvas(modifier = Modifier.size(width = 64.dp, height = 16.dp)) {
        val top = 3.dp.toPx()
        val bottom = size.height - 3.dp.toPx()
        val height = bottom - top
        val gap = 1.5.dp.toPx()
        val segment = (size.width - gap * (segments - 1)) / segments
        // The segments of the third to board: those whose middle lies in it.
        val picked = (0 until segments).filter { index ->
            val middle = (index + 0.5f) / segments
            when (part) {
                0 -> middle < 1f / 3f
                2 -> middle > 2f / 3f
                else -> middle in (1f / 3f)..(2f / 3f)
            }
        }.ifEmpty { listOf(if (part == 0) 0 else if (part == 2) segments - 1 else segments / 2) }.toSet()
        val rear = CornerRadius(3.dp.toPx())
        val front = CornerRadius(height / 2f)
        val shape = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(0f, top, size.width, bottom),
                    topLeft = rear,
                    topRight = front,
                    bottomRight = front,
                    bottomLeft = rear,
                ),
            )
        }
        clipPath(shape) {
            for (index in 0 until segments) {
                val left = index * (segment + gap)
                val inZone = index in picked
                if (inZone) {
                    drawRect(line.copy(alpha = zoneAlpha), topLeft = Offset(left, top), size = Size(segment, height))
                } else {
                    drawRect(body.copy(alpha = body.alpha * zoneAlpha), topLeft = Offset(left, top), size = Size(segment, height))
                    drawRect(tint.copy(alpha = tint.alpha * zoneAlpha), topLeft = Offset(left, top), size = Size(segment, height))
                }
            }
        }
    }
}

/** Two trains on either side of one platform: the sign for a change across the same platform. */
@Composable
private fun SamePlatformGlyph(color: Color, quiet: Color) {
    Canvas(modifier = Modifier.size(width = 30.dp, height = 20.dp)) {
        val pill = 5.dp.toPx()
        val radius = CornerRadius(pill / 2f)
        drawRoundRect(color = color.copy(alpha = 0.35f), topLeft = Offset(1.dp.toPx(), 2.dp.toPx()), size = Size(size.width - 2.dp.toPx(), pill), cornerRadius = radius)
        drawRoundRect(color = color, topLeft = Offset(1.dp.toPx(), size.height - 2.dp.toPx() - pill), size = Size(size.width - 2.dp.toPx(), pill), cornerRadius = radius)
        val mid = size.height / 2f
        drawLine(quiet, Offset(2.dp.toPx(), mid), Offset(size.width - 2.dp.toPx(), mid), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
    }
}

/** "Board at the rear – short way to exit B", outside of Compose; null where it is not known. */
fun destinationText(context: Context, journey: Journey): String? {
    val (_, position) = destinationPositionOf(journey) ?: return null
    if (position.samePlatform) return null
    // OSM names often start with the word themselves ("Ausgang Nord"): said once (#240).
    val exit = journey.legs.lastOrNull()?.walkExit?.label?.let { io.github.jnbp.nextstop.data.doorLabelWithoutWord(it) }?.takeIf { it.isNotEmpty() }
    return if (exit != null) {
        context.getString(R.string.carriage_short_way_exit, carriageText(context, position), exit)
    } else {
        context.getString(R.string.carriage_short_way_out, carriageText(context, position))
    }
}

/**
 * Where to board the last ride of [journey] to a place for the shortest way out (see
 * [destinationPositionOf]), drawn like the hint of a change; shown where that ride is boarded.
 * Nothing for any other ride, without the hint, and while the setting is off.
 */
@Composable
fun DestinationHint(journey: Journey, ride: Leg, modifier: Modifier = Modifier, onBlue: Boolean = false) {
    if (!boardingHintsOn.value) return
    if (ride.walking || ride.product in ROAD_PRODUCTS) return
    if (journey.legs.lastOrNull { !it.walking } !== ride) return
    val context = LocalContext.current
    // The way out is estimated from the map alone: wait for it.
    val osm = osmStationsGeneration() ?: return
    val found = remember(journey, osm) { destinationPositionOf(journey) } ?: return
    val text = remember(journey, found, osm) { destinationText(context, journey) } ?: return
    HintRow(arriving = ride, part = found.second.part, estimated = found.second.estimated, text = text, onBlue = onBlue, modifier = modifier)
}
