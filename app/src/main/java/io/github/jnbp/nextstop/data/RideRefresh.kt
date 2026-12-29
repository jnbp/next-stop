package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.OffsetDateTime

/*
 * Every ride of a followed journey gets live times while the trip runs (rv71). The journey is
 * loaded again by its handles (see TransitSource.refreshed); a ride taken in on the way ("Nehmen"
 * from the connections or other ways, a rescue) whose part has no handle, or whose part did not
 * load, kept the times it had when it was picked: the live trip said "Warte auf S1 · kommt ca.
 * 10:07" in green while the board had +3. Such rides are now loaded by their own run (its stops
 * with live times) and take those times.
 */

/** At most this many rides of a followed journey are loaded by their run per round. */
const val RIDE_REFRESH_MAX = 2

/**
 * The indices in [base] (the journey as loaded again, or [known] where it did not load) of the
 * rides that came back without fresh data: the very legs of [known] (nothing replaced them), with
 * a handle of their run, not cancelled and not yet arrived at [now]; the next ones first, at most [max].
 */
fun ridesToRefresh(known: Journey, base: Journey, now: OffsetDateTime, max: Int = RIDE_REFRESH_MAX): List<Int> =
    base.legs.indices.filter { index ->
        val leg = base.legs[index]
        !leg.walking && !leg.cancelled && leg.tripId != null && leg.arrival.isAfter(now) && known.legs.any { it === leg }
    }.take(max)

// A stop of the run is the boarding (or alighting) stop of the ride where its planned time lies this near.
private const val RUN_MATCH_SECONDS = 180L

/**
 * [this] ride with the times of its run as loaded now ([stops], all stops of the run with their
 * live times): where it is boarded and left (by name and planned time), and its stops in
 * between. The planned times stay those of the ride; itself where the stops do not hold both ends.
 */
fun Leg.withRunStops(stops: List<Stopover>): Leg {
    if (walking || stops.size < 2) return this
    val plannedDep = plannedDeparture ?: departure
    val plannedArr = plannedArrival ?: arrival
    fun planned(stop: Stopover, departing: Boolean): OffsetDateTime? =
        if (departing) stop.plannedDeparture ?: stop.departure?.minusSeconds((stop.delaySeconds ?: 0).toLong())
        else stop.plannedArrival ?: stop.arrival?.minusSeconds((stop.delaySeconds ?: 0).toLong())
    fun near(a: OffsetDateTime?, b: OffsetDateTime) = a != null && kotlin.math.abs(Duration.between(a, b).seconds) <= RUN_MATCH_SECONDS
    fun same(stop: Stopover, name: String, place: Stop?) =
        stop.name == name || StationIdentity.namesMatch(stop.name, name) ||
            (place?.position != null && stop.place?.position != null && groundDistance(place.position!!, stop.place.position!!) < 300.0)
    val board = stops.indices.firstOrNull { same(stops[it], from, fromPlace) && near(planned(stops[it], true), plannedDep) } ?: return this
    val alight = (board + 1 until stops.size).firstOrNull { same(stops[it], to, toPlace) && near(planned(stops[it], false), plannedArr) } ?: return this
    val first = stops[board]
    val last = stops[alight]
    val live = stops.subList(board, alight + 1).any { it.delaySeconds != null || (it.plannedDeparture ?: it.plannedArrival) != null }
    return copy(
        departure = first.departure ?: departure,
        arrival = last.arrival ?: arrival,
        plannedDeparture = plannedDep,
        plannedArrival = plannedArr,
        // The run knows a changed platform too; the timetable's stays the ride's own where it has one.
        departurePlatform = plausiblePlatform(first.departurePlatform, product) ?: departurePlatform,
        arrivalPlatform = plausiblePlatform(last.arrivalPlatform, product) ?: arrivalPlatform,
        plannedDeparturePlatform = plannedDeparturePlatform ?: plausiblePlatform(first.plannedDeparturePlatform, product),
        plannedArrivalPlatform = plannedArrivalPlatform ?: plausiblePlatform(last.plannedArrivalPlatform, product),
        stopovers = stops.subList(board, alight + 1),
        realtime = realtime || live,
    )
}
