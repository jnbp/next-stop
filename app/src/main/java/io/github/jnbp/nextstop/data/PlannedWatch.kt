package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONObject

/*
 * rv74: planning is a start a little in the future. A journey whose time to leave is more than
 * [PLAN_INSTEAD_OF_START_MINUTES] away gets "Planen" where it has "Start" (see [startAction]);
 * a planned trip is then watched in the background a few times before leaving (see
 * [plannedCheckTimes]) and the traveller hears of what is new since the last word (see
 * [plannedNews]): a delay that moves the time to leave, a cancelled ride, a change that no longer
 * works or only at a run, another platform, a disruption notice. Pure; the checks themselves run
 * in ui/PlannedTripWatch.kt.
 */

/** From this far ahead (the time to leave) the main button of a journey plans instead of starting. */
const val PLAN_INSTEAD_OF_START_MINUTES = 60L

/** From this long before leaving the live mechanisms take over (reminder, start); no background check later. */
const val PLANNED_LIVE_TAKEOVER_MINUTES = 15L

/** A time to leave or a delay that moved at least this much is news. */
const val PLANNED_NEWS_MINUTES = 3L

/**
 * A check comes at least this long after the one before: a time to leave that moved later
 * would else bring the check of the same lead again a few minutes on.
 */
const val PLANNED_CHECK_GAP_MINUTES = 10L

/**
 * A job due this short a while ago is taken to run (or to wait for a network) and is left as it
 * is: planning anew on the start of the app (which a job starts too) would else cancel it.
 */
const val PLANNED_DUE_GRACE_MINUTES = 20L

/** The check of the evening before a trip of the next day, local time. */
val PLANNED_EVENING_CHECK: LocalTime = LocalTime.of(20, 0)

/** The checks before leaving, minutes before the time to leave. */
val PLANNED_CHECK_LEADS: List<Long> = listOf(120L, 60L, 30L)

/** What the main button of a journey does: start the live trip, or plan it (see [startAction]). */
enum class StartAction { Start, Plan }

/**
 * [StartAction.Plan] where the time to leave for [journey] (the walk to the first ride included,
 * by the live times, see [plannedLeaveTime]) is more than [PLAN_INSTEAD_OF_START_MINUTES] after
 * [now]; [StartAction.Start] else.
 */
fun startAction(journey: Journey, now: OffsetDateTime): StartAction {
    if (journey.legs.isEmpty()) return StartAction.Start
    val leave = plannedLeaveTime(journey.withLeadWalkOnTime())
    return if (Duration.between(now, leave).seconds > PLAN_INSTEAD_OF_START_MINUTES * 60) StartAction.Plan else StartAction.Start
}

/**
 * The background checks of a trip that leaves at [leaveAt], in order: the evening before at
 * [PLANNED_EVENING_CHECK] (in [zone]), then [PLANNED_CHECK_LEADS] before leaving. None from
 * [PLANNED_LIVE_TAKEOVER_MINUTES] before leaving on. The evening check matters for a trip of
 * the next morning; for a trip planned on its own day it lies behind and is left out by
 * [nextPlannedCheck].
 */
fun plannedCheckTimes(leaveAt: OffsetDateTime, zone: ZoneId): List<OffsetDateTime> {
    val day = leaveAt.atZoneSameInstant(zone).toLocalDate()
    val evening = day.minusDays(1).atTime(PLANNED_EVENING_CHECK).atZone(zone).toOffsetDateTime()
    val leads = PLANNED_CHECK_LEADS.map { leaveAt.minusMinutes(it) }
    val latest = leaveAt.minusMinutes(PLANNED_LIVE_TAKEOVER_MINUTES)
    return (listOf(evening) + leads).filter { !it.isAfter(latest) }.sortedBy { it.toInstant() }
}

/** The next background check of a trip that leaves at [leaveAt] after [now]; null when none is left. */
fun nextPlannedCheck(leaveAt: OffsetDateTime, now: OffsetDateTime, zone: ZoneId): OffsetDateTime? =
    plannedCheckTimes(leaveAt, zone).firstOrNull { it.isAfter(now) }

/**
 * When the background job of [trip] runs next: null (no job, a planned one is cancelled) with
 * the checks switched off ([on] false), for a trip whose start was offered by a notification,
 * and from [PLANNED_LIVE_TAKEOVER_MINUTES] before leaving on (or once it is past).
 */
fun plannedTripNextCheck(trip: PlannedTrip, now: OffsetDateTime, zone: ZoneId, on: Boolean): OffsetDateTime? {
    if (!on || trip.offered) return null
    // Not again within a few minutes of the last check (see PLANNED_CHECK_GAP_MINUTES).
    val after = trip.checkedAt?.plusMinutes(PLANNED_CHECK_GAP_MINUTES)?.takeIf { it.isAfter(now) } ?: now
    return nextPlannedCheck(trip.leaveAt, after, zone)
}

/**
 * What to change of the background jobs of planned trips: [enqueue] the trips whose next check
 * (epoch millis) is new or moved, [cancel] those with a job and no check left (cancelled,
 * started, past, or the checks off), and [scheduled] what is planned afterwards.
 */
data class PlannedWorkChanges(val enqueue: Map<String, Long>, val cancel: Set<String>, val scheduled: Map<String, Long>)

/**
 * The changes from the jobs [scheduled] (trip id to the time of its job) to the next checks of
 * [trips] (see [plannedTripNextCheck]). A job planned for the same time stays as it is, and so
 * does a job of a trip still watched that fell due within [PLANNED_DUE_GRACE_MINUTES]: it runs
 * (or waits for a network) and plans the next itself, so a check that runs is never cancelled by
 * its own trip's rescheduling (the start of the app that a job brings plans anew, too).
 */
fun plannedWorkChanges(scheduled: Map<String, Long>, trips: List<PlannedTrip>, now: OffsetDateTime, zone: ZoneId, on: Boolean): PlannedWorkChanges {
    val wanted = trips.mapNotNull { trip -> plannedTripNextCheck(trip, now, zone, on)?.let { trip.id to it.toInstant().toEpochMilli() } }.toMap()
    val nowMillis = now.toInstant().toEpochMilli()
    val due = scheduled.filter { (id, at) -> id in wanted && at <= nowMillis && at > nowMillis - PLANNED_DUE_GRACE_MINUTES * 60_000 }
    return PlannedWorkChanges(
        enqueue = wanted.filter { (id, at) -> id !in due && scheduled[id] != at },
        cancel = scheduled.keys - wanted.keys,
        scheduled = wanted + due,
    )
}

/**
 * What the traveller was told of a planned trip, to tell only what is new (see [plannedNews]):
 * the time to leave, the delay of the first ride (minutes), the rides that are cancelled (by
 * their place among the rides), the ride whose change broke (null: none), the rides reached by
 * a change only at a run (Sprint), the departure platform of each ride, and the disruption notices.
 */
data class PlannedLook(
    val leaveAt: OffsetDateTime,
    val firstDelay: Long,
    val cancelled: Set<Int> = emptySet(),
    val broken: Int? = null,
    val sprint: Set<Int> = emptySet(),
    val platforms: Map<Int, String> = emptyMap(),
    val notices: Set<String> = emptySet(),
)

/** The look of [journey] as it is now (see [PlannedLook]). */
fun plannedLookOf(journey: Journey): PlannedLook {
    val rides = journey.legs.filter { !it.walking }
    val legs = journey.plausible().legs
    // The place among the rides of the leg [legIndex] of the journey.
    fun rideAt(legIndex: Int): Int = legs.take(legIndex).count { !it.walking }
    val broken = brokenChange(journey)?.rideIndex
    val sprint = journeyChangesOf(journey)
        .filter { it.tightness == Tightness.VeryRisky && it.nextIndex >= 0 }
        .map { rideAt(it.nextIndex) }
        .filter { it != broken }
        .toSet()
    return PlannedLook(
        leaveAt = plannedLeaveTime(journey),
        firstDelay = rides.firstOrNull()?.takeIf { !it.cancelled }?.departureDelayMinutes ?: 0L,
        cancelled = rides.indices.filter { rides[it].cancelled }.toSet(),
        broken = broken,
        sprint = sprint,
        platforms = rides.indices.mapNotNull { i -> rides[i].departurePlatform?.takeIf { it.isNotBlank() }?.let { i to it } }.toMap(),
        notices = rides.flatMapIndexed { i, ride -> alertingWarnings(ride.warnings, false).map { "$i|" + noticeKey(it) } }.toSet(),
    )
}

private fun noticeKey(warning: Warning): String = warning.id ?: (warning.summary + "|" + warning.text).take(160)

/** One piece of news of a planned trip; [rideIndex] the place of its ride among the rides. */
sealed class PlannedNews {
    /** The ride [rideIndex] is cancelled. */
    data class Cancelled(val rideIndex: Int) : PlannedNews()

    /** The change to the ride [rideIndex] can no longer be made. */
    data class Broken(val rideIndex: Int) : PlannedNews()

    /** The change to the ride [rideIndex] can be made only at a run now (Sprint). */
    data class Sprint(val rideIndex: Int) : PlannedNews()

    /** The time to leave moved from [before] to [now]; the first ride is [delay] minutes late. */
    data class Leave(val before: OffsetDateTime, val now: OffsetDateTime, val delay: Long) : PlannedNews()

    /** The first ride is [delay] minutes late (before [before]); the time to leave stays [leaveAt]. */
    data class Delay(val before: Long, val delay: Long, val leaveAt: OffsetDateTime) : PlannedNews()

    /** The ride [rideIndex] leaves from [now] instead of [before]. */
    data class Platform(val rideIndex: Int, val before: String, val now: String) : PlannedNews()

    /** A new disruption notice on the ride [rideIndex]. */
    data class Notice(val rideIndex: Int, val key: String) : PlannedNews()

    /** True for what needs acting soon: a cancelled ride or a broken change. */
    val urgent: Boolean get() = this is Cancelled || this is Broken
}

/**
 * What is new in [now] against what was [told], most pressing first: cancelled rides, a broken
 * change, a change at a run only (Sprint), the time to leave moved by at least
 * [PLANNED_NEWS_MINUTES] (else the delay of the first ride, by as much), another departure
 * platform, new notices. What went away (a ride running again) is no news.
 */
fun plannedNews(told: PlannedLook, now: PlannedLook): List<PlannedNews> {
    val out = mutableListOf<PlannedNews>()
    (now.cancelled - told.cancelled).sorted().forEach { out += PlannedNews.Cancelled(it) }
    if (now.broken != null && now.broken != told.broken && now.broken !in now.cancelled) out += PlannedNews.Broken(now.broken)
    (now.sprint - told.sprint).sorted().filter { it !in now.cancelled }.forEach { out += PlannedNews.Sprint(it) }
    val firstCancelled = 0 in now.cancelled
    if (!firstCancelled) {
        val moved = Duration.between(told.leaveAt, now.leaveAt).toMinutes()
        if (kotlin.math.abs(moved) >= PLANNED_NEWS_MINUTES) {
            out += PlannedNews.Leave(told.leaveAt, now.leaveAt, now.firstDelay)
        } else if (kotlin.math.abs(now.firstDelay - told.firstDelay) >= PLANNED_NEWS_MINUTES) {
            out += PlannedNews.Delay(told.firstDelay, now.firstDelay, now.leaveAt)
        }
    }
    for ((ride, platform) in now.platforms.toSortedMap()) {
        if (ride in now.cancelled) continue
        val before = told.platforms[ride] ?: continue
        if (!samePlatform(before, platform)) out += PlannedNews.Platform(ride, before, platform)
    }
    (now.notices - told.notices).sorted().forEach { key ->
        val ride = key.substringBefore('|').toIntOrNull() ?: return@forEach
        if (ride !in now.cancelled) out += PlannedNews.Notice(ride, key)
    }
    return out
}

/**
 * What [told] becomes once [news] was told of [now]: the parts told take the new state (platforms
 * and notices known before stay known); a time
 * to leave or a delay that moved less than [PLANNED_NEWS_MINUTES] stays as told, so a delay that
 * creeps up minute by minute is told once it adds up.
 */
fun plannedTold(told: PlannedLook, now: PlannedLook, news: List<PlannedNews>): PlannedLook {
    val timeTold = news.any { it is PlannedNews.Leave || it is PlannedNews.Delay }
    return now.copy(
        leaveAt = if (timeTold) now.leaveAt else told.leaveAt,
        firstDelay = if (timeTold) now.firstDelay else told.firstDelay,
        // A platform or a notice that a feed leaves out now and then is not news when it comes back.
        platforms = told.platforms + now.platforms,
        notices = told.notices + now.notices,
    )
}

/**
 * The words of the notification of a planned trip, as format strings (Android's getString
 * formats the same way). See [plannedNewsLines].
 */
data class PlannedWords(
    /** "Losgehen jetzt %1$s statt %2$s" */
    val leaveMoved: String,
    /** "%1$s +%2$d" */
    val late: String,
    /** "%1$s pünktlich" */
    val onTime: String,
    /** "%1$s jetzt +%2$d · Losgehen weiter um %3$s" */
    val delayOnly: String,
    /** "%1$s fällt aus" */
    val cancelled: String,
    /** "Umstieg in %1$s auf %2$s klappt nicht mehr" */
    val broken: String,
    /** " – Plan B: %1$s um %2$s, an %3$s" */
    val planB: String,
    /** " – noch kein Plan B gefunden" */
    val noPlanB: String,
    /** "Umstieg in %1$s auf %2$s jetzt nur noch als Sprint" */
    val sprint: String,
    /** "%1$s fährt von Gleis %2$s statt %3$s" */
    val platform: String,
    /** "%1$s: %2$s" */
    val notice: String,
    /** "Erinnerung jetzt um %1$s" */
    val reminderMoved: String,
)

/**
 * The lines of the notification for [news] about [journey] (as it is now), most pressing first;
 * the first is its title. [planB] the best other way, where one was found for a cancelled ride or
 * a broken change. [remindAt] the new time of the reminder where the time to leave moved and the
 * reminder is still to come (the alarm moves with it). [clock] writes a time.
 */
fun plannedNewsLines(
    news: List<PlannedNews>,
    journey: Journey,
    planB: Journey?,
    words: PlannedWords,
    clock: (OffsetDateTime) -> String,
    remindAt: OffsetDateTime? = null,
): List<String> {
    val rides = journey.legs.filter { !it.walking }
    fun name(index: Int): String = rides.getOrNull(index)?.let { it.line ?: it.product }.orEmpty()
    // Plan B by its first ride that is not one of this journey (after a broken change: the way on).
    val planBText = planB?.rides?.let { other -> other.firstOrNull { r -> rides.none { missSameTrip(it, r) } } ?: other.firstOrNull() }?.let { first ->
        words.planB.format(first.line ?: first.product, clock(first.departure), clock(planB.arrival))
    } ?: words.noPlanB
    var planBTold = false
    fun withPlanB(line: String): String = if (planBTold) line else line + planBText.also { planBTold = true }
    val out = mutableListOf<String>()
    for (item in news) {
        out += when (item) {
            is PlannedNews.Cancelled -> withPlanB(words.cancelled.format(name(item.rideIndex)))
            is PlannedNews.Broken -> withPlanB(words.broken.format(changeStation(rides, item.rideIndex), name(item.rideIndex)))
            is PlannedNews.Sprint -> words.sprint.format(changeStation(rides, item.rideIndex), name(item.rideIndex))
            is PlannedNews.Leave -> {
                val first = name(0)
                val delay = if (item.delay > 0) words.late.format(first, item.delay) else words.onTime.format(first)
                words.leaveMoved.format(clock(item.now), clock(item.before)) + " · " + delay
            }
            is PlannedNews.Delay ->
                if (item.delay > 0) words.delayOnly.format(name(0), item.delay, clock(item.leaveAt)) else words.onTime.format(name(0))
            is PlannedNews.Platform -> words.platform.format(name(item.rideIndex), item.now, item.before)
            is PlannedNews.Notice -> {
                val ride = rides.getOrNull(item.rideIndex)
                val warning = ride?.let { r -> alertingWarnings(r.warnings, false).firstOrNull { item.key == "${item.rideIndex}|" + noticeKey(it) } }
                val text = warning?.let { it.summary.ifEmpty { it.text } }.orEmpty()
                if (text.isEmpty()) continue
                words.notice.format(name(item.rideIndex), text)
            }
        }
    }
    if (remindAt != null && news.any { it is PlannedNews.Leave }) out += words.reminderMoved.format(clock(remindAt))
    return out
}

// The station where the ride [rideIndex] is boarded after a change: where it leaves from.
private fun changeStation(rides: List<Leg>, rideIndex: Int): String =
    rides.getOrNull(rideIndex)?.from?.plainStopName() ?: rides.getOrNull(rideIndex - 1)?.to.orEmpty()

/**
 * The best other way for a planned [journey] with a cancelled ride, of [found] (a search from its
 * start, see PlannedTripWatch): none cancelled, every change works by the live times, not leaving
 * before [now] nor more than [earlierMinutes] before the planned time to leave [leaveAt], not the
 * same rides. Of those the one that gets there first; of those within two minutes of it, the one
 * that leaves last. Null where none is left.
 */
fun plannedPlanB(journey: Journey, leaveAt: OffsetDateTime, found: List<Journey>, now: OffsetDateTime, earlierMinutes: Long = 20): Journey? {
    val earliest = leaveAt.minusMinutes(earlierMinutes)
    val ok = found.filter { option ->
        option.rides.isNotEmpty() && !option.cancelled && option.rides.none { it.cancelled } && option.id != journey.id &&
            !plannedLeaveTime(option).isBefore(now) && !plannedLeaveTime(option).isBefore(earliest) && journeyReachable(option)
    }
    val first = ok.minOfOrNull { it.arrival.toEpochSecond() } ?: return null
    return ok.filter { it.arrival.toEpochSecond() - first <= 120 }.maxByOrNull { plannedLeaveTime(it).toEpochSecond() }
}

/**
 * [trip] with [fresh] live times: the time to leave follows them, and with it the reminder and
 * the start (PlannedTripAlarms sets them by [PlannedTrip.leaveAt]: the alarm moves). A reminder
 * given already comes again where the time to leave moved later by at least
 * [PLANNED_NEWS_MINUTES] and its new time is still ahead of [now].
 */
fun plannedTripRefreshed(trip: PlannedTrip, fresh: Journey, now: OffsetDateTime): PlannedTrip {
    val leave = plannedLeaveTime(fresh)
    val later = Duration.between(trip.leaveAt, leave).toMinutes() >= PLANNED_NEWS_MINUTES
    val again = trip.reminded && later && leave.minusMinutes(trip.leadMinutes.toLong()).isAfter(now)
    return trip.copy(journey = fresh, leaveAt = leave, reminded = trip.reminded && !again)
}

/**
 * The planned trip as stored now ([current]) after a check that began with [checked] and found
 * [fresh]: the live times, the time to leave and the alarms follow them (see
 * [plannedTripRefreshed]), with what was [told] and the Plan B. What changed meanwhile stays: a
 * reminder given or a start offered during the check; a Plan B taken meanwhile keeps the trip
 * as it is (the check was of the way before).
 */
fun plannedTripChecked(current: PlannedTrip, checked: PlannedTrip, fresh: Journey, now: OffsetDateTime, told: PlannedLook, planB: Journey?, planBFor: String?): PlannedTrip =
    if (current.journey.id != checked.journey.id) {
        current
    } else {
        plannedTripRefreshed(current, fresh, now).copy(told = told, planB = planB, planBFor = planBFor, checkedAt = now)
    }

/** [trip] going by its Plan B ("Übernehmen"): its journey, time to leave and a fresh start of what was told; null without one. */
fun plannedTripOnPlanB(trip: PlannedTrip): PlannedTrip? {
    val other = trip.planB ?: return null
    return trip.copy(
        journey = other,
        leaveAt = plannedLeaveTime(other),
        reminded = false,
        offered = false,
        told = plannedLookOf(other),
        planB = null,
        planBFor = null,
    )
}

/**
 * rv78: the Plan B of [trip] has left already at [now] (its first ride departed): "Übernehmen"
 * can no longer go by it, and the trip must not become one in the past (which is cleared away).
 */
fun plannedPlanBGone(trip: PlannedTrip, now: OffsetDateTime): Boolean {
    val first = trip.planB?.rides?.firstOrNull() ?: return false
    return first.departure.isBefore(now)
}

/** [trip] without its Plan B, so the next check searches anew (see plannedPlanBFor). */
fun plannedTripWithoutPlanB(trip: PlannedTrip): PlannedTrip = trip.copy(planB = null, planBFor = null)

/** What a Plan B is needed for in [look]: the cancelled rides, else the broken change; null for neither. */
fun plannedPlanBFor(look: PlannedLook): String? = when {
    look.cancelled.isNotEmpty() -> "c" + look.cancelled.sorted().joinToString(",")
    look.broken != null -> "b" + look.broken
    else -> null
}

/** [look] as JSON (see [plannedLookOf]). */
fun plannedLookJson(look: PlannedLook): JSONObject = JSONObject()
    .put("leave", look.leaveAt.toString())
    .put("delay", look.firstDelay)
    .put("cancelled", JSONArray(look.cancelled.sorted()))
    .putOpt("broken", look.broken)
    .put("sprint", JSONArray(look.sprint.sorted()))
    .put("platforms", JSONObject().apply { look.platforms.forEach { (k, v) -> put(k.toString(), v) } })
    .put("notices", JSONArray(look.notices.sorted()))

/** The look stored as [json]; null where it is broken. */
fun plannedLookOf(json: JSONObject?): PlannedLook? {
    if (json == null) return null
    return try {
        fun ints(name: String): Set<Int> = json.optJSONArray(name)?.let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() }.orEmpty()
        val platforms = json.optJSONObject("platforms")?.let { p -> p.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to p.getString(k) } }.toMap() }.orEmpty()
        PlannedLook(
            leaveAt = OffsetDateTime.parse(json.getString("leave")),
            firstDelay = json.optLong("delay"),
            cancelled = ints("cancelled"),
            broken = if (json.has("broken")) json.getInt("broken") else null,
            sprint = ints("sprint"),
            platforms = platforms,
            notices = json.optJSONArray("notices")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty(),
        )
    } catch (e: Exception) {
        null
    }
}
