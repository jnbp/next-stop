package io.github.jnbp.nextstop.ui.companion

import io.github.jnbp.nextstop.ui.delayedTimeText
import io.github.jnbp.nextstop.data.alightingTime
import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.minutesBetween
import io.github.jnbp.nextstop.ui.MapFold
import io.github.jnbp.nextstop.data.wayRowsShown
import io.github.jnbp.nextstop.data.wayRowsMore
import io.github.jnbp.nextstop.data.wayChain
import io.github.jnbp.nextstop.data.WayChainStep
import io.github.jnbp.nextstop.data.Leg
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.RoutingSource
import io.github.jnbp.nextstop.data.TransitousSource
import io.github.jnbp.nextstop.data.WayCompare
import io.github.jnbp.nextstop.data.otherWays
import io.github.jnbp.nextstop.data.ownServerUrl
import io.github.jnbp.nextstop.data.spliceJourney
import io.github.jnbp.nextstop.data.wayKey
import io.github.jnbp.nextstop.ui.CheckMark
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.role
import io.github.jnbp.nextstop.data.WaysChipTap
import io.github.jnbp.nextstop.data.WaysSearch
import io.github.jnbp.nextstop.data.waysChipOn
import io.github.jnbp.nextstop.data.waysChipTap
import io.github.jnbp.nextstop.ui.Glyph
import io.github.jnbp.nextstop.ui.GlyphIcon
import io.github.jnbp.nextstop.ui.JourneyPreviewDialog
import io.github.jnbp.nextstop.ui.LoadingRow
import io.github.jnbp.nextstop.ui.TripChange
import io.github.jnbp.nextstop.ui.TripState
import io.github.jnbp.nextstop.ui.badgeLine
import io.github.jnbp.nextstop.ui.rideBadge
import io.github.jnbp.nextstop.ui.choiceDeltaLabel
import io.github.jnbp.nextstop.ui.clock
import io.github.jnbp.nextstop.ui.lineColor
import io.github.jnbp.nextstop.ui.lineInk
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.OffsetDateTime
import io.github.jnbp.nextstop.data.waysNextSearchAt
import io.github.jnbp.nextstop.data.waysRealtimeStamp
import io.github.jnbp.nextstop.data.waysRefreshRuns
import io.github.jnbp.nextstop.ui.AppVisibility
import io.github.jnbp.nextstop.ui.LocalPageInFront
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.delay
import io.github.jnbp.nextstop.data.foldedFrom
import io.github.jnbp.nextstop.data.rowsWithLeaving
import io.github.jnbp.nextstop.ui.Motion
import io.github.jnbp.nextstop.ui.glideToPlace
import io.github.jnbp.nextstop.ui.rememberAnimationsOn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * #164: "Andere Wege" at a change (since #243 a chip beside "Anschluss", see ChangeChips.kt; the
 * detail page too): a search, only on a tap, from
 * the change stop (from the arrival and a short change on) to the destination, for completely
 * different ways (direct trains, other lines). Each is shown against the rest of the plan with
 * "Vorschau" (the detail of the whole journey with it) and "Übernehmen" (it replaces the plan
 * from this change on). Kept per change, so it is searched once.
 */

/** The searches of other ways, by journey and change; snapshot state, read by the timeline. */
internal object OtherWaysSearch {
    sealed interface State {
        data object Loading : State
        data class Done(val ways: List<Pair<Journey, WayCompare>>) : State
        data object Failed : State
    }

    private val states = mutableStateMapOf<String, State>()

    // 2A: a search again under way while the last result still shows, when the last search began
    // and when its result came in (elapsed millis), and which run may still write its result.
    private val refreshing = mutableStateMapOf<String, Boolean>()
    private val started = mutableStateMapOf<String, Long>()
    private val found = mutableStateMapOf<String, Long>()
    private val runs = HashMap<String, Any>()
    // rv90: the coroutine of the last search per change, so Plan B of the detail can end it when it leaves.
    private val jobs = HashMap<String, kotlinx.coroutines.Job>()

    // What was found and folded away by its link (#193); open again on the next tap or search.
    private val folded = mutableStateMapOf<String, Boolean>()

    // r65: the own GPS arrival a search at a change starts from ("Anschluss neu berechnen"), instead of the shown one.
    private val after = HashMap<String, java.time.OffsetDateTime>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private fun key(journey: Journey, keepLegs: Int) = "${journey.id}|$keepLegs"

    /** What the search at the change keeping [keepLegs] legs of [journey] found so far; null before any. */
    fun state(journey: Journey, keepLegs: Int): State? = states[key(journey, keepLegs)]

    /** Whether what was found at the change keeping [keepLegs] legs of [journey] shows (#193). */
    fun isOpen(journey: Journey, keepLegs: Int): Boolean = folded[key(journey, keepLegs)] != true

    /** Folds ([open] false) or unfolds what was found at the change keeping [keepLegs] legs of [journey] (#193). */
    fun setOpen(journey: Journey, keepLegs: Int, open: Boolean) {
        if (open) folded.remove(key(journey, keepLegs)) else folded[key(journey, keepLegs)] = true
    }

    /** Whether a search runs at the change keeping [keepLegs] legs of [journey], the first or one again (2A). */
    fun searching(journey: Journey, keepLegs: Int): Boolean =
        states[key(journey, keepLegs)] is State.Loading || refreshing[key(journey, keepLegs)] == true

    /** When the last search at the change began (elapsed millis); null before any. */
    fun startedAt(journey: Journey, keepLegs: Int): Long? = started[key(journey, keepLegs)]

    /** When the result shown at the change came in (elapsed millis); null before any. */
    fun foundAt(journey: Journey, keepLegs: Int): Long? = found[key(journey, keepLegs)]

    /** Searches other ways from [change] of [journey], unless that is done or under way. */
    fun search(context: Context, journey: Journey, change: TripChange) {
        val key = key(journey, change.keepLegs)
        folded.remove(key)
        val now = states[key]
        if (now is State.Loading || now is State.Done) return
        start(context, journey, change, again = false)
    }

    /**
     * r65, "Anschluss neu berechnen (ab ca. 17:06 laut GPS)": searches the ways from [change] of
     * [journey] anew from the own arrival [from] there (by GPS) rather than the shown one, the
     * last result showing until the new one is in. Never two at once; this and later searches
     * at the change start from [from] until it is forgotten.
     */
    fun searchFrom(context: Context, journey: Journey, change: TripChange, from: java.time.OffsetDateTime) {
        val key = key(journey, change.keepLegs)
        folded.remove(key)
        if (after[key] == from && (states[key] is State.Done || states[key] is State.Loading)) return
        after[key] = from
        if (states[key] is State.Loading || refreshing[key] == true) return
        start(context, journey, change, again = states[key] is State.Done)
    }

    /**
     * Searches again at [change] of [journey] (2A: by itself or by the refresh button), the last
     * result showing until the new one is in; a failed search again keeps it. Never two at once.
     */
    fun refresh(context: Context, journey: Journey, change: TripChange) {
        val key = key(journey, change.keepLegs)
        if (states[key] is State.Loading || refreshing[key] == true) return
        if (states[key] !is State.Done) {
            search(context, journey, change)
            return
        }
        start(context, journey, change, again = true)
    }

    private fun start(context: Context, journey: Journey, change: TripChange, again: Boolean) {
        val key = key(journey, change.keepLegs)
        val to = journey.legs.last().toPlace?.copy(distanceMeters = null)
        if (to == null) {
            if (!again) states[key] = State.Failed
            return
        }
        if (again) refreshing[key] = true else states[key] = State.Loading
        started[key] = SystemClock.elapsedRealtime()
        val run = Any()
        runs[key] = run
        val app = context.applicationContext
        val rest = Journey(journey.legs.drop(change.keepLegs))
        jobs[key] = scope.launch {
            val result = try {
                val prefs = AppPrefs(app)
                val source = RoutingSource(
                    choice = { prefs.sourceChoice },
                    userAgent = TransitousSource.userAgent(app),
                    bvgUrl = { ownServerUrl(prefs.ownServer) },
                )
                val page = withContext(Dispatchers.IO) {
                    source.journeys(
                        from = change.stop,
                        to = to,
                        options = prefs.searchOptionsInUse,
                        results = OTHER_WAYS_RESULTS,
                        departure = (after[key] ?: change.arriving.arrival).plusMinutes(OTHER_WAYS_MIN_CHANGE_MINUTES),
                        arrival = null,
                    )
                }
                State.Done(otherWays(rest, page.journeys))
            } catch (e: CancellationException) {
                if (runs[key] === run) {
                    runs.remove(key)
                    refreshing.remove(key)
                    if (!again) states.remove(key)
                }
                throw e
            } catch (e: Exception) {
                State.Failed
            }
            // Only the run that is still wanted writes (the way may have been taken meanwhile).
            if (runs[key] !== run) return@launch
            runs.remove(key)
            refreshing.remove(key)
            if (result is State.Done) {
                states[key] = result
                found[key] = SystemClock.elapsedRealtime()
            } else if (!again) {
                states[key] = result
            }
        }
    }

    /**
     * rv90: ends a search under way at the change keeping [keepLegs] legs of [journey] (Plan B of
     * the detail before the trip left the screen): a first search is as if never asked, so it is
     * asked again when the row is unfolded on screen once more; a search again keeps what was found.
     */
    fun cancel(journey: Journey, keepLegs: Int) {
        val key = key(journey, keepLegs)
        if (states[key] is State.Loading || refreshing[key] == true) jobs[key]?.cancel()
        jobs.remove(key)
    }

    /** Forgets what was found at the change of [journey] (another way was taken). */
    fun forget(journey: Journey, keepLegs: Int) {
        val key = key(journey, keepLegs)
        states.remove(key)
        folded.remove(key)
        refreshing.remove(key)
        started.remove(key)
        found.remove(key)
        runs.remove(key)
        jobs.remove(key)
        after.remove(key)
    }
}

// The search asks for this many ways; the best few are shown (see otherWays).
private const val OTHER_WAYS_RESULTS = 8

// The search starts this long after the arrival at the change: the least time to get anywhere.
private const val OTHER_WAYS_MIN_CHANGE_MINUTES = 2L

/**
 * What "Andere Wege" has at a change (#164; the chip of #243): where the search stands
 * ([search]), whether what it found shows ([open]), what a tap on the chip does ([onChipTap]),
 * and the ways found as tiles for the shared row under the change ([tiles]).
 */
internal class OtherWaysView(
    val search: WaysSearch,
    val open: Boolean,
    val onChipTap: () -> Unit,
    val onRetry: () -> Unit,
    internal val ways: List<Pair<Journey, WayCompare>>,
    internal val picked: String?,
    internal val onPreview: (Journey) -> Unit,
    internal val onTake: (Journey) -> Unit,
    /** 2A: whether a search runs (the first or one again), for the spinning refresh button. */
    val searching: Boolean = false,
    /** 2A: when the result shown came in (elapsed millis), for its age; null before any. */
    val foundAt: Long? = null,
    /** 2A: whether the list is really on screen (see waysRefreshRuns): only then the age counts on. */
    val live: Boolean = false,
    /** 2A: searches again now (the refresh button). */
    val onRefresh: () -> Unit = {},
    /** 2A: tells whether the change is in view; put on the area under the change. */
    val trackView: Modifier = Modifier,
) {
    /** Whether the chip "Andere Wege" is on (see waysChipOn). */
    val on: Boolean get() = waysChipOn(search, open)

    /** Whether the search found nothing. */
    val none: Boolean get() = search == WaysSearch.Done && ways.isEmpty()
}

/**
 * "Andere Wege" at the change [change] of [journey]: holds the preview of a way (#164, the
 * detail of the whole journey with it, "Übernehmen" spelled out there) and which preview was
 * opened last (#193), and hands [content] the [OtherWaysView]. [onTake] takes a way; null for
 * the followed trip (it replaces the plan from this change on, in TripState).
 */
@Composable
internal fun OtherWaysPart(
    journey: Journey,
    change: TripChange,
    now: OffsetDateTime,
    onTake: ((Journey) -> Unit)?,
    content: @Composable (OtherWaysView) -> Unit,
) {
    val context = LocalContext.current
    val state = OtherWaysSearch.state(journey, change.keepLegs)
    val open = OtherWaysSearch.isOpen(journey, change.keepLegs)
    val search = when (state) {
        null -> WaysSearch.None
        OtherWaysSearch.State.Loading -> WaysSearch.Loading
        is OtherWaysSearch.State.Done -> WaysSearch.Done
        OtherWaysSearch.State.Failed -> WaysSearch.Failed
    }
    var preview by remember(journey.id, change.keepLegs) { mutableStateOf<Journey?>(null) }
    // 2A: searching again by itself while the list is really on screen (see waysRefreshRuns).
    val searching = OtherWaysSearch.searching(journey, change.keepLegs)
    val startedAt = OtherWaysSearch.startedAt(journey, change.keepLegs)
    val foundAt = OtherWaysSearch.foundAt(journey, change.keepLegs)
    val appInFront by AppVisibility.visible.collectAsState()
    val pageInFront = LocalPageInFront.current
    var inView by remember(journey.id, change.keepLegs) { mutableStateOf(true) }
    val latestJourney by rememberUpdatedState(journey)
    val latestChange by rememberUpdatedState(change)
    // When the realtime data of the rest of the journey changed last (elapsed millis).
    val stamp = waysRealtimeStamp(journey.legs, change.keepLegs)
    val seenStamp = remember(journey.id, change.keepLegs) { arrayOf(stamp) }
    var realtimeAt by remember(journey.id, change.keepLegs) { mutableStateOf<Long?>(null) }
    LaunchedEffect(stamp) {
        if (seenStamp[0] != stamp) {
            seenStamp[0] = stamp
            realtimeAt = SystemClock.elapsedRealtime()
        }
    }
    val live = waysRefreshRuns(
        listOpen = open && search == WaysSearch.Done,
        appInFront = appInFront,
        pageInFront = pageInFront,
        inView = inView,
        previewOpen = preview != null,
    )
    LaunchedEffect(live, startedAt, realtimeAt, searching) {
        val last = startedAt ?: return@LaunchedEffect
        if (!live) return@LaunchedEffect
        val due = waysNextSearchAt(last, realtimeAt, searching) ?: return@LaunchedEffect
        delay((due - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
        OtherWaysSearch.refresh(context, latestJourney, latestChange)
    }
    val trackView = Modifier.onGloballyPositioned { coordinates ->
        // At least partly in the viewport: the bounds clipped by every parent are not empty.
        val bounds = coordinates.boundsInWindow()
        val shown = bounds.width > 0f && bounds.height > 0f
        if (shown != inView) inView = shown
    }
    // The way whose preview was opened last: framed, with its own small take button (#193).
    var picked by remember(journey.id, change.keepLegs) { mutableStateOf<String?>(null) }
    val take: (Journey) -> Unit = { option ->
        if (onTake != null) {
            onTake(option)
        } else {
            // From the journey as TripState has it, so nothing of the live data is lost.
            val followed = TripState.journey.value
            // The same journey as shown (the companion shows its plausible times, same legs).
            if (followed != null && followed.legs.size == journey.legs.size) {
                TripState.journey.value = spliceJourney(followed, change.keepLegs, option).copy(userSwap = true)
            }
        }
        OtherWaysSearch.forget(journey, change.keepLegs)
        preview = null
    }
    preview?.let { option ->
        JourneyPreviewDialog(
            caption = stringResource(R.string.r6c_other_ways),
            title = stringResource(R.string.arrival_at, option.arrival.clock()),
            journey = spliceJourney(journey, change.keepLegs, option).copy(userSwap = true),
            now = now,
            onTake = { take(option) },
            onIgnore = null,
            onClose = { preview = null },
        )
    }
    content(
        OtherWaysView(
            search = search,
            open = open,
            onChipTap = {
                when (waysChipTap(search, open)) {
                    WaysChipTap.Search -> OtherWaysSearch.search(context, journey, change)
                    WaysChipTap.Fold -> OtherWaysSearch.setOpen(journey, change.keepLegs, false)
                    WaysChipTap.Unfold -> OtherWaysSearch.setOpen(journey, change.keepLegs, true)
                }
            },
            onRetry = { OtherWaysSearch.search(context, journey, change) },
            ways = (state as? OtherWaysSearch.State.Done)?.ways.orEmpty(),
            picked = picked,
            onPreview = { option ->
                picked = wayKey(option)
                preview = option
            },
            onTake = take,
            searching = searching,
            foundAt = foundAt,
            live = live,
            onRefresh = { OtherWaysSearch.refresh(context, latestJourney, latestChange) },
            trackView = trackView,
        ),
    )
}

/**
 * The ways found as a list of full-width rows (Variante 2, the owner 19.11.), below the row of the
 * connection tiles: [WAY_ROWS_FOLDED] at first, the rest behind "Weitere anzeigen" (unfolding
 * softly, at once with animations off). Nothing while none were found.
 */
@Composable
internal fun OtherWaysList(view: OtherWaysView, modifier: Modifier = Modifier) {
    val ways = view.ways
    val animate = rememberAnimationsOn()
    // 2A: when a search again brings other ways, a row that goes fades out at its place, a new one
    // folds in, and every row glides to its new place (as a lazy list's animateItem does).
    val known = remember { HashMap<String, Pair<Journey, WayCompare>>() }
    ways.forEach { known[wayKey(it.first)] = it }
    val keys = ways.map { wayKey(it.first) }
    var before by remember { mutableStateOf(keys) }
    val rows = rowsWithLeaving(before, keys)
    val rowKeys = rows.map { it.first }
    SideEffect { if (before != rowKeys) before = rowKeys }
    // Rows there from the start just show (the list itself folds in); later ones come softly.
    val composed = remember { booleanArrayOf(false) }
    val fresh = composed[0]
    SideEffect { composed[0] = true }
    if (rows.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    val split = foldedFrom(rows.map { it.second }, wayRowsShown(ways.size, expanded = false))
    val gone: (String) -> Unit = { rowKey -> before = before - rowKey }
    val row: @Composable (Pair<String, Boolean>) -> Unit = { (rowKey, leaving) ->
        known[rowKey]?.let { (option, compare) ->
            key(rowKey) {
                WayRowSlot(leaving = leaving, fresh = fresh, animate = animate, onGone = { gone(rowKey) }) {
                    OtherWayRow(option, compare, view)
                }
            }
        }
    }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.take(split).forEach { row(it) }
        MapFold(open = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.drop(split).forEach { row(it) }
            }
        }
        MapFold(open = wayRowsMore(ways.size, expanded)) {
            Text(
                text = stringResource(R.string.r8s_ways_more),
                color = AppColors.Blue,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { expanded = true }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
    }
}

/**
 * One row of the list of ways (2A): shown at once where it was there from the start, else
 * folding in; folding out while [leaving], then [onGone]; gliding to a new place. At once with
 * animations off.
 */
@Composable
private fun WayRowSlot(leaving: Boolean, fresh: Boolean, animate: Boolean, onGone: () -> Unit, content: @Composable () -> Unit) {
    val state = remember { MutableTransitionState(!fresh) }
    state.targetState = !leaving
    if (leaving && state.isIdle && !state.currentState) {
        LaunchedEffect(Unit) { onGone() }
    }
    AnimatedVisibility(
        visibleState = state,
        modifier = Modifier.glideToPlace(animate),
        enter = if (animate) fadeIn(tween(220, delayMillis = 60)) + expandVertically(Motion.settle()) else EnterTransition.None,
        exit = if (animate) fadeOut(tween(140)) + shrinkVertically(Motion.settle()) else ExitTransition.None,
    ) {
        content()
    }
}

/**
 * One way found as a full-width row: its arrival large ("an 04:43"), the delta to the plan, the
 * whole chain of its lines (badges with arrows between, long walks as a small walking figure),
 * and at the right a round take button with a check mark (read out "Übernehmen"). A tap on the
 * row opens the preview, where "Übernehmen" is spelled out; the row looked at last is framed.
 */
@Composable
private fun OtherWayRow(option: Journey, compare: WayCompare, view: OtherWaysView) {
    val picked = wayKey(option) == view.picked
    val delta = choiceDeltaLabel(compare.arrivalMinutes)
    val sooner = compare.arrivalMinutes < 0
    val changes = when {
        compare.changes < 0 -> pluralStringResource(R.plurals.r6c_way_fewer, -compare.changes, -compare.changes)
        compare.changes > 0 -> pluralStringResource(R.plurals.r6c_way_more, compare.changes, compare.changes)
        else -> null
    }
    val time = when {
        compare.arrivalMinutes < 0 -> stringResource(R.string.r6c_way_earlier, -compare.arrivalMinutes)
        compare.arrivalMinutes > 0 -> stringResource(R.string.r6c_way_later, compare.arrivalMinutes)
        else -> stringResource(R.string.r6c_way_same)
    }
    val legs = option.legs
    val chain = remember(option) {
        wayChain(legs.map { it.walking }, legs.map { minutesBetween(it.departure, it.arrival) })
    }
    val lines = legs.filter { !it.walking }.joinToString(" → ") { rideBadge(it.line, it.product) }
    val arrival = stringResource(R.string.arrival_at, option.arrival.clock())
    val said = listOfNotNull(arrival, time, lines, changes).joinToString(", ")
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AppColors.Card)
            .then(if (picked) Modifier.border(3.dp, AppColors.Blue, shape) else Modifier)
            .semantics(mergeDescendants = true) {
                selected = picked
                contentDescription = said
            }
            .clickable(onClickLabel = stringResource(R.string.r6c_faster_preview)) { view.onPreview(option) }
            .padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // The arrival as the delay setting says (#227).
                val arrivalText = delayedTimeText(R.string.arrival_at, alightingTime(legs.last()), AppColors.Ink)
                Text(
                    text = arrivalText,
                    // Read out "ca. 09:20" as before the mark.
                    modifier = io.github.jnbp.nextstop.ui.estimatesSpoken(arrivalText),
                    color = AppColors.Ink,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp,
                    lineHeight = 20.sp,
                    maxLines = 1,
                )
                Text(
                    text = delta,
                    color = if (sooner) AppColors.Early else AppColors.Ink,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(AppColors.Chip)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
                Text(
                    text = changes ?: time,
                    color = AppColors.Muted,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            WayChainRow(chain, legs)
        }
        TakeWayButton { view.onTake(option) }
    }
}

/** The chain of lines of a way: small line badges with arrows between, long walks as a walking figure and minutes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WayChainRow(chain: List<WayChainStep>, legs: List<Leg>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        chain.forEachIndexed { index, step ->
            if (index > 0) Text(text = "→", color = AppColors.Muted, fontSize = 12.sp, maxLines = 1)
            when (step) {
                is WayChainStep.Ride -> {
                    val ride = legs[step.leg]
                    val badge = lineColor(ride)
                    Text(
                        text = rideBadge(ride.line, ride.product),
                        color = lineInk(ride, badge),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp,
                        lineHeight = 14.sp,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(badge)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
                is WayChainStep.Walk -> Row(verticalAlignment = Alignment.CenterVertically) {
                    GlyphIcon(Glyph.Walk, color = AppColors.Muted, size = 12.dp)
                    Text(text = "${step.minutes}′", color = AppColors.Muted, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}

/**
 * The line of "Andere Wege" under the shared row while it is on: searching, nothing found, or
 * the search failed (a tap tries again); nothing once ways were found (they are tiles).
 */
@Composable
internal fun OtherWaysNote(view: OtherWaysView, modifier: Modifier = Modifier) {
    when {
        view.search == WaysSearch.Loading -> LoadingRow(text = stringResource(R.string.r6c_other_ways_loading), modifier = modifier, compact = true)
        view.none -> Text(text = stringResource(R.string.r6c_other_ways_none), color = AppColors.Muted, fontSize = 13.sp, modifier = modifier)
        view.search == WaysSearch.Failed -> Text(
            text = stringResource(R.string.r6c_other_ways_failed),
            color = AppColors.Blue,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            modifier = modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClick = view.onRetry)
                .padding(vertical = 6.dp),
        )
    }
}

/**
 * The take button of a way (the owner 20.11.): an outlined pill "Nehmen" in the app's blue (read out
 * "Diesen Weg nehmen"); a filled check would read as "already chosen" on every row. Tapped, it
 * turns into the filled round check while the journey switches over to the way ([onTake] once
 * the turn is done; at once with animations off).
 */
@Composable
private fun TakeWayButton(onTake: () -> Unit) {
    val spoken = stringResource(R.string.r33_take_way_spoken)
    val animate = rememberAnimationsOn()
    var taking by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(onTake)
    LaunchedEffect(taking) {
        if (!taking) return@LaunchedEffect
        delay(TAKE_TURN_MILLIS)
        latest()
    }
    val spec: AnimationSpec<Color> = if (animate) spring(stiffness = Spring.StiffnessMediumLow) else snap()
    val ground by animateColorAsState(if (taking) AppColors.Blue else Color.Transparent, spec, label = "takeGround")
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .padding(start = 4.dp)
            .height(TAKE_BUTTON)
            .clip(shape)
            .drawBehind { drawRect(ground) }
            .border(1.5.dp, AppColors.Blue, shape)
            .semantics {
                contentDescription = spoken
                role = Role.Button
            }
            .clickable(enabled = !taking) {
                if (animate) taking = true else onTake()
            }
            .then(if (animate) Modifier.animateContentSize(Motion.settle()) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (taking) {
            val tick = remember { Animatable(0f) }
            LaunchedEffect(Unit) { tick.animateTo(1f, tween(TAKE_TURN_MILLIS.toInt())) }
            Box(modifier = Modifier.size(TAKE_BUTTON), contentAlignment = Alignment.Center) {
                CheckMark(color = AppColors.OnBlue, modifier = Modifier.size(16.dp), progress = tick.value)
            }
        } else {
            Text(
                text = stringResource(R.string.r33_take_way),
                color = AppColors.Blue,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
    }
}

// How long the take button takes to turn into the check before the journey switches.
private const val TAKE_TURN_MILLIS = 320L

// The round take button of a tile (#243).
private val TAKE_BUTTON = 30.dp
