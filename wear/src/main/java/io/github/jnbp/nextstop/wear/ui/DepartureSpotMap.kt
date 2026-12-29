package io.github.jnbp.nextstop.wear.ui

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.ChangeMap
import io.github.jnbp.nextstop.wear.data.ChangeMapFit
import io.github.jnbp.nextstop.wear.data.CourseLoader
import io.github.jnbp.nextstop.wear.data.Departure
import io.github.jnbp.nextstop.wear.data.MapImageRequest
import io.github.jnbp.nextstop.wear.data.MapImageStatus
import io.github.jnbp.nextstop.wear.data.Place
import io.github.jnbp.nextstop.wear.data.Position
import io.github.jnbp.nextstop.wear.data.WebMercator
import io.github.jnbp.nextstop.wear.data.changeMapFit
import io.github.jnbp.nextstop.wear.data.currentPosition
import io.github.jnbp.nextstop.wear.data.departureSpot
import io.github.jnbp.nextstop.wear.data.spotFrame
import io.github.jnbp.nextstop.wear.data.spotMetres
import io.github.jnbp.nextstop.wear.data.spotWalkMinutes
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/*
 * Where exactly a departure leaves (r33wear, "Abfahrtsposition"): the map picture of the phone
 * (the same layer as the map of stops and the changes, see MapImageLayer) centred on its stop
 * position, a green marker there (the stop itself where the position is unknown), the user as a
 * blue dot with a dashed line of the way, the crown zooms (see MapCrownZoom). On top the line, its
 * platform and its minutes; at the foot the walk.
 */

/** The map of where [departure] leaves [stop]; see the file's comment. */
@Composable
fun DepartureSpotScreen(stop: Place?, departure: Departure?) {
    val context = LocalContext.current
    val ambient = rememberPageAmbient()
    val resumed by AppForeground.resumed.collectAsState()
    // rv142: "Karte heller anzeigen" while the map is in front and not in always-on.
    MapBrightnessEffect(ambient)
    // The phone's stop position where the board came without one (a board of BVG on the watch).
    var asked by remember(departure) { mutableStateOf<Pair<Double, Double>?>(null) }
    LaunchedEffect(departure, stop) {
        if (departure == null || stop == null || departure.spot != null) return@LaunchedEffect
        asked = try {
            CourseLoader.spot(context, stop, departure)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
    // The user while the page is in front (never in always-on: the battery rule).
    var own by remember { mutableStateOf<Position?>(null) }
    LaunchedEffect(resumed, ambient) {
        if (!resumed || ambient) return@LaunchedEffect
        while (true) {
            try {
                currentPosition(context)?.let { own = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // No position: the map shows the departure alone.
            }
            delay(OWN_REFRESH_MILLIS)
        }
    }
    val spot = departure?.let { departureSpot(it, stop, asked) }
    if (departure == null || spot == null) {
        ScreenScaffold { _ ->
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Note(stringResource(R.string.r33wear_spot_none))
            }
        }
        return
    }
    val ownPoint = own?.let { it.latitude to it.longitude }
    val frame = spotFrame(spot.point, ownPoint)
    val zoom = rememberMapZoomState(spot.point)
    val times = remember(departure) { listOfNotNull(departure.time) }
    val now by rememberCountdownClock(times, resumed)
    val platform = platformText(departure.platform, departure.line, departure.product)
    val described = stringResource(R.string.r33wear_spot_described, listOfNotNull(departure.line, platform).joinToString(", "))
    // r39wui: the credit of the map data (see MapCredit.kt) once the map picture is there, not in ambient mode.
    var pictured by remember { mutableStateOf(false) }
    val credit = rememberMapCredit(pictured = pictured && !ambient, zoom = zoom)
    ScreenScaffold { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .semantics { contentDescription = described }
                .mapCrownZoom(zoom, active = !ambient, refocus = ambient, onTap = { credit.touched() }),
        ) {
            SpotMap(frame.map.fromLatitude to frame.map.fromLongitude, spot.point, frame.withUser, ambient, zoom, onPictured = { pictured = it })
            // On top: the line, its platform and its minutes, on a dark ground of their own.
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = CHIP_TOP)
                    .background(Color.Black.copy(alpha = CHIP_ALPHA), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                LineBadge(departure.line, departure.product, color = departure.color)
                PrimeText(
                    listOfNotNull(platform, bigMinutesLabel(departure.time, now)).joinToString(" · "),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // At the foot: the walk there where the user is near, else that only the stop is known.
            val foot = when {
                frame.withUser && ownPoint != null -> {
                    val metres = spotMetres(ownPoint, spot.point)
                    stringResource(R.string.r33wear_spot_walk, spotWalkMinutes(metres) ?: 1, metres.roundToInt())
                }
                !spot.exact -> stringResource(R.string.r33wear_spot_stop_only)
                else -> null
            }
            if (Look.expressive && !ambient) {
                val tones = rememberLineTones(departure.line, departure.product, departure.color)
                MapPanel(tones, ambient = false) { SpotFacts(departure, foot, tones) }
            }
            // The foot above the credit of the map data (r39wui; rv142: the credit at the bottom edge).
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = CHIP_BOTTOM, start = 36.dp, end = 36.dp),
            ) {
                if (foot != null && !ambient && !Look.expressive) {
                    PrimeText(
                        foot,
                        color = Color.White,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = CHIP_ALPHA), RoundedCornerShape(50))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            // rv142: the credit, once faded the (i), small at the bottom edge under the foot.
            MapCreditEdge(credit, visible = pictured && !ambient)
        }
    }
}

/**
 * The map itself: the phone's picture for the view, the dashed way from [from] (the user, where
 * [withUser]) to [spot], the green marker of the departure, which pops up when the page opens,
 * and the user's blue dot; north up.
 */
@Composable
private fun SpotMap(
    from: Pair<Double, Double>,
    spot: Pair<Double, Double>,
    withUser: Boolean,
    ambient: Boolean,
    zoom: MapZoomState,
    onPictured: (Boolean) -> Unit,
) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val pad = with(density) { FRAME_PAD.toPx() }
    val map = ChangeMap(from.first, from.second, spot.first, spot.second)
    val framing = changeMapFit(map, null, canvasSize.width, canvasSize.height, pad, if (Look.expressive) with(density) { MAP_PANEL.toPx() } else 0f)
    val fit = framing?.let { spotZoomed(it, zoom.shown.toDouble(), zoom.panX, zoom.panY) }
    val dark = rememberMapDark(ambient)
    val asked = framing?.let { spotZoomed(it, zoom.requestFactor, zoom.panX, zoom.panY) }
    val view = asked?.let {
        MapImageRequest.ofView(it.x, it.y, it.pixelsPerUnit, canvasSize.width, canvasSize.height, density.density.toDouble().coerceIn(1.0, 3.0), dark = dark)
    }
    val mapImage = rememberMapImage(MAP_SLOT, view)
    val image = mapImage.image
    // rv191: a new picture fades in over the one before (setting "Karte weich einblenden"; not in ambient mode).
    val fade = rememberMapFade(image, mapImage.fresh)
    val onMap = image != null && image.frame.dark == dark
    val lightMap = onMap && !dark
    // Whether the map data is shown, for its credit (r39wui, see MapCreditEdge).
    val onPicturedState = rememberUpdatedState(onPictured)
    LaunchedEffect(onMap) { onPicturedState.value(onMap) }
    // The marker pops up once (Material 3 Expressive spring), simply there with animations off.
    val animate = !ambient && rememberWatchAnimationsOn()
    val pop = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) { if (pop.value < 1f) pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)) }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().onSizeChanged { canvasSize = it }) {
            val at = fit ?: return@Canvas
            if (onMap && image != null) {
                fade.previous?.takeIf { it.frame.dark == dark }?.let { drawMapImage(it, at.x, at.y, at.pixelsPerUnit) }
                drawMapImage(image, at.x, at.y, at.pixelsPerUnit, alpha = if (ambient) AMBIENT_ALPHA else fade.alpha)
            }
            fun project(point: Pair<Double, Double>) = Offset(
                (size.width / 2 + (WebMercator.x(point.second) - at.x) * at.pixelsPerUnit).toFloat(),
                (size.height / 2 + (WebMercator.y(point.first) - at.y) * at.pixelsPerUnit).toFloat(),
            )
            val target = project(spot)
            if (withUser) {
                val start = project(from)
                val line = Path().apply {
                    moveTo(start.x, start.y)
                    lineTo(target.x, target.y)
                }
                val width = 3.dp.toPx()
                if (onMap && !ambient) drawPath(line, if (lightMap) Color.White else Color.Black.copy(alpha = 0.6f), style = Stroke(width + 3.dp.toPx(), cap = StrokeCap.Round))
                drawPath(
                    line,
                    if (ambient) Color.White else if (lightMap) SPOT_WAY_ON_MAP else SPOT_WAY_ON_DARK,
                    style = Stroke(width, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))),
                )
            }
            spotMarker(target, pop.value, ambient)
            if (withUser) {
                val user = project(from)
                drawCircle(Color.White, radius = 7.dp.toPx(), center = user)
                drawCircle(if (ambient) Color.Black else SPOT_OWN_BLUE, radius = 5.dp.toPx(), center = user)
            }
            // r41wear: no north arrow any more; the map is always north up, so it said nothing.
        }
        if ((image == null || !mapImage.sharp) && !ambient) {
            MapImageStatusLine(
                if (mapImage.status == MapImageStatus.Ready) MapImageStatus.Waiting else mapImage.status,
                modifier = Modifier.align(Alignment.Center).padding(top = 64.dp),
                onRetry = mapImage.retry,
            )
        }
    }
}

/** The green marker of the departure at [at], grown to [scale] (its pop when the page opens); white outlines in [ambient]. */
private fun DrawScope.spotMarker(at: Offset, scale: Float, ambient: Boolean) {
    val radius = 9.dp.toPx() * scale
    if (radius <= 0.5f) return
    if (ambient) {
        drawCircle(Color.White, radius = radius, center = at, style = Stroke(2.dp.toPx()))
        return
    }
    drawCircle(Color.Black.copy(alpha = 0.35f), radius = radius + 3.dp.toPx(), center = at)
    drawCircle(Color.White, radius = radius + 2.dp.toPx(), center = at)
    drawCircle(SPOT_GREEN, radius = radius, center = at)
    drawCircle(Color.White, radius = radius * 0.35f, center = at)
}

/** [fit] zoomed by [factor] around its middle moved by ([panX], [panY]) pixels of the framing (as the change map). */
private fun spotZoomed(fit: ChangeMapFit, factor: Double, panX: Double, panY: Double): ChangeMapFit {
    if (factor <= 1.0 && panX == 0.0 && panY == 0.0) return fit
    return ChangeMapFit(fit.x + panX / fit.pixelsPerUnit, fit.y + panY / fit.pixelsPerUnit, fit.pixelsPerUnit * factor, fit.user)
}

// The slot of the map pictures of this page (see MapImages).
private const val MAP_SLOT = "spot"

// The user's position is read again this often while the page is in front.
private const val OWN_REFRESH_MILLIS = 20_000L

// Room around the way and the marker; the chips at the top and the foot of the round screen.
private val FRAME_PAD = 44.dp
private val CHIP_TOP = 26.dp
private val CHIP_BOTTOM = MAP_CREDIT_CLEAR
private const val CHIP_ALPHA = 0.7f
private const val AMBIENT_ALPHA = 0.35f

// The green of the departure's marker, the blue of the user and the way.
private val SPOT_GREEN = Color(0xFF2E9E4F)
private val SPOT_OWN_BLUE = Color(0xFF1E88E5)
private val SPOT_WAY_ON_MAP = Color(0xFF1565C0)
private val SPOT_WAY_ON_DARK = Color(0xFF8AB4F8)
