package io.github.jnbp.nextstop.ui

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.jnbp.nextstop.MainActivity
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.DiagLog
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.PlannedLook
import io.github.jnbp.nextstop.data.PlannedNews
import io.github.jnbp.nextstop.data.PlannedTrip
import io.github.jnbp.nextstop.data.PlannedTrips
import io.github.jnbp.nextstop.data.PlannedWords
import io.github.jnbp.nextstop.data.REPAIR_RESULTS
import io.github.jnbp.nextstop.data.ReturnProbe
import io.github.jnbp.nextstop.data.RoutingSource
import io.github.jnbp.nextstop.data.TransitousSource
import io.github.jnbp.nextstop.data.plannedTripNextCheck
import io.github.jnbp.nextstop.data.plannedWorkChanges
import io.github.jnbp.nextstop.data.ownServerUrl
import io.github.jnbp.nextstop.data.plannedLookOf
import io.github.jnbp.nextstop.data.plannedNews
import io.github.jnbp.nextstop.data.plannedNewsLines
import io.github.jnbp.nextstop.data.plannedPlanB
import io.github.jnbp.nextstop.data.plannedPlanBFor
import io.github.jnbp.nextstop.data.plannedTold
import io.github.jnbp.nextstop.data.plannedTripChecked
import io.github.jnbp.nextstop.data.plannedTripOnPlanB
import io.github.jnbp.nextstop.data.plannedNewsNotificationId
import io.github.jnbp.nextstop.data.plannedPlanBGone
import io.github.jnbp.nextstop.data.plannedTripWithoutPlanB
import io.github.jnbp.nextstop.data.plannedTripRefreshed
import io.github.jnbp.nextstop.data.repairRequests
import io.github.jnbp.nextstop.data.repairedJourney
import io.github.jnbp.nextstop.ui.theme.storedPalette
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

internal const val ACTION_PLANNED_TAKE_B = "io.github.jnbp.nextstop.PLANNED_TAKE_B"
internal const val EXTRA_PLANNED_B = "plannedB"

/**
 * rv74: the background watch of the trips planned ahead ("Fahrt planen bedeutet, dass im
 * Hintergrund geschaut wird, ob es News gibt"). The battery rule (no network outside the front
 * or a live trip) is widened for planned trips only, and only as far as this: one job of
 * WorkManager per trip, run once with a network, at the next of its checks (the evening before,
 * 2 h, 1 h and 30 min before leaving, see plannedCheckTimes); each check plans the next. From 15
 * min before leaving the reminder and the live trip take over. Nothing for a trip cancelled,
 * started or past, nothing with "Geplante Fahrten im Hintergrund prüfen" off.
 *
 * A check loads the journey anew as the live trip does (the rides by their handles, see
 * followedFresh; no new search), moves the time to leave and with it the reminder and the start
 * (PlannedTripAlarms), and tells what is new since the last word (see plannedNews) in one
 * notification per trip. For a cancelled ride or a broken change it searches once for the best
 * other way (Plan B) and offers it in that notification ("Übernehmen", "Ansehen").
 */
object PlannedTripWatch {
    private const val TAG = "PlannedWatch"
    private const val WORK = "planned-check-"
    private const val WORK_TAG = "planned-check"
    internal const val KEY_ID = "id"

    private const val STORE = "planned_watch"
    private const val KEY_SCHEDULED = "scheduled"

    /**
     * Plans the next check of every planned trip (after any change of the list or of the
     * setting): a new or moved one anew, one of a trip that is gone (or with the checks off)
     * cancelled, one planned for the same time left as it is (see plannedWorkChanges).
     */
    @Synchronized
    fun schedule(context: Context) {
        val app = context.applicationContext
        val work = WorkManager.getInstance(app)
        val changes = plannedWorkChanges(scheduled(app), PlannedTrips.load(app), OffsetDateTime.now(), ZoneId.systemDefault(), AppPrefs(app).plannedWatch)
        changes.cancel.forEach { work.cancelUniqueWork(WORK + it) }
        changes.enqueue.forEach { (id, at) -> enqueue(app, id, at, ExistingWorkPolicy.REPLACE) }
        store(app, changes.scheduled)
    }

    private fun scheduled(context: Context): Map<String, Long> =
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).getStringSet(KEY_SCHEDULED, null).orEmpty()
            .mapNotNull { entry -> entry.substringAfterLast('|').toLongOrNull()?.let { entry.substringBeforeLast('|') to it } }.toMap()

    private fun store(context: Context, scheduled: Map<String, Long>) {
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit()
            .putStringSet(KEY_SCHEDULED, scheduled.map { (id, at) -> "$id|$at" }.toSet()).apply()
    }

    // The next check of [trip] after [now], if one is left; from the check itself APPEND_OR_REPLACE,
    // so the job that runs is not cancelled by its own successor.
    @Synchronized
    private fun enqueueNext(context: Context, trip: PlannedTrip, now: OffsetDateTime) {
        val at = plannedTripNextCheck(trip, now, ZoneId.systemDefault(), AppPrefs(context).plannedWatch)
        val rest = scheduled(context) - trip.id
        if (at == null) {
            store(context, rest)
            return
        }
        val millis = at.toInstant().toEpochMilli()
        enqueue(context, trip.id, millis, ExistingWorkPolicy.APPEND_OR_REPLACE)
        store(context, rest + (trip.id to millis))
    }

    // rv78: a check of [id] as soon as there is a network (a Plan B gone before it was taken).
    @Synchronized
    private fun checkSoon(context: Context, id: String) {
        val now = System.currentTimeMillis()
        enqueue(context, id, now, ExistingWorkPolicy.REPLACE)
        store(context, scheduled(context) + (id to now))
    }

    private fun enqueue(context: Context, id: String, atMillis: Long, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<PlannedCheckWorker>()
            .setInitialDelay((atMillis - System.currentTimeMillis()).coerceAtLeast(0L), TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(KEY_ID to id))
            .addTag(WORK_TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK + id, policy, request)
    }

    /** One check of the planned trip [id]; plans the next. */
    suspend fun check(context: Context, id: String) {
        val app = context.applicationContext
        val prefs = AppPrefs(app)
        if (!prefs.plannedWatch) return
        val trip = PlannedTrips.find(app, id) ?: return
        val now = OffsetDateTime.now()
        // Started already (the live trip watches it now), or offered: nothing more to do here.
        if (trip.offered || TripState.journey.value?.id == trip.journey.id) return
        val source = RoutingSource(
            choice = { prefs.sourceChoice },
            userAgent = TransitousSource.userAgent(app),
            bvgUrl = { ownServerUrl(prefs.ownServer) },
            kindLookups = false,
        )
        var next = trip
        try {
            // As the live trip loads it, without the look for the preferred provider (never due here).
            val fresh = source.followedFresh(trip.journey, ReturnProbe(Long.MAX_VALUE / 4))
            if (fresh != null) next = afterCheck(app, source, trip, fresh, now)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DiagLog.i(TAG) { "check failed: ${e.javaClass.simpleName}" }
        }
        // A check that found nothing counts too (no second one a few minutes on).
        if (next === trip) PlannedTrips.update(app, id) { it.copy(checkedAt = now) }
        // The next check by the trip as stored now; none where it was cancelled during the check.
        PlannedTrips.find(app, id)?.let { enqueueNext(app, it, OffsetDateTime.now()) }
    }

    private suspend fun afterCheck(context: Context, source: RoutingSource, trip: PlannedTrip, fresh: Journey, now: OffsetDateTime): PlannedTrip {
        val told = trip.told ?: plannedLookOf(trip.journey)
        val look = plannedLookOf(fresh)
        val news = plannedNews(told, look)
        var next = plannedTripRefreshed(trip, fresh, now)
        val need = plannedPlanBFor(look)
        next = when {
            need == null -> next.copy(planB = null, planBFor = null)
            need == trip.planBFor && trip.planB != null -> next
            else -> {
                // At most one search per check; a failed one is tried again at the next check.
                val searched = planB(context, source, next, look, now)
                if (searched == null) next else next.copy(planB = searched.getOrNull(), planBFor = need)
            }
        }
        next = next.copy(told = if (news.isEmpty()) told else plannedTold(told, look, news))
        // Into the trip as stored now: a reminder given or a Plan B taken during the check stays.
        val checked = next
        val stored = PlannedTrips.update(context, trip.id) { current ->
            plannedTripChecked(current, trip, fresh, now, checked.told ?: told, checked.planB, checked.planBFor)
        } ?: return next
        if (stored.journey.id != trip.journey.id) return stored
        next = stored
        DiagLog.i(TAG) { "checked: ${news.size} news, leave moved ${Duration.between(trip.leaveAt, next.leaveAt).toMinutes()} min" }
        // The reminder and the start move with the time to leave; the checks are planned by the caller.
        PlannedTripAlarms.schedule(context, watch = false)
        if (news.isNotEmpty()) notify(context, next, news)
        return next
    }

    /**
     * Plan B: for a broken change the way on from its station (as the repair of the search does,
     * see repairRequests), for a cancelled ride the best journey from the start (see plannedPlanB).
     * One search. Null where the search failed; a result with null where nothing works.
     */
    private suspend fun planB(context: Context, source: RoutingSource, trip: PlannedTrip, look: PlannedLook, now: OffsetDateTime): Result<Journey?>? {
        val journey = trip.journey
        val options = AppPrefs(context).searchOptionsInUse
        val to = journey.legs.lastOrNull()?.toPlace ?: return Result.success(null)
        return try {
            if (look.cancelled.isEmpty()) {
                val request = repairRequests(listOf(journey), emptySet(), cap = 1).firstOrNull() ?: return Result.success(null)
                val found = source.journeys(from = request.stop.copy(distanceMeters = null), to = to, options = options, results = REPAIR_RESULTS, departure = request.from).journeys
                Result.success(request.journeys.firstOrNull()?.let { (broken, keep) -> repairedJourney(broken, keep, found) })
            } else {
                val from = journey.legs.firstOrNull()?.fromPlace ?: return Result.success(null)
                val departure = maxOf(now, trip.leaveAt.minusMinutes(20))
                val found = source.journeys(from = from.copy(distanceMeters = null), to = to, options = options, results = 6, departure = departure).journeys
                Result.success(plannedPlanB(journey, trip.leaveAt, found, now))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DiagLog.i(TAG) { "Plan B search failed: ${e.javaClass.simpleName}" }
            null
        }
    }

    /** "Übernehmen" of a Plan B: the planned trip goes by it from now on, its alarms and checks with it. */
    fun takePlanB(context: Context, id: String) {
        val app = context.applicationContext
        val trip = PlannedTrips.find(app, id) ?: return
        if (plannedPlanBGone(trip, OffsetDateTime.now())) {
            // rv78: the Plan B has left meanwhile. Taking it would make the trip one in the past,
            // cleared away without a word: the trip stays, says so, and is checked again now.
            val kept = PlannedTrips.update(app, id) { plannedTripWithoutPlanB(it) } ?: return
            DiagLog.i(TAG) { "Plan B gone before it was taken" }
            post(app, kept, context.getString(R.string.rv78_planb_gone), listOf(context.getString(R.string.rv78_planb_gone_text)), urgent = false, silent = true)
            if (AppPrefs(app).plannedWatch) checkSoon(app, id)
            return
        }
        val taken = plannedTripOnPlanB(trip) ?: return
        if (PlannedTrips.trips.value.any { it.id != id && it.journey.id == taken.journey.id }) {
            // That way is planned already: this one goes.
            PlannedTripAlarms.cancel(app, id)
            return
        }
        PlannedTrips.update(app, taken)
        DiagLog.i(TAG) { "Plan B taken" }
        PlannedTripAlarms.schedule(app)
        val first = taken.journey.rides.firstOrNull()
        val text = context.getString(R.string.rv74_taken_text, taken.leaveAt.clock(), first?.let { it.line ?: it.product }.orEmpty(), (first?.departure ?: taken.leaveAt).clock())
        post(app, taken, context.getString(R.string.rv74_taken), listOf(text), urgent = false, silent = true)
    }

    private fun words(context: Context) = PlannedWords(
        leaveMoved = context.getString(R.string.rv74_leave_moved),
        late = context.getString(R.string.rv74_late),
        onTime = context.getString(R.string.rv74_on_time),
        delayOnly = context.getString(R.string.rv74_delay_only),
        cancelled = context.getString(R.string.rv74_cancelled),
        broken = context.getString(R.string.rv74_broken),
        planB = context.getString(R.string.rv74_plan_b),
        noPlanB = context.getString(R.string.rv74_no_plan_b),
        sprint = context.getString(R.string.rv74_sprint),
        platform = context.getString(R.string.rv74_platform),
        notice = context.getString(R.string.rv74_notice),
        reminderMoved = context.getString(R.string.rv74_reminder_moved),
    )

    private fun notify(context: Context, trip: PlannedTrip, news: List<PlannedNews>) {
        val now = OffsetDateTime.now()
        val remindAt = trip.remindAt.takeIf { !trip.reminded && it.isAfter(now) && it.isBefore(trip.leaveAt) }
        val lines = plannedNewsLines(news, trip.journey, trip.planB, words(context), { it.clock() }, remindAt)
        if (lines.isEmpty()) return
        // "Übernehmen" and "Ansehen" only beside the words of the Plan B (a cancelled ride, a broken change).
        val urgent = news.any { it.urgent }
        post(context, if (urgent) trip else trip.copy(planB = null), lines.first(), lines.drop(1), urgent = urgent, silent = false)
    }

    /**
     * The one notification of news of [trip] (a later word replaces the earlier; beside its
     * reminder, see PlannedTripAlarms, not over it). [urgent] news (a cancelled ride, a broken change) goes on the
     * channel that pops up, the rest on the quiet "Geplante Fahrten".
     */
    @SuppressLint("MissingPermission")
    private fun post(context: Context, trip: PlannedTrip, title: String, lines: List<String>, urgent: Boolean, silent: Boolean) {
        val channel = AppChannel.of(if (urgent) NotifyFeature.Planned else NotifyFeature.PlannedCheck)
        ensureChannel(context, channel)
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val id = PlannedTripAlarms.notificationId(trip.id)
        val footer = context.getString(R.string.rv74_footer, trip.toName, trip.leaveAt.clock())
        val body = (lines + footer).joinToString("\n")
        val open = PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_PLANNED)
                .putExtra(EXTRA_PLANNED_ID, trip.id)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(context, channel.id)
            .setSmallIcon(R.drawable.ic_stat_trip)
            .setColor(storedPalette(context).blue.toArgb())
            .setContentTitle(title)
            .setContentText(lines.firstOrNull() ?: footer)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(if (urgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setGroup(WORK + trip.id)
            .setSilent(silent)
            .setAutoCancel(true)
            .setContentIntent(open)
        if (trip.planB != null && !silent) {
            val take = PendingIntent.getBroadcast(
                context,
                id + 0x800,
                Intent(context, PlannedTripReceiver::class.java).setAction(ACTION_PLANNED_TAKE_B).putExtra(EXTRA_PLANNED_ID, trip.id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val view = PendingIntent.getActivity(
                context,
                id + 0xC00,
                Intent(context, MainActivity::class.java)
                    .setAction(ACTION_OPEN_PLANNED)
                    .putExtra(EXTRA_PLANNED_ID, trip.id)
                    .putExtra(EXTRA_PLANNED_B, true)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(R.drawable.ic_stat_trip, context.getString(R.string.rv74_take), take)
            builder.addAction(R.drawable.ic_stat_trip, context.getString(R.string.rv74_view), view)
        }
        try {
            // rv78: its own number beside the reminder's (same tag, swept with it): never replaces a reminder with its actions.
            NotificationManagerCompat.from(context).notify(PlannedTripAlarms.plannedTag(trip.id), plannedNewsNotificationId(id), builder.build())
        } catch (e: SecurityException) {
            // The permission was taken away in the meantime.
        }
    }
}

/** Runs one check of a planned trip; see [PlannedTripWatch]. */
class PlannedCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // rv88plan: the job of a recurring trip the evening before (see RepeatPlanner).
        val repeat = inputData.getString(RepeatPlanner.KEY_REPEAT)
        val id = inputData.getString(PlannedTripWatch.KEY_ID) ?: repeat ?: return Result.success()
        try {
            if (repeat != null) RepeatPlanner.runJob(applicationContext, repeat) else PlannedTripWatch.check(applicationContext, id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Nothing to tell this time.
        }
        return Result.success()
    }
}
