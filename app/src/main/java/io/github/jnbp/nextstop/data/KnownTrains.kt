package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap

/*
 * What was known live of a long-distance train, by its number. The same train comes in several
 * copies: two feeds of Transitous (one with live times, one without), and HAFAS. A copy without
 * live times showed the timetable although another copy, or an answer a few minutes before, knew
 * the train to be an hour late: it stood there as gone, no search offered it, and every time after
 * it was wrong. Here each live answer of a source is noted by the number of the train; a ride of
 * the same number at the same stop and planned minute without live times of its own takes it (see
 * withRunLives). Only the sources' own answers are noted, never what was taken from here.
 * Kept in memory only, no request.
 */
object KnownTrains {
    /** An answer is taken for any delay while it is this young; longer only for a train known to be late. */
    const val FRESH_MILLIS = 10L * 60 * 1000

    /** A known delay is forgotten after this: the timetable is no better then, but neither is the delay. */
    const val KEEP_MILLIS = 60L * 60 * 1000

    /** A train at least this late is looked for behind the start of a search, and kept over KEEP_MILLIS. */
    const val LATE_SECONDS = 5L * 60

    // The start of a search is the station of a run within this (as RideKindCheck.STATION_METERS).
    private const val STATION_METERS = 400.0

    // At most so many answers of one number (its days and copies), and so many numbers.
    private const val MAX_ANSWERS = 6
    private const val MAX_TRAINS = 300

    /** A live answer about a train: [run], from HAFAS ([hafas]) or Transitous; [old] where it is past FRESH_MILLIS. */
    data class Known(val run: RunLive, val hafas: Boolean, val old: Boolean = false) {
        /** True where the departure [ride] shows is the one of this answer. */
        fun explains(ride: Leg): Boolean = run.stops.any { it.departure != null && it.plannedDeparture == ride.plannedDeparture && it.departure == ride.departure }
    }

    /** A late train at a station: its [number], when it was [planned] to leave and when it does ([departure]). */
    data class LateRun(val number: String, val planned: OffsetDateTime, val departure: OffsetDateTime)

    private val trains = ConcurrentHashMap<String, List<Known>>()

    /** Notes the live answer [run] about the train named [line]; nothing for any other line or an empty answer. */
    fun note(line: String?, run: RunLive, hafas: Boolean) {
        val number = kindCheckNumber(line) ?: return
        if (run.stops.isEmpty()) return
        if (trains.size >= MAX_TRAINS && !trains.containsKey(number)) {
            trains.entries.removeIf { entry -> entry.value.all { run.atMillis - it.run.atMillis > KEEP_MILLIS } }
            if (trains.size >= MAX_TRAINS) trains.clear()
        }
        trains.compute(number) { _, before ->
            // An older answer stays only for the stops (or the day) the new one says nothing about.
            // A delay it only carried on (see LiveStop.carried) takes the place of another one carried on, never of a prognosis.
            fun planned(stop: LiveStop) = (stop.plannedDeparture ?: stop.plannedArrival)?.toInstant()
            val told = run.stops.mapNotNullTo(HashSet()) { planned(it) }
            val foretold = run.stops.filterNot { it.carried }.mapNotNullTo(HashSet()) { planned(it) }
            val kept = before.orEmpty().filter { old ->
                run.atMillis - old.run.atMillis <= KEEP_MILLIS && old.run.stops.any { planned(it) !in if (it.carried) told else foretold }
            }
            (listOf(Known(run, hafas)) + kept).take(MAX_ANSWERS)
        }
    }

    /** Notes the long-distance rides of [journeys] that came with live times from their source, at [atMillis]. */
    fun noteJourneys(journeys: List<Journey>, hafas: Boolean, atMillis: Long = System.currentTimeMillis()) {
        journeys.asSequence().flatMap { it.legs }
            .filter { !it.walking && it.realtime && !it.cancelled && it.product == "express" }
            .distinctBy { listOf(it.tripId, it.plannedDeparture, it.plannedArrival) }
            .forEach { note(it.line, RunLive(liveStopsOfRide(it), wholeRun = false, atMillis = atMillis), hafas) }
    }

    /** Notes the long-distance trains of a board that came with live times, at [atMillis]. */
    fun noteDepartures(departures: List<Departure>, hafas: Boolean, atMillis: Long = System.currentTimeMillis()) {
        for (run in departures) {
            if (run.cancelled || run.additional || run.product != "express") continue
            val stop = liveStopOf(run, null)?.takeIf { it.place != null } ?: continue
            note(run.line, RunLive(listOf(stop), wholeRun = false, atMillis = atMillis), hafas)
        }
    }

    /**
     * What is known live of the train [leg] where it is boarded: the newest answer about its
     * number at that stop and planned minute. Up to FRESH_MILLIS any; up to KEEP_MILLIS only one
     * that knows the train late, as "on time" that old says nothing. Null where none is.
     */
    fun of(leg: Leg, nowMillis: Long = System.currentTimeMillis()): Known? {
        if (leg.walking || leg.product != "express") return null
        val planned = leg.plannedDeparture ?: leg.departure
        val answers = trains[kindCheckNumber(leg.line) ?: return null] ?: return null
        val told = answers.mapNotNull { known ->
            known.run.stops.firstOrNull { it.departure != null && sameLiveStop(it, leg.fromPlace?.position, leg.from, planned) { s -> s.plannedDeparture } }?.let { known to it }
        }
        // A fresh prognosis for this very stop before a delay only carried on to it.
        val (known, stop) = told.firstOrNull { (known, stop) -> !stop.carried && nowMillis - known.run.atMillis <= FRESH_MILLIS } ?: told.firstOrNull() ?: return null
        val age = nowMillis - known.run.atMillis
        return when {
            age <= FRESH_MILLIS -> known
            age <= KEEP_MILLIS && delayOf(stop) >= LATE_SECONDS -> known.copy(old = true)
            else -> null
        }
    }

    /** True where the live times [ride] shows are those of an answer older than KEEP_MILLIS: too old for [of], but still on screen. */
    fun outlived(ride: Leg, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (ride.walking || ride.product != "express") return false
        val answers = trains[kindCheckNumber(ride.line) ?: return false] ?: return false
        return answers.any { it.explains(ride) && nowMillis - it.run.atMillis > KEEP_MILLIS }
    }

    /**
     * The late trains at the station at [place] that a search from [asked] on misses by the
     * timetable: planned to leave before it, leaving after it by the newest answer known. By
     * planned time.
     */
    fun lateAt(place: Pair<Double, Double>, asked: OffsetDateTime, nowMillis: Long = System.currentTimeMillis()): List<LateRun> =
        trains.entries.flatMap { (number, answers) ->
            answers.asSequence()
                .filter { nowMillis - it.run.atMillis <= KEEP_MILLIS }
                .flatMap { known -> known.run.stops.map { it to (it.carried || nowMillis - known.run.atMillis > FRESH_MILLIS) } }
                .filter { (stop, _) -> stop.plannedDeparture != null && stop.place?.let { spotMeters(place, it) <= STATION_METERS } == true }
                // As in [of]: a fresh prognosis for this stop first, else the newest.
                .sortedBy { (_, weak) -> weak }
                .map { it.first }
                // The newest answer about each day's run stands for it.
                .distinctBy { it.plannedDeparture!!.toEpochSecond() / 60 }
                .filter { it.departure != null && !it.cancelled && delayOf(it) >= LATE_SECONDS && it.plannedDeparture!!.isBefore(asked) && !it.departure.isBefore(asked) }
                .map { LateRun(number, it.plannedDeparture!!, it.departure!!) }
                .toList()
        }.sortedBy { it.planned.toInstant() }

    /** Forgets everything; for tests. */
    fun clear() = trains.clear()

    private fun delayOf(stop: LiveStop): Long =
        if (stop.plannedDeparture == null || stop.departure == null) 0L else Duration.between(stop.plannedDeparture, stop.departure).seconds
}

/** The stops of [leg], a ride with live times of its source, as live stops: where it is boarded, those on the way, where it is left. */
internal fun liveStopsOfRide(leg: Leg): List<LiveStop> {
    val board = LiveStop(
        leg.fromPlace?.position, leg.from, null, null, leg.plannedDeparture ?: leg.departure, leg.departure,
        platform = leg.departurePlatform, plannedPlatform = leg.plannedDeparturePlatform,
    )
    val alight = LiveStop(
        leg.toPlace?.position, leg.to, leg.plannedArrival ?: leg.arrival, leg.arrival, null, null,
        arrivalPlatform = leg.arrivalPlatform, plannedArrivalPlatform = leg.plannedArrivalPlatform,
    )
    return listOf(board) + liveStopsOf(leg.stopovers) + alight
}

/*
 * Late trains in a search. A search from now on at a provider that knows a train by its timetable
 * alone does not find one planned an hour ago that has not left yet (RJ 383, Berlin Hbf, planned
 * 13:28, on the board for 14:40 at 14:22). The late trains of the station are known from its HAFAS
 * board or from KnownTrains; they are searched for at their planned time and taken in with their
 * live times. Pure logic here, the requests are in RoutingSource.
 */

/** How long before the start of a search a late train may have been planned. */
const val LATE_WINDOW_MINUTES = 120L

/** At most so many searches for late trains beside one search; those planned within LATE_JOIN_MINUTES share one. */
const val MAX_LATE_SEARCHES = 3
private const val LATE_JOIN_MINUTES = 5L

/** The times to search at for the trains [late] (sorted by planned time): the planned time of the first of each group, the latest ones where there are too many. */
fun lateSearchStarts(late: List<KnownTrains.LateRun>): List<OffsetDateTime> {
    val starts = ArrayList<OffsetDateTime>()
    for (run in late) {
        if (starts.isEmpty() || Duration.between(starts.last(), run.planned).toMinutes() > LATE_JOIN_MINUTES) starts += run.planned
    }
    return starts.takeLast(MAX_LATE_SEARCHES)
}

/**
 * The journeys of [found] (searched at planned times in the past, with their live times taken in)
 * that start with one of the trains [late] and can still be made from [asked] on by the live
 * times: nothing cancelled, the train and the way to it not before [asked], and no later ride
 * gone before the late train brings the traveller there.
 */
fun lateTrainJourneys(found: List<Journey>, late: List<KnownTrains.LateRun>, asked: OffsetDateTime): List<Journey> {
    val numbers = late.mapTo(HashSet()) { it.number }
    val from = asked.minusSeconds(GET_OFF_MARGIN_SECONDS)
    return found.filter { journey ->
        val first = journey.legs.firstOrNull { !it.walking } ?: return@filter false
        if (journey.cancelled || !first.realtime || kindCheckNumber(first.line) !in numbers) return@filter false
        if (journey.departure.isBefore(from) || first.departure.isBefore(from)) return@filter false
        journey.legs.zipWithNext().none { (before, after) -> !after.walking && after.departure.isBefore(before.arrival) }
    }.distinctBy { it.id }
}

/** [page] with the journeys [late] whose trains it does not have yet. */
fun withLateJourneys(page: JourneyPage, late: List<Journey>): JourneyPage {
    val known = page.journeys.mapTo(HashSet()) { trainsKey(it) }
    val new = late.filter { trainsKey(it) !in known }
    return if (new.isEmpty()) page else page.copy(journeys = new + page.journeys)
}

// The rides of a journey by number (or line) and planned minute, whichever copy of a train it has.
private fun trainsKey(journey: Journey): String = journey.rides.joinToString(";") { ride ->
    "${kindCheckNumber(ride.line) ?: ride.line}|${(ride.plannedDeparture ?: ride.departure).toEpochSecond() / 60}"
}

/**
 * True while [journey] is worth asking for again at [now]: until its live arrival, and where its
 * rides include a long-distance train without live times, LATE_WINDOW_MINUTES longer, as that
 * train may be late without the app knowing.
 */
fun worthRefreshing(journey: Journey, now: OffsetDateTime): Boolean =
    journey.arrival.isAfter(now) ||
        (journey.arrival.plusMinutes(LATE_WINDOW_MINUTES).isAfter(now) && journey.legs.any { !it.walking && !it.realtime && !it.cancelled && it.product == "express" })
