package io.github.jnbp.nextstop.ui.companion

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.mutableStateMapOf
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.ReplanPoint
import io.github.jnbp.nextstop.data.RoutingSource
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransitousSource
import io.github.jnbp.nextstop.data.TripCourse
import io.github.jnbp.nextstop.data.ownServerUrl
import io.github.jnbp.nextstop.data.planBExitAsks
import io.github.jnbp.nextstop.data.planBExitKey
import io.github.jnbp.nextstop.data.planBExitStopKey
import io.github.jnbp.nextstop.data.planBManualAsks
import io.github.jnbp.nextstop.data.PlanBTap
import io.github.jnbp.nextstop.data.planBTap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * rv76: the searches of Plan B for getting off the ride on board earlier (see planBExitPoints):
 * from each of the next stops not yet passed to the destination, from the live arrival there on.
 * Kept by planBExitKey (the ride, the stop and the live minute, so a grown delay asks again, as
 * the repair searches), at most PLAN_B_EXIT_CAP per PLAN_B_EXIT_WINDOW_MILLIS (planBExitAsks),
 * and only asked by the block of Plan B while it is on screen in the Live-Fahrt (battery rule).
 */
internal val PlanBExitSearch = PlanBStopSearch()

/**
 * rv96: the searches of Plan B for staying on the ride beyond the change and changing at a later
 * stop of it (see planBLaterPoints): the same as [PlanBExitSearch], with a budget of their own, so
 * the early exits are not held up. Asked only while Plan B is unfolded, or in the Live-Fahrt on
 * screen where the run of the vehicle is known already.
 */
internal val PlanBLaterSearch = PlanBStopSearch()

/** The searches from the stops of a ride (early or later exits), capped per window and cached. */
internal class PlanBStopSearch {
    private val found = mutableStateMapOf<String, List<Journey>>()
    private val asked = LinkedHashSet<String>()
    // The last result per ride and stop, whatever its live minute: what a folded block shows on.
    private val latest = mutableStateMapOf<String, List<Journey>>()
    private val askedStops = LinkedHashSet<String>()
    private val sentAt = ArrayList<Long>()
    private val running = mutableStateMapOf<String, Boolean>()
    // rv112: when the last result per ride and stop came in (wall clock, ms), for the age Plan B shows.
    private val arrivedAt = mutableStateMapOf<String, Long>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** What the search from [point] found; null before it came in (or when it failed). */
    fun found(point: ReplanPoint): List<Journey>? = found[planBExitKey(point)] ?: latest[planBExitStopKey(point)]

    /** rv112: when the oldest result shown of [points] came in (wall clock, ms; see planBStandAt); null before any. */
    fun foundAt(points: List<ReplanPoint>): Long? = points.mapNotNull { arrivedAt[planBExitStopKey(it)] }.minOrNull()

    /** Whether a search of [points] is under way. */
    fun searching(points: List<ReplanPoint>): Boolean = points.any { running[planBExitKey(it)] == true }

    /**
     * Asks for those of [points] not asked yet, as many as the window allows; [to] the destination.
     * With [fresh] false (the block folded) a stop asked before at another live minute is not asked again.
     */
    fun ask(context: Context, points: List<ReplanPoint>, to: Stop, fresh: Boolean = true) {
        val now = SystemClock.elapsedRealtime()
        sentAt.removeAll { now - it >= io.github.jnbp.nextstop.data.PLAN_B_EXIT_WINDOW_MILLIS }
        val asks = planBExitAsks(points, asked, sentAt, now, fresh, askedStops)
        if (asks.isEmpty()) return
        val app = context.applicationContext
        for (point in asks) send(app, point, to, now)
    }

    /**
     * rv112: a tap on the freshness line of Plan B: asks [points] again now, also those asked at
     * this live minute already (not those under way); within the window cap, or with [bypassCap]
     * (see planBTap) up to the cap whatever was sent. Only from the block on screen.
     */
    fun askNow(context: Context, points: List<ReplanPoint>, to: Stop, bypassCap: Boolean) {
        val now = SystemClock.elapsedRealtime()
        sentAt.removeAll { now - it >= io.github.jnbp.nextstop.data.PLAN_B_EXIT_WINDOW_MILLIS }
        val busy = running.filterValues { it }.keys
        val asks = planBManualAsks(points, busy, sentAt, now, bypassCap)
        val app = context.applicationContext
        for (point in asks) send(app, point, to, now)
    }

    // Sends the search from [point] to [to] and keeps what it finds.
    private fun send(app: Context, point: ReplanPoint, to: Stop, now: Long) {
        val key = planBExitKey(point)
        asked += key
        val stopKey = planBExitStopKey(point)
        askedStops.remove(stopKey)
        askedStops += stopKey
        sentAt += now
        running[key] = true
        scope.launch {
            val result = try {
                val prefs = AppPrefs(app)
                val source = RoutingSource(
                    choice = { prefs.sourceChoice },
                    userAgent = TransitousSource.userAgent(app),
                    bvgUrl = { ownServerUrl(prefs.ownServer) },
                )
                withContext(Dispatchers.IO) {
                    source.journeys(
                        from = point.place,
                        to = to.copy(distanceMeters = null),
                        options = prefs.searchOptionsInUse,
                        results = EXIT_RESULTS,
                        departure = point.time,
                        arrival = null,
                    ).journeys
                }
            } catch (e: CancellationException) {
                running.remove(key)
                throw e
            } catch (e: Exception) {
                null
            }
            running.remove(key)
            if (result != null) {
                found[key] = result
                latest[stopKey] = result
                arrivedAt[stopKey] = System.currentTimeMillis()
            }
            trim()
        }
    }

    // Keeps the last searches only: the keys move on with the ride.
    private fun trim() {
        while (asked.size > KEEP) {
            val oldest = asked.first()
            asked.remove(oldest)
            found.remove(oldest)
        }
        while (askedStops.size > KEEP) {
            val oldest = askedStops.first()
            askedStops.remove(oldest)
            latest.remove(oldest)
            arrivedAt.remove(oldest)
        }
    }
}

/**
 * rv112: the taps on the freshness line of Plan B, process-wide (one guard for every block, so
 * leaving and coming back does not reset it): see planBTap.
 */
internal object PlanBReload {
    private var lastTap: Long? = null
    private var lastBypass: Long? = null

    /** A tap now: whether it reloads, and whether it may skip the window cap of the stop searches. */
    fun tap(): PlanBTap {
        val now = SystemClock.elapsedRealtime()
        val tap = planBTap(now, lastTap, lastBypass)
        if (tap.accepted) lastTap = now
        if (tap.bypassCap) lastBypass = now
        return tap
    }
}

/**
 * rv96: the runs of the vehicles Plan B needs beyond the change (the stops after it, see
 * planBLaterPoints), loaded once per trip id and only when asked: while Plan B is unfolded.
 * A run that could not be loaded is not asked for again.
 */
internal object PlanBCourses {
    private val loaded = mutableStateMapOf<String, TripCourse>()
    private val asked = HashSet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** The run of [tripId], once loaded. */
    fun get(tripId: String?): TripCourse? = tripId?.let { loaded[it] }

    /** Loads the run of [tripId] once. */
    fun want(context: Context, tripId: String) {
        if (!asked.add(tripId)) return
        val app = context.applicationContext
        scope.launch {
            val course = try {
                val prefs = AppPrefs(app)
                val source = RoutingSource(
                    choice = { prefs.sourceChoice },
                    userAgent = TransitousSource.userAgent(app),
                    bvgUrl = { ownServerUrl(prefs.ownServer) },
                )
                withContext(Dispatchers.IO) { source.tripCourse(tripId) }
            } catch (e: CancellationException) {
                asked.remove(tripId)
                throw e
            } catch (e: Exception) {
                null
            }
            if (course != null) {
                loaded[tripId] = course
                while (loaded.size > KEEP) loaded.remove(loaded.keys.first())
            }
        }
    }
}

// The journeys asked for from a stop of an early exit.
private const val EXIT_RESULTS = 5

// So many early-exit searches are kept at most.
private const val KEEP = 24
