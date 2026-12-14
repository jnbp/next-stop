package io.github.jnbp.nextstop.ui

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.REGION_COVER_CELL
import io.github.jnbp.nextstop.data.areaRows
import io.github.jnbp.nextstop.data.coverageMapWithPackAreas
import io.github.jnbp.nextstop.data.AppLanguage
import io.github.jnbp.nextstop.data.CoverageMap
import io.github.jnbp.nextstop.data.MapArea
import io.github.jnbp.nextstop.data.MapAreaPack
import io.github.jnbp.nextstop.data.MapBox
import io.github.jnbp.nextstop.data.MapGesture
import io.github.jnbp.nextstop.data.MapLimits
import io.github.jnbp.nextstop.data.MapProjection
import io.github.jnbp.nextstop.data.MapView
import io.github.jnbp.nextstop.data.RegionRow
import io.github.jnbp.nextstop.data.lerpView
import io.github.jnbp.nextstop.data.mapGestureStep
import io.github.jnbp.nextstop.data.mapAreaOf
import io.github.jnbp.nextstop.data.mapHomeBox
import io.github.jnbp.nextstop.data.RegionCountry
import io.github.jnbp.nextstop.data.RegionVerdict
import io.github.jnbp.nextstop.data.hitArea
import io.github.jnbp.nextstop.data.mapAreaLooks
import io.github.jnbp.nextstop.data.mapAreaRegions
import io.github.jnbp.nextstop.data.mapAreaVerdict
import io.github.jnbp.nextstop.data.parseCoverageMap
import io.github.jnbp.nextstop.data.regionCountries
import io.github.jnbp.nextstop.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/*
 * rv83: the schematic coverage map (docs/regions.md, "The coverage map"), in the step "Deine
 * Region" (compact, below the card of the detected region) and on the page "Regionen & Daten".
 * Country outlines of the world (coarse) and of Europe, the states of Germany and the
 * voivodeships of Poland as areas of their own (each is a pack), filled in the colour of their data level, a dark outline
 * where the data is on the phone (dashed while it loads), a dot where the phone is. A tap on an
 * area shows its name, level and size below the map, with "Laden" or "Löschen". Drawn with a
 * Canvas from a small bundled asset (Natural Earth, public domain): no tiles, no network.
 * The rules (hit-testing, colours, frame) are in data/CoverageMap.kt.
 */

/** The outlines, read once from the assets. */
internal object CoverageMapAsset {
    private const val ASSET = "coverage-map.txt"

    @Volatile
    private var cached: CoverageMap? = null

    fun load(context: Context): CoverageMap {
        cached?.let { return it }
        val map = try {
            parseCoverageMap(context.assets.open(ASSET).bufferedReader().use { it.readText() })
        } catch (e: IOException) {
            CoverageMap.EMPTY
        }
        cached = map
        return map
    }
}

/** For the UI walkthrough: an area to select as a tap would (debug builds read it; null: none asked). */
object CoverageMapPick {
    var asked by mutableStateOf<String?>(null)

    /** rv176: the store pictures keep the map on the whole world (no flight to the region). Only that test sets it. */
    @Volatile
    var holdWorld = false
}

// How long the map holds the world, flies to the region and zooms: see CoverageFlight.kt (rv95).

// How long "Mit zwei Fingern verschieben" stays after a drag with one finger.
private const val TWO_FINGERS_HINT_MILLIS = 2_000L

/** The view kept over a rotation of the screen (the activity is made anew): no flight from the world again. */
private val MapViewSaver = Saver<MapView?, DoubleArray>(
    save = { view -> view?.let { doubleArrayOf(it.cx, it.cy, it.scale) } },
    restore = { saved -> if (saved.size == 3) MapView(saved[0], saved[1], saved[2]) else null },
)

/** The fill of a level: calm, the level colours of the app made light. */
internal fun levelFill(verdict: RegionVerdict): Color = when (verdict) {
    RegionVerdict.VeryGood -> AppColors.Early.copy(alpha = 0.55f)
    RegionVerdict.Good -> AppColors.Blue.copy(alpha = 0.42f)
    RegionVerdict.TimetableOnly -> AppColors.AmberInk.copy(alpha = 0.32f)
    RegionVerdict.Unknown -> AppColors.Muted.copy(alpha = 0.14f)
}

/**
 * The map with its legend and, once an area is tapped, what it is. [compact]: in the step of the
 * setup, a little lower and without the hint line.
 *
 * rv89: the whole world first, then a calm flight (rv95: the world held 1.2 s, then 2.5 s
 * eased in and out; a jump where the system has animations off) to the region detected or looked at with its neighbours, or to all of Europe
 * where none is known; the user grasps how far the data reaches. Two fingers zoom and move the
 * map, a double tap zooms in; one finger stays the page's (it scrolls, or swipes the pager of the
 * setup) and the map says "Mit zwei Fingern verschieben" (rv89 review: mapGestureStep); "Ansicht zurücksetzen" brings the region back. A tap names the area under
 * the finger (the tolerance is in dp on the screen, at any zoom).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CoverageMapCard(state: RegionPacks.State, compact: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val outlines by produceState(CoverageMap.EMPTY) { value = withContext(Dispatchers.IO) { CoverageMapAsset.load(context) } }
    // rv105world: countries with packs but too small for the outlines (Singapore, Hong Kong) get a box of their own.
    val map = remember(outlines, state.manifest) {
        coverageMapWithPackAreas(outlines, state.manifest?.regions.orEmpty().map { it.country to it.cover }, state.manifest?.cell ?: REGION_COVER_CELL)
    }
    val german = AppLanguage.code == "de"
    val rows = state.rows
    val countries = remember(rows, state.coverage, german) {
        regionCountries(rows, state.coverage, RegionPacks::countryDisplayName, german).associateBy { it.code }
    }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    // rv99regions: the area a tap (or a pick, as a tap would) asks the map to zoom to.
    var zoomTo by remember { mutableStateOf<String?>(null) }
    val asked = CoverageMapPick.asked
    LaunchedEffect(asked) {
        if (asked != null) {
            selected = asked
            zoomTo = asked
            CoverageMapPick.asked = null
        }
    }
    val position = RegionPacks.positionNow()
    // In the setup the list of the regions shows only on "Selbst auswählen": TalkBack is pointed to the card above instead.
    val description = stringResource(if (compact) R.string.rv83_map_desc_setup else R.string.rv83_map_desc)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(AppColors.Card)
            .testTag(UiTags.COVERAGE_MAP)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text = stringResource(R.string.rv83_map_title), color = AppColors.Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        val density = LocalDensity.current
        val tolerancePx = with(density) { 10.dp.toPx() }
        val tinyPx = with(density) { 7.dp.toPx() }
        val colors = MapColors(
            outline = AppColors.Card,
            loaded = AppColors.Ink,
            loading = AppColors.Blue,
            selected = AppColors.Blue,
            dot = AppColors.Blue,
            ring = AppColors.Card,
        )
        // Worked out once per map, never per frame: the outlines as paths in projected degrees
        // (moved and scaled by the view when drawn), how each area looks, the strokes (rv83 review).
        val shapes = remember(map) { mapShapes(map) }
        val busyIds = remember(state.jobs) { state.jobs.map { it.id }.toSet() }
        val offered = remember(state.manifest) { { row: RegionRow -> packOffered(row, state) } }
        val looks = remember(map, rows, countries, busyIds, state.manifest) { mapAreaLooks(map, rows, countries, busyIds, offered) }
        val strokes = remember(density) { MapStrokes(density) }
        val selectedIndex = selected?.let { key -> map.areas.indexOfFirst { it.key == key } } ?: -1
        var box by remember { mutableStateOf(IntSize.Zero) }
        val limits = remember(box) { if (box.width > 0 && box.height > 0) MapLimits(box.width.toFloat(), box.height.toFloat()) else null }
        // Where the map comes to rest: the region detected (or looked at) with its neighbours, else Europe.
        val homeArea = remember(map, state.here?.id) { mapAreaOf(map, state.here) }
        val home = remember(limits, homeArea, position) { limits?.fit(mapHomeBox(homeArea, position)) }
        // Kept over a rotation of the screen, with whether the user moved it (rv89 review).
        var view by rememberSaveable(stateSaver = MapViewSaver) { mutableStateOf<MapView?>(null) }
        // True once the user moved the map: a region found later no longer moves it by itself.
        var touched by rememberSaveable { mutableStateOf(false) }
        // Counts the drags with one finger: each shows "Mit zwei Fingern verschieben" for a while.
        var oneFingerDrags by remember { mutableStateOf(0) }
        // Whether the touch now was a drag with one finger: its lifting is no tap (the page around may not have taken it).
        val touch = remember { MapTouch() }
        val flight = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        var flying by remember { mutableStateOf<Job?>(null) }
        // When the world's hold began (uptime ms): when the map, started on the whole world, came into view; null after a rotation.
        var worldSince by remember { mutableStateOf<Long?>(null) }
        // rv99regions: whether the map started on the whole world here (not a view kept over a rotation).
        var startedOnWorld by remember { mutableStateOf(false) }
        // rv99regions: whether the map has been in view (coverageInView): the hold and the flight wait for it.
        var seen by remember { mutableStateOf(false) }
        // A finger on the map ends a flight at once, where it is: it never pulls the map away under the finger.
        fun stopFlight() {
            flying?.cancel()
            flying = null
        }
        // [hold]: the time the map stays where it is first (the whole world, rv95); a finger ends it too.
        fun fly(to: MapView, millis: Int, hold: Long = 0L, easing: Easing = FastOutSlowInEasing) {
            stopFlight()
            // Animations off in the system: straight there (SystemAnimation).
            if (!SystemAnimation.on) {
                view = to
                return
            }
            flying = scope.launch {
                if (hold > 0L) delay(hold)
                val from = view ?: to
                flight.snapTo(0f)
                flight.animateTo(1f, tween(millis, easing = easing)) { view = lerpView(from, to, value.toDouble()) }
            }
        }
        LaunchedEffect(limits, home, map, seen) {
            val bounds = limits ?: return@LaunchedEffect
            val target = home ?: return@LaunchedEffect
            if (map.areas.isEmpty()) return@LaunchedEffect
            // After a rotation the view kept is fitted into the new box; else the map starts on the world.
            if (view == null) startedOnWorld = true
            view = view?.let(bounds::clamp) ?: bounds.fit(MapBox.WORLD)
            // rv99regions: the world stays until the map is in view; only then the hold and the flight
            // start, so they are seen (the setup's map sits below the fold, its page built ahead).
            if (!seen) return@LaunchedEffect
            // Only a map that starts on the world holds it a moment first (not after a rotation or a
            // region found after the hold); a region found during the hold waits out its rest.
            val clock = SystemClock.uptimeMillis()
            if (startedOnWorld && worldSince == null) worldSince = clock
            if (!touched && !CoverageMapPick.holdWorld) fly(target, COVERAGE_FLY_MILLIS, hold = coverageHoldLeft(worldSince, clock), easing = CoverageEasing)
        }
        // rv99regions: a tapped area comes gently into the middle with its neighbours; "Ansicht zurücksetzen" goes back.
        LaunchedEffect(zoomTo, limits, map) {
            val key = zoomTo ?: return@LaunchedEffect
            val bounds = limits ?: return@LaunchedEffect
            val area = map.area(key) ?: return@LaunchedEffect
            if (view == null) return@LaunchedEffect
            zoomTo = null
            touched = true
            fly(bounds.fit(coverageTapBox(area)), COVERAGE_TAP_MILLIS, easing = CoverageEasing)
        }
        LaunchedEffect(oneFingerDrags) {
            if (oneFingerDrags > 0) delay(TWO_FINGERS_HINT_MILLIS)
            oneFingerDrags = 0
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (compact) 1.5f else 1.25f)
                .clip(RoundedCornerShape(14.dp))
                .background(AppColors.Chip.copy(alpha = 0.45f))
                .onSizeChanged { box = it }
                .onGloballyPositioned { coordinates ->
                    if (!seen) {
                        val shown = coordinates.boundsInWindow()
                        val window = coordinates.findRootCoordinates().size.height.toFloat()
                        seen = coverageInView(shown.width, shown.height, coordinates.size.width.toFloat(), coordinates.size.height.toFloat(), window)
                    }
                }
                .semantics { contentDescription = description }
                .pointerInput(map, limits, rows) {
                    val bounds = limits ?: return@pointerInput
                    detectTapGestures(
                        onDoubleTap = { at ->
                            if (touch.dragged) return@detectTapGestures
                            val now = view ?: return@detectTapGestures
                            touched = true
                            fly(bounds.zoom(now, 2.0, at.x, at.y), COVERAGE_ZOOM_MILLIS)
                        },
                        onTap = { tap ->
                            if (touch.dragged) return@detectTapGestures
                            val now = view ?: return@detectTapGestures
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val lat = now.lat(tap.y, h)
                            val area = hitArea(map, now.lon(tap.x, w), lat, now.degrees(tolerancePx, lat), tappable = { mapAreaRegions(it, rows).isNotEmpty() })
                            selected = if (area == null || area.key == selected) null else area.key
                            if (selected != null) zoomTo = selected
                        },
                    )
                }
                .pointerInput(limits) {
                    val bounds = limits ?: return@pointerInput
                    val slop = viewConfiguration.touchSlop
                    // rv89 review: two fingers move and zoom the map; one finger is left to the page
                    // around it (nothing consumed), which scrolls or swipes (mapGestureStep).
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        touch.dragged = false
                        var mode = MapGesture.Undecided
                        var travelled = Offset.Zero
                        do {
                            val event = awaitPointerEvent()
                            val down = event.changes.filter { it.pressed }
                            if (mode == MapGesture.Undecided && down.size == 1) travelled += down[0].positionChange()
                            val next = mapGestureStep(mode, down.size, travelled.getDistance(), slop)
                            if (next == MapGesture.OneFinger && mode != MapGesture.OneFinger) {
                                touch.dragged = true
                                oneFingerDrags++
                            }
                            mode = next
                            if (mode == MapGesture.Transform && event.changes.none { it.isConsumed }) {
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val now = view
                                if (now != null && (zoom != 1f || pan != Offset.Zero)) {
                                    touched = true
                                    stopFlight()
                                    val centroid = event.calculateCentroid(useCurrent = true)
                                    view = bounds.zoom(bounds.pan(now, pan.x, pan.y), zoom.toDouble(), centroid.x, centroid.y)
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize().clearAndSetSemantics { }) {
                val v = view ?: return@Canvas
                if (looks.size != shapes.paths.size) return@Canvas
                val s = v.scale.toFloat()
                val w = size.width
                val h = size.height
                // What lies in the box now, in projected degrees: areas outside it are not drawn.
                val left = v.cx - w / 2 / v.scale
                val right = v.cx + w / 2 / v.scale
                val top = v.cy + h / 2 / v.scale
                val bottom = v.cy - h / 2 / v.scale
                clipRect {
                    withTransform({
                        translate((w / 2 - v.cx * v.scale).toFloat(), (h / 2 + v.cy * v.scale).toFloat())
                        scale(s, s, pivot = Offset.Zero)
                    }) {
                        val outline = Stroke(width = strokes.outline / s)
                        val loaded = Stroke(width = strokes.loaded / s)
                        val partly = Stroke(width = strokes.partly / s)
                        for (i in shapes.paths.indices) {
                            if (!shapes.inView(i, left, right, bottom, top)) continue
                            val path = shapes.paths[i]
                            val look = looks[i]
                            drawPath(path, levelFill(look.verdict))
                            drawPath(path, colors.outline, style = outline)
                            when (look.pack) {
                                MapAreaPack.Loaded -> drawPath(path, colors.loaded, style = loaded)
                                MapAreaPack.Partly -> drawPath(path, colors.loaded.copy(alpha = 0.5f), style = partly)
                                MapAreaPack.Loading -> drawPath(
                                    path,
                                    colors.loading,
                                    style = Stroke(width = strokes.loaded / s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(strokes.dash / s, strokes.gap / s))),
                                )
                                MapAreaPack.None -> Unit
                            }
                        }
                        if (selectedIndex >= 0 && selectedIndex < shapes.paths.size) drawPath(shapes.paths[selectedIndex], colors.selected, style = Stroke(width = strokes.selected / s))
                    }
                    // Areas too small to see at this zoom keep a dot of their colour, where they have data or a pack:
                    // never a grey one, which read as the phone's position (rv89: Liechtenstein).
                    for (i in shapes.paths.indices) {
                        if (!shapes.inView(i, left, right, bottom, top)) continue
                        val look = looks[i]
                        if (look.verdict == RegionVerdict.Unknown && look.pack == MapAreaPack.None) continue
                        val wide = (shapes.east[i] - shapes.west[i]) * v.scale
                        val tall = (shapes.north[i] - shapes.south[i]) * v.scale
                        if (wide >= tinyPx && tall >= tinyPx) continue
                        val centre = Offset(
                            (w / 2 + ((shapes.west[i] + shapes.east[i]) / 2 - v.cx) * v.scale).toFloat(),
                            (h / 2 - ((shapes.north[i] + shapes.south[i]) / 2 - v.cy) * v.scale).toFloat(),
                        )
                        drawCircle(levelFill(look.verdict).copy(alpha = 1f), radius = strokes.tinyRadius, center = centre)
                    }
                    position?.let { (lat, lon) ->
                        val centre = Offset(v.x(lon, w), v.y(lat, h))
                        drawCircle(colors.ring, radius = strokes.ringRadius, center = centre)
                        drawCircle(colors.dot, radius = strokes.dotRadius, center = centre)
                    }
                }
            }
            if (touched && home != null) {
                Text(
                    text = stringResource(R.string.rv89_map_reset),
                    color = AppColors.Blue,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .testTag(UiTags.COVERAGE_MAP_RESET)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppColors.Card.copy(alpha = 0.92f))
                        .clickable(role = Role.Button) {
                            touched = false
                            fly(home, COVERAGE_RESET_MILLIS)
                        }
                        .defaultMinSize(minHeight = 32.dp)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                )
            }
            TwoFingersHint(visible = oneFingerDrags > 0, modifier = Modifier.align(Alignment.BottomCenter))
        }
        MapLegend()
        val area = selected?.let { map.area(it) }
        if (area != null) {
            AreaInfo(area, state, countries)
        } else if (!compact) {
            // rv103: its own line height (the inherited one of the body spread its two lines apart, walkthrough 48).
            Text(text = stringResource(R.string.rv89_map_hint), color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

/** "Mit zwei Fingern verschieben": a calm pill at the foot of the map after a drag with one finger. */
@Composable
private fun TwoFingersHint(visible: Boolean, modifier: Modifier = Modifier) {
    // rv99regions: a short tween out, so no faint ghost of the hint lingers at the map's foot (the default spring has a long tail).
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(180)), exit = fadeOut(tween(220)), modifier = modifier) {
        Text(
            text = stringResource(R.string.rv89_map_two_fingers),
            color = AppColors.Ink,
            fontSize = 12.sp,
            modifier = Modifier
                .padding(8.dp)
                .testTag(UiTags.COVERAGE_MAP_HINT)
                .clip(RoundedCornerShape(12.dp))
                .background(AppColors.Card.copy(alpha = 0.92f))
                .padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

/** What the touch on the map now is, shared by its two pointer handlers (not state: nothing is drawn from it). */
private class MapTouch {
    var dragged = false
}

// Colours read once per composition (AppColors are read in composition, not in the draw lambda).
private class MapColors(val outline: Color, val loaded: Color, val loading: Color, val selected: Color, val dot: Color, val ring: Color)

/**
 * The outlines once per map, in projected degrees (x the longitude, y the Mercator y turned so
 * north is up): a path per area and its bounds, for leaving out what is not in view.
 */
private class MapShapes(val paths: List<Path>, val west: DoubleArray, val east: DoubleArray, val south: DoubleArray, val north: DoubleArray) {
    /** Whether area [i] reaches into the box shown (projected degrees): no array per frame. */
    fun inView(i: Int, left: Double, right: Double, bottom: Double, top: Double): Boolean =
        east[i] >= left && west[i] <= right && north[i] >= bottom && south[i] <= top
}

private fun mapShapes(map: CoverageMap): MapShapes {
    val areas = map.areas
    return MapShapes(
        paths = areas.map { areaPath(it) },
        west = DoubleArray(areas.size) { areas[it].west },
        east = DoubleArray(areas.size) { areas[it].east },
        south = DoubleArray(areas.size) { MapProjection.y(areas[it].south) },
        north = DoubleArray(areas.size) { MapProjection.y(areas[it].north) },
    )
}

/** The widths and radii of the map in pixels, made once per density (strokes are divided by the zoom when drawn). */
private class MapStrokes(density: Density) {
    val outline: Float
    val loaded: Float
    val partly: Float
    val selected: Float
    val dash: Float
    val gap: Float
    val tinyRadius: Float
    val ringRadius: Float
    val dotRadius: Float

    init {
        with(density) {
            outline = 0.8.dp.toPx()
            loaded = 1.6.dp.toPx()
            partly = 1.2.dp.toPx()
            selected = 2.4.dp.toPx()
            dash = 4.dp.toPx()
            gap = 3.dp.toPx()
            tinyRadius = 3.dp.toPx()
            ringRadius = 6.dp.toPx()
            dotRadius = 4.dp.toPx()
        }
    }
}

private fun areaPath(area: MapArea): Path = Path().apply {
    area.rings.forEach { ring ->
        for (i in ring.indices step 2) {
            val x = ring[i].toFloat()
            val y = (-MapProjection.y(ring[i + 1])).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

/** The legend: the four levels and what a dark outline means. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapLegend() {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(RegionVerdict.VeryGood, RegionVerdict.Good, RegionVerdict.TimetableOnly, RegionVerdict.Unknown).forEach { verdict ->
                LegendItem(verdictText(verdict), levelFill(verdict), outline = null)
            }
            LegendItem(stringResource(R.string.rv83_legend_loaded), Color.Transparent, outline = AppColors.Ink)
        }
        // rv99regions: what the two greens and blues mean, so a neighbour greener than most German states reads as intended.
        Text(text = stringResource(R.string.rv99_map_levels), color = AppColors.Muted, fontSize = 11.sp, lineHeight = 14.sp)
        // rv89 review: the fill is the level with the region's station data, loaded or not; the outline says which.
        Text(text = stringResource(R.string.rv89_map_colours), color = AppColors.Muted, fontSize = 11.sp, lineHeight = 14.sp)
    }
}

@Composable
private fun LegendItem(label: String, fill: Color, outline: Color?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Canvas(modifier = Modifier.size(12.dp)) {
            drawRoundRect(fill, cornerRadius = CornerRadius(3.dp.toPx()))
            if (outline != null) {
                val stroke = 1.6.dp.toPx()
                drawRoundRect(outline, topLeft = Offset(stroke / 2, stroke / 2), size = Size(size.width - stroke, size.height - stroke), cornerRadius = CornerRadius(3.dp.toPx()), style = Stroke(stroke))
            }
        }
        Text(text = label, color = AppColors.Muted, fontSize = 11.sp)
    }
}

/** What a tapped area is: its name and level, then each of its regions with its pack (size, load or delete). */
@Composable
private fun AreaInfo(area: MapArea, state: RegionPacks.State, countries: Map<String, RegionCountry>) {
    val rows = mapAreaRegions(area, state.rows)
    val language = AppLanguage.code
    val name = if (area.regionId != null) rows.firstOrNull()?.name(language) ?: area.key else countries[area.country]?.name(language) ?: area.country
    val verdict = mapAreaVerdict(area, state.rows, countries) { packOffered(it, state) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AppColors.Chip.copy(alpha = 0.6f))
            .testTag(UiTags.COVERAGE_MAP_INFO)
            .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = name, color = AppColors.Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(text = verdictText(verdict), color = verdictColor(verdict), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
        val single = rows.singleOrNull()
        // rv105world: a country of many regions (the United States: 51) lists only those that matter now, under a count.
        val listed = remember(rows, state.jobs, state.hereId) { areaRows(rows, state.hereId, { id -> state.job(id) != null }) }
        // rv104: under the level, what is live there, positively (see RealtimeOffer).
        val offer = if (single != null) {
            io.github.jnbp.nextstop.data.realtimeOffer(single, state.coverage.of(single.country), wholeCountry = area.regionId == null || single.id.startsWith("country-"))
        } else {
            countries[area.country]?.let { io.github.jnbp.nextstop.data.realtimeOffer(it) } ?: io.github.jnbp.nextstop.data.RealtimeOffer.Unknown
        }
        RealtimeOfferLine(offer)
        if (single != null) {
            // rv99regions: the level stands in the header; below only what the region lacks (never the level twice).
            gapText(io.github.jnbp.nextstop.data.regionStationGap(single, state.canLoad(single.id)))?.let { gap ->
                Text(text = gap.replaceFirstChar { it.uppercase() }, color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
            PackControls(row = single, job = state.job(single.id), canLoad = state.canLoad(single.id))
        } else {
            if (listed.summed) {
                Text(
                    text = stringResource(R.string.rv105_area_loaded, listed.loaded, listed.total),
                    color = AppColors.Ink,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.testTag(UiTags.COVERAGE_MAP_AREA_COUNT),
                )
            }
            listed.rows.forEach { row ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(text = row.name(language), color = AppColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    PackControls(row = row, job = state.job(row.id), canLoad = state.canLoad(row.id))
                }
            }
            if (listed.summed) {
                Text(text = stringResource(R.string.rv105_area_all_in_list, listed.total), color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
    }
}

/** The flight from the world to the region (rv95): a gentle ease-in-out, see coverageEase. */
private val CoverageEasing = Easing { coverageEase(it) }
