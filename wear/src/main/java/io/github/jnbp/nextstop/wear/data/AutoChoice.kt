package io.github.jnbp.nextstop.wear.data

// Twin of app/src/main/java/io/github/jnbp/nextstop/data/AutoChoice.kt – keep in sync: the watch's automatic
// tile and complication decide exactly like the phone's automatic widget (checked by AutoChoiceTwinTest).

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * What the automatic widget shows: one pure decision from what is known right now.
 *
 * Kept free of Android and of the other types of the app (only Kotlin and java.time), so the
 * watch can take this file as it is (copy it to wear/.../data/ and change the package) for its
 * automatic tile and complication; the callers turn their own places, stops and appointments
 * into the small input types below. Tested in AutoChoiceTest.
 *
 * The order, first match wins:
 *  1. a followed trip;
 *  2. an appointment whose leave time is within [AUTO_APPOINTMENT_SOON_MINUTES];
 *  3. a habit: a way the user took (or searched from here) on at least [HABIT_MIN_DAYS] days of
 *     the same kind (weekday or weekend) around this time of day, from near here; a way saved
 *     in "Meine Wege" needs one such day;
 *  4. at a stop: within [AUTO_AT_STOP_METERS] of the nearest stop;
 *  5. on weekday mornings and evenings the way to work or home (not to where one already is);
 *  6. an appointment whose leave time is within [AUTO_APPOINTMENT_MINUTES];
 *  7. near home: the departures at the nearest stop;
 *  8. else the departures nearby.
 * Rules that need to know where the user is only use a position that is fresh
 * ([AUTO_POSITION_FRESH_MILLIS]) and precise enough for them; without one they are left out,
 * and the departures nearby still come from the last known position (as before).
 */

/** A point on the earth. */
data class AutoPoint(val latitude: Double, val longitude: Double)

/** Where the user is: when it was taken (epoch ms, 0 unknown) and how precise, where known. */
data class AutoPosition(val point: AutoPoint, val at: Long, val accuracyMeters: Float? = null)

/** The next appointment: its start and when to leave for it (null where no way was found). */
data class AutoAppointment(val begin: Long, val leaveAt: Long?)

/** The stop nearest to the user, with its distance where the provider gave one. */
data class AutoStop(val name: String, val point: AutoPoint?, val distanceMeters: Int? = null)

/**
 * One way the user took or looked up: [routeKey] names the way (its destination), [start]
 * where it began, [at] when (epoch ms), [end] where it leads, where known.
 */
data class AutoRouteUse(val routeKey: String, val start: AutoPoint, val at: Long, val end: AutoPoint? = null)

/** A way saved in "Meine Wege": [routeKey] as in [AutoRouteUse], [start] where it begins. */
data class AutoSavedRoute(val routeKey: String, val start: AutoPoint?)

/** All the automatic widget decides from. [zone] gives the weekday and the time of day. */
data class AutoInputs(
    val now: Long,
    val zone: ZoneId,
    val tripRunning: Boolean = false,
    val appointment: AutoAppointment? = null,
    val home: AutoPoint? = null,
    val work: AutoPoint? = null,
    val position: AutoPosition? = null,
    val nearestStop: AutoStop? = null,
    val uses: List<AutoRouteUse> = emptyList(),
    val saved: List<AutoSavedRoute> = emptyList(),
)

/** What the automatic widget shows. */
enum class AutoKind { Trip, Appointment, Habit, AtStop, ToWork, ToHome, NearHome, Nearby }

/**
 * The decision: [kind], the way of a habit ([routeKey]), and [soon] for an appointment whose
 * leave time is close (shown more prominently).
 */
data class AutoDecision(val kind: AutoKind, val routeKey: String? = null, val soon: Boolean = false)

const val AUTO_APPOINTMENT_SOON_MINUTES = 60L
const val AUTO_APPOINTMENT_MINUTES = 120L
const val HABIT_START_METERS = 400.0
const val HABIT_WINDOW_MINUTES = 45
const val HABIT_MIN_DAYS = 2
const val HABIT_MAX_AGE_DAYS = 56L
const val AUTO_AT_STOP_METERS = 150.0
const val AUTO_NEAR_HOME_METERS = 500.0
const val AUTO_POSITION_FRESH_MILLIS = 15 * 60_000L
val COMMUTE_MORNING_HOURS = 5..10
val COMMUTE_EVENING_HOURS = 15..20

/**
 * What to show now. Kinds in [skip] are passed over (a choice whose content could not be
 * loaded, such as a habit without a connection, so the next one is taken).
 */
fun decideAuto(inputs: AutoInputs, skip: Set<AutoKind> = emptySet()): AutoDecision {
    fun allowed(kind: AutoKind) = kind !in skip
    val now = inputs.now
    val fresh = autoFreshPosition(inputs.position, now)
    if (inputs.tripRunning && allowed(AutoKind.Trip)) return AutoDecision(AutoKind.Trip)

    val leaveIn = inputs.appointment?.let { appointmentLeaveMinutes(it, now) }
    if (leaveIn != null && leaveIn <= AUTO_APPOINTMENT_SOON_MINUTES && allowed(AutoKind.Appointment)) {
        return AutoDecision(AutoKind.Appointment, soon = true)
    }
    if (allowed(AutoKind.Habit)) {
        habitRoute(inputs, fresh)?.let { return AutoDecision(AutoKind.Habit, routeKey = it) }
    }
    if (allowed(AutoKind.AtStop) && atStop(fresh, inputs.nearestStop)) return AutoDecision(AutoKind.AtStop)
    commuteKind(inputs, fresh)?.takeIf { allowed(it) }?.let { return AutoDecision(it) }
    if (leaveIn != null && leaveIn <= AUTO_APPOINTMENT_MINUTES && allowed(AutoKind.Appointment)) {
        return AutoDecision(AutoKind.Appointment)
    }
    val home = inputs.home
    if (allowed(AutoKind.NearHome) && fresh != null && home != null &&
        autoDistanceMeters(fresh.point, home) <= AUTO_NEAR_HOME_METERS + accuracyOf(fresh)
    ) {
        return AutoDecision(AutoKind.NearHome)
    }
    return AutoDecision(AutoKind.Nearby)
}

/**
 * Minutes until leaving for [appointment] (its start where no way is known); null once it
 * has begun. A leave time just passed still counts as now, while the appointment is ahead.
 */
internal fun appointmentLeaveMinutes(appointment: AutoAppointment, now: Long): Long? {
    if (appointment.begin <= now) return null
    val leave = appointment.leaveAt ?: appointment.begin
    return ((leave - now) / 60_000L).coerceAtLeast(0L)
}

/** The position when it is fresh and its time known; else null. */
internal fun autoFreshPosition(position: AutoPosition?, now: Long): AutoPosition? =
    position?.takeIf { it.at > 0L && now - it.at in -60_000L..AUTO_POSITION_FRESH_MILLIS }

private fun accuracyOf(position: AutoPosition): Double = (position.accuracyMeters ?: 0f).toDouble().coerceAtLeast(0.0)

/** True within [AUTO_AT_STOP_METERS] of the nearest stop, with a position precise enough to say so. */
internal fun atStop(position: AutoPosition?, stop: AutoStop?): Boolean {
    if (position == null || stop == null) return false
    if (accuracyOf(position) > AUTO_AT_STOP_METERS) return false
    val distance = stop.point?.let { autoDistanceMeters(position.point, it) } ?: stop.distanceMeters?.toDouble() ?: return false
    return distance <= AUTO_AT_STOP_METERS
}

/**
 * Weekday mornings to work and evenings home, when both places are saved. Where the user
 * is known to be at the destination already (in the morning at work, in the evening at
 * home) there is no way to show; without a fresh position it goes by the time of day.
 */
internal fun commuteKind(inputs: AutoInputs, fresh: AutoPosition?): AutoKind? {
    val home = inputs.home ?: return null
    val work = inputs.work ?: return null
    val time = ZonedDateTime.ofInstant(Instant.ofEpochMilli(inputs.now), inputs.zone)
    if (weekend(time.dayOfWeek)) return null
    val morning = time.hour in COMMUTE_MORNING_HOURS
    val evening = time.hour in COMMUTE_EVENING_HOURS
    if (!morning && !evening) return null
    val slack = fresh?.let { accuracyOf(it) } ?: 0.0
    val nearHome = fresh != null && autoDistanceMeters(fresh.point, home) <= AUTO_NEAR_HOME_METERS + slack
    val nearWork = fresh != null && autoDistanceMeters(fresh.point, work) <= AUTO_NEAR_HOME_METERS + slack
    return when {
        morning && nearWork -> null
        evening && nearHome -> null
        morning -> AutoKind.ToWork
        else -> AutoKind.ToHome
    }
}

/**
 * The way the user usually takes from here at about this time: the uses that started within
 * [HABIT_START_METERS], on a day of the same kind (weekday or weekend) but not today, within
 * [HABIT_WINDOW_MINUTES] of this time of day and at most [HABIT_MAX_AGE_DAYS] ago, counted by
 * days per way. A way counts from [HABIT_MIN_DAYS] days, a saved one ("Meine Wege") that
 * starts near here from one. Ways that lead to where the user is are left out. The way with
 * the most days wins, then the one used last. Null without a fresh, precise enough position.
 */
internal fun habitRoute(inputs: AutoInputs, fresh: AutoPosition?): String? {
    val position = fresh ?: return null
    if (accuracyOf(position) > HABIT_START_METERS) return null
    val nowTime = ZonedDateTime.ofInstant(Instant.ofEpochMilli(inputs.now), inputs.zone)
    val today = nowTime.toLocalDate()
    val nowMinute = nowTime.hour * 60 + nowTime.minute
    val weekendNow = weekend(nowTime.dayOfWeek)
    val oldest = inputs.now - HABIT_MAX_AGE_DAYS * 24 * 60 * 60_000L
    val matching = inputs.uses.filter { use ->
        if (use.at < oldest || use.at > inputs.now) return@filter false
        if (autoDistanceMeters(use.start, position.point) > HABIT_START_METERS) return@filter false
        val end = use.end
        if (end != null && autoDistanceMeters(end, position.point) <= HABIT_START_METERS) return@filter false
        val time = ZonedDateTime.ofInstant(Instant.ofEpochMilli(use.at), inputs.zone)
        if (minutesApart(time.hour * 60 + time.minute, nowMinute) > HABIT_WINDOW_MINUTES) return@filter false
        // The day is that of the use moved to this time of day, so 23:50 counts for 00:10 of the next day.
        val day = alignedDay(use.at, nowMinute, inputs.zone)
        day != today && weekend(day.dayOfWeek) == weekendNow
    }
    if (matching.isEmpty()) return null
    val savedHere = inputs.saved
        .filter { saved -> saved.start == null || autoDistanceMeters(saved.start, position.point) <= HABIT_START_METERS }
        .map { it.routeKey }
        .toSet()
    return matching.groupBy { it.routeKey }
        .map { (key, uses) ->
            val days = uses.map { alignedDay(it.at, nowMinute, inputs.zone) }.toSet().size
            Triple(key, days, uses.maxOf { it.at })
        }
        .filter { (key, days, _) -> days >= HABIT_MIN_DAYS || (days >= 1 && key in savedHere) }
        .sortedWith(compareByDescending<Triple<String, Int, Long>> { it.second }.thenByDescending { it.third })
        .firstOrNull()
        ?.first
}

/** The day of the moment [at], moved the short way to the time of day [minuteOfDay]. */
private fun alignedDay(at: Long, minuteOfDay: Int, zone: ZoneId): LocalDate {
    val time = ZonedDateTime.ofInstant(Instant.ofEpochMilli(at), zone)
    var shift = minuteOfDay - (time.hour * 60 + time.minute)
    if (shift > 12 * 60) shift -= 24 * 60
    if (shift < -12 * 60) shift += 24 * 60
    return time.plusMinutes(shift.toLong()).toLocalDate()
}

/** Minutes between two times of day, the short way round midnight. */
internal fun minutesApart(a: Int, b: Int): Int {
    val difference = abs(a - b) % (24 * 60)
    return min(difference, 24 * 60 - difference)
}

private fun weekend(day: DayOfWeek) = day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY

/** The distance between two points in metres (haversine; plenty for a few hundred metres). */
fun autoDistanceMeters(a: AutoPoint, b: AutoPoint): Double {
    val radius = 6_371_000.0
    val lat1 = Math.toRadians(a.latitude)
    val lat2 = Math.toRadians(b.latitude)
    val dLat = lat2 - lat1
    val dLon = Math.toRadians(b.longitude - a.longitude)
    val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * radius * asin(sqrt(h.coerceIn(0.0, 1.0)))
}
