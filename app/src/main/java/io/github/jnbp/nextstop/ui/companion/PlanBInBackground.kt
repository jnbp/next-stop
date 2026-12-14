package io.github.jnbp.nextstop.ui.companion

import android.content.Context
import android.os.SystemClock
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.DiagLog
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.PickerMode
import io.github.jnbp.nextstop.data.PlanBOption
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.WaysSearch
import io.github.jnbp.nextstop.data.planBLevelView
import io.github.jnbp.nextstop.data.planBOptions
import io.github.jnbp.nextstop.data.planBPlanLevel
import io.github.jnbp.nextstop.data.planBPlanRoute
import io.github.jnbp.nextstop.data.planBShown
import io.github.jnbp.nextstop.data.planBStartLevel
import io.github.jnbp.nextstop.ui.AppVisibility
import io.github.jnbp.nextstop.ui.BatterySaver
import io.github.jnbp.nextstop.ui.shownRideJourney
import io.github.jnbp.nextstop.wear.WatchLink
import io.github.jnbp.nextstop.wear.WatchPlanBFeed
import io.github.jnbp.nextstop.wear.WatchState
import java.time.OffsetDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * rr144 review: Plan B of the change ahead for the watch while the phone's Live-Fahrt is not on
 * screen. Plan B on the phone starts folded and searches only while its block is on screen
 * (PlanBBlock), so with the phone in the pocket the watch would almost never get a Plan B. The
 * trip service calls [PlanBInBackground.check] after each refresh of an active live trip (battery
 * rule: allowed there): the other ways from the change ahead are searched once per change (as the
 * folded block on screen does; again only after a failure, at most every two minutes), only with
 * a watch with Next Stop connected, never at the battery saver's level "Extrem"; each refresh then
 * judges the kept ways anew by the live times, without a search, and hands what the block would
 * show to [WatchPlanBFeed] (which writes the watch only when that changed). With the app in front
 * the block itself is in charge, so the two never write against each other.
 */

/** A failed search for the watch is tried again only this much later. */
const val PLAN_B_BACKGROUND_RETRY_MILLIS = 120_000L

/** How long the answer "a watch with Next Stop is connected" is kept before it is asked again. */
const val PLAN_B_WATCH_CHECK_MILLIS = 300_000L

/**
 * Whether the trip service searches the other ways at the change ahead for the watch: not with
 * the app in front ([appInFront], its Plan B searches there), not at "Extrem" ([extreme]), only
 * where nothing was searched yet ([search] None) or a failure lies [PLAN_B_BACKGROUND_RETRY_MILLIS]
 * back ([lastTry], [clock]: elapsed millis). The watch is asked for afterwards (see check).
 */
fun planBBackgroundSearch(appInFront: Boolean, extreme: Boolean, search: WaysSearch, lastTry: Long?, clock: Long): Boolean = when {
    appInFront || extreme -> false
    search == WaysSearch.None -> true
    search == WaysSearch.Failed -> lastTry == null || clock - lastTry >= PLAN_B_BACKGROUND_RETRY_MILLIS
    else -> false
}

/**
 * The ways the folded block of the Live-Fahrt would show under the change keeping [keepLegs] legs
 * of [shown] (the journey as the Live-Fahrt shows it): from the other [ways] found there and the
 * [connections] known, at the level the connections are set to ([transferChoice], [comfort]), as
 * PlanBBlock works it out (planBOptions, planBLevelView, planBShown).
 */
fun planBForWatch(
    shown: Journey,
    keepLegs: Int,
    ways: List<Journey>,
    connections: List<Journey> = emptyList(),
    transferChoice: Boolean,
    comfort: TransferComfort?,
): List<PlanBOption> {
    val options = planBOptions(shown, keepLegs, connections, ways, emptyList())
    val atLevel = planBLevelView(options, planBStartLevel(transferChoice, comfort), null).options
    return planBShown(atLevel, planBPlanRoute(shown, keepLegs), planBPlanLevel(shown, keepLegs))
}

/** See the comment at the top of this file. */
internal object PlanBInBackground {
    private const val TAG = "PlanBInBackground"

    // When a search for the watch last began, by change (elapsed millis).
    private val tries = HashMap<String, Long>()
    private var watchAt = Long.MIN_VALUE
    private var watchApp = false

    private suspend fun watchConnected(context: Context, clock: Long): Boolean {
        if (watchAt == Long.MIN_VALUE || clock - watchAt >= PLAN_B_WATCH_CHECK_MILLIS) {
            watchApp = WatchLink.check(context).state == WatchState.Connected
            watchAt = clock
        }
        return watchApp
    }

    /** After a refresh of the [followed] live trip (TripService): see the top of this file. */
    suspend fun check(context: Context, followed: Journey) = withContext(Dispatchers.Main) {
        if (AppVisibility.visible.value) return@withContext
        val now = OffsetDateTime.now()
        val shown = shownRideJourney(followed, now)
        val change = CompanionOffers.changeFor(shown, now) ?: return@withContext
        val key = "${shown.id}|${change.keepLegs}"
        val state = OtherWaysSearch.state(shown, change.keepLegs)
        val search = when (state) {
            null -> WaysSearch.None
            OtherWaysSearch.State.Loading -> WaysSearch.Loading
            is OtherWaysSearch.State.Done -> WaysSearch.Done
            OtherWaysSearch.State.Failed -> WaysSearch.Failed
        }
        val clock = SystemClock.elapsedRealtime()
        if (planBBackgroundSearch(false, BatterySaver.extreme, search, tries[key], clock) && watchConnected(context, clock)) {
            if (tries.size > MAX_TRIES) tries.clear()
            tries[key] = clock
            DiagLog.i(TAG) { "other ways at the change ahead searched for the watch" }
            OtherWaysSearch.search(context, shown, change)
        }
        if (state !is OtherWaysSearch.State.Done) return@withContext
        val prefs = AppPrefs(context)
        val options = planBForWatch(shown, change.keepLegs, state.ways.map { it.first }, transferChoice = prefs.transferChoice, comfort = prefs.searchOptions.comfort)
        val found = OtherWaysSearch.foundAt(shown, change.keepLegs)
        val at = found?.let { System.currentTimeMillis() - (clock - it) } ?: System.currentTimeMillis()
        WatchPlanBFeed.offer(shown, change.keepLegs, options, at, CompanionLayout.pickers != PickerMode.Folded)
    }
}

// More changes than this remembered, and they start afresh (a long day of trips).
private const val MAX_TRIES = 32
