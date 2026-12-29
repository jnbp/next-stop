package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Asks the regional HAFAS ([hafas]: VBB HAFAS, BVG REST) for the names of long-distance trains
 * that came from Transitous (#271, see RideKinds): its board at a station the run leaves, at
 * the run's planned time, long-distance trains only. The answer is kept by
 * [RideKindFixes] and shown in place where it arrives (see RideKindFixes.version); what is
 * shown never waits for it. Only rides and boards someone looks at are checked (a search, a
 * detail, a followed trip, a board): no lookup of its own in the background. [usable] tells
 * whether a HAFAS source is in use at all.
 */
class RideKindCheck(
    private val hafas: TransitSource,
    private val usable: () -> Boolean,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // HAFAS boards asked lately, by place and quarter of an hour: one request serves every run there.
    private val boards = ConcurrentHashMap<String, Pair<Long, List<Departure>>>()

    // The long-distance station of HAFAS at a place, once found.
    private val stations = ConcurrentHashMap<String, String>()

    /** [journeys] with the names known; the long-distance rides not checked yet are looked up in the background. */
    fun journeys(journeys: List<Journey>): List<Journey> = named(journeys).also { shown ->
        // A train found at HAFAS before is asked for its times again, more seldom than one looked
        // at: its delay was forgotten with the first answer, and a late train stood as gone.
        askLive(shown.asSequence().flatMap { it.legs }.distinctBy { it.tripId }, LIST_LIVE_MILLIS, MAX_RIDES)
    }

    private fun named(journeys: List<Journey>): List<Journey> {
        if (journeys.isEmpty()) return journeys
        val shown = journeys.map { withKnownRuns(it) }
        if (usable()) {
            shown.flatMap { it.legs }.filter { wantsKindCheck(it) && RideKindFixes.wanted(it.tripId!!) }
                .distinctBy { it.tripId }
                .take(MAX_RIDES)
                .forEach { leg -> if (RideKindFixes.claim(leg.tripId!!)) launchRide(leg) }
            // rv108: while asked, a train shows its number alone, never a kind that may jump (see withPendingKinds).
            return shown.map { journey -> withPendingKinds(journey) { RideKindFixes.isPending(it) } }
        }
        return shown
    }

    /**
     * [journey] as [journeys] has it, loaded again for a detail or a followed trip: the course
     * of each of its long-distance trains found at HAFAS is asked for there too, for its live
     * times (#274, see RideLive), at most every LIVE_REFRESH_MILLIS; taken in when it arrives.
     */
    fun journey(journey: Journey): Journey {
        val shown = named(listOf(journey)).first()
        askLive(shown.legs.asSequence(), null, Int.MAX_VALUE)
        return shown
    }

    // Asks for the courses of the trains [legs] found at HAFAS, at most [max] and each at most
    // every [everyMillis] (null: as for a ride looked at). Also where Transitous has live times:
    // the answer of HAFAS wins while it is young (see HAFAS_OVER_MILLIS).
    private fun askLive(legs: Sequence<Leg>, everyMillis: Long?, max: Int) {
        if (!usable()) return
        val now = OffsetDateTime.now()
        legs.filter { leg ->
            !leg.walking && leg.tripId != null && liveWorthAsking(leg, now) &&
                (if (everyMillis == null) RideKindFixes.liveDue(leg.tripId) else RideKindFixes.liveDue(leg.tripId, everyMillis = everyMillis))
        }.take(max).toList().forEach { leg ->
            val tripId = leg.tripId!!
            val hafasTripId = RideKindFixes.linkOf(tripId) ?: return@forEach
            if (RideKindFixes.claimLive(tripId)) launchCourse(tripId, hafasTripId, leg.line)
        }
    }

    private fun launchCourse(tripId: String, hafasTripId: String, line: String?) {
        scope.launch {
            try {
                val stops = try {
                    withTimeoutOrNull(LOOKUP_MILLIS) { hafas.tripStopovers(hafasTripId) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                } ?: return@launch
                // A stop without a prognosis behind one with it takes its delay along.
                val live = RunLive(courseLiveStops(stops), wholeRun = true, atMillis = System.currentTimeMillis())
                RideKindFixes.putLive(tripId, live)
                KnownTrains.note(line, live, hafas = true)
            } finally {
                RideKindFixes.releaseLive(tripId)
            }
        }
    }

    /** [vehicles] with the names known; no request. */
    fun vehicles(vehicles: List<Vehicle>): List<Vehicle> = withVehicleKindFixes(vehicles) { RideKindFixes.get(it) }

    /**
     * [departures] (a board of Transitous) with the names known; its long-distance trains not
     * checked yet are looked up with one board of HAFAS at the same station.
     */
    fun departures(departures: List<Departure>): List<Departure> {
        val shown = withKnownBoardRuns(departures)
        if (!usable()) return shown
        val open = shown.filter {
            it.tripId != null && (longDistanceNumber(it.line) != null || (it.product == "express" && kindCheckNumber(it.line) != null)) && RideKindFixes.wanted(it.tripId)
        }
        val first = open.firstOrNull() ?: return shown
        val at = first.at ?: first.stop?.position ?: return shown
        val time = first.plannedTime ?: first.time ?: return shown
        val claimed = open.filter { RideKindFixes.claim(it.tripId!!) }
        if (claimed.isEmpty()) return shown
        scope.launch {
            try {
                val board = runsAt(at, time)
                val runs = board?.second
                val until = time.plusMinutes(BOARD_SPAN_MINUTES)
                for (departure in claimed) {
                    val planned = departure.plannedTime ?: departure.time ?: continue
                    // Past what the board answered: left for a later look.
                    if (planned.isAfter(until)) continue
                    settle(departure.tripId!!, departure.line, matchingRun(departure.line, planned, runs.orEmpty()), runs != null, at, board?.first ?: 0L)
                }
            } finally {
                claimed.forEach { RideKindFixes.release(it.tripId!!) }
            }
        }
        return shown
    }

    private fun launchRide(leg: Leg) {
        val tripId = leg.tripId!!
        scope.launch {
            try {
                var answered = false
                for ((place, planned) in kindLookupPlaces(leg, ::inVbbArea)) {
                    val (askedAt, runs) = runsAt(place, planned) ?: continue
                    answered = true
                    if (wantsUnnamedLookup(leg)) {
                        // rv162: a ride without any name, matched by time and heading (see UnnamedRideLookup).
                        val run = matchingUnnamedRun(planned, leg.direction, runs) ?: continue
                        run.tripId?.let { RideKindFixes.link(tripId, it) }
                        RideKindFixes.put(tripId, unnamedFixOf(run))
                        return@launch
                    }
                    val run = matchingRun(leg.line, planned, runs) ?: continue
                    settle(tripId, leg.line, run, true, place, askedAt)
                    return@launch
                }
                settle(tripId, leg.line, null, answered, null, 0L)
            } finally {
                RideKindFixes.release(tripId)
            }
        }
    }

    // The answer for a run: its fix, or that it was looked at. A failed request is no answer
    // and leaves the run to be asked again when it is shown again. A run found is linked to
    // its trip at HAFAS, and its live time at the board ([place]) is taken in (#274), as old as
    // the board is ([askedAt]: one request serves several runs for a while).
    private fun settle(tripId: String, ours: String?, run: Departure?, answered: Boolean, place: Pair<Double, Double>?, askedAt: Long) {
        if (run != null) {
            run.tripId?.let { RideKindFixes.link(tripId, it) }
            liveStopOf(run, place)?.let { RideKindFixes.putLive(tripId, RunLive(listOf(it), wholeRun = false, atMillis = askedAt)) }
        }
        val fix = run?.let { kindFixOf(ours, it) }
        when {
            fix != null -> RideKindFixes.put(tripId, fix)
            answered -> RideKindFixes.markChecked(tripId)
        }
    }

    /**
     * The trains at the station at [place] that a search from [asked] on misses by the
     * timetable (see KnownTrains.lateAt): by its HAFAS boards of the two hours before, where the
     * regional HAFAS surely knows the station, and by what was known of them already.
     */
    suspend fun lateRuns(place: Pair<Double, Double>, asked: OffsetDateTime): List<KnownTrains.LateRun> {
        if (usable() && inVbbArea(place.first, place.second)) {
            coroutineScope {
                // A board of HAFAS answers an hour (see BOARD_SPAN_MINUTES): one for each.
                (1..LATE_WINDOW_MINUTES / 60).map { hour ->
                    async {
                        runsAt(place, asked.minusMinutes(60 * hour - KIND_MATCH_MINUTES - 2), LATE_BOARD_KEEP_MILLIS)
                            ?.let { (askedAt, runs) -> KnownTrains.noteDepartures(runs.map { if (it.at == null) it.copy(at = place) else it }, hafas = true, atMillis = askedAt) }
                    }
                }.forEach { it.await() }
            }
        }
        return KnownTrains.lateAt(place, asked)
    }

    /**
     * The long-distance trains of HAFAS leaving the station at [place] from a little before
     * [time] on, with when they were asked for (an answer younger than [keepMillis] serves
     * again); empty where HAFAS has no such station near it, null where it did not answer.
     */
    private suspend fun runsAt(place: Pair<Double, Double>, time: OffsetDateTime, keepMillis: Long = BOARD_KEEP_MILLIS): Pair<Long, List<Departure>>? {
        val start = time.minusMinutes(KIND_MATCH_MINUTES + 2)
        val key = "%.4f,%.4f@%d".format(java.util.Locale.ROOT, place.first, place.second, start.toEpochSecond() / BOARD_BUCKET_SECONDS)
        val now = System.currentTimeMillis()
        boards[key]?.takeIf { now - it.first < keepMillis }?.let { return it }
        val runs = try {
            withTimeoutOrNull(LOOKUP_MILLIS) {
                val stationKey = key.substringBefore('@')
                val station = stations[stationKey] ?: hafas.nearbyStops(place.first, place.second, NEARBY_RESULTS).firstOrNull { stop ->
                    (stop.distanceMeters ?: 0) <= STATION_METERS && (stop.products.isEmpty() || "express" in stop.products)
                }?.id?.also { stations[stationKey] = it } ?: return@withTimeoutOrNull emptyList()
                hafas.departures(station, BOARD_RESULTS, setOf("express"), start)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return null
        if (boards.size > MAX_BOARDS) boards.clear()
        return (now to runs).also { boards[key] = it }
    }

    private companion object {
        // Rides looked up per page at most: the long-distance trains of a search are few.
        const val MAX_RIDES = 6
        const val LOOKUP_MILLIS = 8_000L
        const val NEARBY_RESULTS = 3
        // The HAFAS station of a run's stop lies this near to where Transitous has it.
        const val STATION_METERS = 400
        const val BOARD_RESULTS = 40
        // How far a board of HAFAS reaches (the VBB HAFAS answers an hour).
        const val BOARD_SPAN_MINUTES = 50L
        const val BOARD_BUCKET_SECONDS = 15L * 60
        const val BOARD_KEEP_MILLIS = 10L * 60 * 1000
        const val MAX_BOARDS = 60

        // The delays of late trains must be younger than names (see lateRuns).
        const val LATE_BOARD_KEEP_MILLIS = 2L * 60 * 1000

        // The trains of a list are asked for their times at most this often each.
        const val LIST_LIVE_MILLIS = 2L * 60 * 1000
    }
}

/** From this long before its planned departure on a train's live times are worth a request, until this long after its arrival. */
private const val LIVE_ASK_HOURS = 3L

/** True where the live times of [leg] may matter at [now] (see LIVE_ASK_HOURS); also with its planned times past, as it may be late. */
internal fun liveWorthAsking(leg: Leg, now: OffsetDateTime): Boolean =
    (leg.plannedDeparture ?: leg.departure).isBefore(now.plusHours(LIVE_ASK_HOURS)) && leg.arrival.isAfter(now.minusHours(LIVE_ASK_HOURS))
