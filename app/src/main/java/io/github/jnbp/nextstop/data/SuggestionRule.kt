package io.github.jnbp.nextstop.data

import java.time.Duration

/*
 * rv81: one rule for every way the app suggests on a followed trip (the shortcut alert and its
 * "better connection" notice, Plan B under a change, the repair of a broken change). A
 * suggestion must be meaningfully different and really better.
 *
 * Seen on a real trip: the plan rode one S-Bahn line from a central stop to a stop further out;
 * the alert offered "3' schneller" with the same line from the same stop, then a change at a
 * stop on the way into another run of that same line (a short run, so its destination had
 * another name), then on to the same stop. Runs of one line in one direction keep their order:
 * the first vehicle, being at the change first, gets everywhere ahead no later, so such a change
 * never wins time. The gain came from comparing the plan's live (delayed) arrival with the
 * timetable-only arrival of the run behind. The same-line rule of #34 (sameLineBehind) did not
 * catch it because it recognises a direction only by an equal destination name.
 *
 * So, for every suggestion:
 *  1. No re-split of one line ([sameLineSplit]): a change between two runs of one line, where
 *     the first does not end and the second does not go back, that the plan does not make itself,
 *     unless the plan's own stops of that vehicle show the change to be real (another branch, or
 *     an express that overtakes, on one basis; see [splitProvedReal]).
 *  2. Compared on one basis ([onPlanBasis]): a ride of the suggestion that has only timetable
 *     times, on a line the plan rides with a live delay, is taken to run that late as well. The
 *     arrival is at the same place (the destination, final walk included) on both sides.
 *  3. A minimum real gain where the suggestion is offered as faster (the threshold of the
 *     shortcut alert, at least [MIN_GAIN_SECONDS]).
 */

/**
 * True when [next], taken at the stop where [ride] is left, is only another run of the line of
 * [ride] in the same direction: one line (see [rapidLineName]) of one family, the change at one
 * station, other vehicles, the vehicle of [ride] not ending there, [next] not going back the way
 * [ride] came, and no other platform where both name theirs (that may be another branch).
 * Unlike [staysSeatedAhead] the direction need not have the same name: a short run ("towards
 * the depot halfway") behind a full run is the same direction as long as it does not go back.
 */
fun sameLineSplit(ride: Leg, next: Leg): Boolean {
    if (ride.walking || next.walking || ride.cancelled || next.cancelled) return false
    if (ride.tripId != null && ride.tripId == next.tripId) return false
    val line = rapidLineName(ride.line, ride.product) ?: return false
    if (isProductWord(line) || sameVehicle(ride, next) || line != rapidLineName(next.line, next.product)) return false
    if (modeFamily(ride.product) != modeFamily(next.product)) return false
    if (!sameStation(ride.toPlace, ride.to, next.fromPlace, next.from)) return false
    val arriving = platformKey(ride.arrivalPlatform)
    val leaving = platformKey(next.departurePlatform)
    if (arriving != null && leaving != null && arriving != leaving) return false
    // The vehicle of [ride] ends at the change: the change is real.
    val here = stationNameKey(ride.toPlace?.name ?: ride.to)
    val towards = ride.direction?.let { stationNameKey(it) }.orEmpty()
    if (towards.isEmpty() || here.isEmpty()) return false
    if (here == towards || towards.endsWith(here) || here.endsWith(towards)) return false
    return !goesBack(ride, next)
}

/**
 * True when [next] goes back the way [ride] came: towards where [ride] started or a stop it
 * passed, by its destination, or its next stop is the stop [ride] came from.
 */
private fun goesBack(ride: Leg, next: Leg): Boolean {
    val towards = next.direction?.let { stationNameKey(it) }.orEmpty()
    val behind = listOf(ride.fromPlace?.name ?: ride.from) + ride.stopovers.dropLast(1).map { it.place?.name ?: it.name }
    if (towards.isNotEmpty() && behind.any { stationNameKey(it) == towards }) return true
    val previous = ride.stopovers.getOrNull(ride.stopovers.size - 2) ?: return false
    val following = next.stopovers.getOrNull(1) ?: return false
    return sameStation(previous.place, previous.name, following.place, following.name)
}

/**
 * The same-line splits of [legs] (see [sameLineSplit]) from the leg [from] on, each as the line
 * and the station of its change: rides with only walks within the station between them.
 */
fun sameLineSplits(legs: List<Leg>, from: Int = 0): List<String> {
    val out = mutableListOf<String>()
    var previous: Leg? = null
    for (index in legs.indices) {
        val leg = legs[index]
        if (leg.walking) continue
        val before = previous
        previous = leg
        if (before == null || index < from) continue
        if (sameLineSplit(before, leg)) out += splitKey(before, leg)
    }
    return out
}

private fun splitKey(ride: Leg, next: Leg): String =
    "${rapidLineName(ride.line, ride.product)}@${stationNameKey(ride.toPlace?.name ?: ride.to)}"

/**
 * True when [suggested] (the legs from where it differs: the ride the traveller comes on first,
 * then the suggested way) re-splits one line where [plan] (the legs of the plan from the same
 * point) does not: a change that wins nothing and only asks the traveller to get off and on.
 */
fun addsSameLineSplit(plan: List<Leg>, suggested: List<Leg>): Boolean {
    val own = sameLineSplits(plan).toSet()
    var previous: Leg? = null
    for (leg in suggested) {
        if (leg.walking) continue
        val before = previous
        previous = leg
        if (before == null || !sameLineSplit(before, leg)) continue
        if (splitKey(before, leg) in own || splitProvedReal(plan, before, leg)) continue
        return true
    }
    return false
}

/**
 * True where the plan itself shows that the change from [ride] into [next] (a [sameLineSplit])
 * is a real one: the plan rides the vehicle of [ride] on beyond the change, with its stops, and
 * [next] goes elsewhere from there (its next stop is another: a branch, or an express that skips
 * it), or gets to a later stop of that vehicle at least [MIN_GAIN_SECONDS] before it, on the
 * plan's basis (a timetable-only [next] as late as the plan's line, see [onPlanBasis]): an
 * overtake. Without such stops nothing is known and the order of the runs counts.
 */
private fun splitProvedReal(plan: List<Leg>, ride: Leg, next: Leg): Boolean {
    val own = plan.firstOrNull { !it.walking && sameVehicle(it, ride) } ?: return false
    val stops = own.stopovers
    val at = stops.indexOfFirst { sameStation(it.place, it.name, next.fromPlace, next.from) }
    if (at < 0 || at >= stops.lastIndex) return false
    val theirs = next.stopovers
    val from = theirs.indexOfFirst { sameStation(it.place, it.name, next.fromPlace, next.from) }
    if (from < 0 || from >= theirs.lastIndex) return false
    val ownNext = stops[at + 1]
    val theirNext = theirs[from + 1]
    if (!sameStation(ownNext.place, ownNext.name, theirNext.place, theirNext.name)) return true
    val late = if (next.realtime) 0L else rapidLineName(next.line, next.product)?.let { planDelays(plan)[it] } ?: 0L
    for (index in from + 1..theirs.lastIndex) {
        val stop = theirs[index]
        val mine = (at + 1..stops.lastIndex).firstOrNull { sameStation(stops[it].place, stops[it].name, stop.place, stop.name) } ?: continue
        val ownTime = stops[mine].arrival ?: stops[mine].departure ?: continue
        val theirTime = (stop.arrival ?: stop.departure ?: continue).plusSeconds(late)
        return Duration.between(theirTime, ownTime).seconds >= MIN_GAIN_SECONDS
    }
    return false
}

/** The live delay (s) of each line [plan] rides late (by [rapidLineName]), at the arrival of its rides. */
private fun planDelays(plan: List<Leg>): Map<String, Long> {
    val delays = HashMap<String, Long>()
    for (ride in plan) {
        if (ride.walking || !ride.realtime) continue
        val line = rapidLineName(ride.line, ride.product) ?: continue
        val planned = ride.plannedArrival ?: continue
        val late = Duration.between(planned, ride.arrival).seconds
        if (late > 0) delays[line] = maxOf(delays[line] ?: 0L, late)
    }
    return delays
}

/**
 * [option] on the basis of [plan] (rides of the followed journey from the same point, with
 * their live times): a ride of [option] that has only timetable times ([Leg.realtime] false)
 * on a line [plan] rides with a live delay is taken to arrive that late too, and a walk right
 * after it moves along. A plan that is late on a line makes no timetable run of that line look
 * faster. A ride that is one of the plan's own vehicles is left as it is (its basis is the own
 * vehicle's, see [onOwnBasis]: not late twice), and a later ride of another vehicle keeps its
 * times (it leaves when it leaves; whether its change still works is for [reachableAt]).
 */
fun onPlanBasis(plan: List<Leg>, option: Journey): Journey {
    val delays = planDelays(plan)
    if (delays.isEmpty()) return option
    var shift = 0L
    var changed = false
    val legs = option.legs.map { leg ->
        if (leg.walking) {
            if (shift <= 0) return@map leg
            changed = true
            return@map leg.copy(departure = leg.departure.plusSeconds(shift), arrival = leg.arrival.plusSeconds(shift))
        }
        val late = if (leg.realtime || plan.any { sameVehicle(it, leg) }) 0L else rapidLineName(leg.line, leg.product)?.let { delays[it] } ?: 0L
        shift = late
        if (late <= 0) return@map leg
        changed = true
        // The ride is boarded as found (it is the train behind that is late), it arrives later.
        leg.copy(arrival = leg.arrival.plusSeconds(late))
    }
    return if (changed) option.copy(legs = legs) else option
}

/** Why a suggestion is turned down by [suggestionVerdict]. */
enum class SuggestionVerdict { Ok, SameLineSplit, NoRealGain }

/**
 * The one rule for a suggestion (see the top of the file): [suggested] the legs of the
 * suggestion from where it starts (with the ride the traveller comes on first, see
 * [joinedAtPoint]), [plan] the legs of the plan from the same point, [gainSeconds] its gain on
 * one basis (see [onPlanBasis]) and [minGainSeconds] the least gain it needs (null where it is
 * not offered as faster, as in Plan B, which lists later ways too).
 */
fun suggestionVerdict(plan: List<Leg>, suggested: List<Leg>, gainSeconds: Long?, minGainSeconds: Long?): SuggestionVerdict = when {
    addsSameLineSplit(plan, suggested) -> SuggestionVerdict.SameLineSplit
    minGainSeconds != null && (gainSeconds == null || gainSeconds < maxOf(minGainSeconds, MIN_GAIN_SECONDS)) -> SuggestionVerdict.NoRealGain
    else -> SuggestionVerdict.Ok
}

/**
 * The legs of a suggestion [option] found from [point] as the traveller would take them, for
 * [suggestionVerdict]: the last ride kept (on board cut at [point]) and its walk, then [option],
 * as found (not joined by [mergeThroughRuns], which may take a re-split for a through run).
 */
fun suggestedLegsAt(point: ReplanPoint, option: Journey): List<Leg> {
    val lastRide = point.kept.indexOfLast { !it.walking }
    return (if (lastRide < 0) emptyList() else point.kept.drop(lastRide)) + option.legs
}

/**
 * rv99 (walkthrough of 10.12.: "3′ früher · nimm die S8 ab Bornholmer Str. um 13:13", the very
 * train of the plan, "Unverändert: 4 Abschnitte"): true where [suggested] rides exactly the
 * vehicles of [plan] between the same stops (see suggestionDiff): no ride given up, none taken.
 * Such a "suggestion" is the plan with other times, never a way to offer; the suggestion view
 * and the faster-way watch turn it down, as every suggestion is checked by the rule above.
 */
fun suggestionIsPlan(plan: Journey, suggested: Journey): Boolean {
    val diff = suggestionDiff(plan, suggested)
    return diff.added.none { !it.walking } && diff.dropped.none { !it.walking }
}

/**
 * rv99: the minutes the suggestion view shows for the walk [walk] of [legs]: a change (a ride
 * before and after it) as the journey page says it, from the arrival of the ride before to the
 * departure of the ride after ("Umstieg · 17′"); any other walk as the page times it
 * (shownWalkMinutes: measured ways and the drawn way, not only the provider's minutes).
 * Null for a ride.
 */
fun suggestionWalkMinutes(walk: Leg, legs: List<Leg>): Pair<Boolean, Long>? {
    if (!walk.walking) return null
    val index = legs.indexOf(walk)
    val before = legs.take(index.coerceAtLeast(0)).lastOrNull()
    val after = legs.getOrNull(index + 1)
    if (index > 0 && before != null && !before.walking && after != null && !after.walking) {
        return true to Duration.between(before.arrival, after.departure).toMinutes().coerceAtLeast(0)
    }
    return false to shownWalkMinutes(walk, legs)
}
