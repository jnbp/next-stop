package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import io.github.jnbp.nextstop.data.FootPaths
import io.github.jnbp.nextstop.data.StationPaths
import io.github.jnbp.nextstop.data.WalkDetails
import io.github.jnbp.nextstop.ui.theme.AppColors
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

/*
 * The big map of a walk (WalkFocus) with what OpenStreetMap knows along it, whatever the zoom
 * and the settings of the map's own detail layers: the other stop positions of the stops at
 * its ends as small pale dots with "Pos. 3", the stop position it leads to (and the one it
 * starts at) as the pin "Pos. 4" with its line chips, the entrances and exits it passes with
 * their letters, and the lifts and escalators on its way. Drawn by the same code as the small
 * map of the walk (WalkMarks), so both show the same; over the map like the journey's labels,
 * placed anew whenever the camera moved.
 */

/**
 * The details of a walk ([details], see walkDetails) over [map]; [brokenLifts] in red. A walk
 * that ends at the destination's badge ([badgeAt]) moves its signs off the badge (#181c).
 */
@Composable
internal fun WalkDetailsOverlay(
    map: MapLibreMap,
    cameraTick: () -> Int,
    details: WalkDetails,
    brokenLifts: List<Pair<Double, Double>> = emptyList(),
    badgeAt: Pair<Double, Double>? = null,
    endPins: List<PositionPin>? = null,
    endMarks: List<WalkEndMark> = emptyList(),
) {
    if (details.isEmpty && endPins.isNullOrEmpty() && endMarks.isEmpty()) return
    val accent = AppColors.Blue.toArgb()
    // The pins of the ends as the small map draws them where given (see FocusedWalkOverlay), else those OSM knows.
    val pins = endPins ?: remember(details, accent) {
        listOfNotNull(details.start, details.target).map { position ->
            PositionPin(position.position, position.pos, position.lines, pinColor(position.lines, position.position, accent))
        }
    }
    Canvas(modifier = Modifier.fillMaxSize()) {
        // Read so the marks are placed anew when the camera moved.
        cameraTick()
        if (!MapAlive.alive(map)) return@Canvas
        val pixel: (Pair<Double, Double>) -> Pair<Float, Float> = { point ->
            val at = map.projection.toScreenLocation(LatLng(point.first, point.second))
            at.x to at.y
        }
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            drawWalkUnder(native, details, density, skip = pins.map { it.point }, pixel = pixel)
            drawWalkOver(native, details, brokenLifts, density, pins, badge = badgeAt, badgeRadiusDp = DESTINATION_BADGE_RADIUS_DP, pixel = pixel)
            for (mark in endMarks) {
                val (x, y) = pixel(mark.point)
                drawEndMark(native, x, y, mark.label, mark.color, density)
            }
        }
    }
}

/** The mark of an end of a walk that is no stop position: [label] ("Gl. 5") in [color] at [point] (see drawEndMark). */
data class WalkEndMark(val point: Pair<Double, Double>, val label: String?, val color: Int)

/**
 * The walk in focus on the big map ([focus]) with what lies along it and its ends, taken from
 * its way (see focusedWalkWay, WalkShape): the same way, platform labels ("Gl. 5"), stop
 * position pins and details as the small map it was opened from. [badgeAt]: see WalkDetailsOverlay.
 */
@Composable
internal fun FocusedWalkOverlay(map: MapLibreMap, cameraTick: () -> Int, focus: WalkFocus, badgeAt: Pair<Double, Double>? = null) {
    val footVersion by FootPaths.version.collectAsState()
    val pathsVersion by StationPaths.version.collectAsState()
    val shape = remember(focus, footVersion, pathsVersion) { walkShapeOf(focusWay(focus)) }
    val broken = rememberBrokenLifts(shape.details)
    val startText = shape.startLabel?.let { walkEndLabelText(it) }
    val targetText = shape.targetLabel?.let { walkEndLabelText(it) }
    val startColor = shape.startRide?.let { lineColor(it).toArgb() }
    val targetColor = shape.targetRide?.let { lineColor(it).toArgb() }
    val accent = AppColors.Blue.toArgb()
    val walkColor = AppColors.Ink.toArgb()
    val ends = remember(shape, startText, targetText, startColor, targetColor, accent, walkColor, badgeAt) {
        walkEnds(shape, startText, targetText, startColor, targetColor, accent, walkColor, destination = badgeAt != null)
    }
    WalkDetailsOverlay(
        map = map,
        cameraTick = cameraTick,
        details = shape.details,
        brokenLifts = broken,
        badgeAt = badgeAt,
        endPins = ends?.first,
        endMarks = ends?.second.orEmpty(),
    )
}

/**
 * The pins and marks of the ends of [shape], as the small map draws them (see WalkMiniMap): a
 * start with the colour of its ride as a stop position pin, else its label as a mark; a target
 * that is a stop position as its pin, else its label as a mark; no target mark at the
 * destination's badge ([destination]). Null where the way has no two points.
 */
internal fun walkEnds(
    shape: WalkShape,
    startText: String?,
    targetText: String?,
    startColor: Int?,
    targetColor: Int?,
    accent: Int,
    walkColor: Int,
    destination: Boolean,
): Pair<List<PositionPin>, List<WalkEndMark>>? {
    val points = shape.points
    if (points.size < 2) return null
    val pins = ArrayList<PositionPin>()
    val marks = ArrayList<WalkEndMark>()
    if (startColor != null) {
        pins.add(PositionPin(points.first(), startText?.takeIf { it.isNotBlank() }, shape.startLines, startColor))
    } else if (startText != null) {
        marks.add(WalkEndMark(points.first(), startText.takeIf { it.isNotBlank() }, walkColor))
    }
    if (!destination) {
        if (shape.targetIsPosition) {
            val color = targetColor ?: pinColor(shape.targetLines, points.last(), accent)
            pins.add(PositionPin(points.last(), targetText?.takeIf { it.isNotBlank() }, shape.targetLines, color))
        } else if (targetText != null) {
            marks.add(WalkEndMark(points.last(), targetText.takeIf { it.isNotBlank() }, targetColor ?: accent))
        }
    }
    return pins to marks
}
