package io.github.jnbp.nextstop.wear.ui

import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.CourseLoader
import io.github.jnbp.nextstop.wear.data.CourseStop
import io.github.jnbp.nextstop.wear.data.Departure
import io.github.jnbp.nextstop.wear.data.LOG_TAG
import io.github.jnbp.nextstop.wear.data.Place
import io.github.jnbp.nextstop.wear.data.PlaceKind
import io.github.jnbp.nextstop.wear.data.RunCourse
import io.github.jnbp.nextstop.wear.data.courseStopIndex
import io.github.jnbp.nextstop.wear.data.courseStopPast
import io.github.jnbp.nextstop.wear.data.lineArgb
import io.github.jnbp.nextstop.wear.data.lineTones
import io.github.jnbp.nextstop.wear.data.listedStopName
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay

/*
 * The route of a departure's line (r33wear, "Linienverlauf"): the stops of its run as a list on a
 * rail in the line's colour, the stops it has left pale, the stop of the board marked ("Abfahrt
 * hier · Pos. 11") and in the middle of the screen when the list opens, each with its time (live
 * where known). A tap on a stop unfolds it in place (as a departure of the board) with "Route von
 * hier", "Route hierhin" and "Abfahrten"; a long press does the same, so nothing is reached by a
 * long press alone. Loaded once the page opens, again every minute while it is in front.
 */

/** The route of [departure]'s line, leaving [stop]; see the file's comment. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CourseScreen(
    departure: Departure?,
    stop: Place?,
    onRouteFrom: (Place) -> Unit,
    onRouteTo: (Place) -> Unit,
    onDepartures: (Place) -> Unit,
) {
    val context = LocalContext.current
    val tripId = departure?.tripId
    val ambient = rememberPageAmbient()
    val resumed by AppForeground.resumed.collectAsState()
    // Kept for the page's lifetime: the course of this run, loaded again while the page is in front.
    var course by remember(tripId) { mutableStateOf<RunCourse?>(null) }
    var failed by remember(tripId) { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    LaunchedEffect(tripId, resumed, ambient, round) {
        if (tripId == null) {
            failed = true
            return@LaunchedEffect
        }
        if (!resumed || ambient) return@LaunchedEffect
        while (true) {
            try {
                course = CourseLoader.course(context, tripId, stop?.id)
                failed = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(LOG_TAG, "course: failed: $e")
                // A course loaded before stays; only without one the page says so.
                if (course == null) failed = true
            }
            delay(COURSE_REFRESH_MILLIS)
        }
    }
    val stops = course?.stops.orEmpty()
    val here = remember(course, stop, departure) {
        courseStopIndex(stops, stop?.id, stop?.name, departure?.plannedTime ?: departure?.time)
    }
    val now by rememberCountdownClock(remember(course) { stops.mapNotNull { it.time } }, resumed)
    val lineColor = departure?.let { railColor(lineArgb(it.line, it.product, it.color)) } ?: Brand.Blue
    val keys = remember(course) { stops.indices.map { "stop|$it" } }
    val folded = rememberFoldedRows(tripId, keys, ambient)
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    // The stop of the board in the middle of the screen once the course is there, once per page.
    var centred by remember(tripId) { mutableStateOf(false) }
    LaunchedEffect(here, stops.size) {
        if (centred || here < 0 || stops.isEmpty()) return@LaunchedEffect
        centred = true
        listState.scrollToItem(here + LEAD_ITEMS)
    }
    val platform = departure?.let { platformText(it.platform, it.line, it.product) }
    ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }) { contentPadding ->
        ScalingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            scalingParams = railScalingParams(),
            // No gaps between the stops: the rail runs through.
            verticalArrangement = Arrangement.spacedBy(0.dp, Alignment.CenterVertically),
            modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus(active = true, refocus = ambient),
        ) {
            item(key = "header") {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                    if (departure != null) LineBadge(departure.line, departure.product, color = departure.color)
                    Text(
                        departure?.direction?.let { stringResource(R.string.towards_arrow, it) } ?: stringResource(R.string.r33wear_line_course),
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp, start = 12.dp, end = 12.dp),
                    )
                }
            }
            when {
                stops.isEmpty() && failed -> {
                    item(key = "failed") { Note(stringResource(R.string.r33wear_course_failed)) }
                    if (tripId != null) {
                        item(key = "retry") {
                            val press = rememberWatchPress()
                            Button(
                                onClick = {
                                    failed = false
                                    round++
                                },
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).then(press.modifier),
                                interactionSource = press.source,
                                colors = brandTonalButtonColors(),
                                icon = { Icon(painterResource(R.drawable.ic_refresh), contentDescription = null) },
                                label = { WordSafeLabel(stringResource(R.string.retry)) },
                            )
                        }
                    }
                }
                stops.isEmpty() -> item(key = "loading") { LoadingNote(stringResource(R.string.r33wear_course_loading)) }
                else -> stops.forEachIndexed { index, courseStop ->
                    val key = keys[index]
                    item(key = key) {
                        CourseStopRow(
                            stop = courseStop,
                            first = index == 0,
                            last = index == stops.lastIndex,
                            past = courseStopPast(courseStop, now),
                            pastBelow = index < stops.lastIndex && courseStopPast(stops[index + 1], now),
                            here = index == here,
                            hereLabel = platform?.let { stringResource(R.string.r33wear_departs_here_at, it) } ?: stringResource(R.string.r33wear_departs_here),
                            lineColor = lineColor,
                            ambient = ambient,
                            expanded = folded.open == key,
                            onToggle = { folded.toggle(key) },
                            onRouteFrom = onRouteFrom,
                            onRouteTo = onRouteTo,
                            onDepartures = onDepartures,
                        )
                    }
                }
            }
        }
    }
}

/**
 * One stop of the route: the rail in the line's colour with its dot, its time (as the time line of
 * a trip shows it), its name; struck through where the run skips it; pale once the run has left it
 * ([past]); marked where the departure of the board leaves ([here]). A tap or a long press unfolds
 * its actions below it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CourseStopRow(
    stop: CourseStop,
    first: Boolean,
    last: Boolean,
    past: Boolean,
    pastBelow: Boolean,
    here: Boolean,
    hereLabel: String,
    lineColor: Color,
    ambient: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRouteFrom: (Place) -> Unit,
    onRouteTo: (Place) -> Unit,
    onDepartures: (Place) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val state = stringResource(if (expanded) R.string.r32wear_notice_expanded else R.string.r32wear_notice_collapsed)
    val toggleLabel = stringResource(if (expanded) R.string.r33wear_hide_actions else R.string.r33wear_show_actions)
    val name = listedStopName(stop.name)
    val rail = if (ambient) Color.White else lineColor
    // The stop of the board as a full capsule in the expressive look, with dark ink on it.
    val filled = here && !ambient && Look.expressive
    val onFilled = if (filled) Color(lineTones(lineColor.toArgb().toLong() and 0xFFFFFFFFL).onMain) else Color.Unspecified
    val shape = RoundedCornerShape(if (Look.expressive) 20.dp else 14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                // The rail through the whole item (with its unfolded actions), paler where the run has passed.
                val x = RAIL_X.toPx()
                val dotY = DOT_Y.toPx()
                val width = (if (ambient) 1.dp else 3.dp).toPx()
                if (!first) drawLine(rail.copy(alpha = if (past) PAST_RAIL_ALPHA else 1f), Offset(x, 0f), Offset(x, dotY), width)
                if (!last) drawLine(rail.copy(alpha = if (pastBelow) PAST_RAIL_ALPHA else 1f), Offset(x, dotY), Offset(x, size.height), width)
                val radius = (if (here) 6.dp else 4.dp).toPx()
                drawCircle(Color.Black, radius + 1.5.dp.toPx(), Offset(x, dotY))
                if (here && !ambient) {
                    drawCircle(Color.White, radius, Offset(x, dotY))
                    drawCircle(lineColor, radius - 2.dp.toPx(), Offset(x, dotY))
                } else {
                    drawCircle(if (past) rail.copy(alpha = PAST_RAIL_ALPHA) else rail, radius, Offset(x, dotY), style = if (stop.cancelled) Stroke(1.5.dp.toPx()) else Fill)
                }
            },
    ) {
        Spacer(Modifier.width(RAIL_WIDTH))
        Column(Modifier.weight(1f)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .then(if (here && !ambient) Modifier.background(if (filled) lineColor else lineColor.copy(alpha = HERE_GROUND_ALPHA)) else Modifier)
                    .then(
                        if (ambient) {
                            Modifier
                        } else {
                            Modifier.combinedClickable(
                                interactionSource = source,
                                indication = LocalIndication.current,
                                role = Role.Button,
                                onClickLabel = toggleLabel,
                                onLongClickLabel = toggleLabel,
                                // The long press buzzes by itself (combinedClickable's haptic feedback).
                                onLongClick = onToggle,
                                onClick = onToggle,
                            )
                        },
                    )
                    .semantics(mergeDescendants = true) { if (!ambient) stateDescription = state }
                    .watchAlpha(if (past && !here) PAST_ALPHA else 1f, ambient)
                    .padding(start = if (filled) 12.dp else 6.dp, end = 8.dp, top = if (filled) 6.dp else 3.dp, bottom = if (filled) 7.dp else 4.dp),
            ) {
                stop.time?.let { time ->
                    WatchSwap(target = timelineTime(time, stop.delayMinutes), ambient = ambient, contentAlignment = Alignment.CenterStart) { shown ->
                        // On the full capsule in its one ink: the red of a delay would not read there; the planned time stays struck through.
                        val plainInk = if (filled) shown.inOneInk(onFilled) else shown
                        Text(plainInk, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, color = if (ambient) Color.White else if (filled) onFilled else MaterialTheme.colorScheme.onSurface)
                    }
                }
                Text(
                    name,
                    color = onFilled,
                    fontSize = 14.sp,
                    lineHeight = 16.sp,
                    fontWeight = if (here) FontWeight.ExtraBold else FontWeight.Bold,
                    textDecoration = if (stop.cancelled) TextDecoration.LineThrough else null,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (stop.cancelled) {
                    Text(stringResource(R.string.r33wear_stop_skipped), fontSize = 11.sp, color = if (ambient) Color.White else if (filled) onFilled else MaterialTheme.colorScheme.error, maxLines = 1)
                }
                if (here) {
                    Text(hereLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (ambient) Color.White else if (filled) onFilled else Brand.BlueOnDark, maxLines = 1)
                }
            }
            // Unfolds and folds softly as a departure of the board; at once with animations off, never in always-on.
            val animate = !ambient && rememberWatchAnimationsOn()
            AnimatedVisibility(
                visible = expanded && !ambient,
                enter = if (animate) expandVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), expandFrom = Alignment.Top) + fadeIn(tween(220, delayMillis = 60)) else EnterTransition.None,
                exit = if (animate) shrinkVertically(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium), shrinkTowards = Alignment.Top) + fadeOut(tween(120)) else ExitTransition.None,
                label = "stop actions",
            ) {
                Column(Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val place = coursePlace(stop)
                    if (place != null && Look.expressive) {
                        ExpressiveStopActions(
                            tonesOf(lineColor.toArgb().toLong() and 0xFFFFFFFFL), onFrom = { onRouteFrom(place) }, onTo = { onRouteTo(place) },
                            onDepartures = if (place.kind == PlaceKind.Stop) ({ onDepartures(place) }) else null,
                        )
                    } else if (place != null) {
                        CourseAction(R.string.route_from_here, R.drawable.ic_route) { onRouteFrom(place) }
                        CourseAction(R.string.route_to_here, R.drawable.ic_place) { onRouteTo(place) }
                        if (place.kind == PlaceKind.Stop) CourseAction(R.string.r33wear_stop_departures, R.drawable.ic_schedule) { onDepartures(place) }
                    }
                }
            }
        }
    }
}

/** This text with every colour of its own replaced by [ink]; sizes and strikes stay. */
private fun AnnotatedString.inOneInk(ink: Color): AnnotatedString =
    AnnotatedString(text, spanStyles = spanStyles.map { it.copy(item = it.item.copy(color = ink)) }, paragraphStyles = paragraphStyles)

/** One action of an unfolded stop: a slim tonal pill of the app, as in an unfolded departure. */
@Composable
private fun CourseAction(label: Int, icon: Int, onClick: () -> Unit) {
    FoldActionButton(label, icon, brandTonalButtonColors(), onClick)
}

/**
 * The stop of a route as a place to search a route from or to, or to open its departures: by its
 * id where it has one, else by its position (an address); null without either.
 */
internal fun coursePlace(stop: CourseStop): Place? {
    if (stop.id != null) return Place(stop.id, stop.name, stop.latitude, stop.longitude, PlaceKind.Stop)
    val latitude = stop.latitude ?: return null
    val longitude = stop.longitude ?: return null
    return Place("address:$latitude,$longitude", stop.name, latitude, longitude, PlaceKind.Address)
}

// The header before the stops: the item of a stop is its index plus this.
private const val LEAD_ITEMS = 1

// The course is loaded again this often while the page is in front.
private const val COURSE_REFRESH_MILLIS = 60_000L

// The rail column and where the rail and the dots run in it.
private val RAIL_WIDTH = 18.dp
private val RAIL_X = 8.dp
private val DOT_Y = 12.dp

// How pale stops and the rail are once the run has left them; the ground of the board's stop.
private const val PAST_ALPHA = 0.45f
private const val PAST_RAIL_ALPHA = 0.4f
private const val HERE_GROUND_ALPHA = 0.28f
