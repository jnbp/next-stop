package io.github.jnbp.nextstop.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.json.JSONArray
import org.json.JSONObject

/*
 * rv88plan: recurring trips ("Wiederholen") on a saved route: on [PlannedRepeat.days] at
 * [PlannedRepeat.time], to depart at or to arrive by. The app plans the next occurrence by
 * itself as a planned trip (with its reminder, start and background checks), from the evening
 * before on: when the app opens in the foreground, or in the planned-check job of that evening
 * (battery rule). "Diesmal nicht" leaves out the next occurrence only. Pure; the planning
 * itself runs in ui/PlannedRepeats.kt.
 */

/** Whether the time of a recurring trip is when to depart or by when to arrive. The names are stored. */
enum class RepeatAnchor { Depart, Arrive }

/**
 * A recurring trip from [from] to [to] on [days] at [time] (local, the device's zone) to depart
 * at or arrive by ([anchor]). [skip] the one day left out ("Diesmal nicht"); [plannedUpTo] the
 * last day planned already (never planned twice, also after its planned trip was cancelled).
 */
data class PlannedRepeat(
    val from: Stop,
    val to: Stop,
    val days: Set<DayOfWeek>,
    val time: LocalTime,
    val anchor: RepeatAnchor = RepeatAnchor.Depart,
    val skip: LocalDate? = null,
    val plannedUpTo: LocalDate? = null,
) {
    /** The saved route it belongs to (see routeId); one recurring trip per route. */
    val id: String get() = routeId(from, to)
}

/**
 * The occurrence of [repeat] on [date] in [zone]. A time in the gap of the clock change in spring
 * moves on by the length of the gap (02:30 is 03:30 that day); in the hour that comes twice in
 * autumn the first counts.
 */
fun repeatOccurrence(repeat: PlannedRepeat, date: LocalDate, zone: ZoneId): ZonedDateTime =
    ZonedDateTime.of(date, repeat.time, zone)

/**
 * The next occurrence of [repeat] after [now] that is still to plan: on one of its days, not the
 * day left out, after the last day planned, and more than [PLANNED_LIVE_TAKEOVER_MINUTES] ahead
 * (closer than that, starting it is the user's). Null without days.
 */
fun nextRepeatOccurrence(repeat: PlannedRepeat, now: OffsetDateTime, zone: ZoneId): ZonedDateTime? {
    if (repeat.days.isEmpty()) return null
    val earliest = now.plusMinutes(PLANNED_LIVE_TAKEOVER_MINUTES)
    val today = now.atZoneSameInstant(zone).toLocalDate()
    for (offset in 0L..15L) {
        val date = today.plusDays(offset)
        if (date.dayOfWeek !in repeat.days || date == repeat.skip) continue
        if (repeat.plannedUpTo != null && !date.isAfter(repeat.plannedUpTo)) continue
        val occurrence = repeatOccurrence(repeat, date, zone)
        if (occurrence.toOffsetDateTime().isAfter(earliest)) return occurrence
    }
    return null
}

/** From when [occurrence] is planned: the evening before, at the time of the evening check. */
fun repeatPlanFrom(occurrence: ZonedDateTime): ZonedDateTime =
    ZonedDateTime.of(occurrence.toLocalDate().minusDays(1), PLANNED_EVENING_CHECK, occurrence.zone)

/** The occurrence of [repeat] to plan at [now], if one is due (see [repeatPlanFrom]); null else. */
fun repeatDue(repeat: PlannedRepeat, now: OffsetDateTime, zone: ZoneId): ZonedDateTime? {
    val next = nextRepeatOccurrence(repeat, now, zone) ?: return null
    return next.takeIf { !now.isBefore(repeatPlanFrom(it).toOffsetDateTime()) }
}

/**
 * When the background job plans the next occurrence of [repeat]: the evening before it (in the
 * past where it is due already). Null where nothing is left.
 */
fun repeatWorkAt(repeat: PlannedRepeat, now: OffsetDateTime, zone: ZoneId): OffsetDateTime? =
    nextRepeatOccurrence(repeat, now, zone)?.let { repeatPlanFrom(it).toOffsetDateTime() }

/** [repeat] with its next occurrence left out ("Diesmal nicht"); as it is without one. */
fun repeatSkipNext(repeat: PlannedRepeat, now: OffsetDateTime, zone: ZoneId): PlannedRepeat {
    val next = nextRepeatOccurrence(repeat, now, zone) ?: return repeat
    return repeat.copy(skip = next.toLocalDate())
}

/**
 * The journey of [found] (a search at [at]) for an occurrence: none cancelled and every change
 * works by the live times; to depart at [at] the first that leaves from then on (the walk to
 * the first ride included), to arrive by [at] the last that leaves and arrives in time.
 */
fun repeatJourney(found: List<Journey>, at: OffsetDateTime, anchor: RepeatAnchor): Journey? {
    val ok = found.filter { option ->
        option.legs.isNotEmpty() && option.rides.isNotEmpty() && !option.cancelled && option.rides.none { it.cancelled } && journeyReachable(option)
    }
    return when (anchor) {
        RepeatAnchor.Depart -> ok.filter { !plannedLeaveTime(it).isBefore(at) }
            .minWithOrNull(compareBy<Journey>({ plannedLeaveTime(it).toInstant() }, { it.arrival.toInstant() }))
        RepeatAnchor.Arrive -> ok.filter { !it.arrival.isAfter(at) }
            .maxWithOrNull(compareBy<Journey>({ plannedLeaveTime(it).toInstant() }, { -it.arrival.toEpochSecond() }))
    }
}

/**
 * The days of a recurring trip in short: [everyDay] for all seven, runs of three days or more
 * from Monday on as "Mo–Fr", the rest one by one ("Sa, So"). [short] names a day.
 */
fun repeatDaysText(days: Set<DayOfWeek>, short: (DayOfWeek) -> String, everyDay: String): String {
    if (days.size == 7) return everyDay
    val sorted = days.sortedBy { it.value }
    val runs = mutableListOf<MutableList<DayOfWeek>>()
    for (day in sorted) {
        val last = runs.lastOrNull()
        if (last != null && last.last().value + 1 == day.value) last += day else runs += mutableListOf(day)
    }
    return runs.joinToString(", ") { run ->
        if (run.size >= 3) short(run.first()) + "–" + short(run.last()) else run.joinToString(", ") { short(it) }
    }
}

/** [repeats] as JSON text. */
fun plannedRepeatsJson(repeats: List<PlannedRepeat>): String = JSONArray().apply {
    repeats.forEach { repeat ->
        put(
            JSONObject()
                .put("from", keptStopJson(repeat.from))
                .put("to", keptStopJson(repeat.to))
                .put("days", JSONArray(repeat.days.sortedBy { it.value }.map { it.name }))
                .put("time", repeat.time.toString())
                .put("anchor", repeat.anchor.name)
                .putOpt("skip", repeat.skip?.toString())
                .putOpt("upTo", repeat.plannedUpTo?.toString()),
        )
    }
}.toString()

/** The recurring trips stored as [text]; broken entries are left out. */
fun plannedRepeatsOf(text: String?): List<PlannedRepeat> {
    if (text.isNullOrEmpty()) return emptyList()
    return try {
        val list = JSONArray(text)
        (0 until list.length()).mapNotNull { index ->
            try {
                val json = list.getJSONObject(index)
                val days = json.optJSONArray("days")?.let { a -> (0 until a.length()).mapNotNull { i -> DayOfWeek.values().firstOrNull { it.name == a.optString(i) } } }.orEmpty()
                PlannedRepeat(
                    from = keptStopOf(json.getJSONObject("from")),
                    to = keptStopOf(json.getJSONObject("to")),
                    days = days.toSet(),
                    time = LocalTime.parse(json.getString("time")),
                    anchor = RepeatAnchor.values().firstOrNull { it.name == json.optString("anchor") } ?: RepeatAnchor.Depart,
                    skip = json.optString("skip").takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it) },
                    plannedUpTo = json.optString("upTo").takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it) },
                )
            } catch (e: Exception) {
                null
            }
        }
    } catch (e: Exception) {
        emptyList()
    }
}

/**
 * When the background job of a recurring trip is to run (epoch millis), with [workAt] the
 * evening before its next occurrence (see [repeatWorkAt]) and [stored] the time of the job
 * planned already: ahead, at [workAt]; due already, a job planned already (a retry, one waiting
 * for a network) stays, else at once ([nowMillis]). Null where nothing is left.
 */
fun repeatJobAt(workAt: OffsetDateTime?, stored: Long?, nowMillis: Long): Long? {
    val at = workAt?.toInstant()?.toEpochMilli() ?: return null
    if (at > nowMillis) return at
    if (stored != null && stored >= at) return stored
    return nowMillis
}

/** [repeat] with "Diesmal nicht" taken back: its day can be planned again. */
fun repeatUnskipped(repeat: PlannedRepeat): PlannedRepeat {
    val skip = repeat.skip ?: return repeat
    val upTo = repeat.plannedUpTo?.takeIf { it.isBefore(skip) } ?: repeat.plannedUpTo?.let { skip.minusDays(1) }
    return repeat.copy(skip = null, plannedUpTo = upTo)
}

/**
 * rv88plan review: whether [trips] hold the trip of [id] for its occurrence on [day] already
 * (the key of a recurring trip and a day: a day is never planned twice, also where "Doch fahren"
 * opened days planned already, or the foreground and the evening job meet).
 */
fun repeatDayPlanned(trips: List<PlannedTrip>, id: String, day: LocalDate): Boolean =
    trips.any { it.repeatId == id && it.repeatDay == day }

/**
 * Whether [occurrence], found due for a recurring trip before a search, is still to plan by
 * [current] (the recurring trip as stored after the search; null: stopped meanwhile): not left
 * out, changed or stopped while the search ran.
 */
fun repeatStillDue(current: PlannedRepeat?, occurrence: ZonedDateTime, now: OffsetDateTime, zone: ZoneId): Boolean =
    current != null && repeatDue(current, now, zone)?.toInstant() == occurrence.toInstant()

/** The day left out of [repeat] while its trip that day is still ahead ("Doch fahren" makes sense); null else. */
fun repeatSkipShown(repeat: PlannedRepeat, now: OffsetDateTime, zone: ZoneId): LocalDate? =
    repeat.skip?.takeIf { repeatOccurrence(repeat, it, zone).toOffsetDateTime().isAfter(now) }
