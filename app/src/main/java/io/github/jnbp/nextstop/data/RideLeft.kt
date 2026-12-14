package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime

/*
 * rv99 (UI walkthrough of 10.12.): after a tap on a level, a journey whose S-Bahn had left
 * minutes before became the chart's first column, the now line through it, and its page offered
 * "Start". A journey is still to catch as long as its first ride has not left by the live times;
 * the walk to it may have begun already (the traveller may be at the stop). A journey on foot
 * only is always still to make.
 */

/** True where the first ride of [journey] left before [now] (live times): it can no longer be caught from its start. */
fun firstRideLeft(journey: Journey, now: OffsetDateTime): Boolean {
    val first = journey.rides.firstOrNull() ?: return false
    return first.departure.isBefore(now)
}

/**
 * rv103: true where [journey] has begun at [now]: its first leg, a walk to the first ride
 * included, was due to start before [now]. Begun before it was ever on screen, it can only be
 * made by running or luck: the walkthrough of 10.12. showed a journey whose walk had begun before
 * the search came in with an earlier page as the first column and beat the columns still to catch.
 */
fun journeyBegun(journey: Journey, now: OffsetDateTime): Boolean =
    firstRideLeft(journey, now) || journey.departure.plusSeconds(JOURNEY_BEGUN_GRACE_SECONDS).isBefore(now)

/**
 * How long after its start a journey still counts as not begun (s): a search from where the user
 * is times the walk from the moment it was asked, and its answer comes seconds later.
 */
const val JOURNEY_BEGUN_GRACE_SECONDS = 60L

/**
 * The ids of [journeys] the chart must not show as columns at [now]: those that have begun
 * ([journeyBegun]; rv99 took the first ride alone, rv103 the walk to it too), unless they are kept
 * ([keep]: followed, open, picked) or were on screen before ([onScreen], by id) while nothing but
 * the times changed. So a journey that leaves while it is looked at stays where it is, but none
 * that has begun comes in as a new column: not at the first result of a search, not after another
 * level, not with a page loaded by itself.
 */
fun leftBeforeShown(journeys: List<Journey>, now: OffsetDateTime, keep: Set<String>, onScreen: Set<String>): Set<String> {
    var out: HashSet<String>? = null
    for (journey in journeys) {
        if (journey.id in keep || journey.id in onScreen || !journeyBegun(journey, now)) continue
        if (out == null) out = HashSet()
        out += journey.id
    }
    return out ?: emptySet()
}
