package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.OffsetDateTime

/*
 * Live times of a long-distance train from HAFAS for a ride of Transitous without realtime
 * (#274). DELFI sends none for line 27 (Berlin - Dresden - Prague), while DB and VBB HAFAS know
 * how late the run is. Where RideKindCheck has found the same run at HAFAS (see matchingRun),
 * its live times stand in: first the one of its board at the station looked at, then those of
 * its whole course (the trip of HAFAS, asked for with the refresh of a detail or a followed
 * trip). Live times of Transitous itself give way only to a HAFAS answer of the last minutes
 * (see [HAFAS_OVER_MILLIS]). Pure logic here.
 */

/**
 * One stop of a run as HAFAS knows it live: where ([place], [name]), the times of the
 * timetable and the live ones, its [platform] where it is left from (as known now, beside the
 * timetable's [plannedPlatform]), the same where it is arrived at, and whether it is [cancelled].
 */
data class LiveStop(
    val place: Pair<Double, Double>?,
    val name: String,
    val plannedArrival: OffsetDateTime?,
    val arrival: OffsetDateTime?,
    val plannedDeparture: OffsetDateTime?,
    val departure: OffsetDateTime?,
    val platform: String? = null,
    val cancelled: Boolean = false,
    val plannedPlatform: String? = null,
    val arrivalPlatform: String? = null,
    val plannedArrivalPlatform: String? = null,
    /** True where the times are no prognosis for this stop but the delay of an earlier one carried on (see [courseLiveStops]). */
    val carried: Boolean = false,
)

/**
 * What HAFAS knows live of a run: its [stops] with live data, [wholeRun] where they come from
 * its course (else from one board), as of [atMillis].
 */
data class RunLive(val stops: List<LiveStop>, val wholeRun: Boolean, val atMillis: Long)

// A stop of HAFAS lies this near to the same stop of Transitous.
private const val LIVE_STOP_METERS = 1500.0

/**
 * A HAFAS answer this young replaces live times Transitous has of its own. Transitous passes on
 * a feed without saying how old it is (an EIC from Warsaw stood as on time at its German stops,
 * while the operator's app had it 5 minutes late), HAFAS is asked itself for the very run. The answers come every LIVE_REFRESH_MILLIS while a ride is looked at and
 * every 2 minutes for a list, so this bridges a missed one of the list too: any shorter, the
 * times would jump back to those of Transitous between two answers. After that the ride shows
 * what Transitous has again.
 */
const val HAFAS_OVER_MILLIS = 5L * 60 * 1000

private fun differs(a: OffsetDateTime?, b: OffsetDateTime?): Boolean = a != null && b != null && !a.isEqual(b)

private fun seconds(planned: OffsetDateTime?, live: OffsetDateTime?): Int? =
    if (planned == null || live == null) null else Duration.between(planned, live).seconds.toInt()

/**
 * The stop of a HAFAS board where [run] leaves (at [place] where it names none), live; null
 * where HAFAS has no live data for it.
 */
fun liveStopOf(run: Departure, place: Pair<Double, Double>?): LiveStop? {
    if (run.delaySeconds == null && !run.cancelled && !differs(run.time, run.plannedTime)) return null
    return LiveStop(
        place = run.at ?: run.stop?.position ?: place,
        name = run.stop?.name.orEmpty(),
        plannedArrival = null,
        arrival = null,
        plannedDeparture = run.plannedTime,
        departure = run.time ?: run.plannedTime,
        platform = run.platform,
        cancelled = run.cancelled,
        plannedPlatform = run.plannedPlatform,
    )
}

private fun moved(now: String?, planned: String?): Boolean = now != null && planned != null && !samePlatform(now, planned)

/** The stops of a HAFAS course ([stopovers]) that carry live data: a live time, or another platform than planned. */
fun liveStopsOf(stopovers: List<Stopover>): List<LiveStop> = stopovers.mapNotNull { stop ->
    val live = stop.delaySeconds != null || differs(stop.arrival, stop.plannedArrival) || differs(stop.departure, stop.plannedDeparture) ||
        moved(stop.departurePlatform, stop.plannedDeparturePlatform) || moved(stop.arrivalPlatform, stop.plannedArrivalPlatform)
    if (!live) return@mapNotNull null
    LiveStop(
        stop.place?.position, stop.name, stop.plannedArrival, stop.arrival, stop.plannedDeparture, stop.departure,
        platform = stop.departurePlatform, plannedPlatform = stop.plannedDeparturePlatform,
        arrivalPlatform = stop.arrivalPlatform, plannedArrivalPlatform = stop.plannedArrivalPlatform,
    )
}

/**
 * The live stops of a HAFAS course (see [liveStopsOf]), those without a prognosis behind one with
 * it with its delay carried on (see [delayCarriedOn]) and marked as [LiveStop.carried].
 */
internal fun courseLiveStops(stopovers: List<Stopover>): List<LiveStop> =
    delayCarriedOn(stopovers).zip(stopovers).mapNotNull { (stop, own) ->
        liveStopsOf(listOf(stop)).singleOrNull()?.copy(carried = stop !== own)
    }

/**
 * True when [stop] is the stop at [place] (or named [name] where either has no place) whose
 * planned time is [planned], within KIND_MATCH_MINUTES; [plannedOf] picks the time of [stop] to compare.
 */
internal fun sameLiveStop(
    stop: LiveStop,
    place: Pair<Double, Double>?,
    name: String,
    planned: OffsetDateTime?,
    plannedOf: (LiveStop) -> OffsetDateTime?,
): Boolean {
    val at = plannedOf(stop) ?: return false
    if (planned == null || kotlin.math.abs(at.toEpochSecond() - planned.toEpochSecond()) > KIND_MATCH_MINUTES * 60) return false
    if (place != null && stop.place != null) return spotMeters(place, stop.place) <= LIVE_STOP_METERS
    val one = stationNameKey(name)
    val other = stationNameKey(stop.name)
    return one.isNotEmpty() && other.isNotEmpty() && (one.contains(other) || other.contains(one))
}

/**
 * [this] ride of Transitous with the live times of [run] where it has none of its own: where
 * it is boarded (with the platform and a cancellation from the board), its stops on the way and
 * where it is left. From boards alone the delay at the last stop known (where it is boarded, or
 * one on the way) is carried on to the later stops, as a delay rarely goes on the way. A
 * platform of [run] is newer than the ride's and wins; the timetable's stays beside it, so a
 * changed one is marked. The timetable stays in the planned times; [Leg.realtime]
 * and [Leg.hafasLive] are set. The same leg where nothing applies.
 *
 * With an [origin] (a realtime overlay that won as the freshest source, see RealtimeOverlay)
 * the live times of the provider are replaced too, and [Leg.liveSource] names the overlay. With
 * [over] those of the provider are replaced by HAFAS's (see [HAFAS_OVER_MILLIS]).
 *
 * A delay HAFAS only carried on ([LiveStop.carried]) is no prognosis and never replaces one: where
 * the ride has live times of its own, they move there by as much as HAFAS corrected them at the
 * last stop it has a prognosis for. A train 5 minutes late in Berlin and 35 in Fulda stays 35 late.
 */
fun Leg.withRunLive(run: RunLive, origin: String? = null, over: Boolean = false): Leg {
    if (walking || run.stops.isEmpty()) return this
    if (origin == null && realtime && !hafasLive && !over) return this
    val plannedDep = plannedDeparture ?: departure
    val plannedArr = plannedArrival ?: arrival
    val board = run.stops.firstOrNull { it.departure != null && sameLiveStop(it, fromPlace?.position, from, plannedDep) { s -> s.plannedDeparture } }
    val alight = run.stops.firstOrNull { it.arrival != null && sameLiveStop(it, toPlace?.position, to, plannedArr) { s -> s.plannedArrival } }
    // The delay carried on from the last stop known; a whole course has its own times everywhere.
    var carried = if (!run.wholeRun && board != null) Duration.between(plannedDep, board.departure!!).seconds else null
    var touched = board != null || alight != null || carried != null
    // Live times of the ride's own beside stops HAFAS only carried a delay on to: where it is boarded
    // at one, a delay of its own stays, and "on time" (a feed without news) takes the one carried on.
    val ownLive = realtime && origin == null
    val boardStays = ownLive && !hafasLive && board?.carried == true && !departure.isEqual(plannedDep)
    val shownDeparture = if (board == null || boardStays) departure else board.departure!!
    // How far HAFAS moved the ride's own times at the last stop with a prognosis, in seconds.
    var shift = Duration.between(departure, shownDeparture).seconds
    var prognosis = board != null && !boardStays
    val stops = stopovers.map { stop ->
        val arrivalPlan = stop.plannedArrival ?: if (realtime) null else stop.arrival
        val departurePlan = stop.plannedDeparture ?: if (realtime) null else stop.departure
        val match = run.stops.firstOrNull { live ->
            sameLiveStop(live, stop.place?.position, stop.name, departurePlan) { it.plannedDeparture } ||
                sameLiveStop(live, stop.place?.position, stop.name, arrivalPlan) { it.plannedArrival }
        }
        when {
            match != null && match.carried && ownLive -> {
                val newArrival = stop.arrival?.plusSeconds(shift)
                val newDeparture = stop.departure?.plusSeconds(shift)
                stop.copy(
                    arrival = newArrival, departure = newDeparture,
                    plannedArrival = arrivalPlan, plannedDeparture = departurePlan,
                    delaySeconds = seconds(departurePlan, newDeparture) ?: seconds(arrivalPlan, newArrival) ?: stop.delaySeconds,
                )
            }
            match != null -> {
                prognosis = prognosis || !match.carried
                if (match.departure != null && stop.departure != null) {
                    shift = Duration.between(stop.departure, match.departure).seconds
                } else if (match.arrival != null && stop.arrival != null) {
                    shift = Duration.between(stop.arrival, match.arrival).seconds
                }
                touched = true
                if (!run.wholeRun) (seconds(departurePlan, match.departure) ?: seconds(arrivalPlan, match.arrival))?.let { carried = it.toLong() }
                val newArrival = match.arrival ?: stop.arrival
                val newDeparture = match.departure ?: stop.departure
                stop.copy(
                    arrival = newArrival, departure = newDeparture,
                    plannedArrival = arrivalPlan, plannedDeparture = departurePlan,
                    delaySeconds = seconds(departurePlan, match.departure) ?: seconds(arrivalPlan, match.arrival),
                )
            }
            carried != null -> carried!!.let { delay ->
                stop.copy(
                    arrival = arrivalPlan?.plusSeconds(delay) ?: stop.arrival,
                    departure = departurePlan?.plusSeconds(delay) ?: stop.departure,
                    plannedArrival = arrivalPlan, plannedDeparture = departurePlan,
                    delaySeconds = delay.toInt(),
                )
            }
            else -> stop
        }
    }
    if (!touched) return this
    if (alight != null && !alight.carried) prognosis = true
    val shownArrival = when {
        alight == null -> carried?.let { plannedArr.plusSeconds(it) } ?: arrival
        alight.carried && ownLive -> arrival.plusSeconds(shift)
        else -> alight.arrival!!
    }
    val boardPlatform = plausiblePlatform(board?.platform, product)
    val alightPlatform = plausiblePlatform(alight?.arrivalPlatform, product)
    return copy(
        departure = shownDeparture,
        arrival = shownArrival,
        plannedDeparture = plannedDep,
        plannedArrival = plannedArr,
        departurePlatform = boardPlatform ?: departurePlatform,
        arrivalPlatform = alightPlatform ?: arrivalPlatform,
        // Beside a live platform the timetable's of the same source, so two sources that plan
        // otherwise make no change of platform; else the ride's own before.
        plannedDeparturePlatform = if (boardPlatform == null) plannedDeparturePlatform else plausiblePlatform(board?.plannedPlatform, product) ?: plannedDeparturePlatform ?: departurePlatform,
        plannedArrivalPlatform = if (alightPlatform == null) plannedArrivalPlatform else plausiblePlatform(alight?.plannedArrivalPlatform, product) ?: plannedArrivalPlatform ?: arrivalPlatform,
        cancelled = cancelled || board?.cancelled == true,
        stopovers = stops,
        realtime = true,
        // Where the ride's own times stayed they are still its source's.
        hafasLive = if (ownLive && !prognosis) hafasLive else origin == null,
        liveSource = origin,
    )
}

/**
 * [this] departure of a board of Transitous with the live time of [run] at its stop, where it
 * has none of its own (see [withRunLive]); with an [origin] (a fresher realtime overlay) also
 * where it has. The same departure where nothing applies.
 */
fun Departure.withRunLive(run: RunLive, origin: String? = null): Departure {
    if (delaySeconds != null && origin == null) return this
    val planned = plannedTime ?: time
    val match = run.stops.firstOrNull { it.departure != null && sameLiveStop(it, at ?: stop?.position, stop?.name.orEmpty(), planned) { s -> s.plannedDeparture } }
        ?: return this
    return copy(
        time = match.departure,
        plannedTime = planned,
        delaySeconds = seconds(planned, match.departure),
        platform = match.platform?.takeIf { it.isNotBlank() } ?: platform,
        cancelled = cancelled || match.cancelled,
        liveSource = origin,
    )
}

/**
 * [journey] with the live times [liveOf] knows for its rides, by their handles (see
 * [withRunLive]), at [nowMillis]: where a ride has none of its own, or where the answer is young
 * enough to win over them (see [HAFAS_OVER_MILLIS]). A ride without an answer and without live
 * times takes what [trainOf] knows of the same train from another copy or an earlier answer
 * (see KnownTrains). Its walks move with the rides. The same journey where none applies.
 */
fun withRunLives(
    journey: Journey,
    nowMillis: Long = System.currentTimeMillis(),
    trainOf: (Leg) -> KnownTrains.Known? = { null },
    liveOf: (String) -> RunLive?,
): Journey {
    var changed = false
    val legs = journey.legs.map { leg ->
        if (leg.walking) return@map leg
        val live = leg.tripId?.let(liveOf)
        val shown = if (live != null) {
            // An overlay that won already is compared by its age (see Leg.withFreshest), not replaced here.
            leg.withRunLive(live, over = live.wholeRun && leg.liveSource == null && !leg.cancelled && nowMillis - live.atMillis <= HAFAS_OVER_MILLIS)
        } else if (!leg.realtime && !leg.cancelled) {
            trainOf(leg)?.let { known -> leg.withRunLive(known.run).let { if (it === leg) it else it.copy(hafasLive = known.hafas) } } ?: leg
        } else {
            leg
        }
        shown.also { if (it !== leg) changed = true }
    }
    return if (changed) withWalksMoved(journey, journey.copy(legs = legs)).withLeadWalkOnTime() else journey
}

/**
 * [after] (the same legs as [before] with newer live times on its rides) with the walks behind a
 * ride moved by as much as its arrival moved: a train an hour late has its walk to the
 * destination, and so the arrival there, an hour later too. The planned times stay (or are the
 * times before), so the journey keeps its id. Itself where nothing moved.
 */
fun withWalksMoved(before: Journey, after: Journey): Journey {
    if (before.legs.size != after.legs.size) return after
    var by = Duration.ZERO
    var changed = false
    val legs = after.legs.mapIndexed { index, leg ->
        if (!leg.walking) {
            by = Duration.between(before.legs[index].arrival, leg.arrival)
            return@mapIndexed leg
        }
        // Only a walk that still stands where it stood before.
        if (by.isZero || leg.departure != before.legs[index].departure) return@mapIndexed leg
        changed = true
        leg.copy(
            departure = leg.departure.plus(by),
            arrival = leg.arrival.plus(by),
            plannedDeparture = leg.plannedDeparture ?: leg.departure,
            plannedArrival = leg.plannedArrival ?: leg.arrival,
        )
    }
    return if (changed) after.copy(legs = legs) else after
}

/** [departures] with the live times [liveOf] knows (see [withRunLive]); the same list where none applies. */
fun withDepartureLives(departures: List<Departure>, liveOf: (String) -> RunLive?): List<Departure> {
    var changed = false
    val result = departures.map { departure ->
        val live = departure.tripId?.let(liveOf) ?: return@map departure
        departure.withRunLive(live).also { if (it !== departure) changed = true }
    }
    return if (changed) result else departures
}

/**
 * [fresh] (what HAFAS knows now of a run) joined with [old]: the stops of [old] that [fresh]
 * does not have stay (the board's platform beside a course without it, a course beside a newer
 * board; a platform [fresh] names wins), and the platform and cancellation of a board stay with the same stop of a course.
 */
fun mergedLive(old: RunLive?, fresh: RunLive): RunLive {
    if (old == null) return fresh
    fun same(a: LiveStop, b: LiveStop): Boolean =
        (a.plannedDeparture != null && b.plannedDeparture != null && a.plannedDeparture.isEqual(b.plannedDeparture)) ||
            (a.plannedArrival != null && b.plannedArrival != null && a.plannedArrival.isEqual(b.plannedArrival))
    val stops = fresh.stops.map { stop ->
        val before = old.stops.firstOrNull { same(it, stop) } ?: return@map stop
        stop.copy(
            place = stop.place ?: before.place,
            platform = stop.platform ?: before.platform,
            plannedPlatform = stop.plannedPlatform ?: before.plannedPlatform,
            arrivalPlatform = stop.arrivalPlatform ?: before.arrivalPlatform,
            plannedArrivalPlatform = stop.plannedArrivalPlatform ?: before.plannedArrivalPlatform,
            cancelled = stop.cancelled || (!fresh.wholeRun && before.cancelled),
        )
    } + old.stops.filter { before -> fresh.stops.none { same(it, before) } }
    return RunLive(stops, fresh.wholeRun || old.wholeRun, fresh.atMillis)
}

/**
 * [journey] with the names and live times of HAFAS known for its long-distance trains (see
 * RideKindFixes) and the freshest live times of the realtime overlays (see RealtimeOverlays); no request.
 */
fun withKnownRuns(journey: Journey, nowMillis: Long = System.currentTimeMillis()): Journey =
    RealtimeOverlays.journey(
        withRunLives(withKnownKinds(journey, nowMillis), nowMillis, trainOf = { KnownTrains.of(it, nowMillis) }) { RideKindFixes.live(it, nowMillis) },
        fetched = false,
        now = nowMillis,
    )

/**
 * rv108: [journey] with the names HAFAS gave its long-distance trains (see RideKindFixes), and
 * the timetable's name back where a lookup ended without one (see withSettledKinds); no request.
 * Every answer of a search takes it in before it shows (see withFound in AppRoot): a fix that
 * came while a level's page waited is never lost to it.
 */
fun withKnownKinds(journey: Journey, nowMillis: Long = System.currentTimeMillis()): Journey =
    withSettledKinds(withKindFixes(journey) { RideKindFixes.get(it, nowMillis) }) { RideKindFixes.isPending(it) }

/** [departures] with the names and live times of HAFAS known (see [withKnownRuns]); no request. */
fun withKnownBoardRuns(departures: List<Departure>, nowMillis: Long = System.currentTimeMillis()): List<Departure> =
    RealtimeOverlays.departures(
        withDepartureLives(withDepartureKindFixes(departures) { RideKindFixes.get(it, nowMillis) }) { RideKindFixes.live(it, nowMillis) },
        boardStopId = null,
        fetched = false,
        now = nowMillis,
    )

/**
 * [course] (a "Linienverlauf") with the live times known for its run where the provider of the
 * course sent none: the same sources as for a journey's ride ([apply], by default
 * [withKnownRuns]: HAFAS's live times of long-distance trains, the realtime overlays), so the
 * course shows the times the connection showed (a train 42 minutes late is late there too) and
 * its vehicle is placed by them. No request; the same course where nothing applies.
 */
fun withKnownCourseLive(
    course: TripCourse,
    apply: (Journey) -> Journey = { withKnownRuns(it) },
): TripCourse {
    val leg = courseLeg(course) ?: return course
    val known = apply(Journey(listOf(leg))).legs.firstOrNull() ?: return course
    if (known === leg || known.stopovers === leg.stopovers || known.stopovers.size != course.stops.size) return course
    // Known at one stop only (a board): later stops carry that delay on, as for a ride (see withRunLive).
    return course.copy(stops = if (leg.realtime) known.stopovers else delayCarriedOn(known.stopovers))
}

/**
 * [stops] with the delay of each stop with live data carried on to the later stops without
 * any, as a delay rarely goes on the way; the timetable stays in the planned times. The stops
 * before the first live one stay as they are.
 */
internal fun delayCarriedOn(stops: List<Stopover>): List<Stopover> {
    var carried: Int? = null
    return stops.map { stop ->
        // The last stop may have a live arrival and no delay named.
        val own = stop.delaySeconds ?: seconds(stop.plannedArrival, stop.arrival)?.takeIf { it != 0 && stop.departure == null }
        when {
            own != null -> stop.also { carried = own }
            carried == null -> stop
            else -> {
                val delay = carried!!.toLong()
                val arrivalPlan = stop.plannedArrival ?: stop.arrival
                val departurePlan = stop.plannedDeparture ?: stop.departure
                stop.copy(
                    arrival = arrivalPlan?.plusSeconds(delay),
                    departure = departurePlan?.plusSeconds(delay),
                    plannedArrival = arrivalPlan,
                    plannedDeparture = departurePlan,
                    delaySeconds = carried,
                )
            }
        }
    }
}

/** The whole run of [course] as one ride, so what applies to rides applies to it; null without two stops with times. */
internal fun courseLeg(course: TripCourse): Leg? {
    val stops = course.stops
    if (stops.size < 2) return null
    val first = stops.first()
    val last = stops.last()
    val departure = first.departure ?: first.arrival ?: return null
    val arrival = last.arrival ?: last.departure ?: return null
    val live = stops.any { it.delaySeconds != null || it.plannedDeparture != null || it.plannedArrival != null }
    return Leg(
        line = course.line,
        product = course.product,
        walking = false,
        from = first.name,
        to = last.name,
        departure = departure,
        plannedDeparture = first.plannedDeparture ?: first.plannedArrival ?: departure.takeIf { !live },
        arrival = arrival,
        plannedArrival = last.plannedArrival ?: last.plannedDeparture ?: arrival.takeIf { !live },
        departurePlatform = null,
        arrivalPlatform = null,
        direction = course.direction,
        cancelled = false,
        realtime = live,
        fromPlace = first.place,
        toPlace = last.place,
        stopovers = stops,
        tripId = course.tripId,
    )
}
