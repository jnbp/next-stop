package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stopover

/**
 * rv64: the stops between of rides answered a short while ago, by the handle of the ride (see
 * [rideStopsHandle]). A new search brings the same rides without their stops again; a journey
 * opened within [ttlMillis] takes them from here instead of asking the provider once more. The
 * times at the stops between are as old as the answer, as after a refresh without stops.
 */
class RideStopsMemory(private val ttlMillis: Long = 10 * 60_000L, private val max: Int = 300) {
    private class Kept(val stops: List<Stopover>, val at: Long)

    private val kept = LinkedHashMap<String, Kept>()

    /** Keeps the stops of the rides of [legs] that came with them, answered at [now]. */
    fun keep(legs: List<Leg>, now: Long) = synchronized(kept) {
        kept.values.removeAll { now - it.at >= ttlMillis }
        for (leg in legs) {
            if (leg.stopovers.size < 2) continue
            val handle = rideStopsHandle(leg) ?: continue
            // Stops taken from here are not kept anew: they do not live longer by being opened again.
            if (kept[handle]?.stops === leg.stopovers) continue
            kept.remove(handle)
            kept[handle] = Kept(leg.stopovers, now)
        }
        while (kept.size > max) kept.remove(kept.keys.first())
    }

    /** [journey] with the kept stops of its rides that lack them, or null when none are kept. */
    fun filled(journey: Journey, now: Long): Journey? = synchronized(kept) {
        var any = false
        val legs = journey.legs.map { leg ->
            if (leg.walking || leg.stopovers.size >= 2) return@map leg
            val hit = rideStopsHandle(leg)?.let { kept[it] }?.takeIf { now - it.at < ttlMillis } ?: return@map leg
            any = true
            leg.copy(stopovers = hit.stops)
        }
        if (any) journey.copy(legs = legs) else null
    }
}

/**
 * rv64: the handle of a ride for its stops between: the run ([Leg.tripId]) with where it is
 * boarded and left and the planned times there, so a ride left earlier in another journey is
 * another ride. Null for a walk and where the provider names no run or no planned times.
 */
fun rideStopsHandle(leg: Leg): String? {
    if (leg.walking) return null
    val trip = leg.tripId ?: return null
    val departure = leg.plannedDeparture ?: return null
    val arrival = leg.plannedArrival ?: return null
    return "$trip|${leg.from}|${leg.to}|${departure.toInstant()}|${arrival.toInstant()}"
}

/**
 * rv64: whether [a] and [b] are the same ride (line, where it is boarded and left, planned
 * departure): a replacement, another line or another run after a new routing is not, a change
 * of platform or of the live times is.
 */
fun sameRideForStops(a: Leg, b: Leg): Boolean {
    if (a.walking != b.walking || a.line != b.line || a.from != b.from || a.to != b.to) return false
    val x = a.plannedDeparture
    val y = b.plannedDeparture
    return x == null || y == null || x.isEqual(y)
}
