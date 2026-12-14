package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.TimeTone
import io.github.jnbp.nextstop.data.estimatedClockText
import io.github.jnbp.nextstop.data.distinctStopNames
import io.github.jnbp.nextstop.data.StopAction
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.Layout
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.RectF
import androidx.compose.ui.platform.testTag
import java.time.OffsetDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.geojson.Point
import kotlin.math.sqrt
import kotlin.math.cos
import kotlin.math.roundToInt
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.Stopover
import io.github.jnbp.nextstop.data.TripCourse
import io.github.jnbp.nextstop.data.plainStopName
import io.github.jnbp.nextstop.data.plausible
import io.github.jnbp.nextstop.data.ridePlace
import io.github.jnbp.nextstop.data.townOf
import io.github.jnbp.nextstop.data.townedStopName
import io.github.jnbp.nextstop.ui.theme.AppColors
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

/**
 * The trip whose course is shown, with what is known of it before it is loaded.
 * [fromStop] is the name of the stop it was opened from, as the provider spells it.
 * [line], [product] and the colours ([color], [textColor], [at]) are those of the ride,
 * departure or vehicle it was opened from: they name the course, not what the provider's
 * trip calls itself (a run that begins as one line and goes on as another, a night line
 * that becomes a day line, names only its first line).
 */
data class CourseRequest(
    val tripId: String,
    val line: String?,
    val product: String,
    val direction: String?,
    val fromStop: String?,
    val color: Int? = null,
    val textColor: Int? = null,
    val at: Pair<Double, Double>? = null,
    /**
     * Opened from a vehicle on the map: the camera first shows the vehicle and its next stops
     * (see aheadFrame), and the header offers the whole line.
     */
    val fromVehicle: Boolean = false,
)

/**
 * [course] as the ride of [request] names it (see [CourseRequest]): its line, product and the
 * provider's colours where the request knows them; the trip's own where it does not.
 */
fun courseAsRequested(course: TripCourse, request: CourseRequest?): TripCourse {
    if (request == null || request.tripId != course.tripId) return course
    return course.copy(
        line = request.line?.takeIf { it.isNotBlank() && it != "?" } ?: course.line,
        product = request.product.takeIf { it.isNotEmpty() } ?: course.product,
        providerColor = request.color ?: course.providerColor,
        providerTextColor = if (request.color != null) request.textColor else course.providerTextColor,
    )
}

/** rv103: how long the sheet of a line course takes to go away or come back before the line is framed anew (ms). */
const val COURSE_SHEET_SETTLE_MILLIS = 450L

// Every stop of a course takes one row of this height.
private val COURSE_ROW = 40.dp

/**
 * The course of one line: its name on top, the map with its way free in the middle, and
 * below a sheet with all its stops and their times, with the vehicle on its way between
 * them. The sheet can be put away below its handle. A tap on a stop shows it on the map, its ⋮ (or a long press) opens the menu of the stop.
 */
@Composable
fun CourseScreen(
    request: CourseRequest,
    course: TripCourse?,
    failed: Boolean,
    now: OffsetDateTime,
    onBack: () -> Unit,
    onShowStop: (Stop) -> Unit,
    onStopAction: (Stop, StopAction) -> Unit,
    liveProgress: ((Long) -> Float?)? = null,
    onWholeLine: (() -> Unit)? = null,
    wholeShown: Boolean = false,
    /** rv103: the user put the sheet away (true) or brought it back: the map frames the line in the room it leaves. */
    onSheetMoved: (Boolean) -> Unit = {},
) {
    var sheetAway by remember { mutableStateOf(false) }
    // The times as shown: an implausible prognosis of the provider gives way to an estimate.
    val course = remember(course) { course?.plausible() }
    // The ride it was opened from names it (see CourseRequest), the trip only where that says nothing.
    val line = request.line?.takeIf { it.isNotBlank() && it != "?" } ?: course?.line
    val product = request.product.takeIf { it.isNotEmpty() } ?: course?.product.orEmpty()
    val direction = course?.direction ?: request.direction
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // The list never takes more than this, so the line on the map stays in view above it.
        val listHeight = maxHeight * 0.4f
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 12.dp, end = 12.dp, bottom = LocalNavInset.current),
        ) {
            GlassSurface(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    // The map frames the course between this header and the list below.
                    .coversMapTop(),
                shape = RoundedCornerShape(30.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RoundButton(
                        glyph = Glyph.Back,
                        description = stringResource(R.string.back),
                        onClick = onBack,
                        solid = true,
                    )
                    LineBadge(
                        line,
                        product,
                        // The place of the course, as the map and the list colour it (see lineColor(course)).
                        at = course?.ridePlace ?: request.at,
                        provided = request.color ?: course?.providerColor,
                        providedText = if (request.color != null) request.textColor else course?.providerTextColor,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.line_course),
                            color = AppColors.Muted,
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                        // The direction fades in once the course says it: an arrow before the
                        // destination, so its name fits; read out as "towards …".
                        FadeSwap(target = direction?.plainStopName() ?: "") { shownDirection ->
                            val spoken = stringResource(R.string.direction, shownDirection)
                            Text(
                                text = if (shownDirection.isEmpty()) "" else stringResource(R.string.direction_arrow, shownDirection),
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = if (shownDirection.isEmpty()) Modifier else Modifier.semantics { contentDescription = spoken },
                            )
                        }
                    }
                    // Opened close up at a vehicle: one tap shows all of its line.
                    if (onWholeLine != null) WholeLineChip(whole = wholeShown, onClick = onWholeLine)
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            CollapsibleBottom(
                collapsed = sheetAway,
                onCollapsed = {
                    sheetAway = it
                    onSheetMoved(it)
                },
                modifier = Modifier.fillMaxWidth(),
                // rv137: its edge as drawn, in every frame of a pull and of its going and coming:
                // the names of the ends on the map follow it (see CourseMarkers).
                edge = Modifier.coversMapBottom(),
                reportsRest = true,
            ) {
                // The sheet's glass and its handle are CollapsibleBottom's: the handle moves with it.
                Box(modifier = Modifier.fillMaxWidth()) {
                    // Loading, a note or the stops: a change between them cross-fades.
                    val phase = when {
                        course == null && !failed -> COURSE_LOADING
                        course == null || course.stops.isEmpty() -> COURSE_FAILED
                        else -> COURSE_SHOWN
                    }
                    FadeSwap(target = phase) { shownPhase ->
                    val shownCourse = course
                    when {
                        shownPhase == COURSE_LOADING -> LoadingRow(
                            text = stringResource(R.string.course_loading),
                            modifier = Modifier.padding(18.dp),
                        )

                        shownPhase == COURSE_FAILED || shownCourse == null -> Text(
                            text = stringResource(R.string.course_failed),
                            color = AppColors.DelayRed,
                            modifier = Modifier.padding(18.dp),
                        )

                        else -> CourseStops(
                            course = shownCourse,
                            fromStop = request.fromStop,
                            now = now,
                            maxHeight = listHeight,
                            onShowStop = onShowStop,
                            onStopAction = onStopAction,
                            liveProgress = liveProgress,
                        )
                    }
                    }
                }
            }
        }
    }
}

/**
 * "Whole line": zooms the map out to the whole way of the course; once it shows it, "Next stops"
 * goes back to the vehicle. As the via chip: glass, text and a small icon; the change of label
 * and icon cross-fades while the chip takes its new width.
 */
@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun WholeLineChip(whole: Boolean, onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .springPress(interactions)
            .clip(shape)
            .background(AppColors.Card)
            .border(1.dp, glassRim(), shape)
            .clickable(interactionSource = interactions, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
            .heightIn(min = 36.dp)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = whole,
            transitionSpec = {
                (fadeIn(tween(CHIP_SWAP_MILLIS, delayMillis = CHIP_SWAP_MILLIS / 3)) +
                    scaleIn(tween(CHIP_SWAP_MILLIS), initialScale = 0.9f))
                    .togetherWith(fadeOut(tween(CHIP_SWAP_MILLIS / 2)))
                    .using(SizeTransform(clip = false) { _, _ -> tween(CHIP_SWAP_MILLIS) })
            },
            contentAlignment = Alignment.Center,
            label = "wholeLine",
        ) { shownWhole ->
            Row(
                modifier = Modifier.heightIn(min = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                GlyphIcon(if (shownWhole) Glyph.Locate else Glyph.Route, size = 16.dp)
                Text(
                    text = stringResource(if (shownWhole) R.string.course_next_stops else R.string.course_whole_line),
                    color = AppColors.Ink,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

// The label of the "Whole line" chip changes over this long.
private const val CHIP_SWAP_MILLIS = 300

// What the sheet of a course shows (see CourseScreen).
private const val COURSE_LOADING = 0
private const val COURSE_FAILED = 1
private const val COURSE_SHOWN = 2

/** All stops of a course under each other, with the list opened at the stop the course was asked from. */
@Composable
private fun CourseStops(
    course: TripCourse,
    fromStop: String?,
    now: OffsetDateTime,
    maxHeight: Dp,
    onShowStop: (Stop) -> Unit,
    onStopAction: (Stop, StopAction) -> Unit,
    liveProgress: ((Long) -> Float?)?,
) {
    val color = lineColor(course)
    val stops = course.stops
    // The first stop the vehicle has not left yet; everything before it lies behind.
    val ahead = stops.indexOfFirst { (it.departure ?: it.arrival)?.isAfter(now) == true }
    // The stop it was opened from; on a ring, which calls there more than once, its next call.
    val focus = (ahead.coerceAtLeast(0) until stops.size).firstOrNull { stops[it].name == fromStop }
        ?: stops.indexOfFirst { it.name == fromStop }
    val scroll = rememberScrollState()
    val rowPixels = with(LocalDensity.current) { COURSE_ROW.toPx() }
    // Once per trip the list moves to the stop that matters, with one stop before it in view.
    LaunchedEffect(course.tripId) {
        val target = if (focus >= 0) focus else ahead
        if (target > 1) scroll.scrollTo(((target - 1) * rowPixels).roundToInt())
    }
    // The town of the course (of the stop it was opened from, else of its first stop that names
    // one): stops in another town say theirs ("Kirchstr. · Zagelsdorf").
    val town = remember(stops, fromStop) { townOf(fromStop) ?: stops.firstNotNullOfOrNull { townOf(it.name) } }
    // Never two different stops alike in the list (#278).
    val names = remember(stops, town) { distinctStopNames(stops.map { it.name }, stops.map { townedStopName(it.name, town) }) }
    val clock = remember(stops) { StopClock(stops) }
    val uncertain = remember(stops) { stops.any { it.estimated } }
    val beat = rememberBeat()
    // New live times move the vehicle; it glides there instead of jumping (see Glide).
    val glide = remember { Glide(1) }
    val place = remember { DoubleArray(1) }
    Column {
        // Above the list, out of its scrolling: where the app estimated times, it says so.
        if (uncertain) {
            Text(
                text = stringResource(R.string.prognosis_uncertain),
                color = AppColors.Muted,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp),
            )
        }
        Box(
            modifier = Modifier
                .heightIn(max = maxHeight)
                .fadeEdges(scroll, horizontal = false)
                .verticalScroll(scroll)
                .padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            Column {
                stops.forEachIndexed { index, stop ->
                    CourseRow(
                        stop = stop,
                        color = color,
                        first = index == 0,
                        last = index == stops.lastIndex,
                        passed = ahead < 0 || index < ahead,
                        strong = index == focus,
                        name = names.getOrNull(index) ?: townedStopName(stop.name, town),
                        onShowStop = onShowStop,
                        onStopAction = onStopAction,
                    )
                }
            }
            // The vehicle on the rail, between the stops it is between right now. It is placed
            // by the clock at every beat, so it moves evenly from row to row.
            val shape = RoundedCornerShape(7.dp)
            Box(
                modifier = Modifier
                    .offset {
                        beat.intValue
                        val millis = System.currentTimeMillis()
                        // The live position where there is one, the same as on the map; else the timetable.
                        val live = liveProgress?.invoke(SystemClock.uptimeMillis())
                        if (live != null || clock.active(millis)) {
                            place[0] = (live ?: clock.progress(millis)).toDouble()
                            glide.follow(place, millis)
                            IntOffset(
                                (COURSE_RAIL_CENTRE - COURSE_VEHICLE_WIDTH / 2).roundToPx(),
                                (rowPixels * (place[0].toFloat() + 0.5f)).roundToInt() - 7.dp.roundToPx(),
                            )
                        } else {
                            glide.reset()
                            // Not on the road: far outside of the list.
                            IntOffset(-10_000, -10_000)
                        }
                    }
                    .size(width = COURSE_VEHICLE_WIDTH, height = 14.dp)
                    .clip(shape)
                    .background(AppColors.Lime)
                    .border(2.dp, AppColors.OnLime, shape),
            )
        }
    }
}

// Where the rail of a course runs, from the left edge of its rows: their padding, the time and the gap behind it.
private val COURSE_RAIL_CENTRE = 8.dp + 64.dp + 10.dp + 9.dp
private val COURSE_VEHICLE_WIDTH = 22.dp

/**
 * One stop of a course: its time, its place on the rail of the line and its name. Stops
 * the vehicle has [passed] are grey; the stop the course was opened from is [strong].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CourseRow(
    stop: Stopover,
    color: Color,
    first: Boolean,
    last: Boolean,
    passed: Boolean,
    strong: Boolean,
    name: String,
    onShowStop: (Stop) -> Unit,
    onStopAction: (Stop, StopAction) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val place = stop.place
    // The time to leave counts; the last stop only has the time to arrive.
    val time = stop.departure ?: stop.arrival
    val planned = if (stop.departure != null) stop.plannedDeparture else stop.plannedArrival
    val delayMinutes = stop.delaySeconds?.let { it / 60 }
    // Expected or timetable time, with or without "+2", as the delay setting says (see DelayDisplay).
    val display = LocalDelayDisplay.current
    val rail = if (passed) AppColors.Rail else color
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(COURSE_ROW)
                .clip(RoundedCornerShape(12.dp))
                .then(
                    if (place == null) {
                        Modifier
                    } else {
                        Modifier.combinedClickable(
                            onClickLabel = stringResource(R.string.show_on_map),
                            onLongClickLabel = stringResource(R.string.stop_menu),
                            onLongClick = { menuOpen = true },
                            onClick = { onShowStop(place) },
                        )
                    },
                )
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // rv131 (Warsaw, 11.12.: the leg arrives 05:00, the course said 05:15, its departure
            // after a long stop): where a stop has a stop of some minutes, its arrival stands
            // small above the departure ("an 05:00"), so both agree with the ride (see courseArrivalLine).
            val arrivalLine = courseArrivalLine(stop)
            Column(
                // Room for an estimated "~09:20" also at a large font size (rv110).
                modifier = Modifier.width(maxOf(64.dp, estimatedTimeWidth(), courseArrivalWidth())),
                horizontalAlignment = Alignment.End,
            ) {
                if (arrivalLine != null) {
                    Text(
                        text = stringResource(R.string.rv131_course_arrival, arrivalLine.clock()),
                        color = AppColors.Muted,
                        fontSize = COURSE_ARRIVAL_SIZE,
                        lineHeight = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag(UiTags.COURSE_ARRIVAL),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                ) {
                    // With the delay next to it; live times are green or red, timetable times dark.
                    // A time the app estimated is "~09:20" in italics and blue, without a delay (#277, rv110): it is a guess.
                    val estimatedHere = stop.estimated && !passed
                    if (!estimatedHere && delayMinutes != null && delayMinutes != 0 && !passed && display.strikesPlanned && planned != null) {
                        StruckTime(planned)
                    } else if (!estimatedHere && delayMinutes != null && delayMinutes != 0 && !passed && display.showsDelay) {
                        Text(
                            text = stringResource(R.string.delay_short, delayMinutes),
                            color = if (delayMinutes > 0) AppColors.DelayRed else AppColors.Early,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            maxLines = 1,
                        )
                    }
                    val clockText = time?.let { (if (stop.estimated) it else display.clockOf(it, planned)).clock() }
                        ?.let { if (estimatedHere) estimatedClockText(it) else it } ?: ""
                    Text(
                        text = clockText,
                        fontStyle = if (estimatedHere) FontStyle.Italic else null,
                        // Read out "ca. 09:20" as before the mark.
                        // rv111: a tap says why it is estimated.
                        modifier = estimatesSpoken(clockText).estimateWhy(time, stop.basis, estimatedHere),
                        color = when {
                            passed -> AppColors.Muted
                            stop.estimated -> timeToneColor(TimeTone.Estimated, AppColors.Ink)
                            else -> display.timeColor(delayMinutes != null, (delayMinutes ?: 0).toLong(), AppColors.Ink)
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                    )
                }
            }
            Canvas(
                modifier = Modifier
                    .width(18.dp)
                    .fillMaxHeight(),
            ) {
                val middle = Offset(size.width / 2f, size.height / 2f)
                val top = if (first) middle.y else 0f
                val bottom = if (last) middle.y else size.height
                drawLine(rail, Offset(middle.x, top), Offset(middle.x, bottom), strokeWidth = 6.dp.toPx())
                if (strong) {
                    drawCircle(AppColors.Card, radius = 9.dp.toPx(), center = middle)
                    drawCircle(AppColors.Ink, radius = 6.5.dp.toPx(), center = middle, style = Stroke(5.dp.toPx()))
                } else {
                    drawCircle(AppColors.Card, radius = 6.dp.toPx(), center = middle)
                    drawCircle(rail, radius = 4.5.dp.toPx(), center = middle, style = Stroke(3.dp.toPx()))
                }
            }
            // rv99: the fullest wording that fits the row ("Karl-Bonhoeffer-Nervenklinik" without its
            // signs), not the full name cut at its end (see FittedName).
            FittedName(
                name = name,
                color = if (passed) AppColors.Muted else AppColors.Ink,
                fontWeight = if (strong) FontWeight.ExtraBold else FontWeight.SemiBold,
                fontSize = 15.sp,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            // The menu of the stop in plain sight; the long press on the row is a shortcut. The
            // menu opens at the dots, on the right (see StopMenu), not at the start of the row.
            if (place != null) {
                Box {
                    MoreDots(label = stringResource(R.string.stop_menu), onClick = { menuOpen = true }, size = 32.dp)
                    StopMenu(
                        open = menuOpen,
                        onDismiss = { menuOpen = false },
                        onAction = { action -> onStopAction(place, action) },
                        place = place,
                    )
                }
            }
        }
    }
}

/**
 * The stops of a course on the map: a ring on the line for each, and a name at both ends
 * and at the stop the course was opened from. A name stands beside its ring while that is in
 * the free part of the map; else at the edge of that part with an arrow toward it (see
 * edgePointer), never somewhere the line is not. A name gives way where it would cover the
 * vehicle ([vehicleAt]: writes its latitude and longitude into the array it is given, false
 * when there is none) and where the map itself already writes that station's name.
 */
@Composable
fun CourseMarkers(
    map: MapLibreMap?,
    cameraTick: () -> Int,
    course: TripCourse,
    fromStop: String?,
    freeTop: () -> Float = { Float.NaN },
    freeBottom: () -> Float = { Float.NaN },
    vehicleAt: (DoubleArray) -> Boolean = { false },
) {
    if (map == null) return
    val color = lineColor(course)
    // Each ring sits on the line: a stop is put on the nearest point of the way, where that is near.
    val placed = remember(course.stops, course.path) {
        course.stops.mapNotNull { stop -> stop.place?.position?.let { stop to snapToPath(it, course.path) } }
    }
    // The places of the rings ([latitude, longitude] each) and their points on the screen,
    // projected all at once for each frame: no LatLng or PointF per ring and frame.
    val ringPlaces = remember(placed) { coordinatesOf(placed, extra = 0) }
    val ringPoints = remember(placed) { DoubleArray(placed.size * 2) }
    // The stroke of the rings, made once (not in every frame of a moving map).
    val ringDensity = LocalDensity.current
    val ring = remember(ringDensity) { Stroke(with(ringDensity) { 2.5.dp.toPx() }) }
    Canvas(modifier = Modifier.fillMaxSize()) {
        // Read here, so the rings are redrawn whenever the map moves.
        cameraTick()
        if (!MapAlive.alive(map)) return@Canvas
        if (ringPlaces.isNotEmpty()) map.projection.toScreenLocations(ringPlaces, ringPoints)
        for (index in placed.indices) {
            val spot = Offset(ringPoints[2 * index].toFloat(), ringPoints[2 * index + 1].toFloat())
            drawCircle(AppColors.Card, radius = 5.5.dp.toPx(), center = spot)
            drawCircle(color, radius = 4.dp.toPx(), center = spot, style = ring)
        }
    }
    val named = placed.filterIndexed { index, (stop, _) ->
        index == 0 || index == placed.lastIndex || stop.name == fromStop
    }
    // Which of the names the map already writes itself, next to their ring: looked at once the
    // camera comes to rest (the map places its own names after it moved), and once more a moment
    // later for the tiles that came in meanwhile; the names placed again on a change. Only the
    // label layers of the map are asked (see mapLabelLayers).
    val onMap = remember(named) { BooleanArray(named.size) }
    val onMapTick = remember { mutableIntStateOf(0) }
    val reach = with(LocalDensity.current) { MAP_NAME_REACH.toPx() }
    val labelLayers = remember { arrayOfNulls<Any>(2) }
    LaunchedEffect(named) {
        // Each rest of the camera (and the start) looks again; a new move ends a look not yet done.
        snapshotFlow { MapCamera.rests }.collectLatest {
            repeat(2) {
                delay(MAP_NAME_CHECK_MILLIS)
                // Not while the app is in the background (battery rule).
                AppVisibility.awaitVisible()
                val style = map.style ?: return@collectLatest
                if (labelLayers[0] !== style) {
                    labelLayers[0] = style
                    labelLayers[1] = mapLabelLayers(style.layers.filterIsInstance<SymbolLayer>().map { it.id to it.sourceId })
                }
                @Suppress("UNCHECKED_CAST")
                val layers = labelLayers[1] as Array<String>
                var changed = false
                named.forEachIndexed { index, (stop, position) ->
                    val shown = mapWritesName(map, position, stop.name, reach, layers)
                    if (shown != onMap[index]) {
                        onMap[index] = shown
                        changed = true
                    }
                }
                if (changed) onMapTick.intValue++
            }
        }
    }
    // The places of the names and, last, of the vehicle ([latitude, longitude] each) and their
    // points on the screen: projected all at once in each placement pass, so moving the map
    // makes no LatLng, PointF or Pair per name and frame.
    val labelPlaces = remember(named) { coordinatesOf(named, extra = 1) }
    val labelPoints = remember(named) { DoubleArray(labelPlaces.size) }
    val vehicleSpot = remember { DoubleArray(2) }
    val labelSpot = remember { FloatArray(2) }
    val edgeSpot = remember { FloatArray(3) }
    Layout(
        content = {
            named.forEach { (stop, _) ->
                val strong = stop.name == fromStop
                // The arrow toward the stop, shown with its name at the edge while the stop is off the free part.
                EdgeArrow(color = color)
                Text(
                    text = stop.name.plainStopName(),
                    color = if (strong) AppColors.OnInk else AppColors.Ink,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier
                        .shadow(3.dp, RoundedCornerShape(10.dp))
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (strong) AppColors.Ink else AppColors.Card)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        layout(width, height) {
            // Placed in the placement step, so moving the map costs no recomposition: right of
            // its ring, or left of it at the edge, always whole within the part of the map
            // between the header and the list (see mapLabelSpot).
            cameraTick()
            onMapTick.intValue
            // rv137 (the owner's Pixel: the arrow to the far end and the name of the start stayed
            // where they were while the sheet went away, and jumped later): the edges of the free
            // part are read here, so every reported move of the sheet places them anew at once,
            // in step with it, not only once the camera moves.
            MapEdges.tick
            if (!MapAlive.alive(map)) return@layout
            val count = named.size
            val vehicle = vehicleAt(vehicleSpot)
            labelPlaces[2 * count] = vehicleSpot[0]
            labelPlaces[2 * count + 1] = vehicleSpot[1]
            map.projection.toScreenLocations(labelPlaces, labelPoints)
            val vehicleX = labelPoints[2 * count].toFloat()
            val vehicleY = labelPoints[2 * count + 1].toFloat()
            val top = freeSpanTop(freeTop(), height.toFloat())
            val bottom = freeSpanBottom(freeBottom(), top, height.toFloat())
            val margin = 8.dp.toPx()
            for (index in 0 until count) {
                val arrow = placeables[2 * index]
                val placeable = placeables[2 * index + 1]
                val strong = named[index].first.name == fromStop
                val stopX = labelPoints[2 * index].toFloat()
                val stopY = labelPoints[2 * index + 1].toFloat()
                val away = edgeMarkerSpot(
                    stopX, stopY, arrow.width.toFloat(), placeable.width.toFloat(), placeable.height.toFloat(),
                    width.toFloat(), top, bottom, margin, gap = 4.dp.toPx(), out = edgeSpot, label = labelSpot,
                )
                if (away) {
                    // Off the free part: the arrow at its edge toward the stop, the name beside the arrow.
                    val arrowX = edgeSpot[0]
                    val arrowY = edgeSpot[1]
                    val angle = edgeSpot[2]
                    // rv165: the arrow and name of an end off the map give way where they would
                    // cover the vehicle, as the names beside their rings do: the vehicle matters more.
                    val pad = 6.dp.toPx()
                    val hidesVehicle = vehicle && (
                        boxCovers(arrowX - arrow.width / 2f, arrowY - arrow.height / 2f, arrowX + arrow.width / 2f, arrowY + arrow.height / 2f, vehicleX, vehicleY, pad) ||
                            boxCovers(labelSpot[0], labelSpot[1], labelSpot[0] + placeable.width, labelSpot[1] + placeable.height, vehicleX, vehicleY, pad)
                        )
                    val shown = if (hidesVehicle) 0f else 1f
                    arrow.placeWithLayer((arrowX - arrow.width / 2f).roundToInt(), (arrowY - arrow.height / 2f).roundToInt()) {
                        rotationZ = angle
                        alpha = shown
                    }
                    placeable.placeWithLayer(labelSpot[0].roundToInt(), labelSpot[1].roundToInt()) { alpha = shown }
                    continue
                }
                arrow.placeWithLayer(0, 0) { alpha = 0f }
                mapLabelSpot(
                    stopX, stopY,
                    placeable.width.toFloat(), placeable.height.toFloat(),
                    left = 0f, top = top, right = width.toFloat(), bottom = bottom,
                    gap = 9.dp.toPx(), margin = margin, out = labelSpot,
                )
                val x = labelSpot[0]
                val y = labelSpot[1]
                // Hidden over the vehicle (its badge and dot above its place) and where the map
                // writes the name itself; the one it was opened from stays.
                val overVehicle = vehicle &&
                    x < vehicleX + VEHICLE_HALF_WIDTH.toPx() && x + placeable.width > vehicleX - VEHICLE_HALF_WIDTH.toPx() &&
                    y < vehicleY + VEHICLE_BELOW.toPx() && y + placeable.height > vehicleY - VEHICLE_ABOVE.toPx()
                val hidden = overVehicle || (!strong && onMap.getOrElse(index) { false })
                placeable.placeWithLayer(x.roundToInt(), y.roundToInt()) { alpha = if (hidden) 0f else 1f }
            }
        }
    }
}

/** A small round sign with an arrow pointing up in the colour of the line: turned toward a stop off the map. */
@Composable
private fun EdgeArrow(color: Color) {
    // The arrow is built once per size (drawWithCache), not again on every draw.
    Spacer(
        modifier = Modifier
            .size(22.dp)
            .shadow(3.dp, RoundedCornerShape(11.dp))
            .clip(RoundedCornerShape(11.dp))
            .background(AppColors.Card)
            .drawWithCache {
                val middle = size.width / 2f
                val tip = size.height * 0.24f
                val base = size.height * 0.70f
                val half = size.width * 0.24f
                val path = Path().apply {
                    moveTo(middle, tip)
                    lineTo(middle + half, base)
                    lineTo(middle, base - size.height * 0.10f)
                    lineTo(middle - half, base)
                    close()
                }
                onDrawBehind { drawPath(path, color) }
            },
    )
}

/**
 * The positions of [places] as [latitude, longitude, ...], with room for [extra] more
 * positions at the end, for projecting them all at once (see Projection.toScreenLocations).
 */
private fun coordinatesOf(places: List<Pair<*, Pair<Double, Double>>>, extra: Int): DoubleArray {
    val coordinates = DoubleArray((places.size + extra) * 2)
    for (index in places.indices) {
        val position = places[index].second
        coordinates[2 * index] = position.first
        coordinates[2 * index + 1] = position.second
    }
    return coordinates
}

// The room the marker of a vehicle takes around its place: its badge stands above it.
private val VEHICLE_HALF_WIDTH = 26.dp
private val VEHICLE_ABOVE = 40.dp
private val VEHICLE_BELOW = 10.dp

// How long after the camera came to rest the names the map writes itself are looked at (and again as long after).
private const val MAP_NAME_CHECK_MILLIS = 700L

// How far around a ring the map's own name of its station is looked for.
private val MAP_NAME_REACH = 36.dp

/**
 * Whether the map writes the name of the station [name] itself near [position]: a placed
 * label of a point (the map's own station or stop name) whose name matches it.
 */
private fun mapWritesName(map: MapLibreMap, position: Pair<Double, Double>, name: String, reach: Float, layers: Array<String>): Boolean {
    val wanted = bareStationName(name)
    if (wanted.length < 3 || layers.isEmpty() || !MapAlive.alive(map)) return false
    return try {
        val point = map.projection.toScreenLocation(LatLng(position.first, position.second))
        val area = RectF(point.x - reach, point.y - reach, point.x + reach, point.y + reach)
        map.queryRenderedFeatures(area, *layers).any { feature ->
            feature.geometry() is Point && MAP_NAME_KEYS.any { key ->
                feature.hasProperty(key) && feature.getStringProperty(key)?.let { bareStationName(it) }?.let { label ->
                    label.length >= 3 && (label == wanted || label.contains(wanted) || wanted.contains(label))
                } == true
            }
        }
    } catch (e: Exception) {
        false
    }
}

// The properties a map's own label keeps its text in (OpenMapTiles and its relatives).
private val MAP_NAME_KEYS = listOf("name", "name:de", "name_de", "name:latin", "name_int")

// What bareStationName takes away, compiled once.
private val TOWN_PART = Regex("\\(.*?\\)")
private val KIND_BEFORE = Regex("^(s\\+u|s|u|bhf\\.?|bahnhof)\\s+", RegexOption.IGNORE_CASE)
private val KIND_AFTER = Regex("\\s+(bhf\\.?|bahnhof)$", RegexOption.IGNORE_CASE)
private val SPACES = Regex("\\s+")

/** [name] without what tells the kind of station or its town: "S+U Example Station (City)" → "example station". */
internal fun bareStationName(name: String): String =
    name.plainStopName()
        .replace(TOWN_PART, " ")
        .replace(KIND_BEFORE, "")
        .replace(KIND_AFTER, "")
        .trim()
        .lowercase()
        .replace(SPACES, " ")

// A stop farther than this from the way of its trip keeps its own position on the map.
private const val SNAP_METRES = 150.0

/** [position] moved onto the nearest point of [path], when that lies within [SNAP_METRES]; else as it is. */
internal fun snapToPath(position: Pair<Double, Double>, path: List<Pair<Double, Double>>): Pair<Double, Double> {
    if (path.size < 2) return position
    val scale = cos(Math.toRadians(position.first))
    var best = Double.MAX_VALUE
    var bestPoint = position
    for (index in 0 until path.size - 1) {
        val ax = (path[index].second - position.second) * scale
        val ay = path[index].first - position.first
        val dx = (path[index + 1].second - position.second) * scale - ax
        val dy = path[index + 1].first - position.first - ay
        val length = dx * dx + dy * dy
        val share = if (length <= 0.0) 0.0 else (-(ax * dx + ay * dy) / length).coerceIn(0.0, 1.0)
        val px = ax + dx * share
        val py = ay + dy * share
        val distance = px * px + py * py
        if (distance < best) {
            best = distance
            bestPoint = (position.first + py) to (position.second + px / scale)
        }
    }
    return if (sqrt(best) * 111_320.0 <= SNAP_METRES) bestPoint else position
}

/** rv131: a stop of a course waits at least this long (min) before its arrival shows above its departure. */
internal const val COURSE_ARRIVAL_DWELL_MINUTES = 3L

/**
 * rv131: the arrival a row of a course shows above its departure: where the vehicle stays at the
 * stop for [COURSE_ARRIVAL_DWELL_MINUTES] or more (a coach's break at Warsaw: in 05:00, out 05:15),
 * by the times shown or else by the timetable; null for every other stop (one time says all).
 */
internal fun courseArrivalLine(stop: Stopover): OffsetDateTime? {
    val arrival = stop.arrival ?: return null
    val departure = stop.departure ?: return null
    val dwell = java.time.Duration.between(arrival, departure).toMinutes()
    val planned = stop.plannedArrival?.let { a -> stop.plannedDeparture?.let { d -> java.time.Duration.between(a, d).toMinutes() } }
    return arrival.takeIf { dwell >= COURSE_ARRIVAL_DWELL_MINUTES || (planned ?: 0) >= COURSE_ARRIVAL_DWELL_MINUTES }
}

/**
 * rv131 review: the width the small arrival of a course ("an 00:00", "arr. 00:00") needs at the
 * font size of the phone, so the column of times is the same in every row and the arrival never
 * clips at a large font size (the column was as wide as an estimated time only).
 */
@Composable
private fun courseArrivalWidth(): androidx.compose.ui.unit.Dp {
    val text = stringResource(R.string.rv131_course_arrival, "00:00")
    val density = androidx.compose.ui.platform.LocalDensity.current
    val base = androidx.compose.material3.LocalTextStyle.current
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 0)
    return remember(measurer, text, density.density, density.fontScale) {
        val style = base.merge(androidx.compose.ui.text.TextStyle(fontSize = COURSE_ARRIVAL_SIZE))
        with(density) { measurer.measure(text, style, softWrap = false, maxLines = 1).size.width.toDp() } + 2.dp
    }
}

/** rv131 review: the size of the small arrival of a course (see courseArrivalWidth). */
private val COURSE_ARRIVAL_SIZE = 10.sp
