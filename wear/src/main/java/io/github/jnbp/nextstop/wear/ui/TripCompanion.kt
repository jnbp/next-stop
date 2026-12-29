package io.github.jnbp.nextstop.wear.ui

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import io.github.jnbp.nextstop.wear.data.watchMinutesLeft
import io.github.jnbp.nextstop.wear.data.watchShowsClock
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.wear.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.foundation.rememberAmbientModeManager
import androidx.wear.compose.material3.HorizontalPageIndicator
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.PagerScaffoldDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.BvgClient
import io.github.jnbp.nextstop.wear.data.ChangeMap
import io.github.jnbp.nextstop.wear.data.ChangeMapFit
import io.github.jnbp.nextstop.wear.data.GAP_LATE
import io.github.jnbp.nextstop.wear.data.ChangeRating
import io.github.jnbp.nextstop.wear.data.LOG_TAG
import io.github.jnbp.nextstop.wear.data.LiveAge
import io.github.jnbp.nextstop.wear.data.PlanBFold
import io.github.jnbp.nextstop.wear.data.PlanBWay
import io.github.jnbp.nextstop.wear.data.PlanBWays
import io.github.jnbp.nextstop.wear.data.planBFoldFor
import io.github.jnbp.nextstop.wear.data.planBShownOf
import io.github.jnbp.nextstop.wear.data.LocalFollow
import io.github.jnbp.nextstop.wear.data.MapImageRequest
import io.github.jnbp.nextstop.wear.data.MapImageStatus
import io.github.jnbp.nextstop.wear.data.NextRide
import io.github.jnbp.nextstop.wear.data.Place
import io.github.jnbp.nextstop.wear.data.PlanRide
import io.github.jnbp.nextstop.wear.data.Position
import io.github.jnbp.nextstop.wear.data.RideStop
import io.github.jnbp.nextstop.wear.data.StepKind
import io.github.jnbp.nextstop.wear.data.TripBuzz
import io.github.jnbp.nextstop.wear.data.TripSnapshot
import io.github.jnbp.nextstop.wear.data.playBuzz
import io.github.jnbp.nextstop.wear.data.urgentChange
import io.github.jnbp.nextstop.wear.data.WatchWaitPhase
import io.github.jnbp.nextstop.wear.data.DepartShow
import io.github.jnbp.nextstop.wear.data.boardingMoment
import io.github.jnbp.nextstop.wear.data.stopNameWordings
import io.github.jnbp.nextstop.wear.data.towardsWordings
import io.github.jnbp.nextstop.wear.data.compactStopName
import io.github.jnbp.nextstop.wear.data.departShow
import io.github.jnbp.nextstop.wear.data.onLineArgb
import io.github.jnbp.nextstop.wear.data.tripPlatformChange
import io.github.jnbp.nextstop.wear.data.waitPhaseOf
import io.github.jnbp.nextstop.wear.data.WalkSketch
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.RescueOffer
import io.github.jnbp.nextstop.wear.data.Protocol
import io.github.jnbp.nextstop.wear.data.WebMercator
import io.github.jnbp.nextstop.wear.data.changeMapFit
import io.github.jnbp.nextstop.wear.data.currentPosition
import io.github.jnbp.nextstop.wear.data.phonePosition
import io.github.jnbp.nextstop.wear.data.hasLocationPermission
import io.github.jnbp.nextstop.wear.data.getOffSoon
import io.github.jnbp.nextstop.wear.data.hoursAndMinutes
import io.github.jnbp.nextstop.wear.data.lineArgb
import io.github.jnbp.nextstop.wear.data.rideProgress
import io.github.jnbp.nextstop.wear.data.ridingStopsLeft
import androidx.compose.ui.graphics.drawscope.withTransform
import io.github.jnbp.nextstop.wear.data.BoardMark
import io.github.jnbp.nextstop.wear.data.LivePhase
import io.github.jnbp.nextstop.wear.data.PhaseWord
import io.github.jnbp.nextstop.wear.data.RideNoun
import io.github.jnbp.nextstop.wear.data.WatchPlanB
import io.github.jnbp.nextstop.wear.data.rideNounOf
import io.github.jnbp.nextstop.wear.data.watchPlanBItemsShown
import androidx.wear.compose.material3.EdgeButtonSize
import io.github.jnbp.nextstop.wear.tile.ringGapHalfDegrees
import io.github.jnbp.nextstop.wear.data.BOARD_GAP_DP
import io.github.jnbp.nextstop.wear.data.BOARD_HINT_MIN_SCALE
import io.github.jnbp.nextstop.wear.data.BOARD_STRIP_DP
import io.github.jnbp.nextstop.wear.data.BOARD_STRIP_HEIGHT_DP
import io.github.jnbp.nextstop.wear.data.BOARD_SUN_DP
import io.github.jnbp.nextstop.wear.data.BoardWord
import io.github.jnbp.nextstop.wear.data.boardHintWords
import io.github.jnbp.nextstop.wear.data.boardLineOf
import io.github.jnbp.nextstop.wear.data.BoardLine
import io.github.jnbp.nextstop.wear.data.RideCaption
import io.github.jnbp.nextstop.wear.data.phaseWordOf
import io.github.jnbp.nextstop.wear.data.rideCaptionOf
import io.github.jnbp.nextstop.wear.data.watchCountdownMinutes
import io.github.jnbp.nextstop.wear.data.watchCountdownText
import io.github.jnbp.nextstop.wear.data.LiveStage
import io.github.jnbp.nextstop.wear.data.PhaseOverride
import io.github.jnbp.nextstop.wear.data.UNDO_MILLIS
import io.github.jnbp.nextstop.wear.data.approachFraction
import io.github.jnbp.nextstop.wear.data.autoStageOf
import io.github.jnbp.nextstop.wear.data.badgeLine
import io.github.jnbp.nextstop.wear.data.boardMarkOf
import io.github.jnbp.nextstop.wear.data.nextStage
import io.github.jnbp.nextstop.wear.data.ridesOf
import io.github.jnbp.nextstop.wear.data.spanFraction
import androidx.compose.ui.semantics.Role

private val tripClient = BvgClient()

/**
 * The two pages of the trip companion (r37wlive), swiped through horizontally: the action page
 * whose ring and lines follow the phase of the trip (see LivePhase), and the overview.
 */
private enum class TripPage { Action, Overview }

/**
 * What the change card shows: the ride to catch ([ride], null for the walk to the
 * destination), the minutes on foot, how tight the change is, the map of the way and where it
 * leads. [ofThisStep] when it is the walk of the current step (a change under way, or the
 * walk to the first stop), else a look ahead at the change after this ride. [atChange] for a
 * change between two rides, not the walk to the start or to the destination.
 */
internal data class TransferView(
    val ride: NextRide?,
    val walkMinutes: Int,
    val rating: ChangeRating?,
    val spare: Int?,
    val gap: Int?,
    val map: ChangeMap?,
    val toName: String,
    val ofThisStep: Boolean,
    val atChange: Boolean,
    /** The phone says the change is across the same platform: no way to show. */
    val samePlatform: Boolean = false,
    /** The way is ridden by bike (the bike combo of the phone), not walked. */
    val cycling: Boolean = false,
)

internal fun WalkSketch.toMap(): ChangeMap = ChangeMap(fromLatitude, fromLongitude, toLatitude, toLongitude)

private fun transferOf(trip: TripSnapshot): TransferView? = when (trip.kind) {
    StepKind.GetOff -> trip.next?.let { next ->
        TransferView(
            next, next.walkMinutes, next.rating, next.spare, next.gap, next.map ?: trip.walk?.toMap(), next.stop,
            ofThisStep = false, atChange = true, samePlatform = next.samePlatform, cycling = next.cycling || trip.walk?.cycling == true,
        )
    }
    StepKind.Board -> {
        val walk = trip.walk
        val atChange = trip.rating != null || trip.planIndex > 0
        if (atChange || walk != null || trip.map != null) {
            val ride = NextRide(trip.line, trip.product, trip.direction, trip.place, trip.platform, if (trip.leave) trip.departure else trip.time, walk?.minutes ?: 0, color = trip.color)
            TransferView(
                ride, walk?.minutes ?: 0, trip.rating, trip.spare, trip.gap, trip.map ?: walk?.toMap(), trip.place,
                ofThisStep = true, atChange = atChange, cycling = walk?.cycling == true,
            )
        } else {
            trip.next?.let { next ->
                TransferView(
                    next, next.walkMinutes, next.rating, next.spare, next.gap, next.map, next.stop,
                    ofThisStep = false, atChange = true, samePlatform = next.samePlatform, cycling = next.cycling,
                )
            }
        }
    }
    StepKind.WalkToEnd -> {
        val walk = trip.walk
        val map = trip.map ?: walk?.toMap()
        if (walk == null && map == null) {
            null
        } else {
            TransferView(null, walk?.minutes ?: 0, null, null, null, map, trip.destination, ofThisStep = true, atChange = false, cycling = walk?.cycling == true)
        }
    }
    StepKind.Arrived -> null
}

/**
 * The way on foot before ride [ride] of [trip] (the number of rides for the way to the
 * destination), for the action page and the map (r37wlive): the way of the step of now where
 * it is that one (with the live state of the phone), the change after the ride of now, else
 * as the plan says. Null where there is no way, or nothing is known of it.
 */
internal fun walkViewOf(trip: TripSnapshot, ride: Int): TransferView? {
    val rides = ridesOf(trip)
    val here = trip.planIndex.coerceAtLeast(0)
    when {
        trip.kind == StepKind.Board && ride == here -> transferOf(trip)?.takeIf { it.ofThisStep }?.let { return it }
        trip.kind == StepKind.WalkToEnd && ride >= rides -> return transferOf(trip)
        (trip.kind == StepKind.Board || trip.kind == StepKind.GetOff) && ride == here + 1 && ride < rides -> trip.next?.let { next ->
            val walk = trip.walk.takeIf { trip.kind == StepKind.GetOff }
            return TransferView(
                next, next.walkMinutes, next.rating, next.spare, next.gap,
                next.map ?: trip.plan.getOrNull(ride)?.mapBefore ?: walk?.toMap(), next.stop,
                ofThisStep = false, atChange = true, samePlatform = next.samePlatform, cycling = next.cycling || walk?.cycling == true,
            )
        }
        trip.kind == StepKind.GetOff && ride == here + 1 && ride >= rides -> trip.walk?.let { walk ->
            return TransferView(null, walk.minutes, null, null, null, trip.planMapEnd ?: walk.toMap(), trip.destination, ofThisStep = false, atChange = false, cycling = walk.cycling)
        }
    }
    if (ride >= rides) {
        if (trip.planWalkEnd <= 0 && trip.planMapEnd == null) return null
        return TransferView(null, trip.planWalkEnd, null, null, null, trip.planMapEnd, trip.destination, ofThisStep = false, atChange = false, cycling = trip.planBikeEnd)
    }
    val planned = trip.plan.getOrNull(ride) ?: return null
    if (planned.walkBefore <= 0 && planned.mapBefore == null && (ride == 0 || planned.rating == null)) return null
    // The walk of a change as the phone counts it where it sent that (r43wwalk), as the change card of the next change.
    val minutes = if (ride > 0) planned.changeWalk ?: planned.walkBefore else planned.walkBefore
    val next = NextRide(
        planned.line, planned.product, planned.direction, planned.from, planned.departurePlatform, planned.departure, minutes,
        rating = planned.rating, spare = planned.spare, gap = planned.gap, map = planned.mapBefore, color = planned.color, cycling = planned.bikeBefore,
    )
    return TransferView(
        next, minutes, planned.rating.takeIf { ride > 0 }, planned.spare, planned.gap, planned.mapBefore, planned.from,
        ofThisStep = false, atChange = ride > 0, cycling = planned.bikeBefore,
    )
}

/** A ride for the page on board (r37wlive): of the step of now on board or about to board, else as the plan says. */
internal data class RideView(
    val line: String?,
    val product: String,
    val color: Long?,
    val direction: String?,
    val stops: List<RideStop>,
    val stopsLeft: Int,
    val place: String,
    val time: Long,
    val delayMinutes: Int,
    val realtime: Boolean,
    val estimated: Boolean,
    val change: Boolean,
)

internal fun rideViewOf(trip: TripSnapshot, ride: Int): RideView {
    val here = trip.planIndex.coerceAtLeast(0)
    val planned = trip.plan.getOrNull(ride)
    val changeAfter = ride + 1 < ridesOf(trip)
    return when {
        trip.kind == StepKind.GetOff && ride == here -> RideView(
            trip.line, trip.product, trip.color, trip.direction, trip.stops, trip.stopsLeft, trip.place, trip.time,
            trip.delayMinutes, trip.realtime, trip.estimated, trip.change,
        )
        // Stepped into the train by hand before the phone says so: the ride of the step of now.
        (trip.kind == StepKind.Board && ride == here) || planned == null -> RideView(
            trip.line, trip.product, trip.color, trip.direction, trip.stops, -1,
            trip.rideTo ?: planned?.to ?: trip.place, trip.rideArrival.takeIf { it > 0 } ?: planned?.arrival ?: trip.time,
            0, false, false, trip.next != null || changeAfter,
        )
        else -> RideView(
            planned.line, planned.product, planned.color, planned.direction, emptyList(), -1, planned.to, planned.arrival,
            0, planned.live, false, changeAfter,
        )
    }
}

/** True while the watch shows the app in ambient mode (always-on) on the trip page. */
@Composable
private fun rememberAmbient(): Boolean {
    // Turns always-on on for the activity while the trip page is shown.
    val manager = LocalAmbientModeManager.current ?: rememberAmbientModeManager()
    return manager.currentAmbientMode is AmbientMode.Ambient
}

/**
 * The time now, updated every [periodMillis] (on the full period) while [active]; read it
 * only where it is needed (a text, a draw scope), so only that part changes.
 */
@Composable
internal fun rememberNow(periodMillis: Long, active: Boolean): State<Long> {
    val state = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(periodMillis, active) {
        state.longValue = System.currentTimeMillis()
        if (!active) return@LaunchedEffect
        while (true) {
            val now = System.currentTimeMillis()
            delay(periodMillis - now % periodMillis)
            state.longValue = System.currentTimeMillis()
        }
    }
    return state
}

/**
 * How fresh the live times of the trip are ([liveAt], see [LiveAge]): "Live · vor 25 s", in
 * steps of 5 s; the clock behind it runs only while the page is [active] (on screen, not ambient).
 */
@Composable
internal fun LiveLine(liveAt: Long, active: Boolean) {
    val now = rememberNow(LiveAge.STEP_SECONDS * 1000, active)
    val age = LiveAge.of(liveAt, now.value) ?: return
    val text = when (age) {
        LiveAge.JustNow -> stringResource(R.string.r6_live_just_now)
        is LiveAge.Seconds -> stringResource(R.string.r6_live_seconds, age.seconds.toInt())
        is LiveAge.Minutes -> stringResource(R.string.r6_live_minutes, age.minutes.toInt())
        is LiveAge.Stale -> stringResource(R.string.r6_live_stale, age.minutes.toInt())
    }
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = if (age is LiveAge.Stale) MaterialTheme.colorScheme.onSurfaceVariant else LIVE_GREEN,
        maxLines = 1,
    )
}

/**
 * The freshness of the live times as a small dot (r30wear): green while fresh, grey once older
 * than LiveAge's limit; read out as the line "Live · 25 s ago".
 */
@Composable
internal fun LiveDot(liveAt: Long, active: Boolean) {
    val now = rememberNow(LiveAge.STEP_SECONDS * 1000, active)
    val age = LiveAge.of(liveAt, now.value) ?: return
    val spoken = when (age) {
        LiveAge.JustNow -> stringResource(R.string.r6_live_just_now)
        is LiveAge.Seconds -> stringResource(R.string.r6_live_seconds, age.seconds.toInt())
        is LiveAge.Minutes -> stringResource(R.string.r6_live_minutes, age.minutes.toInt())
        is LiveAge.Stale -> stringResource(R.string.r6_live_stale, age.minutes.toInt())
    }
    Box(
        Modifier
            .size(7.dp)
            .clip(CircleShape)
            .background(if (age is LiveAge.Stale) MaterialTheme.colorScheme.onSurfaceVariant else LIVE_GREEN)
            .semantics { contentDescription = spoken },
    )
}

/**
 * The position of the user for the map of a change while [enabled]: a fresh fix of the
 * watch (or the phone's position) every [OWN_POSITION_MILLIS]; null when there is none or
 * it is too old to point the right way.
 */
@Composable
private fun rememberOwnPosition(enabled: Boolean): State<Position?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<Position?>(null) }
    LaunchedEffect(enabled) {
        if (!enabled || !hasLocationPermission(context)) {
            state.value = null
            return@LaunchedEffect
        }
        var askedPhone = 0L
        while (true) {
            val found = try {
                currentPosition(context, waitForFix = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            var fresh = found?.takeIf { System.currentTimeMillis() - it.timeMillis < OWN_FRESH_MILLIS }
            // No fresh fix of the watch: ask the phone for its last location (Data Layer), at
            // most once a minute, as each ask makes the phone send all its places.
            if (fresh == null && System.currentTimeMillis() - askedPhone > PHONE_ASK_MILLIS) {
                askedPhone = System.currentTimeMillis()
                fresh = try {
                    phonePosition(context)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }?.takeIf { System.currentTimeMillis() - it.timeMillis < OWN_FRESH_MILLIS }
            }
            state.value = fresh
            delay(OWN_POSITION_MILLIS)
        }
    }
    return state
}

/**
 * The followed trip as a companion of two pages, switched by a horizontal swipe (r37wlive):
 * the action page, whose ring and lines follow the phase of the trip (to the stop, change,
 * boarding, on board, walk to the end, arrived; its label steps one phase on by hand, see
 * PhaseOverride), and the overview of the whole connection with "Plan B" at the end of its list
 * and "End trip" as its edge button (r38wlive). A tap on a walk opens its map over the whole
 * screen. The watch turns back to the action page when the phase changes; a swipe of the user
 * holds the page for [HOLD_MILLIS]. A choice of Plan B plans again from where the user is to the
 * same destination ([onReplan]).
 */
@Composable
fun TripScreen(onEnded: () -> Unit, onReplan: (Place) -> Unit, onRoute: () -> Unit = {}) {
    val context = LocalContext.current
    val trip by WatchStore.trip.collectAsState()
    val scope = rememberCoroutineScope()
    var replanning by remember { mutableStateOf(false) }
    var replanFailed by remember { mutableStateOf(false) }
    fun replan() {
        replanFailed = false
        // The destination as a place; a trip of an older phone app only names it, so it is searched.
        trip.target?.let { onReplan(it); return }
        val name = trip.destination.takeIf { it.isNotBlank() } ?: run { replanFailed = true; return }
        replanning = true
        scope.launch {
            val found = try {
                tripClient.searchPlaces(name, results = 1).firstOrNull()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(LOG_TAG, "missed it: search of the destination failed: $e")
                null
            }
            replanning = false
            if (found != null) onReplan(found) else replanFailed = true
        }
    }
    val ambient = rememberAmbient()
    // The moments of the trip on the wrist (see TripMoments): a buzz at its start and at every
    // change made; the arrival buzzes and pops a check with a ring of confetti along the edge.
    val moments = remember { TripMoments() }
    var celebrate by remember { mutableStateOf(false) }
    // Bad news on the way (platform changed, missed, cancelled, change broken): its own urgent pattern.
    val lastSeen = remember { arrayOfNulls<TripSnapshot>(1) }
    // The platform the step of now had before its platform changed ("instead of", r30wear).
    var platformFrom by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(trip) {
        platformFrom = tripPlatformChange(lastSeen[0], trip, platformFrom)
        val told = moments.update(trip.tripKey, trip.active, trip.kind, trip.arrival, trip.started, System.currentTimeMillis())
        told.forEach { moment -> buzz(context, moment) }
        if (told.isEmpty() && urgentChange(lastSeen[0], trip)) playBuzz(context, TripBuzz.Urgent)
        lastSeen[0] = trip
        if (WatchMoment.Arrived in told) celebrate = true
    }
    // The colour of the last line of the trip, kept for the confetti once the trip is over.
    val lastLine = remember { longArrayOf(0L) }
    if (trip.active && trip.line != null) lastLine[0] = lineArgb(trip.line, trip.product, trip.color)
    // r30wear: the confetti in the colours of every line ridden (kept once the trip is over).
    val riddenLines = remember { arrayOf<List<Long>>(emptyList()) }
    if (trip.active && trip.plan.isNotEmpty()) {
        riddenLines[0] = trip.plan.map { lineArgb(it.line, it.product, it.color) }.distinct().take(CONFETTI_LINES)
    }
    val confetti = (riddenLines[0].ifEmpty { listOfNotNull(lastLine[0].takeIf { it != 0L }) }.map { Color(it) }) +
        listOf(CONFETTI_LIME, CONFETTI_BLUE, Color.White)
    val celebration: @Composable () -> Unit = {
        ArrivalCelebration(
            play = celebrate,
            colors = confetti,
            ambient = ambient,
            check = CONFETTI_LIME,
            onCheck = Color(0xFF14210A),
        )
    }
    if (!trip.active) {
        // The trip is over (r30wear): "Arrived", the route search for the next one, and Next Stop
        // on the phone as the edge button.
        val phone by WatchStore.phone.collectAsState()
        val endedList = rememberScalingLazyListState(initialCenterItemIndex = 1)
        Box(modifier = Modifier.fillMaxSize()) {
            ScreenScaffold(scrollInfoProvider = rememberTimeStays(endedList), scrollIndicator = { ScrollIndicator(endedList) }, edgeButton = { PhoneEdgeButton(phone) }) { contentPadding ->
                // r37wear: no auto-centring above an edge button (Wear M3): the last item ends right above it, no gap.
                ScalingLazyColumn(autoCentering = null, state = endedList, contentPadding = contentPadding, modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus()) {
                    item { ListHeader { Text(stringResource(R.string.your_trip)) } }
                    item {
                        Text(
                            stringResource(R.string.arrived),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item { WatchAction(stringResource(R.string.route_search), onClick = onRoute, icon = R.drawable.ic_route, primary = true) }
                }
            }
            celebration()
        }
        return
    }
    // r37wlive: the phase of the action page, from the trip state and the clock (a new phase
    // recomposes the screen, not every tick), and the manual step of its label on top.
    val phaseClock = rememberNow(if (ambient) 60_000 else PHASE_CLOCK_MILLIS, true)
    val tripState = rememberUpdatedState(trip)
    val auto by remember { derivedStateOf { autoStageOf(tripState.value, phaseClock.value) } }
    var phaseOverride by remember { mutableStateOf(PhaseOverride()) }
    val tripId = trip.tripKey ?: trip.started.toString()
    LaunchedEffect(auto, tripId) { phaseOverride = phaseOverride.settle(auto, tripId, System.currentTimeMillis()) }
    // "Back" closes by itself after its time.
    LaunchedEffect(phaseOverride.undoUntil) {
        val wait = phaseOverride.undoUntil - System.currentTimeMillis()
        if (phaseOverride.undoUntil > 0 && wait > 0) delay(wait)
        phaseOverride = phaseOverride.settle(auto, tripId, System.currentTimeMillis())
    }
    val stage = phaseOverride.shown(auto)
    val rides = ridesOf(trip)
    val endWalk = trip.planWalkEnd > 0 || trip.planMapEnd != null || (trip.kind == StepKind.GetOff && !trip.change && trip.walk != null)
    val next = nextStage(stage, rides, endWalk)
    val pages = listOf(TripPage.Action, TripPage.Overview)
    val pagerState = rememberPagerState(initialPage = 0) { pages.size }
    var holdUntil by remember { mutableLongStateOf(0L) }
    // The way whose map is open over the pages (see walkViewOf), null for none.
    var mapWalk by remember { mutableStateOf<Int?>(null) }
    // The rescue offer (its key) switched to or put aside on the watch: not shown again.
    var rescueDone by remember { mutableStateOf<String?>(null) }
    // r38wlive: Plan B of the overview, its choices as the phone's (see watchPlanBItems), open over the pages.
    var planBOpen by remember { mutableStateOf(false) }
    // rv144watchplanb: the phone's Plan B of the next change on the overview, folded as the user left it
    // (per change; else as the phone's setting has it), and the way whose page is open (its key).
    val planBWays = planBShownOf(trip)
    var planBFoldKept by remember { mutableStateOf<PlanBFold?>(null) }
    val planBFold = planBWays?.let { planBFoldFor(planBFoldKept, it, trip.tripKey) }
    var planBWayKey by remember { mutableStateOf<String?>(null) }
    val planBWayOpen = planBWays?.way(planBWayKey)?.takeIf { !ambient }
    val atChange = trip.kind == StepKind.Board && (trip.rating != null || trip.planIndex > 0)
    val planB = watchPlanBItemsShown(trip.kind, stage.phase, stage.ride, rides, atChange, changeAhead = trip.change || trip.planIndex.coerceAtLeast(0) + 1 < rides)
    fun hold() {
        holdUntil = System.currentTimeMillis() + HOLD_MILLIS
    }
    // A swipe of the user holds the page.
    LaunchedEffect(pagerState) {
        pagerState.interactionSource.interactions.collect { if (it is DragInteraction.Start) hold() }
    }
    // A new phase: to the action page, unless the user swiped a moment ago.
    LaunchedEffect(stage) {
        val held = System.currentTimeMillis() < holdUntil
        if (!held && pagerState.currentPage != 0 && !pagerState.isScrollInProgress) pagerState.animateScrollToPage(0)
    }
    // Once the hold is over: back to the action page.
    LaunchedEffect(holdUntil) {
        val wait = holdUntil - System.currentTimeMillis()
        if (wait <= 0) return@LaunchedEffect
        delay(wait)
        if (pagerState.currentPage != 0 && !pagerState.isScrollInProgress) pagerState.animateScrollToPage(0)
    }
    val opened = mapWalk?.let { walkViewOf(trip, it) }?.takeIf { it.map != null }
    // The user's position for the map of a way, only while that map is on screen.
    val own by rememberOwnPosition(!ambient && opened != null)
    val endTrip = {
        LocalFollow.endEverywhere(context)
        onEnded()
    }
    Box(modifier = Modifier.fillMaxSize()) {
        HorizontalPagerScaffold(
            pagerState = pagerState,
            pageIndicator = if (ambient) null else ({ HorizontalPageIndicator(pagerState) }),
            // On the overview (and the arrival, r38wlive) the EdgeButton takes the foot: the dots show while paging only (M3 guidance).
            pageIndicatorAnimationSpec = if (pages.getOrNull(pagerState.currentPage) == TripPage.Overview || (stage.phase == LivePhase.Arrived && !ambient)) PagerScaffoldDefaults.FadeOutAnimationSpec else null,
        ) {
            // The crown scrolls the page of now (the list of the overview; the action page fits the screen, #180), not the pager.
            HorizontalPager(state = pagerState, rotaryScrollableBehavior = null) { index ->
                val page = pages.getOrNull(index) ?: TripPage.Overview
                // The full map over the pages takes the crown; closing it hands it back (a new focus request).
                val active = pagerState.currentPage == index && opened == null && !(planBOpen && !ambient) && planBWayOpen == null && (trip.rescue == null || trip.rescue?.key == rescueDone || ambient)
                // rv117: each page named for the watch walkthrough (WatchUiTags).
                Box(modifier = Modifier.fillMaxSize().testTag(if (page == TripPage.Action) WatchUiTags.TRIP_ACTION else WatchUiTags.TRIP_OVERVIEW)) {
                    when (page) {
                        TripPage.Action -> ActionPage(
                            trip = trip,
                            stage = stage,
                            next = next,
                            active = active,
                            ambient = ambient,
                            platformFrom = platformFrom,
                            // r38wlive: "Back" for a moment after a manual step, in place of the label.
                            undo = phaseOverride.undoOpen(System.currentTimeMillis()) && !ambient && opened == null,
                            onUndo = { phaseOverride = phaseOverride.undo(System.currentTimeMillis()) },
                            onAdvance = {
                                hold()
                                phaseOverride = phaseOverride.advance(auto, rides, endWalk, System.currentTimeMillis())
                            },
                            onMap = { ride ->
                                hold()
                                mapWalk = ride
                            },
                            onEnd = endTrip,
                        )
                        TripPage.Overview -> OverviewPage(
                            trip = trip,
                            active = active,
                            ambient = ambient,
                            planB = planB.isNotEmpty(),
                            onInteract = ::hold,
                            onPlanB = {
                                hold()
                                replanFailed = false
                                planBOpen = true
                            },
                            onEnd = endTrip,
                            onMap = { ride ->
                                hold()
                                mapWalk = ride
                            },
                            planBWays = planBWays,
                            planBFold = planBFold,
                            onPlanBToggle = {
                                hold()
                                planBFoldKept = planBFold?.toggled()
                            },
                            onPlanBWay = { way ->
                                hold()
                                planBWayKey = way.key
                            },
                        )
                    }
                }
            }
        }
        // The map of a way over the whole screen, always with the latest state of the trip.
        if (opened != null) {
            BackHandler { mapWalk = null }
            FullMap(
                view = opened,
                own = own,
                lineColor = opened.ride?.let { Color(lineArgb(it.line, it.product, it.color)) } ?: MaterialTheme.colorScheme.primary,
                ambient = ambient,
                onClose = { mapWalk = null },
            )
        } else if (mapWalk != null) {
            SideEffect { mapWalk = null }
        }
        // Plan B (r38wlive): its choices over the pages; each starts the new search from here.
        if (planBOpen && planB.isNotEmpty() && !ambient && opened == null) {
            BackHandler { planBOpen = false }
            Box(modifier = Modifier.fillMaxSize().testTag(WatchUiTags.TRIP_PLAN_B_MENU)) {
                PlanBMenu(
                    items = planB,
                    noun = rideNounOf(trip.product),
                    replanning = replanning,
                    failed = replanFailed,
                    onPick = { if (!replanning) replan() },
                )
            }
        } else if (planBOpen && planB.isEmpty()) {
            SideEffect { planBOpen = false }
        }
        // rv144watchplanb: the page of a way of the phone's Plan B; "Diesen nehmen" asks the phone to switch the trip.
        // It comes in and goes out softly (PlanBWayOverlay), at once with reduced motion.
        PlanBWayOverlay(
            way = planBWayOpen?.takeIf { opened == null },
            onTake = { way ->
                planBWayKey = null
                planBFoldKept = planBFold?.copy(open = false)
                hold()
                val payload = PlanBWays.takePayload(way, trip.tripKey)
                scope.launch { WatchStore.sendToPhone(context, Protocol.MSG_PLAN_B_TAKE, payload) }
            },
            onBack = { planBWayKey = null },
        )
        if (planBWayKey != null && planBWays?.way(planBWayKey) == null) {
            // A newer state of the phone no longer has that way (taken, or Plan B gone): its page closes.
            SideEffect { planBWayKey = null }
        }
        // The chosen change ahead broke by a delay: the phone's offer as a card over the pages,
        // until switched or put aside (each offer once).
        val rescue = trip.rescue?.takeIf { trip.fromPhone && !ambient && opened == null && it.key != rescueDone }
        if (rescue != null) {
            BackHandler { rescueDone = rescue.key }
            Box(modifier = Modifier.fillMaxSize().testTag(WatchUiTags.TRIP_RESCUE)) {
                RescueCard(
                    offer = rescue,
                    onSwitch = {
                        rescueDone = rescue.key
                        hold()
                        scope.launch { WatchStore.sendToPhone(context, Protocol.MSG_RESCUE_SWITCH, RescueOffer.switchPayload(rescue)) }
                    },
                    onLater = { rescueDone = rescue.key },
                )
            }
        }
        celebration()
    }
}

/*
 * TIME_TEXT_NOTE: The time at the top of the companion stays put. The scaffold of the app
 * scrolls the time away with the scroll state of the screen registered last; inside the pager
 * every page (and the pager itself) registers one, so which page's scrolling moved the time
 * depended on the order pages were composed: sometimes the time went away with the crown,
 * sometimes not (#53). The pages give the scaffold no scroll state, their content fades out
 * under the time ([fadeUnderTimeText]) and they draw their own scroll indicator.
 */

/**
 * Where the lines of a trip page may stand (#180, see FitColumn): below the time of the watch at
 * the top (the content padding of the scaffold, at least [TOP_CLEARANCE]) and above the page
 * indicator (at least [BOTTOM_CLEARANCE]). The pages never scroll; the crown is free for the pager.
 */
internal fun pageTop(contentPadding: PaddingValues): Dp = maxOf(contentPadding.calculateTopPadding(), TOP_CLEARANCE)

internal fun pageBottom(contentPadding: PaddingValues): Dp = maxOf(contentPadding.calculateBottomPadding(), BOTTOM_CLEARANCE)

// How far the lines keep from the round edge: inside the ring of the depart and ride pages, and on the others.
internal val RING_PAGE_EDGE = 14.dp

// How far a line with a stop's name shrinks before it ends in an ellipsis (r37wear).
internal const val STOP_LINE_MIN_SCALE = 0.85f

// How far "Nächster: …" shrinks before it ends in an ellipsis (r38wlive: 0.85 still cut long names).
internal const val NEXT_STOP_MIN_SCALE = 0.72f
internal val PAGE_EDGE = 8.dp

// The priorities of the lines of the trip pages where the screen is too small for all (#180):
// the big number, platform or countdown always stays (FIT_MUST); then the label, the line,
// the station, the arrival, the next stop; the extras go first.
// r37wlive: the phase button at the top stays before everything but the big value.
internal const val PRIORITY_CHIP = 92
internal const val PRIORITY_LABEL = 90
internal const val PRIORITY_LINE = 85
internal const val PRIORITY_TARGET = 80
// r58watch: where the ride to board goes, on the way to it: line and platform alone do not tell the
// two ways of one platform apart, so it stays longer than where to board, the walk and where the change comes from.
internal const val PRIORITY_DIRECTION = PRIORITY_LINE - 1
internal const val PRIORITY_ARRIVAL = 70
internal const val PRIORITY_WALK = 64
internal const val PRIORITY_BOARD_HINT = 63
// r39whint: the car strip with "Eher Mitte" (one line) outranks the direction, the walk and the
// time to set off: the overview always shows it, so the live page must not drop it first.
internal const val PRIORITY_BOARD_ROW = PRIORITY_TARGET + 1

// r45fb: where to board on the departure page, under the direction: it goes before the direction does.
internal const val PRIORITY_DEPART_BOARD = PRIORITY_TARGET - 1
internal const val PRIORITY_LEAVE = 62
internal const val PRIORITY_NEXT_STOP = 60
// r38wlive: how tight a change is, on its own line under the label; what the number of the ride page counts.
internal const val PRIORITY_RATING = 91
internal const val PRIORITY_RIDE_CAPTION = 58

// How far a phase label shrinks before it would end in an ellipsis (r38wlive: the words are short, so it hardly ever does).
internal const val PHASE_LABEL_MIN_SCALE = 0.8f
internal const val PRIORITY_LIVE = 50
internal const val PRIORITY_FROM = 45
internal const val PRIORITY_STOP_LINE = 40
internal const val PRIORITY_SUN = 10

/** The metres of the way of [map]: as the phone measured the way drawn, else the straight line, to 10 m. */
internal fun walkMeters(map: ChangeMap): Int {
    map.meters?.let { return it }
    val east = (map.toLongitude - map.fromLongitude) * METRES_PER_DEGREE * cos(Math.toRadians((map.fromLatitude + map.toLatitude) / 2))
    val north = (map.toLatitude - map.fromLatitude) * METRES_PER_DEGREE
    return ((sqrt(east * east + north * north) + 5) / 10).toInt() * 10
}

/** "4 min", "now" (or the clock time when far) until [time], at [now]. */
@Composable
internal fun untilText(time: Long, now: Long): String {
    val left = time - now
    return when {
        left < 60_000 -> stringResource(R.string.now)
        watchShowsClock(left) -> clock(time)
        else -> stringResource(R.string.in_min, watchMinutesLeft(left).toInt())
    }
}

/**
 * Before departure (r30wear): the line badge with its platform chip at the top (red when the
 * platform changed, [platformFrom] the one it had), the direction (or "Leave at 14:24" before a
 * walk), where to board as the phone shows it right under it (the train and its text as one
 * unit, r45fb), a small label over one big value in the middle ("Departs in" over "4'", see
 * departShow), "instead of Gl. 1" under it after a change and the sunny side below. A ring along the edge with a
 * gap for the time empties over the last minutes (green, amber in the last minute and while the
 * ride is due any moment), on a dark track with an outline so it reads on any ground. At the
 * moment of boarding the colour of the line fills the watch: small "now", big "Board", the ring
 * white. Ambient: the same lines in white, the train as an outline, no sun, no ring. [ride] is
 * the ride of the phase in the plan: where to board it as the overview has it (r39whint).
 */
@Composable
private fun DepartPage(trip: TripSnapshot, ride: Int, active: Boolean, ambient: Boolean, platformFrom: String?, chip: @Composable (String) -> Unit) {
    val now = rememberNow(if (ambient) 60_000 else 1_000, active)
    val argb = lineArgb(trip.line, trip.product, trip.color)
    val lineColor = Color(argb)
    val left = trip.time - now.value
    val clockShown = remember(trip.time) { mutableStateOf(watchShowsClock(left)) }
    val showClock = watchShowsClock(left, clockShown.value)
    SideEffect { clockShown.value = showClock }
    val (phase, late) = if (trip.waiting) waitPhaseOf(trip, now.value) else WatchWaitPhase.Coming to 0L
    val show = departShow(left, phase, seconds = !ambient, clockShown = showClock, leave = trip.leave)
    val moment = boardingMoment(show, ambient)
    val ink = when {
        ambient -> Color.White
        moment -> Color(onLineArgb(argb))
        else -> MaterialTheme.colorScheme.onSurface
    }
    val soft = if (moment || ambient) ink else MaterialTheme.colorScheme.onSurfaceVariant
    // The ring drains smoothly between the ticks of the clock; in ambient mode nothing moves.
    val ringTarget = (left.toFloat() / RING_WINDOW_MILLIS).coerceIn(0f, 1f)
    val ring by animateFloatAsState(
        ringTarget,
        if (ambient || !rememberWatchAnimationsOn()) snap() else tween(1_000, easing = LinearEasing),
        label = "departRing",
    )
    val ringColor = when {
        moment -> Color.White
        left <= 60_000 || show == DepartShow.AnyMoment || show == DepartShow.Overdue -> AMBER
        else -> GREEN
    }
    ScreenScaffold(scrollIndicator = null) { contentPadding ->
        Box(
            modifier = Modifier.fillMaxSize().then(if (moment) Modifier.background(lineColor) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Ambient (r37wlive): a thin outline of the part left, nothing moves.
                if (ambient) drawPhaseRing(ring, Color.White, head = false, end = false, ambient = true) else drawPageRing(if (moment) 1f else ring, ringColor)
            }
            FitColumn(top = pageTop(contentPadding), bottom = pageBottom(contentPadding), horizontal = 24.dp, edge = RING_PAGE_EDGE, spacing = 2.dp) {
                // The phase as a button: "Einsteigen ›" steps into the train (r37wlive).
                FitLine(PRIORITY_CHIP) { chip(phaseWordText(PhaseWord.Board)) }
                // The line and its platform: one unit at the top (r30wear).
                val platform = platformText(trip.platform, trip.line, trip.product)
                FitLine(PRIORITY_LINE) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LineBadge(trip.line, trip.product, color = trip.color)
                        if (platform != null) PlatformChip(platform, changed = platformFrom != null, onLine = moment, ambient = ambient)
                    }
                }
                // Before the walk to the first ride: when to leave, in place of the direction (90 > 80).
                if (trip.leave) {
                    FitLine(PRIORITY_LABEL) {
                        Text(stringResource(R.string.r30wear_leave_at, clock(trip.time)), style = MaterialTheme.typography.labelMedium, color = if (moment || ambient) ink else Brand.BlueOnDark, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    // r58watch: also beside a changed platform ("statt Gl. 1" ranks above it): the new platform needs its direction all the more.
                    FitLine(PRIORITY_TARGET) { TowardsLine(trip.direction, ink) }
                }
                // Where to board (r37wlive): the train with the sun car beside it, "Mitte" after it.
                // r39whint: from the one source of the overview (boardMarkOf: the step, else the plan).
                // r45fb: right under the direction, as the phone's live trip has it under its line; it
                // ranks just below the direction, so a tight round screen keeps the direction.
                val mark = boardMarkOf(trip, ride)
                val onLine = if (moment) Color(onLineArgb(argb)) else null
                when (val board = boardLineOf(mark, trip.hint)) {
                    is BoardLine.Strip -> FitLine(PRIORITY_DEPART_BOARD) { BoardRow(board.mark, trip.product, onLine ?: lineColor, ambient, ink = onLine) }
                    // r45fb: the phone's words where no third came with them, one line, as high as the strip.
                    is BoardLine.Words -> FitLine(PRIORITY_DEPART_BOARD) {
                        Text(board.text, style = MaterialTheme.typography.labelMedium, color = soft, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    null -> Unit
                }
                // The countdown: never goes (FitColumn's must); the plain minutes without their label (r37wlive).
                FitLine { DepartCountdown(trip, show, left, late, ink, soft, ambient, labelled = false) }
                if (platformFrom != null && platform != null) {
                    FitLine(PRIORITY_TARGET + 2) {
                        Text(
                            stringResource(R.string.r30wear_platform_instead, platformText(platformFrom, trip.line, trip.product) ?: platformFrom),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (moment || ambient) ink else Brand.Late,
                            maxLines = 1,
                        )
                    }
                }
                mark?.sunLeft?.let { sunLeft -> FitLine(PRIORITY_SUN) { SunWords(sunLeft, soft) } }
            }
        }
    }
}

/**
 * Where a ride goes on one line ("→ Wittenau", r58watch): the name as shown, else short (see
 * stopNameWordings: no "S+U", "Hbf"), else a little smaller, and only then with an ellipsis at
 * its end; never a second line. An arrow before the destination saves room; read out as
 * "towards ...". Nothing (and no room) where the phone sent no direction.
 */
@Composable
internal fun TowardsLine(direction: String?, color: Color) {
    val wordings = towardsWordings(direction)
    if (wordings.isEmpty()) return
    val spoken = stringResource(R.string.towards, wordings.first())
    FittingText(
        wordings.map { stringResource(R.string.towards_arrow, it) },
        style = MaterialTheme.typography.bodySmall,
        color = color,
        minScale = STOP_LINE_MIN_SCALE,
        modifier = Modifier.semantics { contentDescription = spoken },
    )
}

/**
 * The middle of the depart page: a small label over one big value (see departShow): "Departs
 * in" over "4'" (with "· +3" in amber after the label when late), "now" over "Board", "S1 due"
 * over "any moment", "overdue" over "+2'" in red. The value rolls in when it changes; simply
 * there in ambient.
 */
@Composable
internal fun DepartCountdown(trip: TripSnapshot, show: DepartShow, left: Long, late: Long, ink: Color, soft: Color, ambient: Boolean, labelled: Boolean = true) {
    val line = trip.line.orEmpty()
    val label = when (show) {
        DepartShow.Minutes, DepartShow.Seconds -> stringResource(R.string.r30wear_departs_in_label)
        DepartShow.Clock -> stringResource(R.string.r30wear_departs_at_label)
        DepartShow.BoardNow, DepartShow.LeaveNow -> stringResource(R.string.now)
        DepartShow.AnyMoment -> stringResource(R.string.r30wear_line_due, line)
        DepartShow.Overdue -> stringResource(R.string.r30wear_overdue)
    }
    val value = when (show) {
        DepartShow.Minutes -> stringResource(R.string.in_min, watchMinutesLeft(left).toInt())
        DepartShow.Seconds -> stringResource(R.string.r30wear_seconds, ((left + 999) / 1000).toInt())
        DepartShow.Clock -> clock(trip.time)
        DepartShow.BoardNow -> stringResource(R.string.r30wear_board)
        DepartShow.LeaveNow -> stringResource(R.string.r30wear_leave)
        DepartShow.AnyMoment -> stringResource(R.string.r30wear_any_moment)
        DepartShow.Overdue -> stringResource(R.string.delay_plus, late.toInt()) + "\u2032"
    }
    val big = show == DepartShow.Minutes || show == DepartShow.Seconds || show == DepartShow.Clock || show == DepartShow.Overdue
    // r37wlive: the minutes alone where they say it all ("2′" under "Einsteigen"), read out with their label.
    val plain = !labelled && (show == DepartShow.Minutes || show == DepartShow.Seconds) && trip.delayMinutes <= 0
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) { if (plain) contentDescription = "$label $value" }) {
        if (!plain) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = soft, maxLines = 1)
            if (trip.delayMinutes > 0 && show != DepartShow.Overdue) {
                Text(" · " + stringResource(R.string.delay_plus, trip.delayMinutes), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (ambient) ink else AMBER, maxLines = 1)
            }
        }
        WatchSwap(target = value, ambient = ambient, roll = true) { shown ->
            PrimeText(
                text = shown,
                style = if (big) MaterialTheme.typography.numeralMedium else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = if (show == DepartShow.Overdue && !ambient) Brand.Late else ink,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

/** The sunny side as a small car with the sun beside it: the side the sun shines in, in the direction of travel; read out in full. */
@Composable
private fun SunSideMark(sunLeft: Boolean, ink: Color? = null, ambient: Boolean = false, height: Dp = SUN_ICON) {
    val spoken = stringResource(if (sunLeft) R.string.r6w2_sun_left_spoken else R.string.r6w2_sun_right_spoken)
    val tone = ink ?: MaterialTheme.colorScheme.onSurfaceVariant
    // It arrives with a short fade and a small grow (once, also when the side changes), since it
    // often comes a few seconds after the page (the phone fetches the weather meanwhile). Only
    // the drawing layer animates; the measured layout of the page stays as it is.
    val animate = rememberWatchAnimationsOn() && !ambient
    val shown = remember(sunLeft) { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(sunLeft, animate) {
        if (animate) shown.animateTo(1f, tween(SUN_APPEAR_MILLIS)) else shown.snapTo(1f)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .graphicsLayer {
                alpha = shown.value
                val grow = 0.6f + 0.4f * shown.value
                scaleX = grow
                scaleY = grow
            }
            .clearAndSetSemantics { contentDescription = spoken },
    ) {
        // The car seen from above with the sun on its side, as on the phone (#269); the sun as a ring in ambient.
        SunWagonMark(left = sunLeft, height = height, ink = if (ambient) Color.White else tone, ambient = ambient)
    }
}

// The sun of the boarding hint: its size, the room between it and its "li", and before it.
private val SUN_ICON = 16.dp
private val SUN_GAP = 8.dp
private const val SUN_APPEAR_MILLIS = 450

/** A short word of where to board (r38wlive, see boardHintWords). */
@Composable
private fun boardWordText(word: BoardWord): String = stringResource(
    when (word) {
        BoardWord.Rear -> R.string.r37wear_board_rear_short
        BoardWord.RearEstimated -> R.string.r37wear_board_rear_estimated_short
        BoardWord.Middle -> R.string.r37wear_board_middle_short
        BoardWord.MiddleEstimated -> R.string.r37wear_board_middle_estimated_short
        BoardWord.Front -> R.string.r37wear_board_front_short
        BoardWord.FrontEstimated -> R.string.r37wear_board_front_estimated_short
    },
)

private fun boardLabel(part: Int, estimated: Boolean): Int = when (part) {
    0 -> if (estimated) R.string.board_rear_estimated else R.string.board_rear
    2 -> if (estimated) R.string.board_front_estimated else R.string.board_front
    else -> if (estimated) R.string.board_middle_estimated else R.string.board_middle
}

/**
 * The train to board in, as the phone draws it: one capsule running to the right with a
 * softly rounded rear and a fully rounded front, split by thin gaps into its cars (an S-Bahn
 * four, other trains three). The cars of the third of [part] (0 rear, 1 middle, 2 front) are
 * filled in the colour of the line, the others in a light tint of it; a small arrow ahead of
 * the front shows the direction of travel. An [estimated] part is paler. In ambient mode
 * outlines and white only.
 */
@Composable
private fun TrainSketch(part: Int, estimated: Boolean, product: String, lineColor: Color, ambient: Boolean, width: Dp = 64.dp, height: Dp = 16.dp) {
    val body = MaterialTheme.colorScheme.surfaceContainerHigh
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val cars = if (product == "suburban") 4 else 3
    // The phone's TrainGraphic (r30wear): 64 x 16, no arrow, the round front shows the way.
    Canvas(modifier = Modifier.width(width).height(height)) {
        val arrowWidth = 0f
        val arrowGap = 0f
        val top = 2.dp.toPx()
        val bottom = size.height - 2.dp.toPx()
        val height = bottom - top
        val trainWidth = size.width - arrowWidth - arrowGap
        val gap = 1.5.dp.toPx()
        val car = (trainWidth - gap * (cars - 1)) / cars
        // The cars of the third to board: those whose middle lies in it.
        val picked = (0 until cars).filter { index ->
            val middle = (index + 0.5f) / cars
            when (part) {
                0 -> middle < 1f / 3f
                2 -> middle > 2f / 3f
                else -> middle in (1f / 3f)..(2f / 3f)
            }
        }.ifEmpty { listOf(if (part == 0) 0 else if (part == 2) cars - 1 else cars / 2) }.toSet()
        val rear = CornerRadius(4.dp.toPx())
        val front = CornerRadius(height / 2f)
        val shape = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(0f, top, trainWidth, bottom),
                    topLeft = rear,
                    topRight = front,
                    bottomRight = front,
                    bottomLeft = rear,
                ),
            )
        }
        val zone = if (estimated) 0.6f else 1f
        clipPath(shape) {
            for (index in 0 until cars) {
                val left = index * (car + gap)
                val inZone = index in picked
                when {
                    ambient && inZone -> drawRect(Color.White.copy(alpha = zone), topLeft = Offset(left, top), size = Size(car, height))
                    ambient -> Unit
                    inZone -> drawRect(lineColor.copy(alpha = zone), topLeft = Offset(left, top), size = Size(car, height))
                    else -> {
                        drawRect(body, topLeft = Offset(left, top), size = Size(car, height))
                        drawRect(lineColor.copy(alpha = 0.22f), topLeft = Offset(left, top), size = Size(car, height))
                    }
                }
            }
        }
        if (ambient) drawPath(shape, Color.White, style = Stroke(1.dp.toPx()))
    }
}

/**
 * On board: the way to the stop to get off as a ring along the round edge of the screen (a bar
 * at the foot of a square one, see [drawRideWay]) in the colour of the line, a dot for each
 * stop; in the middle the line and its direction, the stops left as a big number (or "next
 * stop: get off / change"), where to get off, the arrival with its delay and the next stop by
 * name; below, where the ring does not dot the stops itself, the line of stops around the train ([StopLine]); the overview is the last page of the pager (a swipe away).
 * Only thin outlines in ambient mode. The buzz before getting off comes from alertGetOff
 * (WatchDataService for a trip of the phone, LocalFollow for one of the watch), not from this
 * page, so it never comes twice.
 */
@Composable
private fun RidePage(trip: TripSnapshot, ride: RideView, active: Boolean, ambient: Boolean, chip: @Composable (String) -> Unit) {
    val now = rememberNow(if (ambient) 60_000 else 10_000, active)
    val lineColor = Color(lineArgb(ride.line, ride.product, ride.color))
    val stops = ride.stops
    val times = remember(stops) { stops.map { it.time } }
    val current = currentStop(stops, now.value)
    // The stops left: as the phone counts them, else from the times of the stops.
    val left = ridingStopsLeft(ride.stopsLeft, times, now.value)
    val progress = rideProgress(times, now.value)
    val animationsOn = rememberWatchAnimationsOn()
    // The ring moves on smoothly between the ticks of the clock; in ambient mode it jumps.
    val shown by animateFloatAsState(
        progress ?: 0f,
        if (ambient || !animationsOn) snap() else tween(1_000, easing = LinearEasing),
        label = "rideRing",
    )
    val round = LocalConfiguration.current.isScreenRound
    // A dark track with a light edge (r30wear): the ring reads on any ground.
    val track = RING_TRACK
    val ground = MaterialTheme.colorScheme.background
    val tick = MaterialTheme.colorScheme.onSurfaceVariant
    // The ring runs along the edge: no scroll indicator over it. The page fits the screen (#180).
    // No scroll state for the scaffold: the time stays at the top (see TIME_TEXT_NOTE).
    ScreenScaffold(scrollIndicator = null) { contentPadding ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (progress != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = RIDE_RING_STROKE.toPx()
                    // On a round screen just inside the edge; on a square one a bar above the page indicator.
                    val inset = if (round) stroke / 2 + RIDE_RING_EDGE.toPx() else BOTTOM_CLEARANCE.toPx() + stroke
                    drawRideWay(shown, stops.size, lineColor, track, ground, tick, stroke, inset, round, ambient, outline = RING_OUTLINE)
                }
            }
            // Never scrolls (#180): number > label > station > arrival > next stop; what does not
            // fit goes, the least important first.
            FitColumn(top = pageTop(contentPadding), bottom = pageBottom(contentPadding), horizontal = 26.dp, edge = RING_PAGE_EDGE, spacing = 2.dp) {
                FitLine(PRIORITY_LINE) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LineBadge(ride.line, ride.product, color = ride.color)
                        ride.direction?.let {
                            Spacer(Modifier.width(4.dp))
                            val spoken = stringResource(R.string.towards, it)
                            FittingText(
                                stopNameWordings(it).map { name -> stringResource(R.string.towards_arrow, name) },
                                style = MaterialTheme.typography.labelSmall,
                                minScale = STOP_LINE_MIN_SCALE,
                                modifier = Modifier.weight(1f, fill = false).semantics { contentDescription = spoken },
                            )
                        }
                    }
                }
                // r30wear: a small label with one big value, calm, as on the depart page; r37wlive:
                // the label is the phase button ("An Bord ›" steps off the train).
                val longHop = left == 1 && !getOffSoon(ride.time, now.value)
                // r38wlive: the label is the short phase ("An Bord ›"), what the number counts a small caption.
                // From an hour on the value of a long hop is the clock time, the caption "Aussteigen um" (r38rwatch).
                val atClock = longHop && watchCountdownMinutes(ride.time, now.value) == null
                val (captionOf, captionBelow) = rideCaptionOf(left, longHop, ride.change, atClock)
                val caption = stringResource(
                    when (captionOf) {
                        RideCaption.StopsToChange -> R.string.r6w2_stops_to_change
                        RideCaption.StopsToEnd -> R.string.r6w2_stops_to_end
                        RideCaption.ChangeIn -> R.string.r30wear_change_in
                        RideCaption.GetOffIn -> R.string.r30wear_get_off_in
                        RideCaption.ChangeAt -> R.string.r38rwatch_change_at
                        RideCaption.GetOffAt -> R.string.r38rwatch_get_off_at
                        RideCaption.NextStation -> R.string.r30wear_next_station
                    },
                )
                val captionLine: @Composable () -> Unit = {
                    // Over the value it says what the value is ("Aussteigen in"): it stays as long as the label.
                    FitLine(if (captionBelow) PRIORITY_RIDE_CAPTION else PRIORITY_LABEL) {
                        FittingText(listOf(caption), style = MaterialTheme.typography.labelSmall, color = if (ambient) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, minScale = PHASE_LABEL_MIN_SCALE)
                    }
                }
                FitLine(PRIORITY_CHIP) { chip(phaseWordText(PhaseWord.OnBoard)) }
                if (!captionBelow) captionLine()
                if (left > 1) {
                    FitLine {
                        // Each stop passed rolls the number down (simply there in ambient mode).
                        WatchSwap(target = left, ambient = ambient, roll = true) { count ->
                            Text("$count", style = MaterialTheme.typography.numeralMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        }
                    }
                } else if (longHop) {
                    // A long last hop: "Get off in" over the time left.
                    FitLine {
                        PrimeText(hopText(ride.time, now.value), style = MaterialTheme.typography.numeralSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }
                } else if (left == 1) {
                    FitLine {
                        Text(
                            stringResource(if (ride.change) R.string.r30wear_change_word else R.string.r30wear_get_off_word),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (ambient) Color.White else Brand.BlueOnDark,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                }
                if (captionBelow) captionLine()
                // The next stop by name, while it is not the one to get off at (r37wlive: "Nächster: Moritzplatz").
                stops.getOrNull(current + 1)?.takeIf { current + 1 < stops.lastIndex && it.name.isNotBlank() }?.let {
                    // r38wlive: the compact name ("Musterstr.", no "S+U"), shrinking further before it ends in "…".
                    val spokenNext = stringResource(R.string.r37wlive_next_short, it.name)
                    FitLine(PRIORITY_NEXT_STOP) {
                        FittingText(
                            listOf(stringResource(R.string.r37wlive_next_short, compactStopName(it.name))),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ambient) Color.White else MaterialTheme.colorScheme.onSurface,
                            minScale = NEXT_STOP_MIN_SCALE,
                            modifier = Modifier.semantics { contentDescription = spokenNext },
                        )
                    }
                }
                // "an 18:58 · Hermannstr.": when and where to get off, in one line (r37wlive).
                val spoken = stringResource(if (ride.change) R.string.ride_change_at else R.string.ride_get_off_at, ride.place)
                FitLine(PRIORITY_ARRIVAL) {
                  Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = spoken }) {
                    // Live as a dot before the arrival (r30wear): green while fresh, grey when old.
                    if (!ambient && trip.fromPhone && ride.realtime) {
                        LiveDot(trip.liveAt, active)
                        Spacer(Modifier.width(4.dp))
                    }
                    // The arrival as the phone's delay setting says (#227b): coloured by live data.
                    val muted = MaterialTheme.colorScheme.onSurfaceVariant
                    val display = rememberDelayDisplay()
                    val about = stringResource(R.string.r9last_estimated_prefix)
                    val arrival = listOf(Triple(ride.time, ride.delayMinutes.toLong(), ride.realtime))
                    val clockOnly = shownTimesText(stringResource(R.string.arrive_clock, "\u0000"), display, arrival, muted, muted, estimated = ride.estimated, about = about)
                    val wordings = stopNameWordings(ride.place).map { name ->
                        shownTimesText(stringResource(R.string.r37wlive_arrive_at_place, "\u0000", name), display, arrival, muted, muted, estimated = ride.estimated, about = about)
                    } + clockOnly
                    WatchSwap(target = wordings, ambient = ambient) { arrive ->
                        FittingAnnotatedText(
                            arrive,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                  }
                }
                // "Live · vor 25 s": how fresh the times are; ticks in 5 s steps, only while on screen and not ambient.
                if (!ambient && trip.fromPhone && ride.realtime) FitLine(PRIORITY_LIVE) { LiveLine(trip.liveAt, active) }
                // The line of stops of before, only where the ring does not dot the stops itself
                // (no ring: a ride sent without times; ambient mode; a ride too long to dot).
                val ringDotsStops = progress != null && !ambient && stops.size in 3..RING_MAX_STOP_TICKS
                val dots = if (stops.size >= 2) stops else if (left > 0) List(left + 1) { RideStop("", 0) } else emptyList()
                if (dots.size >= 2 && !ringDotsStops) {
                    FitLine(PRIORITY_STOP_LINE) {
                        StopLine(dots, now, lineColor, ambient, modifier = Modifier.fillMaxWidth().height(22.dp))
                    }
                }
            }
        }
    }
}

/** The stop the train was at last (its time passed), 0 before it left the first. */
internal fun currentStop(stops: List<RideStop>, now: Long): Int =
    stops.indexOfLast { it.time in 1..now }.coerceAtLeast(0)

/**
 * The horizontal line of the stops: at most [MAX_DOTS] dots around the train, and when the
 * stop to get off lies beyond, a dashed gap and that stop at the end. Stops behind are dim,
 * the train a white dot between two stops by the time, the stop to get off a ring.
 */
@Composable
private fun StopLine(stops: List<RideStop>, now: State<Long>, lineColor: Color, ambient: Boolean, modifier: Modifier) {
    val ink = if (ambient) Color.White else lineColor
    val ground = MaterialTheme.colorScheme.background
    Canvas(modifier = modifier) {
        val time = now.value
        val last = stops.lastIndex
        val current = currentStop(stops, time).coerceAtMost(last)
        val window: List<Int>
        val gap: Boolean
        if (stops.size <= MAX_DOTS) {
            window = (0..last).toList()
            gap = false
        } else {
            var start = (current - 1).coerceAtLeast(0)
            if (start + MAX_DOTS - 1 >= last) {
                start = last - (MAX_DOTS - 1)
                window = (start..last).toList()
                gap = false
            } else {
                window = (start until start + MAX_DOTS - 1).toList() + last
                gap = true
            }
        }
        val pad = 8.dp.toPx()
        val y = size.height / 2
        val step = (size.width - 2 * pad) / (window.size - 1)
        fun x(slot: Int) = pad + slot * step
        val stroke = 3.dp.toPx()
        // Where the train is: between the current stop and the next by their times.
        val slot = window.indexOf(current)
        val next = stops.getOrNull(current + 1)
        val fraction = if (next != null && stops[current].time > 0 && next.time > stops[current].time) {
            ((time - stops[current].time).toFloat() / (next.time - stops[current].time)).coerceIn(0f, 1f)
        } else {
            0f
        }
        val trainX = if (slot < 0) x(0) else if (slot + 1 < window.size) x(slot) + fraction * (x(slot + 1) - x(slot)) else x(slot)
        for (k in 0 until window.size - 1) {
            val start = Offset(x(k), y)
            val end = Offset(x(k + 1), y)
            val dashed = gap && k == window.size - 2
            val behind = x(k + 1) <= trainX
            drawLine(
                color = if (behind) ink.copy(alpha = 0.35f) else ink,
                start = start,
                end = end,
                strokeWidth = stroke,
                cap = StrokeCap.Round,
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())) else null,
            )
            if (!behind && x(k) < trainX) {
                drawLine(ink.copy(alpha = 0.35f), start, Offset(trainX, y), strokeWidth = stroke, cap = StrokeCap.Round)
            }
        }
        window.forEachIndexed { k, index ->
            val centre = Offset(x(k), y)
            when {
                index == last -> {
                    drawCircle(Color.White, radius = 7.dp.toPx(), center = centre)
                    drawCircle(ink, radius = 4.5.dp.toPx(), center = centre)
                }
                index <= current -> drawCircle(ink.copy(alpha = 0.45f), radius = 3.dp.toPx(), center = centre)
                else -> {
                    drawCircle(ink, radius = 4.dp.toPx(), center = centre)
                    drawCircle(ground, radius = 2.dp.toPx(), center = centre)
                }
            }
        }
        // The train.
        drawCircle(ink, radius = 6.dp.toPx(), center = Offset(trainX, y))
        drawCircle(Color.White, radius = 4.dp.toPx(), center = Offset(trainX, y))
    }
}

/**
 * The action page of the live trip (r37wlive): one page for every phase, with a ring along the
 * edge that changes with it and the phase as a button at the top ([next] the phase it steps to,
 * see LivePhase). A new phase cross-fades in (not in ambient mode, nor with animations off).
 * The walk of a phase opens its map ([onMap] with the ride the walk leads to); "Fertig" at the
 * arrival ends the trip ([onEnd]).
 */
@Composable
private fun ActionPage(
    trip: TripSnapshot,
    stage: LiveStage,
    next: LiveStage?,
    active: Boolean,
    ambient: Boolean,
    platformFrom: String?,
    undo: Boolean,
    onUndo: () -> Unit,
    onAdvance: () -> Unit,
    onMap: (Int) -> Unit,
    onEnd: () -> Unit,
) {
    WatchSwap(target = stage, ambient = ambient, modifier = Modifier.fillMaxSize()) { shown ->
        val chip: @Composable (String) -> Unit = { label ->
            // r38wlive: for UNDO_MILLIS after a manual step the label is "‹ Zurück" (the toast at the
            // foot covered the big value and the round edge); then the phase again, cross-faded.
            WatchSwap(target = undo && shown == stage, ambient = ambient) { back ->
                if (back) {
                    UndoChip(onUndo)
                } else {
                    PhaseChip(label, nextName = next?.takeIf { shown == stage }?.let { phaseName(it) }, ambient = ambient, onClick = onAdvance)
                }
            }
        }
        // The same state, drawn in the look chosen (see Look.kt; the expressive pages are in ExpressiveTrip.kt).
        if (Look.expressive) when (shown.phase) {
            LivePhase.ToStart, LivePhase.Change -> ExpressiveApproachPage(trip, shown, active, ambient, platformFrom, chip, onMap)
            LivePhase.Boarding -> ExpressiveDepartPage(trip, shown.ride, active, ambient, platformFrom, chip)
            LivePhase.OnBoard -> ExpressiveRidePage(trip, rideViewOf(trip, shown.ride), active, ambient, chip)
            LivePhase.WalkToEnd -> ExpressiveWalkToEndPage(trip, shown, active, ambient, chip, onMap)
            LivePhase.Arrived -> ExpressiveArrivedPage(trip, active, ambient, chip, onEnd)
        } else when (shown.phase) {
            LivePhase.ToStart, LivePhase.Change -> ApproachPage(trip, shown, active, ambient, platformFrom, chip, onMap)
            LivePhase.Boarding -> DepartPage(trip, shown.ride, active, ambient, platformFrom, chip)
            LivePhase.OnBoard -> RidePage(trip, rideViewOf(trip, shown.ride), active, ambient, chip)
            LivePhase.WalkToEnd -> WalkToEndPage(trip, shown, active, ambient, chip, onMap)
            LivePhase.Arrived -> ArrivedPage(trip, active, ambient, chip, onEnd)
        }
    }
}

/** The name of a phase, as the toast after a manual step says it and the label's button reads it out. */
@Composable
private fun phaseName(stage: LiveStage): String = stringResource(
    when (stage.phase) {
        LivePhase.ToStart -> R.string.to_first_stop
        LivePhase.Change -> R.string.change_label
        LivePhase.Boarding -> R.string.r30wear_board
        LivePhase.OnBoard -> R.string.r37wlive_on_board
        LivePhase.WalkToEnd -> R.string.to_destination
        LivePhase.Arrived -> R.string.arrived
    },
)

/** The time left of a long last hop at [now] ("4 min", from an hour on "10:34"), as minutesLabel but by the ticking clock (r38rwatch). */
@Composable
internal fun hopText(time: Long, now: Long): String {
    val nowText = stringResource(R.string.now)
    val pattern = stringResource(R.string.in_min)
    return watchCountdownText(time, now, nowText, ::clock) { pattern.format(it.toInt()) }
}

/** The short word of a phase on its label (r38wlive, see phaseWordOf). */
@Composable
internal fun phaseWordText(word: PhaseWord): String = stringResource(
    when (word) {
        PhaseWord.ToTrack -> R.string.r38wlive_to_track
        PhaseWord.ToBus -> R.string.r38wlive_to_bus
        PhaseWord.ToTram -> R.string.r38wlive_to_tram
        PhaseWord.ToFerry -> R.string.r38wlive_to_ferry
        PhaseWord.ToStop -> R.string.to_first_stop
        PhaseWord.Change -> R.string.change_label
        PhaseWord.Board -> R.string.r30wear_board
        PhaseWord.OnBoard -> R.string.r37wlive_on_board
        PhaseWord.ToDestination -> R.string.to_destination
        PhaseWord.Arrived -> R.string.arrived
    },
)

/**
 * The phase at the top of the action page (r37wlive, option 2 of the draft): a tonal pill
 * "Zum Einstieg ›" that steps to the next phase ([nextName]) where the app lags behind; a
 * plain label where none follows. The finger finds it beyond its pill (padding inside the
 * tap area). In ambient an outline, and nothing to tap until the watch wakes.
 */
@Composable
private fun PhaseChip(label: String, nextName: String?, ambient: Boolean, onClick: () -> Unit) {
    val tones = LocalPhaseTones.current
    val ink = if (ambient) Color.White else tones?.second ?: MaterialTheme.colorScheme.primary
    if (nextName == null) {
        FittingText(listOf(label), style = MaterialTheme.typography.labelMedium, color = ink, minScale = PHASE_LABEL_MIN_SCALE)
        return
    }
    val spoken = stringResource(R.string.r37wlive_advance_spoken, nextName)
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .then(if (ambient) Modifier else Modifier.clickable(onClickLabel = spoken, role = Role.Button, onClick = onClick))
            .padding(horizontal = CHIP_TAP_PAD / 2, vertical = CHIP_TAP_PAD / 2),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(shape)
                .then(if (ambient) Modifier.border(1.dp, AMBIENT_OUTLINE, shape) else Modifier.background(tones?.first ?: MaterialTheme.colorScheme.surfaceContainer))
                .padding(start = 8.dp, end = 5.dp, top = 1.dp, bottom = 1.dp),
        ) {
            // r38wlive: a short word, sized to its text; on the smallest screen a little smaller, never "Zum Eins…".
            FittingText(listOf(label), style = MaterialTheme.typography.labelMedium, color = ink, minScale = PHASE_LABEL_MIN_SCALE, modifier = Modifier.weight(1f, fill = false))
            Text(
                " ›",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (ambient) Color.White else tones?.second ?: MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
    }
}

/** Ground and ink of the phase label on the coloured pages of the expressive look; null: as always. */
internal val LocalPhaseTones = compositionLocalOf<Pair<Color, Color>?> { null }

/**
 * "‹ Zurück" in place of the phase label after a manual step (r38wlive; before, a toast at the
 * foot): undoes the step. Filled, so it reads apart from the label it stands in for; the finger
 * finds it beyond its pill, as the label.
 */
@Composable
private fun UndoChip(onUndo: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clickable(role = Role.Button, onClick = onUndo)
            .padding(horizontal = CHIP_TAP_PAD / 2, vertical = CHIP_TAP_PAD / 2),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.onSurface)
                .padding(start = 6.dp, end = 9.dp, top = 1.dp, bottom = 1.dp),
        ) {
            Text(
                "‹ ",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.background,
                maxLines = 1,
                modifier = Modifier.clearAndSetSemantics { },
            )
            FittingText(listOf(stringResource(R.string.r37wlive_back)), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.background, minScale = PHASE_LABEL_MIN_SCALE)
        }
    }
}

/**
 * The way on foot as a tonal pill (r37wlive): walker, "540 m · 6′" and, where its map is known,
 * a map symbol; a tap opens the map over the whole screen ([onMap]). Only the outline and no
 * tap in ambient. "Same platform" where the phone says so; nothing where nothing is known.
 */
@Composable
internal fun WalkPill(view: TransferView, ambient: Boolean, onMap: (() -> Unit)?, compact: Boolean = false) {
    val minutes = maxOf(view.walkMinutes, view.map?.minutes ?: 0)
    val meters = view.map?.let { walkMeters(it) }?.takeIf { it >= MIN_WALK_METRES }
    val wordings = when {
        // Beside something else on one line ([compact]): the minutes alone, read out in full.
        compact && minutes > 0 -> listOf(stringResource(R.string.in_min, minutes))
        minutes > 0 && meters != null -> listOf(stringResource(R.string.r37wlive_walk_short, meters, minutes), stringResource(R.string.in_min, minutes))
        minutes > 0 -> listOf(stringResource(if (view.cycling) R.string.cycle_minutes else R.string.walk_on_foot, minutes), stringResource(R.string.in_min, minutes))
        meters != null -> listOf(stringResource(R.string.distance_m, meters))
        else -> null
    }
    if (wordings == null) {
        if (view.atChange && view.samePlatform) {
            Text(stringResource(R.string.same_platform), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        return
    }
    val spoken = listOfNotNull(
        stringResource(if (view.cycling) R.string.cycle_minutes else R.string.walk_on_foot, minutes).takeIf { minutes > 0 },
        meters?.let { stringResource(R.string.distance_m, it) },
    ).joinToString(", ")
    val tap = onMap?.takeIf { view.map != null && !ambient }
    val shape = RoundedCornerShape(50)
    val ink = if (ambient) Color.White else MaterialTheme.colorScheme.onSurface
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(shape)
            .then(if (ambient) Modifier.border(1.dp, AMBIENT_OUTLINE, shape) else Modifier.background(MaterialTheme.colorScheme.surfaceContainer))
            .then(if (tap != null) Modifier.clickable(onClickLabel = stringResource(R.string.r37wlive_walk_map_spoken), role = Role.Button, onClick = tap) else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .padding(start = 7.dp, end = if (tap != null) 6.dp else 9.dp, top = 3.dp, bottom = 3.dp),
    ) {
        Icon(painterResource(if (view.cycling) R.drawable.ic_state_bike else R.drawable.ic_walk), contentDescription = null, tint = ink, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(4.dp))
        FittingText(wordings, style = MaterialTheme.typography.labelMedium, color = ink, modifier = Modifier.weight(1f, fill = false))
        if (tap != null) {
            Spacer(Modifier.width(5.dp))
            Box(Modifier.width(1.dp).height(11.dp).background(MaterialTheme.colorScheme.outlineVariant))
            Spacer(Modifier.width(5.dp))
            Icon(painterResource(R.drawable.ic_map), contentDescription = null, tint = ink, modifier = Modifier.size(12.dp))
        }
    }
}

/**
 * Where to board a ride in short (r37wlive): a small car strip in the colour of the line with the
 * part to board, "Hinten" and the sun car on its side, as on the phone; outlines in ambient.
 * Read out as one line.
 */
@Composable
internal fun BoardRow(mark: BoardMark, product: String, lineColor: Color, ambient: Boolean, small: Boolean = false, ink: Color? = null) {
    val part = mark.part.takeIf { it in 0..2 }
    val spoken = listOfNotNull(
        part?.let { stringResource(boardLabel(it, mark.estimated)) },
        mark.sunLeft?.let { stringResource(if (it) R.string.r6w2_sun_left_spoken else R.string.r6w2_sun_right_spoken) },
    ).joinToString(", ")
    // r38wlive: the words on one line, the fullest that fits ("Eher hinten", else "Hinten"; it was cut
    // to "Eher" as a second line went missing), a little smaller at most. The words take what the
    // strip and the sun car leave (they are measured first), so the sun coming never overflows.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BOARD_GAP_DP.dp),
        modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
    ) {
        if (part != null) {
            TrainSketch(part, mark.estimated, product, lineColor, ambient, width = if (small) 34.dp else BOARD_STRIP_DP.dp, height = BOARD_STRIP_HEIGHT_DP.dp)
            FittingText(
                boardHintWords(part, mark.estimated).map { boardWordText(it) },
                style = if (small) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ink ?: if (ambient) Color.White else if (small) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                minScale = BOARD_HINT_MIN_SCALE,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        mark.sunLeft?.let { SunSideMark(it, ink = ink, ambient = ambient, height = BOARD_SUN_DP.dp) }
    }
}

/** "Sonne links": the sunny side in words, under the boarding hint (r37wlive). */
@Composable
internal fun SunWords(sunLeft: Boolean, ink: Color) {
    Text(
        stringResource(if (sunLeft) R.string.r37wlive_sun_left else R.string.r37wlive_sun_right),
        style = MaterialTheme.typography.labelSmall,
        color = ink,
        maxLines = 1,
        // The sun car above says it in full.
        modifier = Modifier.clearAndSetSemantics { },
    )
}

/**
 * The way to a ride (r37wlive): to the first stop ("Zum Einstieg") or a change ("Umstieg" with
 * how tight it is). The line and when it leaves, the platform big, a changed one in red with
 * "instead of", where the change comes from, the walk as a button to its map, and where to
 * board with the sunny side. The ring: blue, how far the way is gone by the clock (see
 * approachFraction), to a white dot at its end; at a change in the colour of the rating, how much
 * of the time to change is gone. Fits the screen in every phase, no scrolling.
 */
@Composable
private fun ApproachPage(
    trip: TripSnapshot,
    stage: LiveStage,
    active: Boolean,
    ambient: Boolean,
    platformFrom: String?,
    chip: @Composable (String) -> Unit,
    onMap: (Int) -> Unit,
) {
    val now = rememberNow(if (ambient) 60_000 else 10_000, active)
    val view = walkViewOf(trip, stage.ride)
    val change = stage.phase == LivePhase.Change
    val ofStep = trip.kind == StepKind.Board && trip.planIndex.coerceAtLeast(0) == stage.ride
    val ride = view?.ride ?: if (ofStep) NextRide(trip.line, trip.product, trip.direction, trip.place, trip.platform, if (trip.leave) trip.departure else trip.time, 0, color = trip.color) else null
    val lineColor = ride?.let { Color(lineArgb(it.line, it.product, it.color)) } ?: MaterialTheme.colorScheme.primary
    val rating = view?.rating ?: trip.rating.takeIf { ofStep }
    val before = trip.plan.getOrNull(stage.ride - 1)
    // The ring by the clock: the way to the first stop, or the time to change from the arrival before.
    val ringColor = when {
        ambient -> Color.White
        !change -> Brand.BlueOnDark
        // A rated change in the colour of its level, every level (r42wear2, see levelArgb);
        // green only for a change without a rating.
        rating != null -> ratingColor(rating)
        else -> GREEN
    }
    val fraction = remember(now.value, ride?.time, before?.arrival, view?.walkMinutes) {
        when {
            ride == null -> 0f
            change && before != null -> spanFraction(now.value, before.arrival, ride.time)
            else -> approachFraction(now.value, ride.time, view?.walkMinutes ?: 0)
        }
    }
    val animate = rememberWatchAnimationsOn() && !ambient
    val ring by animateFloatAsState(fraction, if (animate) tween(1_000, easing = LinearEasing) else snap(), label = "approachRing")
    // A changed platform of the ride of this step (r30wear): big in a red chip, "instead of" below.
    val changedFrom = platformFrom?.takeIf { ofStep }
    ScreenScaffold(scrollIndicator = null) { contentPadding ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) { drawPhaseRing(ring, ringColor, head = true, end = !change, ambient = ambient) }
            FitColumn(top = pageTop(contentPadding), bottom = pageBottom(contentPadding), horizontal = 24.dp, edge = RING_PAGE_EDGE, spacing = 2.dp) {
                // r38wlive: a short word ("Zum Gleis ›", "Umstieg ›"), never cut.
                FitLine(PRIORITY_CHIP) { chip(phaseWordText(phaseWordOf(stage.phase, ride?.product))) }
                if (change && rating != null) {
                    // How tight the change is ("5′ · normal") on its own line under the label, never "5…".
                    FitLine(PRIORITY_RATING) {
                        FittingText(
                            changeRatingWordings(rating, view?.spare ?: trip.spare, view?.gap ?: trip.gap),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (ambient) Color.White else ratingColor(rating),
                            minScale = PHASE_LABEL_MIN_SCALE,
                            modifier = Modifier.watchLevelPop(rating.ordinal, ambient),
                        )
                    }
                }
                if (ride != null) {
                    FitLine(PRIORITY_LINE) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LineBadge(ride.line, ride.product, color = ride.color)
                            Spacer(Modifier.width(6.dp))
                            // A new minute cross-fades in (not in ambient mode).
                            WatchSwap(target = stringResource(R.string.departs_at, clock(ride.time), untilText(ride.time, now.value)), ambient = ambient) { departs ->
                                PrimeText(departs, style = MaterialTheme.typography.labelMedium, color = if (ambient) Color.White else Color.Unspecified, maxLines = 1)
                            }
                        }
                    }
                    // r58watch: where it goes ("→ Wittenau"), one line, as on the boarding page.
                    FitLine(PRIORITY_DIRECTION) { TowardsLine(ride.direction, if (ambient) Color.White else MaterialTheme.colorScheme.onSurface) }
                    val platform = platformText(ride.platform, ride.line, ride.product)
                    val changed = changedFrom != null && platform != null && !ambient
                    FitLine {
                        Text(
                            platform ?: ride.stop,
                            // r38wlive: the platform at about 70 % of the display size, still the most prominent line, so the page breathes.
                            style = if (platform != null) platformStyle(MaterialTheme.typography.displaySmall) else MaterialTheme.typography.titleMedium,
                            fontWeight = if (ambient) FontWeight.Normal else FontWeight.ExtraBold,
                            color = if (changed || ambient) Color.White else Color.Unspecified,
                            textAlign = TextAlign.Center,
                            maxLines = if (platform != null) 1 else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = if (changed) {
                                Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(CHANGED_PLATFORM_RED)
                                    .border(2.dp, Color.White, RoundedCornerShape(16.dp))
                                    .padding(horizontal = 12.dp)
                            } else {
                                Modifier
                            },
                        )
                    }
                    if (changedFrom != null && platform != null) {
                        FitLine(PRIORITY_LINE + 1) {
                            Text(
                                stringResource(R.string.r30wear_platform_instead, platformText(changedFrom, ride.line, ride.product) ?: changedFrom),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (ambient) Color.White else Brand.Late,
                                maxLines = 1,
                            )
                        }
                    } else if (change && before != null) {
                        // Where the change comes from: "von Gl. 1 (U8)", the first to go.
                        val from = platformText(before.arrivalPlatform, before.line, before.product)
                        val line = badgeLine(before.line)
                        if (from != null) {
                            FitLine(PRIORITY_FROM) {
                                Text(
                                    if (line != null) stringResource(R.string.r37wlive_from_platform, from, line) else stringResource(R.string.r37wlive_from_platform_plain, from),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (ambient) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else if (platform != null && ride.stop.isNotBlank() && !change) {
                        FitLine(PRIORITY_FROM) {
                            StopNameLine(ride.stop, style = MaterialTheme.typography.labelSmall, color = if (ambient) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                // Before the walk to the first ride: when to set off.
                if (ofStep && trip.leave && !change) {
                    FitLine(PRIORITY_LEAVE) {
                        Text(stringResource(R.string.r30wear_leave_at, clock(trip.time)), style = MaterialTheme.typography.labelSmall, color = if (ambient) Color.White else Brand.BlueOnDark, maxLines = 1)
                    }
                }
                // The walk, a button to its map; wide lines stand high, where the circle is wide.
                view?.let { walk ->
                    FitLine(PRIORITY_WALK, Modifier.padding(top = 2.dp)) { WalkPill(walk, ambient, onMap = { onMap(stage.ride) }) }
                }
                // Where to board this ride and its sunny side, short, low where the circle narrows.
                val mark = boardMarkOf(trip, stage.ride)
                if (mark != null && ride != null) {
                    FitLine(PRIORITY_BOARD_ROW, Modifier.padding(top = 2.dp)) { BoardRow(mark, ride.product, lineColor, ambient) }
                } else if (ofStep && trip.hint != null) {
                    FitLine(PRIORITY_BOARD_HINT) {
                        Text(trip.hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** [display] scaled down for the platform of the way to a ride (r38wlive: "Gl. 1" was too big). */
private fun platformStyle(display: TextStyle): TextStyle = display.copy(
    fontSize = if (display.fontSize.isSpecified) display.fontSize * PLATFORM_SCALE else display.fontSize,
    lineHeight = if (display.lineHeight.isSpecified) display.lineHeight * PLATFORM_SCALE else display.lineHeight,
)

// How big the platform is against the display size it had before r38wlive.
private const val PLATFORM_SCALE = 0.72f

/**
 * The walk from the last ride to the destination (r37wlive): its name, the minutes left big, the
 * arrival, and the walk as a button to its map. The ring: blue, how much of the way is gone by
 * the clock, to a white dot at its end.
 */
@Composable
private fun WalkToEndPage(trip: TripSnapshot, stage: LiveStage, active: Boolean, ambient: Boolean, chip: @Composable (String) -> Unit, onMap: (Int) -> Unit) {
    val now = rememberNow(if (ambient) 60_000 else 10_000, active)
    val view = walkViewOf(trip, stage.ride)
    // From the end of the last ride (the step of now on board, else the plan) to the arrival.
    val from = if (trip.kind == StepKind.GetOff) trip.time else trip.plan.lastOrNull()?.arrival ?: 0L
    val fraction = spanFraction(now.value, from, trip.arrival)
    val animate = rememberWatchAnimationsOn() && !ambient
    val ring by animateFloatAsState(fraction, if (animate) tween(1_000, easing = LinearEasing) else snap(), label = "walkRing")
    val ink = if (ambient) Color.White else MaterialTheme.colorScheme.onSurface
    ScreenScaffold(scrollIndicator = null) { contentPadding ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) { drawPhaseRing(ring, if (ambient) Color.White else Brand.BlueOnDark, head = true, end = true, ambient = ambient) }
            FitColumn(top = pageTop(contentPadding), bottom = pageBottom(contentPadding), horizontal = 24.dp, edge = RING_PAGE_EDGE, spacing = 2.dp) {
                FitLine(PRIORITY_CHIP) { chip(stringResource(R.string.to_destination)) }
                FitLine(PRIORITY_TARGET) {
                    StopNameLine(trip.destination, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = ink)
                }
                val left = trip.arrival - now.value
                FitLine {
                    WatchSwap(target = untilText(trip.arrival, now.value), ambient = ambient, roll = true) { value ->
                        PrimeText(value, style = MaterialTheme.typography.numeralMedium, fontWeight = if (ambient) FontWeight.Normal else FontWeight.ExtraBold, color = ink, maxLines = 1)
                    }
                }
                FitLine(PRIORITY_ARRIVAL) {
                    Text(stringResource(R.string.arrival_at, clock(trip.arrival)), style = MaterialTheme.typography.bodySmall, color = if (ambient) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                view?.let { walk -> FitLine(PRIORITY_WALK, Modifier.padding(top = 2.dp)) { WalkPill(walk, ambient, onMap = { onMap(stage.ride) }) } }
            }
        }
    }
}

/**
 * At the destination (r37wlive): the ring full, "Angekommen", where and when, and "Fertig" at the
 * foot, which ends the trip (it ends by itself a little later, as before). r38wlive: laid out as
 * Wear M3 does a screen with an edge button (ScreenScaffold's edgeButton below a list, the small
 * button), the ring open around it as on the tile and the page indicator faded out (see
 * TripScreen); the big button covered the ring and the dots. No button in ambient.
 */
@Composable
private fun ArrivedPage(trip: TripSnapshot, active: Boolean, ambient: Boolean, chip: @Composable (String) -> Unit, onEnd: () -> Unit) {
    val ink = if (ambient) Color.White else MaterialTheme.colorScheme.onSurface
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (ambient) {
                drawPhaseRing(1f, Color.White, head = false, end = false, ambient = true)
            } else {
                // The ring's centre line lies 6 dp inside the edge: as a ring 12 dp thick at the edge for the tile's rule.
                drawRingAroundButton(GREEN, ringGapHalfDegrees(size.width.toDp().value, ARRIVED_RING_DP))
            }
        }
        ScreenScaffold(
            scrollInfoProvider = rememberTimeStays(listState),
            scrollIndicator = null,
            edgeButton = {
                if (!ambient) {
                    EdgeAction(text = stringResource(R.string.r37wlive_done), onClick = onEnd, icon = R.drawable.ic_check, primary = true, spoken = stringResource(R.string.end_trip), size = EdgeButtonSize.ExtraSmall)
                }
            },
        ) { contentPadding ->
            // No auto-centring above an edge button (Wear M3, as the screen of a trip that is over).
            ScalingLazyColumn(
                state = listState,
                autoCentering = null,
                contentPadding = contentPadding,
                modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus(active, refocus = ambient),
            ) {
                item {
                    // The label as on the other pages: "Angekommen", or "‹ Zurück" for a moment after a step by hand.
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { chip(stringResource(R.string.arrived)) }
                }
                item {
                    Text(
                        trip.destination,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (ambient) FontWeight.Normal else FontWeight.ExtraBold,
                        color = ink,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Text(clock(trip.arrival), style = MaterialTheme.typography.bodySmall, color = if (ambient) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

// The ring of the arrival as the tile's rule for its gap sees it (see ringGapHalfDegrees).
private const val ARRIVED_RING_DP = 12f

/**
 * [ratingWordings] beside the label of a change: the label says "Umstieg" already. r58watch: the
 * minutes of the change say what they are where there is room ("4′ Zeit · Knapp", else
 * "4′ · Knapp"): the walk right below has minutes of its own ("228 m · 4′"), and the two were
 * read as one. They are the time the change has (arrival to departure), not a countdown: the
 * line of the ride counts down ("ab 15:55 · jetzt").
 */
@Composable
internal fun changeRatingWordings(rating: ChangeRating, spare: Int?, gap: Int?): List<String> {
    val wordings = ratingWordings(rating, spare, gap)
    if (gap == GAP_LATE) return wordings
    val short = wordings.drop(1).ifEmpty { wordings }
    val (hours, _) = if (gap != null) hoursAndMinutes(gap.toLong()) else null to null
    if (gap == null || hours != null) return short
    return listOf(stringResource(R.string.r58watch_gap_time, stringResource(ratingWord(rating)), gap)) + short
}

private fun ratingWord(rating: ChangeRating): Int = when (rating) {
    ChangeRating.Comfortable -> R.string.comfort_relaxed
    ChangeRating.Tight -> R.string.comfort_normal
    ChangeRating.Risky -> R.string.comfort_risky
    ChangeRating.VeryRisky -> R.string.comfort_very_risky
}

/**
 * "6′ to change · relaxed" in the words of the comfort levels, as wordings from the fullest to
 * the shortest ("6′ · relaxed", for [FittingText], r31wear): the minutes from the live arrival
 * to the live departure, as the phone shows them; from a phone that sends none, the minutes
 * beyond what the change needs ("+4′ to spare"). The minutes come first, so a narrow screen
 * drops the word and never the number.
 */
@Composable
internal fun ratingWordings(rating: ChangeRating, spare: Int?, gap: Int? = null): List<String> {
    val name = stringResource(ratingWord(rating))
    // rv78: a change that can no longer be made, as the phone's change card says it.
    if (gap == GAP_LATE) return listOf(stringResource(R.string.r78_change_late))
    if (gap != null) {
        // From an hour on in hours and minutes ("1:05 h"), as every duration of the app.
        val (hours, rest) = hoursAndMinutes(gap.toLong())
        return when {
            hours == null -> listOf(stringResource(R.string.r31wear_gap_first, name, gap), stringResource(R.string.r31wear_gap_short, name, gap))
            else -> {
                val span = if (rest == null) stringResource(R.string.in_whole_hours, hours.toInt()) else stringResource(R.string.in_hours, hours.toInt(), rest.toInt())
                listOf(stringResource(R.string.r31wear_gap_span_first, name, span), stringResource(R.string.r31wear_gap_span_short, name, span))
            }
        }
    }
    if (spare == null) return listOf(name)
    val signed = if (spare >= 0) "+$spare" else "−${-spare}"
    return listOf(stringResource(R.string.r31wear_spare_first, name, signed), stringResource(R.string.r31wear_spare_short, name, signed))
}

internal fun ratingColor(rating: ChangeRating): Color = journeyLevelInk(ratingComfort(rating))

/**
 * The way of a change or walk, north up: where it starts (hollow), where it leads (filled, in
 * the colour of the next line), the way on foot (solid when it is the real way; dashed and
 * marked "Luftlinie" while only the straight line is known, the real way fading in once the
 * phone sends it), and the user as a blue dot where the position is fresh and near. Under it
 * the map picture of the phone for the same view (Web Mercator, see [rememberMapImage]; in the
 * style of the setting, dark and dimmed in ambient mode); without the phone the sketch alone.
 */
@Composable
private fun ChangeMapView(
    map: ChangeMap,
    own: Position?,
    lineColor: Color,
    ambient: Boolean,
    modifier: Modifier,
    large: Boolean = false,
    zoom: MapZoomState? = null,
    toEnd: Boolean = false,
    panel: (@Composable BoxScope.() -> Unit)? = null,
) {
    val context = LocalContext.current
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val pad = with(density) { (if (large) 36.dp else 12.dp).toPx() }
    // The full screen map keeps its foot free for the caption (#149): the way is fitted above it.
    val band = if (large) with(density) { (if (Look.expressive) MAP_PANEL else CAPTION_BAND).toPx() } else 0f
    val framing = changeMapFit(map, own?.let { it.latitude to it.longitude }, canvasSize.width, canvasSize.height, pad, band)
    // The crown zoom of the opened map (#144): the framing scaled by the zoom on screen, moved by the pan.
    val fit = framing?.let { zoomedFit(it, zoom?.shown?.toDouble() ?: 1.0, zoom?.panX ?: 0.0, zoom?.panY ?: 0.0) }
    val dark = rememberMapDark(ambient)
    // The picture: that of the framing (stretched while zoomed up to twice), above twice a sharper
    // one of the zoomed view at the notch's scale (rounded, see MapZoom.requestFactor).
    val asked = framing?.let { zoomedFit(it, zoom?.requestFactor ?: 1.0, zoom?.panX ?: 0.0, zoom?.panY ?: 0.0) }
    val view = asked?.let {
        MapImageRequest.ofView(
            it.x,
            it.y,
            it.pixelsPerUnit,
            canvasSize.width,
            canvasSize.height,
            density.density.toDouble().coerceIn(1.0, 3.0),
            dark = dark,
        )
    }
    // Its size, so the pictures of the next changes can be asked for before it shows them (TripMapPrefetch).
    LaunchedEffect(canvasSize, large, band) {
        if (canvasSize.width > 0 && canvasSize.height > 0) {
            WatchStore.saveChangeMapSize(context, large, canvasSize.width, canvasSize.height, pad.roundToInt(), band.roundToInt())
        }
    }
    val mapImage = rememberMapImage(if (large) "change-full" else "change", view)
    val image = mapImage.image
    // rv191: a new picture fades in over the one before (setting "Karte weich einblenden"; not in ambient mode).
    val fade = rememberMapFade(image, mapImage.fresh)
    val onMap = image != null && image.frame.dark == dark
    val lightMap = onMap && !dark
    // r39wui: the full screen map names its data as the other full screen maps (see MapCredit.kt):
    // at the foot above the caption, fading, with the (i) to bring it back; the small one in a card
    // keeps the credit in its corner.
    val credit = rememberMapCredit(pictured = large && onMap && !ambient, zoom = zoom)
    val way = when {
        ambient -> Color.White
        lightMap -> WAY_ON_MAP
        else -> MaterialTheme.colorScheme.primary
    }
    val ink = if (lightMap) MAP_INK else MaterialTheme.colorScheme.onSurface
    // The walk to the destination ends at a still round badge with a flag (#181), as on the phone.
    val flagScale = if (large) FLAG_SCALE_LARGE else FLAG_SCALE_SMALL
    val badgeGlyph = remember(density, flagScale) { watchFlagPath(density.density, flagScale) }
    val flagColor = watchFlagColor(OWN_BLUE, WATCH_BADGE_INK)
    val flagGlyphColor = watchGlyphColor(flagColor)
    val textMeasurer = rememberTextMeasurer()
    val attribution = stringResource(R.string.map_attribution)
    // The real way fades in over the straight line once it is there (not when it was there from the start).
    val routed by animateFloatAsState(if (map.path.isEmpty()) 0f else 1f, animationSpec = tween(WAY_FADE_MILLIS), label = "way")
    val straightLabel = stringResource(R.string.walk_straight_line)
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize().onSizeChanged { canvasSize = it }) {
            val at = fit ?: return@Canvas
            if (onMap && image != null) {
                fade.previous?.takeIf { it.frame.dark == dark }?.let { drawMapImage(it, at.x, at.y, at.pixelsPerUnit) }
                drawMapImage(image, at.x, at.y, at.pixelsPerUnit, alpha = if (ambient) AMBIENT_MAP_ALPHA else fade.alpha)
            }
            val from = map.fromLatitude to map.fromLongitude
            val to = map.toLatitude to map.toLongitude
            fun project(point: Pair<Double, Double>) = Offset(
                (size.width / 2 + (WebMercator.x(point.second) - at.x) * at.pixelsPerUnit).toFloat(),
                (size.height / 2 + (WebMercator.y(point.first) - at.y) * at.pixelsPerUnit).toFloat(),
            )
            fun lineOf(points: List<Pair<Double, Double>>) = Path().apply {
                points.forEachIndexed { index, point ->
                    val p = project(point)
                    if (index == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                }
            }
            val width = (if (large) 4.dp else 3.dp).toPx()
            // The way on map: a casing, so it stands out from the streets (white on the light map, black on the dark).
            val casing = if (lightMap) Color.White else Color.Black.copy(alpha = 0.6f)
            fun drawWay(line: Path, alpha: Float, dashed: Boolean) {
                if (alpha <= 0.01f) return
                if (onMap && !ambient) {
                    drawPath(line, color = casing, alpha = alpha, style = Stroke(width = width + 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                drawPath(
                    line,
                    color = way,
                    alpha = alpha,
                    style = Stroke(
                        width = width,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())) else null,
                    ),
                )
            }
            val straightAlpha = 1f - routed
            drawWay(lineOf(listOf(from, to)), straightAlpha, dashed = true)
            if (map.path.isNotEmpty()) drawWay(lineOf(map.path), routed, dashed = false)
            // While only the straight line is known: say so, small, beside its middle.
            val a = project(from)
            val b = project(to)
            val length = (b - a).getDistance()
            if (straightAlpha > 0.01f && length > STRAIGHT_LABEL_MIN.toPx()) {
                val label = textMeasurer.measure(
                    straightLabel,
                    TextStyle(color = if (lightMap) MAP_INK else Color.White, fontSize = if (large) 10.sp else 8.sp),
                )
                val middle = Offset((a.x + b.x) / 2, (a.y + b.y) / 2)
                // Off the line to the side away from it, so the label does not hide the dashes.
                val normal = Offset(-(b.y - a.y) / length, (b.x - a.x) / length).let { if (it.y > 0) -it else it }
                val gap = label.size.height * 0.75f + 2.dp.toPx()
                val topLeft = Offset(
                    (middle.x + normal.x * gap - label.size.width / 2f).coerceIn(2f, (size.width - label.size.width - 2f).coerceAtLeast(2f)),
                    (middle.y + normal.y * gap - label.size.height / 2f).coerceIn(2f, (size.height - label.size.height - 2f).coerceAtLeast(2f)),
                )
                drawRoundRect(
                    color = if (lightMap) Color.White.copy(alpha = 0.7f) else Color.Black.copy(alpha = 0.55f),
                    topLeft = Offset(topLeft.x - 2.dp.toPx(), topLeft.y),
                    size = Size(label.size.width + 4.dp.toPx(), label.size.height.toFloat()),
                    cornerRadius = CornerRadius(label.size.height / 2f),
                    alpha = straightAlpha,
                )
                drawText(label, topLeft = topLeft, alpha = straightAlpha)
            }
            val dot = (if (large) 7.dp else 5.dp).toPx()
            if (lightMap && !ambient) drawCircle(Color.White, radius = dot + 1.dp.toPx(), center = a)
            drawCircle(ink, radius = dot, center = a, style = Stroke(width = 2.dp.toPx()))
            if (toEnd) {
                // Dark ink on every map; on a dark one a thin light line outside it (#181c).
                drawWatchDestinationFlag(b, badgeGlyph, flagColor, WATCH_BADGE_INK, flagGlyphColor, flagScale, ambient, halo = watchBadgeHalo(!lightMap))
            } else {
                drawCircle(if (ambient) Color.White else lineColor, radius = dot + 1.dp.toPx(), center = b)
                drawCircle(Color.White, radius = dot + 1.dp.toPx(), center = b, style = Stroke(width = 1.5.dp.toPx()))
            }
            at.user?.let {
                val p = project(it)
                drawCircle(Color.White, radius = dot + 1.dp.toPx(), center = p)
                drawCircle(if (ambient) Color.Black else OWN_BLUE, radius = dot - 0.5.dp.toPx(), center = p)
            }
            // r41wear: no north arrow any more; the map is always north up, so it said nothing.
            if (onMap && !large) {
                // In the small map the upper left corner, on a ground of its own (#149).
                drawMapAttribution(textMeasurer.measureAttribution(attribution, dark = dark), dark = dark, corner = true)
            }
        }
        // While the phone has sent no picture, or only a blurry stand-in (a kept picture of
        // another zoom, the quick one): how the sharp one is coming along (#149).
        if ((image == null || !mapImage.sharp) && !ambient) {
            MapImageStatusLine(
                // A stand-in that came with the status "ready" (the quick picture): still loading.
                if (mapImage.status == MapImageStatus.Ready) MapImageStatus.Waiting else mapImage.status,
                modifier = if (large) {
                    Modifier.align(Alignment.TopCenter).padding(top = TOP_CLEARANCE + 4.dp)
                } else {
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
                },
                onRetry = mapImage.retry,
            )
        }
        // Over the panel at the foot (the expressive look), so the credit is never covered.
        panel?.invoke(this)
        if (large) MapCreditEdge(credit, visible = onMap && !ambient)
    }
}

/** [fit] zoomed by [factor] around its middle moved by ([panX], [panY]) pixels of the framing. */
private fun zoomedFit(fit: ChangeMapFit, factor: Double, panX: Double, panY: Double): ChangeMapFit {
    if (factor <= 1.0 && panX == 0.0 && panY == 0.0) return fit
    return ChangeMapFit(fit.x + panX / fit.pixelsPerUnit, fit.y + panY / fit.pixelsPerUnit, fit.pixelsPerUnit * factor, fit.user)
}

/**
 * The map of the way on foot before ride [index] of [plan] (the number of rides: the way to
 * [destination], [mapEnd]) over the whole screen, as the live trip opens it (r43wwalk, the
 * walk chips of the connection detail before the start); a tap (or back) closes it. Nothing
 * where no way is known.
 */
@Composable
internal fun PlanWalkMap(plan: List<PlanRide>, index: Int, walkEnd: Int, mapEnd: ChangeMap?, destination: String, onClose: () -> Unit) {
    val ride = plan.getOrNull(index)
    val view = if (ride == null) {
        TransferView(null, walkEnd, null, null, null, mapEnd, destination, ofThisStep = false, atChange = false)
    } else {
        val minutes = if (index > 0) ride.changeWalk ?: ride.walkBefore else ride.walkBefore
        val next = NextRide(
            ride.line, ride.product, ride.direction, ride.from, ride.departurePlatform, ride.departure, minutes,
            rating = ride.rating, spare = ride.spare, gap = ride.gap, map = ride.mapBefore, color = ride.color, cycling = ride.bikeBefore,
        )
        TransferView(next, minutes, ride.rating.takeIf { index > 0 }, ride.spare, ride.gap, ride.mapBefore, ride.from, ofThisStep = false, atChange = index > 0, cycling = ride.bikeBefore)
    }
    if (view.map == null) return
    val own by rememberOwnPosition(true)
    BackHandler(onBack = onClose)
    FullMap(
        view = view,
        own = own,
        lineColor = view.ride?.let { Color(lineArgb(it.line, it.product, it.color)) } ?: MaterialTheme.colorScheme.primary,
        ambient = false,
        onClose = onClose,
    )
}

/** The map of a change over the whole screen, with the distance; a tap (or back) closes it. */
@Composable
private fun FullMap(view: TransferView, own: Position?, lineColor: Color, ambient: Boolean, onClose: () -> Unit) {
    val map = view.map ?: return
    // rv142: "Karte heller anzeigen" while the map is in front and not in always-on.
    MapBrightnessEffect(ambient)
    val east = (map.toLongitude - map.fromLongitude) * METRES_PER_DEGREE * cos(Math.toRadians((map.fromLatitude + map.toLatitude) / 2))
    val north = (map.toLatitude - map.fromLatitude) * METRES_PER_DEGREE
    // The length of the way drawn and its minutes, both from the phone where it sent them;
    // else the straight line with the minutes of the step.
    val distance = map.meters ?: sqrt(east * east + north * north).roundToInt()
    val minutes = map.minutes ?: view.walkMinutes
    // The crown zooms in (up to 4x) and back out to the framing, a drag pans while zoomed (#144);
    // another change starts at the framing again. Keyed by the change, not by the ends of its way:
    // the real way the phone sends once it is known (r43wway, through the station from platform to
    // platform) replaces the straight line in place, without the zoom jumping back.
    val zoom = rememberMapZoomState(listOf(view.toName, view.ride?.line, view.ride?.product, view.atChange))
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .mapCrownZoom(zoom, active = !ambient, refocus = ambient, onTap = onClose),
        contentAlignment = Alignment.BottomCenter,
    ) {
        ChangeMapView(map, own, lineColor, ambient, modifier = Modifier.fillMaxSize(), large = true, zoom = zoom, toEnd = view.ride == null, panel = if (!Look.expressive) null else ({
            // The ride to catch, its platform and the walk on a panel in the tone of the line.
            val tones = view.ride?.let { rememberLineTones(it.line, it.product, it.color) } ?: rememberAccentTones()
            MapPanel(tones, ambient) {
                val walk = if (minutes > 0) stringResource(if (view.cycling) R.string.cycle_distance else R.string.walk_distance, distance, minutes) else stringResource(R.string.distance_m, distance)
                WalkMapFacts(view.ride, view.toName, walk, view.cycling, view.rating, tones, ambient)
            }
        }))
        if (Look.expressive) return@Box
        // The caption on a scrim of its own: the station signs drawn into the picture never run through it (#149).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(CAPTION_BAND + MAP_CREDIT_CLEAR)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = CAPTION_SCRIM_ALPHA), Color.Black.copy(alpha = CAPTION_SCRIM_ALPHA)))),
        )
        // rv142: above the credit of the map data at the bottom edge (MapCreditEdge).
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = MAP_CREDIT_CLEAR)) {
            StopNameLine(
                view.ride?.let { platformText(it.platform, it.line, it.product) } ?: view.toName,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 40.dp),
            )
            PrimeText(
                if (minutes > 0) {
                    stringResource(if (view.cycling) R.string.cycle_distance else R.string.walk_distance, distance, minutes)
                } else {
                    stringResource(R.string.distance_m, distance)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The whole connection as a list: every ride with its line, from and to, times and
 * platforms, where to board it and its sunny side (r37wlive); between them the walks and
 * changes with their minutes and rating, a tap on a walk opens its map ([onMap]); the step of
 * now marked. "Plan B" at the end of the list ([onPlanB], where [planB] has choices) and "End
 * trip" as the edge button at the very foot (r38wlive; "Missed it" was the edge button).
 */
@Composable
private fun OverviewPage(
    trip: TripSnapshot,
    active: Boolean,
    ambient: Boolean,
    planB: Boolean,
    onInteract: () -> Unit,
    onPlanB: () -> Unit,
    onEnd: () -> Unit,
    onMap: (Int) -> Unit,
    planBWays: PlanBWays? = null,
    planBFold: PlanBFold? = null,
    onPlanBToggle: () -> Unit = {},
    onPlanBWay: (PlanBWay) -> Unit = {},
) {
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val now = rememberNow(if (ambient) 60_000 else 30_000, active)
    // Scrolling the list counts as looking at it: the page is held (not the page's own scroll to "You are here").
    val ownScroll = remember { booleanArrayOf(false) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { if (it && !ownScroll[0]) onInteract() }
    }
    val plan = trip.plan
    val timeline = remember(plan, trip.planWalkEnd, trip.arrival, trip.destination) {
        overviewTimeline(plan, trip.planWalkEnd, trip.arrival, trip.destination)
    }
    // The item in the middle of the list, read by the pill only (no per-frame work).
    val centreState = remember(listState) { derivedStateOf { listState.centerItemIndex } }
    val centre by centreState
    // The option of the time travel; the page follows a change at once (#254).
    val timeTravel by WatchStore.crownTimeTravel.collectAsState()
    val current = when {
        trip.planIndex >= 0 -> trip.planIndex
        trip.kind == StepKind.WalkToEnd || trip.kind == StepKind.Arrived -> plan.size
        else -> plan.indexOfFirst { it.arrival > now.value }.takeIf { it >= 0 } ?: plan.size
    }
    val arrived = trip.kind == StepKind.Arrived
    val cancelledAhead = plan.withIndex().firstOrNull { it.value.cancelled && it.index >= current }?.value.takeIf { !arrived }
    // Whether the banner of a cancelled ride has opened already (see WatchUnfold).
    val cancelledSeen = remember { booleanArrayOf(false) }
    if (cancelledAhead == null) cancelledSeen[0] = false
    // Pulling the list at its top asks the phone for the trip again (r32wear, see pullRefresh).
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phoneAsked by remember { mutableStateOf(false) }
    val pull = rememberPullRefresh(refreshing = phoneAsked)
    val refresh: () -> Unit = {
        phoneAsked = true
        scope.launch {
            try {
                WatchStore.refresh(context)
            } finally {
                phoneAsked = false
            }
        }
    }
    // Items before the time line beside its header: the time travel counts past them.
    val leadItems = (if (arrived) 1 else 0) + (if (cancelledAhead != null) 1 else 0)
    // Opening the page (swiped to, or chosen for the phase) centres "You are here" (r31wear), once
    // each time; never while the list moves under a finger or the crown. The pill of the time
    // travel then names that row, as for any row in the middle.
    val hereItem = overviewItemOf(hereRow(timeline, current, trip.kind == StepKind.Board, plan.size), leadItems)
    val animate = rememberWatchAnimationsOn()
    LaunchedEffect(active) {
        if (!active || arrived || ambient || plan.isEmpty() || hereItem < 0 || listState.isScrollInProgress) return@LaunchedEffect
        // Once the list is laid out with that item.
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > hereItem }
        if (listState.isScrollInProgress) return@LaunchedEffect
        ownScroll[0] = true
        try {
            if (animate) listState.animateScrollToItem(hereItem) else listState.scrollToItem(hereItem)
            // One frame more, so the end of this scroll is not taken for the user's.
            withFrameNanos { }
        } finally {
            ownScroll[0] = false
            // A finger or the crown that took over the scroll holds the page as before.
            if (listState.isScrollInProgress) onInteract()
        }
    }
    // No scroll state for the scaffold: the time stays at the top (see TIME_TEXT_NOTE).
    // r38wlive: "Fahrt beenden" as the EdgeButton at the very foot (the owner), "Plan B" right above it
    // at the end of the list; the scroll info moves only the button, not the time.
    val edgeInfo = remember(listState) { edgeScrollInfo(listState) }
    ScreenScaffold(
        scrollInfoProvider = edgeInfo,
        edgeButton = {
            EdgeAction(text = stringResource(R.string.r31wear_edge_end_trip), onClick = onEnd, icon = R.drawable.ic_close, spoken = stringResource(R.string.end_trip))
        },
        scrollIndicator = {
            if (listState.canScrollForward || listState.canScrollBackward) ScrollIndicator(listState, Modifier.align(Alignment.CenterEnd))
        },
    ) { contentPadding ->
        Box(Modifier.fillMaxSize()) {
            // r37wear: no auto-centring above an edge button (Wear M3): the last item ends right above it, no gap.
            ScalingLazyColumn(
                state = listState,
                autoCentering = null,
                contentPadding = contentPadding,
                scalingParams = railScalingParams(),
                modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding())
                    .pullRefresh(listState, pull, enabled = active && !ambient, onRefresh = refresh).crownFocus(active, refocus = ambient),
            ) {
                item { ListHeader { Text(stringResource(R.string.overview)) } }
                // Arrived (r30wear): said big at the top, with the destination and the time.
                if (arrived) {
                    item {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.arrived), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                            Text(
                                trip.destination + " · " + clock(trip.arrival),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                // A ride ahead that is cancelled (r30wear): said on top, "Plan B" becomes the main action.
                if (cancelledAhead != null) {
                    item(key = "cancelled-ahead") {
                        // It opens softly when the news comes (r32wear), once: scrolled back into view it is simply there.
                        WatchUnfold(visible = true, startsShown = cancelledSeen[0], ambient = ambient) {
                            DisruptionBanner(stringResource(R.string.r30wear_ride_cancelled, cancelledAhead.line ?: ""), ambient)
                        }
                        SideEffect { cancelledSeen[0] = true }
                    }
                }
                if (plan.isEmpty()) {
                    // An older phone app sends no plan: the step and the next ride.
                    item { Text(stepText(trip), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center) }
                    item { Note(untilText(trip.time, now.value)) }
                    trip.next?.let { next ->
                        item {
                            Note(
                                stringResource(R.string.then_label) + ": " + (next.line ?: "") + " · " + next.stop + " · " +
                                    stringResource(R.string.departs_at, clock(next.time), untilText(next.time, now.value)),
                            )
                        }
                    }
                    item { ProgressBar(trip.progress, modifier = Modifier.fillMaxWidth()) }
                } else {
                    // The rows in the order of the time line, so the pill of the time travel names the row
                    // in the middle; drawn as the time line of the connection detail (r30wear, see Timeline.kt).
                    timelineItems(
                        rows = timeline,
                        plan = plan,
                        walkEnd = trip.planWalkEnd,
                        bikeEnd = trip.planBikeEnd,
                        destination = trip.destination,
                        arrival = trip.arrival,
                        current = current,
                        atConnector = trip.kind == StepKind.Board,
                        ambient = ambient,
                        // r37wlive: where to board each ride with its sunny side, and the walks as buttons to their maps.
                        rideExtra = { index ->
                            val mark = boardMarkOf(trip, index)
                            val ride = plan[index]
                            if (mark == null) null else (@Composable { BoardRow(mark, ride.product, Color(lineArgb(ride.line, ride.product, ride.color)), ambient, small = true) })
                        },
                        walkClick = { index -> if (ambient || walkViewOf(trip, index)?.map == null) null else ({ onMap(index) }) },
                        // r43wwalk: the walk of each change as its chip, as the action page knows it (the live state where it is that change).
                        changeWalk = { index -> walkViewOf(trip, index)?.let { changeWalkChip(it.walkMinutes, it.map, it.cycling) } },
                        // rv144watchplanb: the phone's Plan B under the next change (only there), folded by default.
                        changeActions = if (planBWays != null && planBFold != null) {
                            { _ -> PlanBWaysRow(planBWays, planBFold, active = active && !ambient, onToggle = onPlanBToggle, onWay = onPlanBWay) }
                        } else {
                            null
                        },
                        changeActionAt = { index -> planBWays?.ride == index },
                    )
                }
                item {
                    Text(
                        stringResource(R.string.arrival_at, clock(trip.arrival)) + " · " + trip.destination,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        // The short name the phone sends (#146); a long one ends in an ellipsis on the second line.
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (current >= plan.size && plan.isNotEmpty()) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                // Plan B (r38wlive): what to do when the plan breaks, as on the phone; the main action where a ride ahead is cancelled.
                if (planB && !arrived) {
                    item { WatchAction(stringResource(R.string.r38wlive_plan_b), onClick = onPlanB, icon = R.drawable.ic_replan, primary = cancelledAhead != null, modifier = Modifier.testTag(WatchUiTags.TRIP_PLAN_B)) }
                }
            }
            // Time travel: the list is the time line; the crown keeps scrolling it, and the pill
            // tells where the row in the middle is in time. Not before scrolling, nor without a
            // plan, and only with the option (off by default, #254: the crown then just scrolls).
            if (timeTravelShown(timeTravel, plan.isNotEmpty(), ambient)) {
                TimeTravelPill(
                    rowOf = { timelineAt(timeline, centre - leadItems) },
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = TIME_TRAVEL_TOP),
                )
            }
            PullRefreshIndicator(pull, ambient)
        }
    }
}

/**
 * Plan B over the pages of the trip (r38wlive): the choices of the phone's Plan B menu that
 * apply now ([items], see watchPlanBItems; "U-Bahn verpasst" with the [noun] of the ride), each
 * a new search from here to the destination ([onPick], as "Verpasst" was); while it runs
 * "Lädt…", and where the destination is not found the note to search by route.
 */
@Composable
private fun PlanBMenu(items: List<WatchPlanB>, noun: RideNoun, replanning: Boolean, failed: Boolean, onPick: (WatchPlanB) -> Unit) {
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 1)
    val nounText = stringResource(
        when (noun) {
            RideNoun.Bus -> R.string.r38wlive_noun_bus
            RideNoun.Tram -> R.string.r38wlive_noun_tram
            RideNoun.UBahn -> R.string.r38wlive_noun_ubahn
            RideNoun.SBahn -> R.string.r38wlive_noun_sbahn
            RideNoun.Train -> R.string.r38wlive_noun_train
            RideNoun.Ferry -> R.string.r38wlive_noun_ferry
        },
    )
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }) { contentPadding ->
            ScalingLazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus()) {
                item { ListHeader { Text(stringResource(R.string.r38wlive_plan_b)) } }
                items.forEach { choice ->
                    item {
                        WatchAction(
                            text = when (choice) {
                                WatchPlanB.MissedRide -> stringResource(R.string.r38wlive_missed, nounText)
                                WatchPlanB.MissedChange -> stringResource(R.string.r38wlive_missed_change)
                                WatchPlanB.Late -> stringResource(R.string.r38wlive_late, nounText)
                                WatchPlanB.WrongRide -> stringResource(R.string.r38wlive_wrong)
                            },
                            onClick = { onPick(choice) },
                            icon = R.drawable.ic_replan,
                        )
                    }
                }
                item {
                    Note(
                        stringResource(
                            when {
                                replanning -> R.string.loading
                                failed -> R.string.missed_it_failed
                                else -> R.string.r38wlive_plan_b_note
                            },
                        ),
                    )
                }
            }
        }
    }
}

/**
 * The pill of the time travel on the overview: the time and place of the row [rowOf] gives
 * (read here, so scrolling recomposes only the pill) and the buffer of the next change from
 * there. Fades in once the list is scrolled off its header, out again at the top.
 */
@Composable
private fun TimeTravelPill(rowOf: () -> TimelineRow?, modifier: Modifier = Modifier) {
    val row = rowOf()
    // The last row stays while the pill fades out.
    val shownRow = remember { arrayOfNulls<TimelineRow>(1) }
    if (row != null) shownRow[0] = row
    val animate = rememberWatchAnimationsOn()
    val visible by animateFloatAsState(
        targetValue = if (row != null) 1f else 0f,
        animationSpec = if (animate) tween(TIME_TRAVEL_FADE_MILLIS) else snap(),
        label = "timeTravel",
    )
    val shown = shownRow[0] ?: return
    if (visible == 0f) return
    val buffer = shown.buffer?.let { minutes ->
        if (minutes >= 0) stringResource(R.string.r6ideas_tt_buffer, minutes) else stringResource(R.string.r6ideas_tt_short, -minutes)
    }
    val second = listOfNotNull(shown.line, buffer).joinToString(" · ")
    Column(
        modifier = modifier
            .alpha(visible)
            .fillMaxWidth(TIME_TRAVEL_WIDTH)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // r37wear: the short name of the place where the full one does not fit.
        FittingText(
            stopNameWordings(shown.place).map { stringResource(R.string.r6ideas_tt_at, clock(shown.time), it) },
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            minScale = STOP_LINE_MIN_SCALE,
        )
        if (second.isNotEmpty()) {
            PrimeText(
                second,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// A swipe of the user holds the page this long before the watch turns to the fitting one again.
private const val HOLD_MILLIS = 60_000L

// r37wlive: how often the phase of the action page is checked against the clock (boarding
// from 3 minutes before the departure, see autoStageOf); the pages tick on their own.
private const val PHASE_CLOCK_MILLIS = 5_000L

// The tap area of the phase button (and of "‹ Zurück") beyond its pill, and the outlines in ambient.
internal val CHIP_TAP_PAD = 8.dp
internal val AMBIENT_OUTLINE = Color(0xFF666666)

// The ring before departure shows the last minutes up to this many; before that it is full.
internal const val RING_WINDOW_MILLIS = 10 * 60_000L

// From this far ahead, a clock time instead of minutes.

// The dots on the line of stops on board, and the cars of the boarding sketch.
private const val MAX_DOTS = 5

// The ring of the ride page: its width and its distance from the edge of a round screen.
private val RIDE_RING_STROKE = 6.dp
private val RIDE_RING_EDGE = 3.dp

// The user's position on the change map: asked for this often, shown while this fresh (how near: see changeMapFit).
private const val OWN_POSITION_MILLIS = 15_000L
private const val OWN_FRESH_MILLIS = 2 * 60_000L
private const val PHONE_ASK_MILLIS = 60_000L

// The real way on foot fades in over the straight line this fast; "Luftlinie" only beside a line this long.
private const val WAY_FADE_MILLIS = 600
private val STRAIGHT_LABEL_MIN = 36.dp
private const val METRES_PER_DEGREE = 111_320.0

// Below this a way on foot is not worth a line (the two ends of one platform's stop positions).
private const val MIN_WALK_METRES = 40

// The room the time of the watch takes at the top, and the page indicator at the foot.
private val TOP_CLEARANCE = 34.dp
internal val BOTTOM_CLEARANCE = 22.dp

internal val GREEN = Color(0xFF4CAF50)
internal val AMBER = Color(0xFFFFB300)

// The most line colours in the confetti of the arrival (with lime, blue and white).
private const val CONFETTI_LINES = 4

// The red of a changed platform (as the chip of the departure board, Redesign.kt).
internal val CHANGED_PLATFORM_RED = Color(0xFFD7352D)

// The time travel pill on the overview: below the time of the watch, this wide, fading this fast.
private val TIME_TRAVEL_TOP = 30.dp
private const val TIME_TRAVEL_WIDTH = 0.62f
private const val TIME_TRAVEL_FADE_MILLIS = 180

// The colours the arrival confetti always has besides the line: the lime and blue of Next Stop.
private val CONFETTI_LIME = Color(0xFFC8F16B)
private val CONFETTI_BLUE = Color(0xFF3D6AF2)
private val OWN_BLUE = Color(0xFF4FC3F7)

// On the light map of the phone: the way in a deep blue, arrow and start in dark grey; in
// ambient mode the dark map only faintly, so the screen stays mostly black.
private val WAY_ON_MAP = Color(0xFF1565C0)
private val MAP_INK = Color(0xFF37474F)
private const val AMBIENT_MAP_ALPHA = 0.35f

// The share of the page column's width for an action at its foot, low on the round screen (#145).
private const val FOOT_ACTION_WIDTH = 0.85f

// The foot of the full screen change map kept for its caption (platform, distance), and its scrim (#149).
private val CAPTION_BAND = 52.dp
private const val CAPTION_SCRIM_ALPHA = 0.78f

// The green of live times ("Live · vor 25 s").
private val LIVE_GREEN = Color(0xFF81C784)

/**
 * The sunny side as a small picture (#269): a rail car seen from above, heading up, the sun
 * beside it shining onto its [left] or right side, and a soft shadow on the other side.
 */
@Composable
private fun SunWagonMark(left: Boolean, height: Dp, ink: Color, modifier: Modifier = Modifier, ambient: Boolean = false) {
    Canvas(modifier = modifier.size(width = height * 22f / 16f, height = height)) {
        val u = this.size.height / 16f
        val sun = if (ambient) Color.White else Color(0xFFF2A900)
        // Drawn for the left side; the right side is its mirror image.
        withTransform({ if (!left) scale(-1f, 1f, pivot = center) }) {
            // r37wlive: the sun as a ring in ambient, nothing filled.
            if (ambient) {
                drawCircle(sun, radius = 2.1f * u, center = Offset(4f * u, 8f * u), style = Stroke(width = 1f * u))
            } else {
                drawCircle(sun, radius = 2.4f * u, center = Offset(4f * u, 8f * u))
            }
            drawLine(sun, Offset(8.5f * u, 3.5f * u), Offset(6f * u, 5f * u), strokeWidth = 1.2f * u, cap = StrokeCap.Round)
            drawLine(sun, Offset(8.5f * u, 12.5f * u), Offset(6f * u, 11f * u), strokeWidth = 1.2f * u, cap = StrokeCap.Round)
            drawRoundRect(
                ink,
                topLeft = Offset(9f * u, 1.5f * u),
                size = Size(8f * u, 13f * u),
                cornerRadius = CornerRadius(3f * u),
                style = Stroke(width = 1.2f * u),
            )
            val shade = Path().apply {
                moveTo(17.6f * u, 3.5f * u)
                lineTo(20.6f * u, 4.5f * u)
                lineTo(20.6f * u, 12.5f * u)
                lineTo(17.6f * u, 13.5f * u)
                close()
            }
            if (!ambient) drawPath(shade, ink.copy(alpha = 0.18f))
        }
    }
}
