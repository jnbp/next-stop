package io.github.jnbp.nextstop.ui

import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import io.github.jnbp.nextstop.data.ChangeRatings
import io.github.jnbp.nextstop.data.ChartPerfPart
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.MissInputs
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.journeyStableKey
import java.time.OffsetDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/*
 * r47 review: the chart selection off the main thread. It ran in the composition of AppRoot
 * (104 ms on average on the phone, 5.2 s at most, a quarter of the frames slow), again with
 * every tick of the clock (15 s), every departures board that came in (30 per search) and every
 * list. Now the composition only hands over what the selection is made from
 * ([rememberChartSelection]); one coroutine works the requests off on Dispatchers.Default, one
 * after the other (the memories of SelectionSession have one writer, and every result worked
 * out is shown before the next begins), and the chart keeps the last result until the new one
 * is there. Requests are gathered (see selectionWaitMillis: the boards of a search coming in, and
 * at most one selection a second: a round of refreshes brings a list per journey, 400 ms apart),
 * except the first of a search, another level and a refresh of the user, which are worked out at
 * once. The clock counts by the minute. Both places of AppRoot that showed a selection read this
 * one result.
 *
 * r49 (review):
 * - A result says what it is of: the level it was made for (JourneySelection.level) and the
 *   search (from, to, time, options). The chart never shows the columns of another search (two
 *   searches may share rides), and whoever pairs columns with a level reads both from one result.
 * - A result is shown on the main thread, with the pick moved to the new id of its journey in
 *   the same step: written from the worker in a snapshot of its own, a tap on a column at that
 *   moment made the snapshot fail to apply (SnapshotApplyConflictException).
 */

/** No selection yet: as journeySelection gives for no journeys (the lists show as while searching). */
private val NO_SELECTION = JourneySelection(null, emptyList(), emptySet(), null, 0)

/** What the selection of a chart is made from, as compared from one composition to the next. */
internal class SelectionKeys(
    val journeys: List<Journey>?,
    val level: TransferComfort,
    val rating: Int,
    val minute: Long,
    val keep: Set<String>,
    val buffer: Int,
    val missed: Boolean,
    val inputs: MissInputs,
    val loading: Boolean,
    val fold: Boolean,
    val search: Any? = null,
    val refresh: Int = 0,
    val dropLeft: Boolean = false,
    val hurry: Int = 0,
    /** rv143: see SelectionRequest.hurryMayRun. */
    val hurryMayRun: Boolean = io.github.jnbp.nextstop.data.hurryMayRun(),
) {
    fun same(other: SelectionKeys?): Boolean = other != null && journeys === other.journeys && level == other.level &&
        rating == other.rating && minute == other.minute && keep == other.keep && buffer == other.buffer &&
        missed == other.missed && inputs === other.inputs && loading == other.loading && fold == other.fold &&
        search == other.search && refresh == other.refresh && dropLeft == other.dropLeft && hurry == other.hurry &&
        hurryMayRun == other.hurryMayRun
}

/** A selection worked out and not shown yet (see SelectionHolder.work and show). */
internal class WorkedSelection(
    val selection: JourneySelection,
    val of: List<Journey>?,
    val keys: Set<String>,
    val search: Any?,
    val moved: Map<String, String>,
    val wakeMillis: Long?,
)

/** The selection of the open search: the last result, and the request waiting to be worked out. */
internal class SelectionHolder {
    private val session = SelectionSession()
    private var keys: SelectionKeys? = null

    /** The request to work out next (written after a composition, read by the worker). */
    var pending by mutableStateOf<SelectionRequest?>(null)
        private set

    // The last result with the list it was made from, the stable keys of that list and the search
    // it is of, and the last one that had journeys (for a page on its way out). One object, written
    // on the main thread.
    private class Shown(val selection: JourneySelection, val of: List<Journey>?, val keys: Set<String>, val listed: JourneySelection?, val search: Any? = null)

    private var result by mutableStateOf(Shown(NO_SELECTION, null, emptySet(), null))

    // Whether a list that is not the one of the result goes on its search (worked out once per list and result). Main thread.
    private var continuedList: List<Journey>? = null
    private var continuedOf: Shown? = null
    private var continued = false

    /** True before anything was handed over. */
    val idle: Boolean get() = keys == null

    /** rv134 review: whether the last result shows a column to hurry for (see selectionTick). Snapshot state. */
    val hurryShown: Boolean get() = result.selection.hurry.isNotEmpty()

    /** Hands [request] over where [next] differs from the keys of the last one. Main thread, after the composition. */
    fun offer(next: SelectionKeys, request: SelectionRequest) {
        if (next.same(keys)) return
        keys = next
        pending = request
    }

    // Whether [journeys] go on the search [current] was made for: the same search, and one journey
    // of both (by its rides, see journeyStableKey; ids may all be new after a refresh). No lock: the
    // worker may be busy.
    private fun continues(journeys: List<Journey>, search: Any?, current: Shown): Boolean {
        if (search != current.search) return false
        if (journeys === current.of) return true
        if (journeys !== continuedList || current !== continuedOf) {
            continuedList = journeys
            continuedOf = current
            continued = current.keys.isNotEmpty() && journeys.any { journeyStableKey(it) in current.keys }
        }
        return continued
    }

    /** The selection to show for [journeys] of [search] now: the last result while it is of this search, else none yet. */
    fun shown(journeys: List<Journey>?, search: Any? = null): JourneySelection {
        if (journeys == null) return NO_SELECTION
        val current = result
        return if (current.selection.shown != null && continues(journeys, search, current)) current.selection else NO_SELECTION
    }

    /** The selection of a page that still shows [journeys] after the search was cleared: the last one with journeys. */
    fun held(journeys: List<Journey>?): JourneySelection = if (journeys == null) NO_SELECTION else result.listed ?: NO_SELECTION

    // The level and the refresh of the user of the last request worked out, and when that was (uptime).
    @Volatile
    private var workedLevel: TransferComfort? = null

    @Volatile
    private var workedRefresh = 0

    @Volatile
    var workedMillis = 0L
        private set

    /**
     * True where [request] is the first of its search, asks for another level (a tap of the
     * user) or comes with a refresh of the user: worked out without gathering. Main thread.
     */
    fun first(request: SelectionRequest): Boolean {
        val journeys = request.journeys ?: return true
        val current = result
        return current.selection.shown == null || request.level != workedLevel || request.refresh != workedRefresh ||
            !continues(journeys, request.search, current)
    }

    /** Works [request] out (off the main thread); [show] shows it. */
    fun work(request: SelectionRequest): WorkedSelection {
        val started = ChartPerf.start()
        val computed = ChangeRatings.computed
        val out = session.select(request, SystemClock.uptimeMillis())
        workedLevel = request.level
        workedRefresh = request.refresh
        workedMillis = SystemClock.uptimeMillis()
        ChartPerf.stop(ChartPerfPart.Selection, started)
        ChartPerf.selection(request.journeys?.size ?: 0, ChangeRatings.computed - computed, Looper.myLooper() == Looper.getMainLooper())
        (out.pool ?: request.journeys)?.let { SelectionCaptureLatest.note(it, out.args, request.from, request.to, request.boardsLoading) }
        return WorkedSelection(out.selection, request.journeys, out.keys, request.search, out.moved, out.wakeMillis)
    }

    /**
     * Shows [worked]; where the pick has another id in the new list it moves with it ([state]).
     * Main thread: the result and the pick change in one step, and no snapshot of the worker can
     * collide with a tap on a column.
     */
    fun show(worked: WorkedSelection, state: ConnectionsState?) {
        result = Shown(worked.selection, worked.of, worked.keys, if (worked.selection.shown != null) worked.selection else result.listed, worked.search)
        if (state != null && worked.moved.isNotEmpty()) state.moveIds(worked.moved)
    }
}

/**
 * The selection of [journeys] for the chart and the lists (see the comment above): the last
 * result, worked out anew off the main thread when anything it is made from changes while
 * [shown] (a page that shows the lists is in front or coming, and the app is on screen; hidden,
 * the last one stays and nothing wakes the worker).
 */
@Composable
internal fun rememberChartSelection(
    holder: SelectionHolder,
    shown: Boolean,
    journeys: List<Journey>?,
    level: TransferComfort,
    rating: Int,
    now: OffsetDateTime,
    keep: Set<String>,
    relaxedBuffer: Int,
    showMissed: Boolean,
    inputs: MissInputs,
    boardsLoading: Boolean,
    foldSameWays: Boolean,
    from: String?,
    to: String?,
    state: ConnectionsState?,
    search: Any? = null,
    refresh: Int = 0,
    /** rv99: a search from now whose earlier journeys were not asked for (see SelectionRequest.dropLeft). */
    dropLeft: Boolean = false,
    /** rv134: "Frühere Verbindungen zeigen" (see SelectionRequest.hurryMinutes). */
    hurryMinutes: Int = 0,
): JourneySelection {
    if (shown || holder.idle) {
        val keys = SelectionKeys(journeys, level, rating, selectionTick(now, hurryMinutes > 0 && holder.hurryShown), keep, relaxedBuffer, showMissed, inputs, boardsLoading, foldSameWays, search, refresh, dropLeft, hurryMinutes)
        SideEffect {
            holder.offer(keys, SelectionRequest(journeys, level, keep, relaxedBuffer, now, showMissed, inputs, foldSameWays, boardsLoading, from, to, search, refresh, dropLeft, hurryMinutes))
        }
    }
    val latestState by androidx.compose.runtime.rememberUpdatedState(state)
    val latestShown by androidx.compose.runtime.rememberUpdatedState(shown)
    LaunchedEffect(holder) {
        snapshotFlow { holder.pending }.collectLatest { request ->
            if (request == null) return@collectLatest
            // Gathered and paced (a newer request takes the place of this one and waits by the same rule).
            val wait = selectionWaitMillis(holder.first(request), SystemClock.uptimeMillis(), holder.workedMillis)
            if (wait > 0) delay(wait)
            // Not cancelled half-way: a result worked out is shown (the session has moved on to
            // it), here on the main thread.
            suspend fun work(): Long? = withContext(NonCancellable) {
                val worked = withContext(Dispatchers.Default) { holder.work(request) }
                holder.show(worked, latestState)
                worked.wakeMillis
            }
            var wake = work()
            // Boards waiting, a hold or a wait that ends (see SelectionSession): asked again then.
            // r50 (review): only while the results are shown and the app is in front. Before, the
            // loop went on waking the worker behind another page and in the background; now it
            // waits there (no clock runs) and goes on when the results are back.
            while (wake != null) {
                delay(wake)
                if (!latestShown) snapshotFlow { latestShown }.first { it }
                wake = work()
            }
        }
    }
    return holder.shown(journeys, search)
}

/**
 * rv134 review: the clock key of a selection (SelectionKeys.minute): the minute, as before; while a
 * column to hurry for is shown ([hurryShown]), every HURRY_TICK_SECONDS (as often as the pages'
 * clock moves), so that it turns Sprint and goes within seconds once running no longer makes it,
 * not up to a minute and more later. Negative then, so the two never meet.
 */
internal fun selectionTick(now: OffsetDateTime, hurryShown: Boolean): Long =
    if (hurryShown) -1L - Math.floorDiv(now.toEpochSecond(), HURRY_TICK_SECONDS) else Math.floorDiv(now.toEpochSecond(), 60L)

/** rv134 review: how often a selection with a column to hurry for is worked out anew (s); the pages' clock moves every 15 s. */
internal const val HURRY_TICK_SECONDS = 15L

/** A holder that lives as long as the composition (AppRoot). */
@Composable
internal fun rememberSelectionHolder(): SelectionHolder = remember { SelectionHolder() }
