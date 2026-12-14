package io.github.jnbp.nextstop.wear.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * What the watch puts into decideAuto (the twin of the phone's choice in AutoChoice.kt) besides
 * what it knows itself: the next appointment and the habits of the phone. The ways the user took
 * stay on the phone (RouteUseLog there); it sends only a short summary of them ([SyncedHabit],
 * key "habits" of the places), which [habitUses] and [habitSaved] turn back into the uses and
 * saved ways decideAuto counts. Tested in AutoWatchInputsTest.
 */

/**
 * One habit of the phone: the way to [target] (shown as [label]) started near [start] (rounded to
 * about 100 m) at about [minuteOfDay] on [days] different days of one kind ([weekend] or not),
 * the last time at [lastAt] (epoch ms); [saved] when it is a way of "Meine Wege" from there.
 */
data class SyncedHabit(
    val start: AutoPoint,
    val target: Place,
    val label: String,
    val minuteOfDay: Int,
    val weekend: Boolean,
    val days: Int,
    val saved: Boolean,
    val lastAt: Long,
)

/** The next appointment with a location that has not started yet; null when there is none. */
fun nextAppointment(list: List<SyncedAppointment>, now: Long): SyncedAppointment? =
    list.filter { it.begin >= now && it.location.isNotBlank() }.minByOrNull { it.begin }

/**
 * The uses decideAuto counts for [habits]: per habit one use on each of its [SyncedHabit.days]
 * days, at its time of day, on the latest days of its kind before today (from the day it was
 * last taken on), no older than HABIT_MAX_AGE_DAYS. The key of a way is the id of its target,
 * as on the phone.
 */
fun habitUses(habits: List<SyncedHabit>, now: Long, zone: ZoneId): List<AutoRouteUse> {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val oldest = today.minusDays(HABIT_MAX_AGE_DAYS - 1)
    return habits.flatMap { habit ->
        val end = targetPoint(habit)
        val last = Instant.ofEpochMilli(habit.lastAt).atZone(zone).toLocalDate()
        var day = if (habit.lastAt in 1 until now && last < today) last else today.minusDays(1)
        val uses = ArrayList<AutoRouteUse>()
        while (uses.size < habit.days && !day.isBefore(oldest)) {
            if (isWeekend(day) == habit.weekend) {
                val at = day.atStartOfDay(zone).plusMinutes(habit.minuteOfDay.toLong()).toInstant().toEpochMilli()
                uses += AutoRouteUse(habit.target.id, habit.start, at, end)
            }
            day = day.minusDays(1)
        }
        uses
    }
}

/** The ways of "Meine Wege" among [habits], from where each starts. */
fun habitSaved(habits: List<SyncedHabit>): List<AutoSavedRoute> =
    habits.filter { it.saved }.map { AutoSavedRoute(it.target.id, it.start) }.distinct()

/** The habit of the way [key] (the one taken last), for its target and label. */
fun habitOf(habits: List<SyncedHabit>, key: String): SyncedHabit? =
    habits.filter { it.target.id == key }.maxByOrNull { it.lastAt }

private fun targetPoint(habit: SyncedHabit): AutoPoint? {
    val lat = habit.target.latitude ?: return null
    val lon = habit.target.longitude ?: return null
    return AutoPoint(lat, lon)
}

private fun isWeekend(day: LocalDate) = day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY
