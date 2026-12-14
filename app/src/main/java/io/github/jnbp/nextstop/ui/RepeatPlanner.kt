package io.github.jnbp.nextstop.ui

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.DiagLog
import io.github.jnbp.nextstop.data.PlannedRepeat
import io.github.jnbp.nextstop.data.PlannedRepeats
import io.github.jnbp.nextstop.data.PlannedTrips
import io.github.jnbp.nextstop.data.RepeatAnchor
import io.github.jnbp.nextstop.data.RoutingSource
import io.github.jnbp.nextstop.data.TransitousSource
import io.github.jnbp.nextstop.data.ownServerUrl
import io.github.jnbp.nextstop.data.repeatDayPlanned
import io.github.jnbp.nextstop.data.repeatDue
import io.github.jnbp.nextstop.data.repeatStillDue
import io.github.jnbp.nextstop.data.repeatJobAt
import io.github.jnbp.nextstop.data.repeatJourney
import io.github.jnbp.nextstop.data.repeatWorkAt
import io.github.jnbp.nextstop.data.shortStopName
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * rv88plan: plans the next occurrence of each recurring trip (see PlannedRepeat) as a planned
 * trip, with the same reminder, start, checks and notifications as one planned by hand. The
 * battery rule holds: a search only while the app is in front ([inFront]), or in the job of the
 * evening before (one WorkManager job per recurring trip, run once with a network, by the
 * planned-check worker), and that only with "Geplante Fahrten im Hintergrund prüfen" on.
 */
object RepeatPlanner {
    private const val TAG = "RepeatPlanner"
    private const val WORK = "repeat-plan-"
    private const val WORK_TAG = "repeat-plan"
    internal const val KEY_REPEAT = "repeat"
    private const val STORE = "repeat_jobs"
    private const val KEY_SCHEDULED = "scheduled"

    // A search that failed in the job is tried again this much later (while still due).
    private const val RETRY_MINUTES = 60L

    // At most this many occurrences planned in one go (a route planned for the days ahead never runs away).
    private const val MAX_PER_RUN = 2

    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The app came to the front: plans what is due (a search per occurrence), then the jobs. */
    fun inFront(context: Context) {
        val app = context.applicationContext
        scope.launch { planDue(app) }
    }

    /** A recurring trip was set, changed, left out or stopped (the user, in front): as [inFront]. */
    fun changed(context: Context) {
        val app = context.applicationContext
        scope.launch {
            // A notice "keine Verbindung" of a recurring trip changed or stopped goes; planDue tells again where still none.
            RepeatNotice.clearAll(app)
            planDue(app)
            scheduleJobs(app)
        }
    }

    private suspend fun planDue(context: Context): Boolean = lock.withLock {
        var allPlanned = true
        val zone = ZoneId.systemDefault()
        for (repeat in PlannedRepeats.load(context)) {
            var current: PlannedRepeat? = repeat
            var searches = 0
            while (current != null && searches < MAX_PER_RUN) {
                val due = repeatDue(current, OffsetDateTime.now(), zone) ?: break
                val day = due.toLocalDate()
                // Planned already (the key: recurring trip and day), or nothing to search from the
                // evening before ("Mein Standort"): that day counts as done, without a search.
                val done = repeatDayPlanned(PlannedTrips.load(context), current.id, day) ||
                    current.from.id == CURRENT_LOCATION_ID || current.to.id == CURRENT_LOCATION_ID
                if (!done) {
                    searches++
                    when (plan(context, current, due)) {
                        PlanOutcome.Planned -> RepeatNotice.clear(context, current.id)
                        PlanOutcome.Changed -> Unit
                        PlanOutcome.Failed -> {
                            allPlanned = false
                            break
                        }
                        PlanOutcome.NoJourney -> {
                            // Told once (quietly), tried again as a failed search is.
                            RepeatNotice.none(context, current, due)
                            allPlanned = false
                            break
                        }
                    }
                } else {
                    PlannedRepeats.update(context, current.id) { if (it.plannedUpTo == null || it.plannedUpTo.isBefore(day)) it.copy(plannedUpTo = day) else it }
                }
                val next = PlannedRepeats.find(context, current.id)
                // Nothing moved on (the occurrence stays due): no second round on it.
                if (next != null && repeatDue(next, OffsetDateTime.now(), zone) == due) break
                current = next
            }
        }
        allPlanned
    }

    private enum class PlanOutcome { Planned, Changed, Failed, NoJourney }

    /**
     * One search for [occurrence] of [repeat]; plans the journey found, as the trip of that day.
     * [PlanOutcome.Changed] where the recurring trip was left out, changed or stopped while the
     * search ran (nothing planned: whoever changed it plans anew).
     */
    private suspend fun plan(context: Context, repeat: PlannedRepeat, occurrence: ZonedDateTime): PlanOutcome {
        val prefs = AppPrefs(context)
        val source = RoutingSource(
            choice = { prefs.sourceChoice },
            userAgent = TransitousSource.userAgent(context),
            bvgUrl = { ownServerUrl(prefs.ownServer) },
            kindLookups = false,
        )
        val at = occurrence.toOffsetDateTime()
        val found = try {
            val departure = if (repeat.anchor == RepeatAnchor.Depart) at else null
            val arrival = if (repeat.anchor == RepeatAnchor.Arrive) at else null
            source.journeys(from = repeat.from, to = repeat.to, options = prefs.searchOptionsInUse, results = 6, departure = departure, arrival = arrival).journeys
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DiagLog.i(TAG) { "search failed: ${e.javaClass.simpleName}" }
            return PlanOutcome.Failed
        }
        // The sheet changes the recurring trip without this lock: what it did during the search counts.
        if (!repeatStillDue(PlannedRepeats.find(context, repeat.id), occurrence, OffsetDateTime.now(), ZoneId.systemDefault())) {
            DiagLog.i(TAG) { "changed during the search" }
            return PlanOutcome.Changed
        }
        val journey = repeatJourney(found, at, repeat.anchor) ?: run {
            DiagLog.i(TAG) { "no journey in ${found.size}" }
            return PlanOutcome.NoJourney
        }
        val day = occurrence.toLocalDate()
        PlannedTrips.load(context)
        PlannedTripAlarms.plan(context, journey, repeat.from.name.shortStopName(), repeat.to.name.shortStopName(), repeatId = repeat.id, repeatDay = day)
        PlannedRepeats.update(context, repeat.id) { it.copy(plannedUpTo = day) }
        DiagLog.i(TAG) { "planned an occurrence" }
        return PlanOutcome.Planned
    }

    /**
     * Plans the job of each recurring trip at the evening before its next occurrence (see
     * repeatJobAt): a new or moved one anew, one of a recurring trip that went (or with the
     * background checks off) cancelled.
     */
    @Synchronized
    fun scheduleJobs(context: Context) {
        val app = context.applicationContext
        val work = WorkManager.getInstance(app)
        val stored = scheduled(app)
        val now = OffsetDateTime.now()
        val nowMillis = System.currentTimeMillis()
        val on = AppPrefs(app).plannedWatch
        val wanted = if (!on) emptyMap() else PlannedRepeats.load(app).mapNotNull { repeat ->
            repeatJobAt(repeatWorkAt(repeat, now, ZoneId.systemDefault()), stored[repeat.id], nowMillis)?.let { repeat.id to it }
        }.toMap()
        (stored.keys - wanted.keys).forEach { work.cancelUniqueWork(WORK + it) }
        wanted.forEach { (id, at) -> if (stored[id] != at) enqueue(app, id, at, ExistingWorkPolicy.REPLACE) }
        store(app, wanted)
    }

    /** The job of [id] (the planned-check worker runs it): plans what is due, then its next job. */
    suspend fun runJob(context: Context, id: String) {
        val app = context.applicationContext
        if (!AppPrefs(app).plannedWatch) return
        if (PlannedRepeats.find(app, id) == null) return
        val ok = planDue(app)
        val now = OffsetDateTime.now()
        val nowMillis = System.currentTimeMillis()
        val repeat = PlannedRepeats.find(app, id)
        val next = when {
            repeat == null -> null
            // Still due after a failed search: again in an hour.
            !ok && repeatDue(repeat, now, ZoneId.systemDefault()) != null -> nowMillis + RETRY_MINUTES * 60_000
            else -> repeatJobAt(repeatWorkAt(repeat, now, ZoneId.systemDefault()), null, nowMillis)?.takeIf { it > nowMillis }
        }
        synchronized(this) {
            val rest = scheduled(app) - id
            if (next == null) {
                store(app, rest)
            } else {
                // From the job itself: APPEND_OR_REPLACE, so the job that runs is not cancelled by its successor.
                enqueue(app, id, next, ExistingWorkPolicy.APPEND_OR_REPLACE)
                store(app, rest + (id to next))
            }
        }
    }

    private fun enqueue(context: Context, id: String, atMillis: Long, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<PlannedCheckWorker>()
            .setInitialDelay((atMillis - System.currentTimeMillis()).coerceAtLeast(0L), TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(KEY_REPEAT to id))
            .addTag(WORK_TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK + id, policy, request)
    }

    private fun scheduled(context: Context): Map<String, Long> =
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).getStringSet(KEY_SCHEDULED, null).orEmpty()
            .mapNotNull { entry -> entry.substringAfterLast('|').toLongOrNull()?.let { entry.substringBeforeLast('|') to it } }.toMap()

    private fun store(context: Context, scheduled: Map<String, Long>) {
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit()
            .putStringSet(KEY_SCHEDULED, scheduled.map { (id, at) -> "$id|$at" }.toSet()).apply()
    }
}
