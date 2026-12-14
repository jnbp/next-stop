package io.github.jnbp.nextstop.data

/*
 * Whether the times at both ends of a journey are live, for their colour. A walk before the
 * first ride (or after the last) is timed from that ride, but the flag the provider puts on the
 * walk itself differs: HAFAS sets it where the walk carries delay fields, Transitous never on a
 * walk, the app's own walks (instead of a feeder) never. So the same live train after the same
 * walk showed its start green in one journey and plain in the other. The ends go by the ride
 * now; a journey all on foot keeps the flag of its walk.
 */

/** Whether the departure of [journey] is live: as its first ride, where walks come before it. */
fun journeyDepartureLive(journey: Journey): Boolean {
    val first = journey.legs.first()
    if (!first.walking) return first.realtime
    return (journey.legs.firstOrNull { !it.walking } ?: first).realtime
}

/** Whether the arrival of [journey] is live: as its last ride, where walks come after it. */
fun journeyArrivalLive(journey: Journey): Boolean {
    val last = journey.legs.last()
    if (!last.walking) return last.realtime
    return (journey.legs.lastOrNull { !it.walking } ?: last).realtime
}
