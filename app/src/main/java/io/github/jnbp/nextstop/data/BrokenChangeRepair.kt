package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime

/*
 * rv72: journeys repaired where a change broke by the live times. A delay makes a change
 * impossible (the ride on leaves before the traveller can be there, see journeyReachable): the
 * chart then had only the broken journey ("zu spät", or hidden), and a long-distance train runs
 * rarely, so the traveller needs that very train with the next way on that still works (the
 * owner: RJ to Dresden with +42, the S1 there missed). For every such journey of a search one
 * connecting search is made from the station of the broken change, from the live arrival there
 * on (see [repairRequests]), and the journey is put together again: the same rides up to the
 * change, then the best way on that can be caught by the live times (see [repairedJourney]). It
 * joins the list as any journey the app puts together (see withTighterJourneys) and is rated and
 * selected by the same rules; the broken one stays what it is. Times stay live: the rides up to
 * the change are the very legs of the journey, the way on those of the search just made.
 *
 * Pure; the searches are made by the app in the foreground (see RepairJourneysEffect in AppRoot.kt), a few per
 * search ([REPAIR_SEARCH_CAP]). A delay that grows asks again: the key holds the live arrival.
 */

/** The most repair searches for the journeys of one search. */
const val REPAIR_SEARCH_CAP = 6

/** The journeys asked for by one repair search. */
const val REPAIR_RESULTS = 6

/**
 * The first change of [journey] that cannot be made by the live times (the same test as
 * journeyReachable: the ride on leaves before the walk to it is done, by the plausible arrival);
 * null where every change works or the journey is cancelled.
 */
fun brokenChange(journey: Journey): MissChange? {
    if (journey.cancelled) return null
    return missChanges(journey).firstOrNull { change ->
        changeGapMinutes(change.arriving.plausible(), change.next) < change.needMinutes
    }
}

/**
 * One repair search: from [stop], the station of a broken change of each of [journeys] (with the
 * legs kept before it), leaving from [from] (the live arrival there and the walk the change
 * needs) on; for a change on foot to another stop from the station of the arrival, at the
 * arrival. [key]: the change and the live arrival minute, so a grown delay is asked again.
 */
class RepairRequest(
    val key: String,
    val stop: Stop,
    val arriving: Leg,
    val from: OffsetDateTime,
    val journeys: List<Pair<Journey, Int>>,
)

/** The key of a repair search (see [RepairRequest.key]). */
fun repairKey(change: MissChange): String =
    change.key + "~" + Math.floorDiv(change.arriving.plausible().arrival.toEpochSecond(), 60L)

/**
 * The repair searches [journeys] need (see [brokenChange]), one per broken change and live
 * arrival, in the order of the journeys; those in [asked] left out, at most [cap].
 */
fun repairRequests(journeys: List<Journey>, asked: Set<String>, cap: Int = REPAIR_SEARCH_CAP): List<RepairRequest> {
    if (cap <= 0) return emptyList()
    val out = LinkedHashMap<String, RepairRequest>()
    val members = HashMap<String, MutableList<Pair<Journey, Int>>>()
    for (journey in journeys) {
        val change = brokenChange(journey) ?: continue
        val key = repairKey(change)
        if (key in asked) continue
        members[key]?.let {
            it += journey to change.keepLegs
            continue
        }
        if (out.size >= cap) continue
        val arriving = change.arriving.plausible()
        val next = change.next
        // A change at one station: from the stop the ride on leaves from, once the change is made.
        // rv72 review: one on foot to another stop (the tram in front of the station): from the
        // station the ride arrives at, from its arrival on, so the way on comes with its walk and
        // starts where the kept rides end (see repairedJourney); asked from the other stop, no
        // answer could be used.
        val atStation = next.fromPlace != null && sameStation(next.fromPlace, next.from, arriving.toPlace, arriving.to)
        val stop = if (atStation) next.fromPlace!! else change.stop
        if (stop.id.isEmpty()) continue
        val from = if (atStation) arriving.arrival.plusMinutes(change.needMinutes) else arriving.arrival
        out[key] = RepairRequest(key, stop, change.arriving, from, emptyList())
        members[key] = mutableListOf(journey to change.keepLegs)
    }
    return out.values.map { RepairRequest(it.key, it.stop, it.arriving, it.from, members.getValue(it.key)) }
}

/**
 * [journey] with its first [keepLegs] legs (up to a broken change) and then the best of [found]
 * (journeys from the station of that change to the destination, see [repairRequests]) that
 * makes the whole journey work by the live times: of those whose new change can be made at the
 * usual pace (Knapp or looser), else of all that work, the one that gets there first, then with
 * fewer rides, then leaving last. Null where none works. The way on never boards the ride that
 * was missed.
 */
fun repairedJourney(journey: Journey, keepLegs: Int, found: List<Journey>): Journey? {
    val arriving = journey.legs.getOrNull(keepLegs - 1) ?: return null
    if (arriving.walking) return null
    val missed = journey.legs.drop(keepLegs).firstOrNull { !it.walking }
    val made = found.mapNotNull { option ->
        val start = option.legs.firstOrNull() ?: return@mapNotNull null
        if (option.rides.isEmpty() || option.cancelled) return@mapNotNull null
        if (!sameStation(start.fromPlace, start.from, arriving.toPlace, arriving.to)) return@mapNotNull null
        val first = option.rides.first()
        if (missed != null && missSameTrip(first, missed)) return@mapNotNull null
        val repaired = spliceJourney(journey, keepLegs, option).copy(foundLevel = journey.foundLevel)
        if (!journeyReachable(repaired)) return@mapNotNull null
        // rv81: no way on that only re-splits the line arrived on (see SuggestionRule.kt).
        if (addsSameLineSplit(journey.legs.drop(keepLegs - 1), listOf(arriving) + option.legs)) return@mapNotNull null
        // The change made at the station (none where the way on goes on in the same vehicle): to prefer one that works at the usual pace.
        val nextIndex = keepLegs + option.legs.indexOfFirst { !it.walking }
        val at = journeyChangesOf(repaired).firstOrNull { it.nextIndex == nextIndex }
        val sensible = at == null || at.tightness != Tightness.VeryRisky
        Triple(repaired, sensible, first)
    }
    val pool = made.filter { it.second }.ifEmpty { made }
    return pool.minWithOrNull(
        compareBy<Triple<Journey, Boolean, Leg>>({ it.first.arrival.toInstant() }, { it.first.rides.size }, { -it.third.departure.toEpochSecond() }),
    )?.first
}

/** The journeys [request] makes of [found] (the answer to its search): one per journey of it that can be repaired. */
fun repairedJourneys(request: RepairRequest, found: List<Journey>): List<Journey> =
    request.journeys.mapNotNull { (journey, keepLegs) -> repairedJourney(journey, keepLegs, found) }

/**
 * The journey of [pool] that repairs [journey] where its change broke (see [brokenChange]): the
 * same runs up to that change, then another way on, and it works by the live times; of several
 * the one that gets there first. Made by a repair search or found by the provider alike. The
 * details of the broken journey offer it (see RepairOffer). Null where the journey is not
 * broken or nothing in [pool] repairs it.
 */
fun repairFor(journey: Journey, pool: List<Journey>): Journey? {
    val change = brokenChange(journey) ?: return null
    val rides = journey.rides
    val k = change.rideIndex
    if (k <= 0 || k >= rides.size) return null
    return pool.asSequence().filter { other ->
        if (other === journey || other.id == journey.id || other.cancelled) return@filter false
        val theirs = other.rides
        theirs.size > k && (0 until k).all { missSameTrip(theirs[it], rides[it]) } && !missSameTrip(theirs[k], rides[k]) && journeyReachable(other) &&
            !addsSameLineSplit(journey.legs, other.legs)
    }.minByOrNull { it.arrival.toInstant() }
}
