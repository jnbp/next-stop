package io.github.jnbp.nextstop.wear.ui

import androidx.compose.ui.graphics.StrokeCap
import io.github.jnbp.nextstop.wear.data.lineArgb
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.mutableFloatStateOf
import io.github.jnbp.nextstop.wear.data.MapZoom
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.BvgClient
import io.github.jnbp.nextstop.wear.data.LOG_TAG
import io.github.jnbp.nextstop.wear.data.MapImageRequest
import io.github.jnbp.nextstop.wear.data.Place
import io.github.jnbp.nextstop.wear.data.PhoneLink
import io.github.jnbp.nextstop.wear.data.Position
import io.github.jnbp.nextstop.wear.data.RoundScreen
import io.github.jnbp.nextstop.wear.data.StopArea
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.WebMercator
import io.github.jnbp.nextstop.wear.data.currentPosition
import io.github.jnbp.nextstop.wear.data.mapPlaceWithoutPosition
import io.github.jnbp.nextstop.wear.data.hasLocationPermission
import io.github.jnbp.nextstop.wear.data.isOld
import io.github.jnbp.nextstop.wear.data.locationGrants
import io.github.jnbp.nextstop.wear.data.listedStopName
import io.github.jnbp.nextstop.wear.data.nearbyStopsWithFallback
import io.github.jnbp.nextstop.wear.data.phonePosition

private val mapClient = BvgClient()

/**
 * A stop of the map with where it lies from the centre of the load, in metres east and north
 * (for distances), and in Web Mercator units (for drawing, as the map picture of the phone).
 */
// The most line strokes under a stop sign of the map.
private const val MAP_LINE_STROKES = 5

private class MapStop(val place: Place, val east: Double, val north: Double, val x: Double, val y: Double)

/** Metres east and north of ([latitude0], [longitude0]): flat, good enough for the surroundings. */
/**
 * rv188: the stop the store pictures choose: S+U Alexanderplatz where it is near (the public place
 * of the store run), else the nearest stop with lines, else the nearest one.
 */
private fun storePickOf(stops: List<MapStop>, at: Position): MapStop? {
    val x = WebMercator.x(at.longitude)
    val y = WebMercator.y(at.latitude)
    fun far(stop: MapStop) = (stop.x - x) * (stop.x - x) + (stop.y - y) * (stop.y - y)
    return stops.firstOrNull { "S+U Alexanderplatz" in it.place.name }
        ?: stops.filter { it.place.lines.isNotEmpty() }.minByOrNull(::far)
        ?: stops.minByOrNull(::far)
}

private fun eastOf(latitude0: Double, longitude0: Double, longitude: Double): Double =
    (longitude - longitude0) * METRES_PER_DEGREE * cos(Math.toRadians(latitude0))

private fun northOf(latitude0: Double, latitude: Double): Double = (latitude - latitude0) * METRES_PER_DEGREE

private fun mapStopsOf(centre: Position, places: List<Place>): List<MapStop> = places.mapNotNull { place ->
    val latitude = place.latitude ?: return@mapNotNull null
    val longitude = place.longitude ?: return@mapNotNull null
    MapStop(
        place,
        eastOf(centre.latitude, centre.longitude, longitude),
        northOf(centre.latitude, latitude),
        WebMercator.x(longitude),
        WebMercator.y(latitude),
    )
}

/**
 * The map of the surroundings, north up: the stops nearby (from the BVG nearby request,
 * Transitous when BVG fails) as "H" signs and the user as a blue dot in a faint distance ring. Under
 * them the map picture the phone draws for the view (see [rememberMapImage]); without the
 * phone a sketch on black. The crown
 * and a pinch zoom, a drag moves it, a double tap centres it on the user again. A tap on
 * a stop shows its name, a second tap (or the name below) opens its departures ([onStop]).
 * The position is asked for again every [OWN_REFRESH_MILLIS]; once the user has moved far
 * from where the stops were loaded, they are loaded again around the new position.
 */
@Composable
fun MapScreen(onStop: (Place) -> Unit) {
    val context = LocalContext.current
    // rv142: "Karte heller anzeigen" while the map is in front (the manager only read: this page does not ask for always-on).
    MapBrightnessEffect(ambient = LocalAmbientModeManager.current?.currentAmbientMode is AmbientMode.Ambient)
    // Where the stops were loaded around (the origin of the map), the latest position, the stops.
    var centre by remember { mutableStateOf<Position?>(null) }
    var own by remember { mutableStateOf<Position?>(null) }
    // The position is one from before (none newer found yet): the point is drawn grey.
    var ownOld by remember { mutableStateOf(false) }
    var stops by remember { mutableStateOf<List<MapStop>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var phase by remember { mutableStateOf(MapPhase.Position) }
    var problem by remember { mutableStateOf<Problem?>(null) }
    var round by remember { mutableIntStateOf(0) }
    val grants by locationGrants.collectAsState()
    val phone by WatchStore.phone.collectAsState()
    val scope = rememberCoroutineScope()
    val request = rememberLocationRequest()
    // Where stops were loaded (as the map is moved too), so the same ground is not asked again.
    val areas = remember { mutableListOf<StopArea>() }
    // Two clear steps, each with a time limit: the position ("Suche Standort…", the watch's
    // own fix, else the phone's last location through the Data Layer), then the stops
    // ("Lade Haltestellen…", BVG, else Transitous). Each ends in a result or an error with retry.
    LaunchedEffect(round, grants) {
        loading = true
        phase = MapPhase.Position
        problem = null
        try {
            // With a place of the user to open at, the map does not wait long for a fix: it opens
            // there without the user's point, which comes as soon as it is found.
            val known = mapPlaceWithoutPosition(WatchStore.places.value)
            val found = withTimeoutOrNull(if (known != null) SHORT_POSITION_MILLIS else POSITION_TIMEOUT_MILLIS) { currentPosition(context) }
                ?: currentPosition(context, waitForFix = false)
                ?: if (known == null || phone == PhoneLink.Connected) phonePosition(context) else null
            val position = found ?: known?.let { place -> Position(place.latitude ?: return@let null, place.longitude ?: return@let null, fromPhone = false) }
            if (position == null) {
                Log.d(LOG_TAG, "map: no position from the watch or the phone")
                problem = Problem.NoPosition
                return@LaunchedEffect
            }
            own = found
            ownOld = found?.isOld(System.currentTimeMillis()) == true
            if (found == null) Log.d(LOG_TAG, "map: no position, opened at a place of the user")
            phase = MapPhase.Stops
            val around = mapStopsOf(position, nearbyStopsWithFallback(mapClient, position.latitude, position.longitude, MAP_RESULTS))
            Log.d(LOG_TAG, "map: ${around.size} stops")
            centre = position
            stops = around
            areas += stopAreaOf(position.latitude, position.longitude, around, 0.0)
            if (around.isEmpty()) problem = Problem.NoStops
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(LOG_TAG, "map: load failed: $e")
            problem = problemOf(e)
        } finally {
            loading = false
        }
    }
    // The user's position while the map is open; the stops again once far from the centre.
    val shown = centre != null && stops.isNotEmpty()
    // Only while the map is in front: the search asks the GPS, also with the screen off.
    val resumed by AppForeground.resumed.collectAsState()
    // Not beside the loading above, which would write its older answer over this one.
    LaunchedEffect(shown, resumed, loading) {
        if (!shown || !resumed || loading) return@LaunchedEffect
        // Opened without a position, or with one from before: on with the search for it at once.
        var first = own.let { it == null || it.isOld(System.currentTimeMillis()) }
        // Searches in a row without a new position: each makes the next pause longer (indoors there may be none).
        var misses = 0
        while (true) {
            if (!first) delay(OWN_REFRESH_MILLIS shl (misses - 1).coerceIn(0, MAX_REFRESH_SHIFT))
            first = false
            misses++
            val fresh = try {
                currentPosition(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: continue
            own = fresh
            ownOld = fresh.isOld(System.currentTimeMillis())
            if (!ownOld) misses = 0
            val from = centre ?: continue
            val east = eastOf(from.latitude, from.longitude, fresh.longitude)
            val north = northOf(from.latitude, fresh.latitude)
            if (sqrt(east * east + north * north) > RELOAD_METRES) {
                try {
                    val places = nearbyStopsWithFallback(mapClient, fresh.latitude, fresh.longitude, MAP_RESULTS)
                    if (places.isNotEmpty()) {
                        // Around the new position, the stops known so far kept.
                        val found = mapStopsOf(fresh, places)
                        areas += stopAreaOf(fresh.latitude, fresh.longitude, found, 0.0)
                        centre = fresh
                        stops = mergeStops(found, mapStopsOf(fresh, stops.map { it.place }))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.d(LOG_TAG, "map: reload failed: $e")
                }
            }
        }
    }
    val origin = centre
    if (loading && (origin == null || stops.isEmpty())) {
        LoadingPage(stringResource(R.string.map), stringResource(if (phase == MapPhase.Position) R.string.map_finding_position else R.string.map_loading_stops))
        return
    }
    if (origin == null || stops.isEmpty()) {
        val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
        ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }) { contentPadding ->
            ScalingLazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus()) {
                item { ListHeader { Text(stringResource(R.string.map)) } }
                problem?.let { current ->
                    if (current == Problem.NoPosition) {
                        noPositionItems(
                            permitted = hasLocationPermission(context),
                            request = request,
                            phone = phone,
                            onRetry = { round++ },
                            onReconnect = {
                                scope.launch {
                                    WatchStore.refresh(context)
                                    round++
                                }
                            },
                        )
                    } else {
                        problemItems(current, onRetry = { round++ })
                    }
                }
            }
        }
        return
    }
    // The map moved or zoomed out towards ground without known stops: the stops there too (BVG,
    // else Transitous), added to those known, already while it moves and a little further than
    // the view. One load at a time, then the newest view.
    StopsMap(
        origin = origin,
        own = own,
        ownOld = ownOld,
        stops = stops,
        onStop = onStop,
        // Without the permission no search helps: the map offers to allow it.
        permission = if (own == null && !hasLocationPermission(context)) request else null,
        onViewMoved = { latitude, longitude, span ->
            val reach = span * STOPS_AHEAD
            if (areas.none { it.does(latitude, longitude, reach) }) {
                val results = (reach / METRES_PER_RESULT).roundToInt().coerceIn(MAP_RESULTS, MAX_MAP_RESULTS)
                try {
                    val places = nearbyStopsWithFallback(mapClient, latitude, longitude, results)
                    val from = centre
                    if (from != null) {
                        val found = mapStopsOf(from, places)
                        areas += stopAreaOf(latitude, longitude, found, reach)
                        val merged = mergeStops(stops, found)
                        Log.d(LOG_TAG, "map: ${found.size} stops around the moved view, ${merged.size - stops.size} new")
                        if (merged.size != stops.size) stops = merged
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.d(LOG_TAG, "map: stops around the moved view failed: $e")
                    // Offline: not again with every step of the finger.
                    delay(STOPS_RETRY_MILLIS)
                }
            }
        },
    )
}

/** The [StopArea] of a load around ([latitude], [longitude]) that gave [found], for a view reaching [asked] metres. */
private fun stopAreaOf(latitude: Double, longitude: Double, found: List<MapStop>, asked: Double): StopArea {
    val known = found.maxOfOrNull { stop ->
        val east = eastOf(latitude, longitude, stop.place.longitude ?: longitude)
        val north = northOf(latitude, stop.place.latitude ?: latitude)
        sqrt(east * east + north * north)
    } ?: 0.0
    return StopArea(latitude, longitude, known, asked)
}

/** [known] and the new ones of [found] (by id), at most [MAX_MAP_STOPS]. */
private fun mergeStops(known: List<MapStop>, found: List<MapStop>): List<MapStop> {
    val ids = known.mapTo(HashSet()) { it.place.id }
    return (known + found.filter { it.place.id !in ids }).take(MAX_MAP_STOPS)
}

/** The step the map is loading: the position first, then the stops around it. */
private enum class MapPhase { Position, Stops }

/** The drawn map of [stops] around [origin] with the user at [own]; see [MapScreen]. */
@Composable
private fun StopsMap(
    origin: Position,
    own: Position?,
    ownOld: Boolean,
    stops: List<MapStop>,
    onStop: (Place) -> Unit,
    permission: LocationRequest?,
    onViewMoved: suspend (latitude: Double, longitude: Double, span: Double) -> Unit,
) {
    // The metres from the middle of the screen to its edge, and the point in the middle (Web Mercator units).
    var span by remember(origin) { mutableDoubleStateOf(fitSpan(origin, own, stops)) }
    var viewX by remember(origin) { mutableDoubleStateOf(WebMercator.x((own ?: origin).longitude)) }
    var viewY by remember(origin) { mutableDoubleStateOf(WebMercator.y((own ?: origin).latitude)) }
    var selected by remember { mutableStateOf<String?>(null) }
    // rv188: the store pictures of the watch choose a stop as a first tap would (see WatchStore.mapStorePick).
    val storePick by WatchStore.mapStorePick.collectAsState()
    LaunchedEffect(storePick, stops) {
        if (storePick && selected == null) selected = storePickOf(stops, own ?: origin)?.place?.id
    }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val stopsState = rememberUpdatedState(stops)
    val ownState = rememberUpdatedState(own)
    val onStopState = rememberUpdatedState(onStop)
    val onViewMovedState = rememberUpdatedState(onViewMoved)
    // Once the view rests after a drag or a zoom: the stops of the new ground (see MapScreen).
    LaunchedEffect(origin) {
        snapshotFlow { Triple(viewX, viewY, span) }.conflate().collect { (x, y, metres) ->
            onViewMovedState.value(WebMercator.latitude(y), WebMercator.longitude(x), metres)
            delay(STOPS_PAUSE_MILLIS)
        }
    }
    val density = LocalDensity.current
    val hitRadius = with(density) { HIT_RADIUS.toPx() }
    val textMeasurer = rememberTextMeasurer()
    val signGreen = Color(0xFF00854A)
    val signYellow = Color(0xFFF6D500)
    val chosen = stops.firstOrNull { it.place.id == selected }
    // The hint at the foot: shown for a few seconds while no stop is chosen.
    var hintShown by remember { mutableStateOf(true) }
    LaunchedEffect(chosen == null, own == null) {
        hintShown = true
        // Without the user's point the map says so as long as it is missing.
        if (chosen == null && own != null) {
            delay(HINT_MILLIS)
            hintShown = false
        }
    }
    // The map picture of the phone for the view as it is now, in the style of the setting.
    val dark = rememberMapDark()
    val pixelRatio = density.density.toDouble().coerceIn(1.0, 3.0)
    val view = if (canvasSize.width > 0 && canvasSize.height > 0) {
        MapImageRequest.ofView(
            viewX,
            viewY,
            pixelsPerUnit(span, viewY, canvasSize.width, canvasSize.height),
            canvasSize.width,
            canvasSize.height,
            pixelRatio,
            dark = dark,
        )
    } else {
        null
    }
    val mapImage = rememberMapImage(MAP_IMAGE_SLOT, view, ahead = true)
    val image = mapImage.image
    // The pictures of the moved map: what is in sight stays, new ones fade in where there was none (rv191: setting "Karte weich einblenden").
    val layers = rememberMapLayers(MAP_IMAGE_SLOT, image, mapImage.fresh, view)
    // The signs of the stops come in as they come into sight.
    val roundScreen = LocalConfiguration.current.isScreenRound
    val entrances = rememberStopEntrances {
        val wide = canvasSize.width
        val high = canvasSize.height
        if (wide == 0 || high == 0) return@rememberStopEntrances emptyList()
        val perUnit = pixelsPerUnit(span, viewY, wide, high)
        fun off(stop: MapStop): Double = hypot((stop.x - viewX) * perUnit, (stop.y - viewY) * perUnit)
        val reach = if (roundScreen) min(wide, high) / 2.0 else hypot(wide / 2.0, high / 2.0)
        stopsState.value.map { it to off(it) }.filter { it.second <= reach }.sortedBy { it.second }.map { it.first.place.id }
    }
    // r39wui: the credit of the map data (see MapCredit.kt), its five seconds from when the
    // map picture (the OpenStreetMap data) is there; at the bottom edge under the foot (rv142, MapCreditEdge).
    val credit = rememberMapCredit(pictured = image != null)
    // On the light map dark ink; on the dark map and on black (the sketch) the ink of the theme.
    val lightMap = image != null && !image.frame.dark
    val ink = if (lightMap) MAP_INK else MaterialTheme.colorScheme.onSurface
    // The hint at the foot, whole inside the round screen: raised a little where needed, else smaller.
    val hint = stringResource(if (own == null) R.string.map_no_position else R.string.map_hint)
    val hintStyle = MaterialTheme.typography.labelSmall
    val round = LocalConfiguration.current.isScreenRound
    val hintFit = remember(hint, hintStyle, canvasSize, round) {
        fitHint(textMeasurer, hint, hintStyle, min(canvasSize.width, canvasSize.height).toFloat(), round, density)
    }
    val hostView = LocalView.current
    var crownRest by remember { mutableFloatStateOf(0f) }
    ScreenScaffold { _ ->
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { canvasSize = it }
                    .onRotaryScrollEvent { event ->
                        val before = span
                        credit.touched()
                        span = (span * exp(event.verticalScrollPixels / ROTARY_PIXELS_PER_E)).coerceIn(MIN_SPAN, MAX_SPAN)
                        // A tick of the haptics per notch of the crown, none at the ends of the zoom (#144).
                        val (notches, rest) = MapZoom.notches(crownRest + event.verticalScrollPixels)
                        crownRest = rest
                        if (notches != 0 && span != before) mapZoomTick(hostView)
                        true
                    }
                    .crownFocus()
                    .focusable()
                    .pointerInput(origin) {
                        // Drag moves, pinch zooms. A drag from the left edge is left to the
                        // swipe back of the watch, so the map can be closed as every page.
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (down.position.x < size.width * EDGE_FRACTION) return@awaitEachGesture
                            var moving = false
                            var zoomSum = 1f
                            var panSum = Offset.Zero
                            do {
                                val event = awaitPointerEvent()
                                if (event.changes.any { it.isConsumed }) break
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                if (!moving) {
                                    zoomSum *= zoom
                                    panSum += pan
                                    val zoomMotion = abs(1 - zoomSum) * event.calculateCentroidSize(useCurrent = false)
                                    moving = zoomMotion > viewConfiguration.touchSlop || panSum.getDistance() > viewConfiguration.touchSlop
                                }
                                if (moving) {
                                    credit.touched()
                                    val perUnit = pixelsPerUnit(span, viewY, size.width, size.height)
                                    viewX -= pan.x / perUnit
                                    viewY -= pan.y / perUnit
                                    if (zoom > 0f) span = (span / zoom).coerceIn(MIN_SPAN, MAX_SPAN)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                    .pointerInput(origin) {
                        detectTapGestures(
                            onDoubleTap = {
                                credit.touched()
                                ownState.value?.let { position ->
                                    viewX = WebMercator.x(position.longitude)
                                    viewY = WebMercator.y(position.latitude)
                                }
                            },
                            onTap = { tap ->
                                credit.touched()
                                val perUnit = pixelsPerUnit(span, viewY, size.width, size.height)
                                fun distance(stop: MapStop): Double {
                                    val dx = size.width / 2.0 + (stop.x - viewX) * perUnit - tap.x
                                    val dy = size.height / 2.0 + (stop.y - viewY) * perUnit - tap.y
                                    return sqrt(dx * dx + dy * dy)
                                }
                                val hit = stopsState.value.minByOrNull { distance(it) }?.takeIf { distance(it) <= hitRadius }
                                when {
                                    hit == null -> selected = null
                                    hit.place.id == selected -> onStopState.value(hit.place)
                                    else -> selected = hit.place.id
                                }
                            },
                        )
                    },
            ) {
                val metresPerPixel = span / (min(size.width, size.height) / 2.0)
                val perUnit = pixelsPerUnit(span, viewY, size.width.roundToInt(), size.height.roundToInt())
                fun project(x: Double, y: Double) = Offset(
                    (size.width / 2.0 + (x - viewX) * perUnit).toFloat(),
                    (size.height / 2.0 + (y - viewY) * perUnit).toFloat(),
                )
                // The map of the phone below everything, in the same projection.
                if (image != null && view != null) layers.draw(this, view, viewX, viewY, perUnit)
                // A faint ring around the user at a round length (about a third of the radius), for a feel of distance.
                val bar = scaleBarMetres(span)
                val ownAt = own?.let { project(WebMercator.x(it.longitude), WebMercator.y(it.latitude)) }
                ownAt?.let {
                    drawCircle(ink.copy(alpha = 0.15f), radius = (bar / metresPerPixel).toFloat(), center = it, style = Stroke(1.dp.toPx()))
                }
                // The stops: "H" signs (a yellow disc with a green H, no green ring since r40wear),
                // the chosen one larger and ringed white.
                val sign = textMeasurer.measure("H", TextStyle(color = signGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold))
                stops.forEach { stop ->
                    val at = project(stop.x, stop.y)
                    if (at.x < -20f || at.y < -20f || at.x > size.width + 20f || at.y > size.height + 20f) return@forEach
                    val come = entrances.size(stop.place.id)
                    if (come <= 0f) return@forEach
                    val on = stop.place.id == selected
                    val radius = (if (on) 10.dp else 8.dp).toPx()
                    withTransform({ if (come != 1f) scale(come, come, pivot = at) }) {
                        if (on) drawCircle(Color.White, radius = radius + 2.dp.toPx(), center = at)
                        drawCircle(signYellow, radius = radius, center = at)
                        drawText(sign, topLeft = Offset(at.x - sign.size.width / 2f, at.y - sign.size.height / 2f))
                        // Its lines as small strokes in their colours under the sign (r30wear), at most five.
                        val lines = stop.place.lines.take(MAP_LINE_STROKES)
                        if (lines.isNotEmpty()) {
                            val stroke = 5.dp.toPx()
                            val gap = 1.5.dp.toPx()
                            val width = lines.size * stroke + (lines.size - 1) * gap
                            val y = at.y + radius + 3.dp.toPx()
                            lines.forEachIndexed { index, line ->
                                val x = at.x - width / 2 + index * (stroke + gap)
                                drawLine(Color(lineArgb(line.name, line.product)), Offset(x, y), Offset(x + stroke, y), strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
                            }
                        }
                    }
                }
                // The user.
                ownAt?.let {
                    drawCircle(Color.White, radius = 7.dp.toPx(), center = it)
                    drawCircle(if (ownOld) OWN_OLD else if (lightMap) OWN_BLUE_ON_MAP else OWN_BLUE, radius = 5.dp.toPx(), center = it)
                }
                // r39wui: no north arrow and no scale bar any more. The map is always north up
                // (it does not turn), so the arrow said nothing, and the bar ("200 m") under it
                // read as "200 m to the north". The faint ring above keeps the feel of distance;
                // the chosen stop says how far it is.
            }
            // The chosen stop by name with its distance: a tap opens its departures.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (chosen == null && hintShown) hintFit.bottom else FOOT_BOTTOM, start = 24.dp, end = 24.dp),
            ) {
                // While the phone has sent no picture: how it is coming along, not a silent sketch.
                if (image == null) MapImageStatusLine(mapImage.status, modifier = Modifier.padding(bottom = 4.dp), onRetry = mapImage.retry)
                // The map data is OpenStreetMap's (tiles of OpenFreeMap): named at the foot (r39wui).
                if (chosen != null) {
                    val distance = own?.let { position ->
                        val east = chosen.east - eastOf(origin.latitude, origin.longitude, position.longitude)
                        val north = chosen.north - northOf(origin.latitude, position.latitude)
                        sqrt(east * east + north * north).roundToInt()
                    }
                    SmallAction(
                        text = listedStopName(chosen.place.name) + (distance?.let { " · " + distanceLabel(it.toDouble()) } ?: ""),
                        onClick = { onStop(chosen.place) },
                        modifier = Modifier.testTag(WatchUiTags.MAP_STOP_CHOSEN),
                        icon = R.drawable.ic_schedule,
                        primary = true,
                        compact = true,
                    )
                    // Its lines under the pill (r30wear), as many as fit, the rest "+N".
                    if (chosen.place.lines.isNotEmpty()) BadgeRow(chosen.place.lines, modifier = Modifier.padding(top = 3.dp))
                } else if (permission != null) {
                    SmallAction(
                        text = stringResource(if (permission.refused) R.string.open_settings else R.string.allow_location),
                        onClick = permission.ask,
                        icon = R.drawable.ic_place,
                        primary = true,
                        compact = true,
                    )
                } else {
                    // A short hint, narrow enough for the bottom of a round screen, that fades
                    // out after a few seconds; it shows again when a chosen stop is let go.
                    AnimatedVisibility(visible = hintShown, enter = fadeIn(), exit = fadeOut()) {
                        Text(
                            hint,
                            style = hintStyle.copy(fontSize = hintFit.fontSize),
                            color = if (image != null) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            // On the map the hint keeps a dark ground, so it stays readable.
                            modifier = Modifier
                                .then(
                                    if (image != null) {
                                        Modifier.background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(50))
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(horizontal = HINT_PAD, vertical = 2.dp),
                        )
                    }
                }
            }
            // The credit, once faded the (i), small at the bottom edge under the foot (rv142; before: the (i) at the right edge).
            MapCreditEdge(credit, visible = image != null)
        }
    }
}

/** The size of the hint's text and how far above the lowest point of the screen its pill sits. */
private class HintFit(val fontSize: TextUnit, val bottom: Dp)

/**
 * Fits [text] in [style] as a pill at the foot of a [diameter] pixels wide screen: on a
 * [round] one the pill's lower edge (its narrowest place on the circle) must hold it with
 * [HINT_MARGIN] to the edge. It sits at [FOOT_BOTTOM]; raised up to [MAX_HINT_BOTTOM] where
 * it does not fit there, and its font made smaller (to [MIN_HINT_SIZE]) where not even that suffices.
 */
private fun fitHint(measurer: TextMeasurer, text: String, style: TextStyle, diameter: Float, round: Boolean, density: Density): HintFit {
    val base = if (style.fontSize.isSpecified) style.fontSize else 12.sp
    if (!round || diameter <= 0f) return HintFit(base, FOOT_BOTTOM)
    return with(density) {
        val extra = 2 * (HINT_PAD + HINT_MARGIN).toPx()
        val textWidth = measurer.measure(text, style.copy(fontSize = base), softWrap = false, maxLines = 1).size.width.toFloat()
        val needed = RoundScreen.bottomFor(diameter, textWidth + extra)
        if (needed <= MAX_HINT_BOTTOM.toPx()) {
            HintFit(base, maxOf(FOOT_BOTTOM, needed.toDp()))
        } else {
            val room = RoundScreen.chord(diameter, MAX_HINT_BOTTOM.toPx()) - extra
            val scaled = (base.value * (room / textWidth)).coerceIn(MIN_HINT_SIZE.value, base.value)
            HintFit(scaled.sp, MAX_HINT_BOTTOM)
        }
    }
}

/** Screen pixels per Web Mercator unit when [span] metres reach from the middle of a [width] x [height] screen to its edge. */
private fun pixelsPerUnit(span: Double, viewY: Double, width: Int, height: Int): Double {
    val metresPerPixel = span / (min(width, height).coerceAtLeast(1) / 2.0)
    return WebMercator.metresPerUnit(WebMercator.latitude(viewY)) / metresPerPixel
}

/** The span that shows the user and the nearest stops: the farthest of the nearest few, with a margin. */
private fun fitSpan(origin: Position, own: Position?, stops: List<MapStop>): Double {
    val ownEast = own?.let { eastOf(origin.latitude, origin.longitude, it.longitude) } ?: 0.0
    val ownNorth = own?.let { northOf(origin.latitude, it.latitude) } ?: 0.0
    val distances = stops.map { sqrt((it.east - ownEast) * (it.east - ownEast) + (it.north - ownNorth) * (it.north - ownNorth)) }.sorted()
    val reach = distances.getOrNull(FIT_STOPS - 1) ?: distances.lastOrNull() ?: DEFAULT_SPAN
    return (reach * 1.3).coerceIn(MIN_SPAN, MAX_SPAN)
}

/** A round length for the distance ring around the user: about a third of the radius of the screen. */
private fun scaleBarMetres(span: Double): Double {
    val wanted = span / 2.5
    return SCALE_STEPS.lastOrNull { it <= wanted } ?: SCALE_STEPS.first()
}

/** "250 m", "1.5 km". */
private fun distanceLabel(metres: Double): String = when {
    metres < 1000 -> "${metres.roundToInt()} m"
    metres % 1000 == 0.0 -> "${(metres / 1000).roundToInt()} km"
    else -> "%.1f km".format(metres / 1000)
}

// The longest wait for the watch's own position before the phone is asked.
private const val POSITION_TIMEOUT_MILLIS = 12_000L

// The same where the map can open at a place of the user meanwhile.
private const val SHORT_POSITION_MILLIS = 5_000L

// The stops asked for around the position; loaded again once the user is this far from where they were.
private const val MAP_RESULTS = 20
private const val RELOAD_METRES = 400.0
private const val OWN_REFRESH_MILLIS = 20_000L

// Without a new position the pause doubles up to this many times (20 s to 160 s).
private const val MAX_REFRESH_SHIFT = 3

// The metres from the middle to the edge of the screen: the range of the zoom, the start without stops.
private const val MIN_SPAN = 60.0
private const val MAX_SPAN = 3_000.0
private const val DEFAULT_SPAN = 400.0
private const val FIT_STOPS = 5

// A turn of the crown by this many pixels zooms by the factor e.
private const val ROTARY_PIXELS_PER_E = 300f

private val HIT_RADIUS = 22.dp

// Drags that start in this part of the width at the left edge go back, not move the map.
private const val EDGE_FRACTION = 0.15f
// The round lengths of the distance ring.
private val SCALE_STEPS = listOf(10.0, 20.0, 50.0, 100.0, 200.0, 500.0, 1_000.0, 2_000.0)
private const val METRES_PER_DEGREE = 111_320.0
private val OWN_BLUE = Color(0xFF4FC3F7)
private val OWN_OLD = Color(0xFF7C878E)

// On the light map of the phone: a deeper blue for the user, dark grey for the distance ring.
private val OWN_BLUE_ON_MAP = Color(0xFF1E88E5)
private val MAP_INK = Color(0xFF37474F)

// The hint at the foot of the map fades out after this long.
private const val HINT_MILLIS = 4_000L


// The foot of the map: the chosen stop's chip and the hint, above the lowest point of the screen.
private val FOOT_BOTTOM = MAP_CREDIT_CLEAR
private val MAX_HINT_BOTTOM = 26.dp
private val HINT_PAD = 8.dp
private val HINT_MARGIN = 4.dp
private val MIN_HINT_SIZE = 9.sp

// Stops are loaded for a moved view once it rested this long; more of them for a wide view.
private const val STOPS_PAUSE_MILLIS = 300L
private const val STOPS_RETRY_MILLIS = 5_000L

// How much further than the view its stops are loaded.
private const val STOPS_AHEAD = 1.5
private const val METRES_PER_RESULT = 40.0
private const val MAX_MAP_RESULTS = 50
private const val MAX_MAP_STOPS = 300

// The slot of the map pictures of this page (see MapImages).
private const val MAP_IMAGE_SLOT = "map"

