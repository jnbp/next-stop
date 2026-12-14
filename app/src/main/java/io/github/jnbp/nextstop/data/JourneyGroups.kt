package io.github.jnbp.nextstop.data

import java.time.Duration

/*
 * #57: fewer, truly different columns. A search early in the morning showed some forty columns
 * that were one journey: the same walk and the same U3, and then one of six buses that all got
 * there within a few minutes (X10, 112, 118, 115, 623, 285), and some of them twice: once as
 * the provider sent it and once as the app put it together from the U3 and a connection at its
 * end (TightJourneys). Each was right on its own; side by side they buried the choice.
 *
 * - The same rides are one journey, whatever the walks (see ridesKey): the best copy stays.
 *   So are the same rides found by two sources under two names (rv123, see
 *   sameRidesAcrossSources): "FEX 605" of the VBB and "FEX 021889" of DELFI.
 * - The same rides up to a short last bus or tram (a feeder of at most FEEDER_MINUTES) that
 *   get there within FEEDER_SPREAD_MINUTES of the best one are one column: the best one, with
 *   the number of the others ([Journey.groupedAlternatives]). rv123: so are those with only
 *   another short first bus or tram to the same trains that set off within
 *   FEEDER_START_SPREAD_MINUTES of the best one (see startFeederKey).
 * - A tighter level offers only journeys that are new after that (see newExtras), and at most
 *   TIGHTER_EXTRA_CAP of them within TIGHTER_EXTRA_WINDOW_MINUTES of each other.
 */

/** The longest last ride that counts as a feeder to the destination, in minutes. */
const val FEEDER_MINUTES = 15L

/** How much later than the best one a feeder variant may arrive and still go into its column. */
const val FEEDER_SPREAD_MINUTES = 5L

/**
 * rv123: how far apart in time to set off variants with another short first bus or tram may be
 * and still be one column. Not more: a way that sets off earlier or later is a choice of its own.
 */
const val FEEDER_START_SPREAD_MINUTES = 2L

/** The most journeys a tighter level adds to those of the level before it, within TIGHTER_EXTRA_WINDOW_MINUTES. */
const val TIGHTER_EXTRA_CAP = 6

/**
 * The span the cap of a tighter level counts in, by departure: about one page of a search. The
 * pages of hours leafed through each get their few, not only the first page (r40).
 */
const val TIGHTER_EXTRA_WINDOW_MINUTES = 60L

/**
 * One ride as the vehicle the traveller is in: line, boarding station and planned departure,
 * and the station it is left at. Not the planned arrival: a ride joined by staying seated
 * carries an estimate there that changes once the vehicle's own time is known (see
 * withSeatedTimes), and the same ride found twice must have the same key.
 */
internal fun rideIdentity(ride: Leg, withEnd: Boolean = true): String {
    val line = ride.line?.let { normalLine(it) } ?: "?"
    val leaves = (ride.plannedDeparture ?: ride.departure).toInstant().epochSecond / 60
    val from = stationNameKey(ride.fromPlace?.name ?: ride.from)
    if (!withEnd) return "$line|$from|$leaves"
    return "$line|$from|$leaves>${stationNameKey(ride.toPlace?.name ?: ride.to)}"
}

/** The rides of [journey] as one key (see [rideIdentity]); walks do not count. */
fun ridesKey(journey: Journey): String = journey.ridesKeyKept ?: journey.rides.joinToString("/") { rideIdentity(it) }.also { journey.ridesKeyKept = it }

/** The better of two copies or variants first: the earlier arrival, then fewer changes, then the more relaxed level. */
private val bestFirst: Comparator<Journey> = compareBy<Journey> { it.cancelled }
    .thenBy { it.arrival.toInstant() }
    .thenBy { it.transfers }
    .thenBy { journeyComfort(it).ordinal }

/**
 * [journeys] with each set of the same rides (see [ridesKey]) once: the best copy (see
 * bestFirst; of equal ones the first) in the place of the first of them. Journeys without a
 * ride stay as they are.
 */
fun withoutDuplicateRides(journeys: List<Journey>, prefer: Set<String> = emptySet()): List<Journey> = withoutSourceTwins(withoutSameRidesKey(journeys), prefer)

private fun withoutSameRidesKey(journeys: List<Journey>): List<Journey> {
    if (journeys.size < 2) return journeys
    val best = LinkedHashMap<String, Journey>()
    for (journey in journeys) {
        if (journey.rides.isEmpty()) continue
        val key = ridesKey(journey)
        val known = best[key]
        if (known == null || bestFirst.compare(journey, known) < 0) best[key] = journey
    }
    if (best.size == journeys.count { it.rides.isNotEmpty() }) return journeys
    val placed = HashSet<String>()
    return journeys.mapNotNull { journey ->
        if (journey.rides.isEmpty()) return@mapNotNull journey
        val key = ridesKey(journey)
        if (placed.add(key)) best.getValue(key) else null
    }
}

/**
 * The rides of [journey] before its last one when that last one is a short bus or tram (see
 * FEEDER_MINUTES), as a key: the last of them by the vehicle only, wherever it is left, as the
 * stop to get off follows the feeder. Null where the journey has no such feeder or nothing before it.
 */
internal fun feederPrefix(journey: Journey): String? {
    // Kept with the journey (r50); "" stands for none.
    journey.feederKeyKept?.let { return it.ifEmpty { null } }
    return feederPrefixOf(journey).also { journey.feederKeyKept = it ?: "" }
}

private fun feederPrefixOf(journey: Journey): String? {
    val rides = journey.rides
    if (rides.size < 2 || journey.cancelled) return null
    val last = rides.last()
    val family = modeFamily(last.product)
    if (family != ModeFamily.Bus && family != ModeFamily.Tram) return null
    if (Duration.between(last.departure, last.arrival).toMinutes() > FEEDER_MINUTES) return null
    val before = rides.dropLast(1)
    return before.dropLast(1).joinToString("/") { rideIdentity(it) } + "/" + rideIdentity(before.last(), withEnd = false)
}

/*
 * rv123, one ride under two names. The search asks two sources (the VBB and Transitous, or two
 * feeds of Transitous) and the app puts journeys together from both: the airport express from
 * Potsdamer Platz came as "FEX 605" (VBB, handle "1|103521|...") and as "FEX 021889" (DELFI),
 * at the very same minutes between the same stations; a bus trip came as 741 in one answer and
 * as 738 in the next under the same handle. Neither the names (ridesKey) nor the train numbers
 * (sameRunTwins) are the same, so the chart could show the journey twice, side by side.
 */

/**
 * True when [a] and [b] are one ride as two sources (or two answers) name it: the same kind
 * of transport (see [modeFamily]), boarded and left at the same stations (by id, name or within
 * a few hundred metres, see sameRunStation) at the very same planned minutes; and then the same
 * trip handle, or the same line name, or, on rails only, one kind of train ("FEX", "RE") with
 * two numbers where one is a train number (three digits or more) and the two come from two
 * sources (see [rideSource]). "RE 1" and "RE 7" at the same minute stay two trains, a bus is
 * never the train it replaces, and other bus lines are other buses.
 */
fun sameRideAcrossSources(a: Leg, b: Leg): Boolean {
    if (a.walking || b.walking) return false
    val family = modeFamily(a.product)
    if (family != modeFamily(b.product)) return false
    if (plannedMinute(a.plannedDeparture ?: a.departure) != plannedMinute(b.plannedDeparture ?: b.departure)) return false
    if (plannedMinute(a.plannedArrival ?: a.arrival) != plannedMinute(b.plannedArrival ?: b.arrival)) return false
    if (!sameRunStation(a.fromPlace, a.from, b.fromPlace, b.from) || !sameRunStation(a.toPlace, a.to, b.toPlace, b.to)) return false
    if (a.tripId != null && a.tripId == b.tripId) return true
    val lineA = a.line?.let { normalLine(it) }?.takeIf { it.isNotEmpty() } ?: return false
    val lineB = b.line?.let { normalLine(it) }?.takeIf { it.isNotEmpty() } ?: return false
    if (lineA == lineB) return true
    if (family != ModeFamily.Rail) return false
    val runA = LINE_FAMILY.matchEntire(lineA) ?: return false
    val runB = LINE_FAMILY.matchEntire(lineB) ?: return false
    if (runA.groupValues[1] != runB.groupValues[1]) return false
    val numberA = runA.groupValues[2]
    val numberB = runB.groupValues[2]
    if (numberA == numberB) return true
    if (maxOf(numberA.length, numberB.length) < 3) return false
    val sourceA = rideSource(a) ?: return false
    val sourceB = rideSource(b) ?: return false
    return sourceA != sourceB
}

// A kind of train and its number in a normalised line name: "FEX" and "21889" of "FEX021889".
private val LINE_FAMILY = Regex("^([A-Z]{1,4})0*([0-9]+)$")

private fun plannedMinute(time: java.time.OffsetDateTime): Long = Math.floorDiv(time.toEpochSecond(), 60L)

/**
 * Where a ride comes from, by its trip handle: the Transitous feed ("tr:de-DELFI" of
 * "tr:20261211_14:19_de-DELFI_3509578594"), or "hafas" for a HAFAS handle ("1|103521|2|86|...").
 * Null where the handle says nothing.
 */
internal fun rideSource(ride: Leg): String? {
    val trip = ride.tripId ?: return null
    if (trip.startsWith("tr:")) return TRANSITOUS_FEED_NAME.find(trip)?.let { "tr:" + it.groupValues[1] }
    return if (trip.contains('|')) "hafas" else null
}

private val TRANSITOUS_FEED_NAME = Regex("^tr:[0-9]{8}_[0-9]{1,2}:[0-9]{2}_([A-Za-z]{2}-[^_]+)_")

/**
 * True when [a] and [b] ride the same vehicles, each pair one ride (see
 * [sameRideAcrossSources]), whatever the walks: one journey from two sources.
 */
fun sameRidesAcrossSources(a: Journey, b: Journey): Boolean {
    if (a === b) return false
    val ridesA = a.rides
    val ridesB = b.rides
    if (ridesA.isEmpty() || ridesA.size != ridesB.size) return false
    return ridesA.indices.all { sameRideAcrossSources(ridesA[it], ridesB[it]) }
}

/** What two copies of one journey from two sources share (see withoutSourceTwins); null without a ride. */
private fun twinBucket(journey: Journey): String? {
    val rides = journey.rides
    if (rides.isEmpty()) return null
    val first = rides.first()
    val last = rides.last()
    return "${rides.size}|${plannedMinute(first.plannedDeparture ?: first.departure)}|${plannedMinute(last.plannedArrival ?: last.arrival)}"
}

/**
 * rv123: the journeys of [journeys] by what twins share (see [sameRidesAcrossSources]), to ask
 * whether another journey is one of them from another source or under another name: such a copy
 * is never benched beside them (see journeySelection), so no hold brings it back as a second
 * column next to its twin.
 */
class SourceTwinIndex(journeys: List<Journey>) {
    private val byBucket = HashMap<String, MutableList<Journey>>().also { map ->
        for (journey in journeys) twinBucket(journey)?.let { map.getOrPut(it) { ArrayList() } += journey }
    }

    /** True when [journey] rides what one of the journeys rides (see [sameRidesAcrossSources]). */
    fun hasTwinOf(journey: Journey): Boolean {
        val bucket = twinBucket(journey) ?: return false
        return byBucket[bucket]?.any { it !== journey && sameRidesAcrossSources(it, journey) } == true
    }
}

/**
 * Of two copies of one journey (after liveCancellationOver): the user's swap, then one that runs, then one of [prefer] (shown
 * the time before: a provider that names a bus 741 in one answer and 738 in the next does not
 * swap the column), then the better one (see bestFirst), then more rides with live times.
 */
private fun twinFirst(prefer: Set<String>): Comparator<Journey> = compareBy<Journey> { !it.userSwap }
    .thenBy { it.cancelled }
    .thenBy { prefer.isEmpty() || it.id !in prefer }
    .then(bestFirst)
    .thenByDescending { journey -> journey.rides.count { it.realtime } }

/**
 * [journeys] with each journey that two sources found under other names once (see
 * [sameRidesAcrossSources]): the better copy (see twinFirst: one of [prefer] before others;
 * of equal ones the first) in the place of the first. Only journeys with the same number of rides, the first leaving and the
 * last arriving at the same planned minutes are compared.
 */
private fun withoutSourceTwins(journeys: List<Journey>, prefer: Set<String>): List<Journey> {
    if (journeys.size < 2) return journeys
    val buckets = HashMap<String, MutableList<Int>>()
    journeys.forEachIndexed { index, journey ->
        buckets.getOrPut(twinBucket(journey) ?: return@forEachIndexed) { ArrayList() } += index
    }
    if (buckets.values.none { it.size > 1 }) return journeys
    val result = journeys.toMutableList()
    val dropped = BooleanArray(journeys.size)
    val order = twinFirst(prefer)
    for (members in buckets.values) {
        if (members.size < 2) continue
        for (i in members.indices) {
            val first = members[i]
            if (dropped[first]) continue
            for (j in i + 1 until members.size) {
                val second = members[j]
                if (dropped[second] || !sameRidesAcrossSources(journeys[first], journeys[second])) continue
                val challenger = journeys[second]
                val held = result[first]
                val secondFirst = when {
                    challenger.userSwap != held.userSwap -> challenger.userSwap
                    liveCancellationOver(challenger, held) -> true
                    liveCancellationOver(held, challenger) -> false
                    else -> order.compare(challenger, held) < 0
                }
                result[first] = if (secondFirst) {
                    withTwinDetails(journeys[second], result[first])
                } else {
                    withTwinDetails(result[first], journeys[second])
                }
                dropped[second] = true
            }
        }
    }
    return if (dropped.none { it }) journeys else result.filterIndexed { index, _ -> !dropped[index] }
}

/**
 * rv127 (review of rv123): true when [cancelled] says a ride is cancelled that its twin [other]
 * only seems to run, without live times on it (a timetable copy of another source): the copy with
 * the cancellation stays, so the chart never offers a cancelled train as one that runs. Where the
 * other copy has live times on that ride too, the one that runs stays (twinFirst), as for copies
 * under one name (bestFirst).
 */
private fun liveCancellationOver(cancelled: Journey, other: Journey): Boolean {
    if (!cancelled.cancelled || other.cancelled) return false
    val rides = cancelled.rides
    val twins = other.rides
    if (rides.size != twins.size || rides.none { it.cancelled }) return false
    return rides.indices.all { !rides[it].cancelled || !twins[it].realtime }
}

/**
 * [kept] with the hints (bicycles, step-free) and (rv130) the disruption notices that only its
 * dropped twin [other] has of their common rides (see withoutSourceTwins). The VBB's copy of a ride has its hints, Transitous's
 * often only the live times; without them the copy kept would lose to journeys its twin beat
 * (withoutClearlyWorse counts the rides without a hint). Not the platforms: the rating of the
 * changes reads them, and the copy kept is rated as its source sent it (the rating does not
 * read the hints, so it keeps its ratings, see RatingKey).
 */
internal fun withTwinDetails(kept: Journey, other: Journey): Journey {
    val otherRides = other.rides
    var ride = -1
    var changed = false
    val legs = kept.legs.map { leg ->
        if (leg.walking) return@map leg
        ride++
        val twin = otherRides.getOrNull(ride) ?: return@map leg
        val features = if (twin.features.all { it in leg.features }) leg.features else leg.features + twin.features
        // rv130: and the disruption notices only the twin has. The copy kept is mostly Transitous's (its
        // live times win), which carries no remarks of the VBB: the warning sign was gone from the chart.
        val notices = newWarnings(leg.warnings, twin.warnings)
        val filled = leg.copy(
            features = features,
            bikeNote = leg.bikeNote ?: twin.bikeNote,
            warnings = if (notices.isEmpty()) leg.warnings else leg.warnings + notices,
        )
        if (filled == leg) {
            leg
        } else {
            changed = true
            filled
        }
    }
    return if (changed) kept.copy(legs = legs) else kept
}

/**
 * rv123: the rides of [journey] after its first one when that first one is a short bus or tram
 * (see FEEDER_MINUTES), as a key: the first of them by the vehicle and where it is left only,
 * as the stop to board follows the feeder. Null where the journey has no such feeder or nothing after it.
 */
internal fun startFeederKey(journey: Journey): String? {
    // Kept with the journey like feederPrefix; "" stands for none.
    journey.startFeederKeyKept?.let { return it.ifEmpty { null } }
    return startFeederKeyOf(journey).also { journey.startFeederKeyKept = it ?: "" }
}

private fun startFeederKeyOf(journey: Journey): String? {
    val rides = journey.rides
    if (rides.size < 2 || journey.cancelled) return null
    val first = rides.first()
    val family = modeFamily(first.product)
    if (family != ModeFamily.Bus && family != ModeFamily.Tram) return null
    if (Duration.between(first.departure, first.arrival).toMinutes() > FEEDER_MINUTES) return null
    val after = rides.drop(1)
    val main = after.first()
    val line = main.line?.let { normalLine(it) } ?: "?"
    val reaches = (main.plannedArrival ?: main.arrival).toInstant().epochSecond / 60
    val head = "$line>${stationNameKey(main.toPlace?.name ?: main.to)}|$reaches"
    return (listOf(head) + after.drop(1).map { rideIdentity(it) }).joinToString("/")
}

/**
 * [journeys] with the variants that only differ in their short last ride (see [feederPrefix])
 * and arrive within FEEDER_SPREAD_MINUTES of the best of them as one: the best one (see
 * bestFirst) in the place of the first of them, counting the others in
 * [Journey.groupedAlternatives]. Other journeys stay as they are, the same objects.
 * rv127: a journey of [keep] (followed, open, selected) is no part of any set: never counted into
 * another one's column (r50: a selected column must not vanish), and the others group as without it.
 */
fun groupFeederAlternatives(journeys: List<Journey>, keep: Set<String> = emptySet()): List<Journey> =
    // rv123: then those with only another short first bus or tram that set off at about the same
    // time; of equal ones the one that sets off later stands for them. One that is clearly better
    // (leaves later, arrives no later) has taken the other out already (withoutClearlyWorse).
    groupedBy(groupedBy(journeys, { feederPrefix(it) }, bestFirst, keep) { _, _ -> true }, { startFeederKey(it) }, laterStartFirst, keep) { best, other ->
        Duration.between(best.departure, other.departure).abs().toMinutes() <= FEEDER_START_SPREAD_MINUTES
    }

/** Of variants with another first bus or tram: the better one (see bestFirst), then the one that sets off later. */
private val laterStartFirst: Comparator<Journey> = bestFirst.thenByDescending { it.departure.toInstant() }

/**
 * [journeys] grouped by [key] (see groupFeederAlternatives): of each set the first by [order],
 * with those that [fits] and arrive within FEEDER_SPREAD_MINUTES of it counted as its alternatives.
 */
private fun groupedBy(journeys: List<Journey>, key: (Journey) -> String?, order: Comparator<Journey>, keep: Set<String>, fits: (Journey, Journey) -> Boolean): List<Journey> {
    if (journeys.size < 2) return journeys
    val buckets = LinkedHashMap<String, MutableList<Int>>()
    journeys.forEachIndexed { index, journey ->
        if (keep.isNotEmpty() && journey.id in keep) return@forEachIndexed
        key(journey)?.let { buckets.getOrPut(it) { mutableListOf() } += index }
    }
    if (buckets.values.none { it.size > 1 }) return journeys
    // For each journey: the one that stands for it (its own index where it stays itself).
    val standsFor = IntArray(journeys.size) { it }
    val extra = IntArray(journeys.size)
    for (members in buckets.values) {
        if (members.size < 2) continue
        val left = members.sortedWith { a, b -> order.compare(journeys[a], journeys[b]).takeIf { it != 0 } ?: a.compareTo(b) }.toMutableList()
        while (left.isNotEmpty()) {
            val best = left.removeAt(0)
            val limit = journeys[best].arrival.plusMinutes(FEEDER_SPREAD_MINUTES)
            val group = left.filter { !journeys[it].arrival.isAfter(limit) && fits(journeys[best], journeys[it]) }
            left.removeAll(group)
            if (group.isEmpty()) continue
            // The column stands where the first of the group stood.
            val place = (group + best).min()
            standsFor[place] = best
            for (member in group + best) if (member != place) standsFor[member] = -1
            extra[best] = group.size + group.sumOf { journeys[it].groupedAlternatives }
        }
    }
    return journeys.indices.mapNotNull { index ->
        val shown = standsFor[index]
        when {
            shown < 0 -> null
            extra[shown] > 0 -> journeys[shown].let { it.copy(groupedAlternatives = it.groupedAlternatives + extra[shown]) }
            else -> journeys[shown]
        }
    }
}

/**
 * Of [hidden], the journeys of a tighter level, those that are new beside [shown]: not the same
 * rides as one shown (see [ridesKey], and rv123 [sameRidesAcrossSources]), not a variant of one
 * shown with another short first bus or tram (see [startFeederKey]) and not a variant of one shown with another short last
 * ride that gets there within FEEDER_SPREAD_MINUTES of it (see [feederPrefix]); grouped among
 * themselves (see [groupFeederAlternatives]) and at most [cap] within TIGHTER_EXTRA_WINDOW_MINUTES
 * of each other by departure, the first in their order (see [cappedInTime]). Those of [sticky]
 * (ids: the journeys the chart of this search showed the time before) are never capped away: a
 * delay that made another journey a Sprint one took a later Sprint column off the chart.
 */
fun newExtras(hidden: List<Journey>, shown: List<Journey>, cap: Int = TIGHTER_EXTRA_CAP, sticky: Set<String> = emptySet()): List<Journey> {
    val shownRides = shown.mapTo(HashSet()) { ridesKey(it) }
    val shownFeeders = HashMap<String, MutableList<Journey>>()
    for (journey in shown) feederPrefix(journey)?.let { shownFeeders.getOrPut(it) { mutableListOf() } += journey }
    // rv123: the same rides from another source, and another short first bus or tram to the same trains.
    val shownTwins = HashMap<String, MutableList<Journey>>()
    for (journey in shown) twinBucket(journey)?.let { shownTwins.getOrPut(it) { mutableListOf() } += journey }
    val shownStarts = HashMap<String, MutableList<Journey>>()
    for (journey in shown) startFeederKey(journey)?.let { shownStarts.getOrPut(it) { mutableListOf() } += journey }
    fun arrivesNear(journey: Journey, kept: Journey) =
        !journey.arrival.isBefore(kept.arrival.minusMinutes(FEEDER_SPREAD_MINUTES)) &&
            !journey.arrival.isAfter(kept.arrival.plusMinutes(FEEDER_SPREAD_MINUTES))
    val fresh = hidden.filter { journey ->
        if (journey.rides.isNotEmpty() && ridesKey(journey) in shownRides) return@filter false
        val bucket = twinBucket(journey)
        if (bucket != null && shownTwins[bucket].orEmpty().any { sameRidesAcrossSources(it, journey) }) return@filter false
        val start = startFeederKey(journey)
        if (start != null && shownStarts[start].orEmpty().any { kept ->
                arrivesNear(journey, kept) && Duration.between(kept.departure, journey.departure).abs().toMinutes() <= FEEDER_START_SPREAD_MINUTES
            }
        ) {
            return@filter false
        }
        val prefix = feederPrefix(journey) ?: return@filter true
        shownFeeders[prefix].orEmpty().none { kept -> arrivesNear(journey, kept) }
    }
    return cappedInTime(groupFeederAlternatives(withoutDuplicateRides(fresh)), cap, sticky)
}

/**
 * The first of [journeys] in their order, a journey left out where [cap] taken already leave
 * within TIGHTER_EXTRA_WINDOW_MINUTES of it: a few around every time, not a few in all. Those
 * whose id is in [sticky] are taken first, whatever the cap.
 */
internal fun cappedInTime(journeys: List<Journey>, cap: Int, sticky: Set<String> = emptySet()): List<Journey> {
    if (journeys.size <= cap) return journeys
    val window = Duration.ofMinutes(TIGHTER_EXTRA_WINDOW_MINUTES)
    // Those shown before keep their place; the cap only limits what comes new beside them.
    val taken = ArrayList<Journey>()
    if (sticky.isNotEmpty()) journeys.filterTo(taken) { it.id in sticky }
    if (taken.size == journeys.size) return journeys
    val stuck = taken.size
    for (journey in journeys) {
        if (stuck > 0 && journey.id in sticky) continue
        val leaves = journey.departure
        val near = taken.count { Duration.between(it.departure, leaves).abs() < window }
        if (near < cap) taken += journey
    }
    if (stuck == 0) return taken
    val picked = taken.mapTo(HashSet()) { it.id }
    return journeys.filter { it.id in picked }
}

/*
 * #233: one train, two columns, once running and once "Fällt aus". A search from an address
 * finds several ways to the same long-distance train: by another bus to another station on
 * its run, say. When one of them cannot be done (the train skips the stop it is boarded at
 * today, or its feeder is cancelled), the provider marks that whole journey cancelled while the
 * same train runs in the other one. Both have other rides (see ridesKey), so neither
 * withoutDuplicateRides nor withoutReplacedJourneys (same stations) takes it, and the chart
 * showed the same train with the same arrival twice, once struck through.
 */

/**
 * The ride a journey is made for: its longest ride by planned time (the long-distance train
 * after a short bus). Null for a journey without a ride.
 */
private fun mainRide(journey: Journey): Leg? = journey.rides.maxByOrNull { ride ->
    Duration.between(ride.plannedDeparture ?: ride.departure, ride.plannedArrival ?: ride.arrival).seconds
}

/**
 * True when [ride] (of a running journey) is the very vehicle of [main] and leaves it at the same
 * station at the same planned time: the same run by its handle, or without one the same line.
 * Where it is boarded does not matter: that is what tells the variants apart.
 */
private fun ridesTheSameTrainTo(ride: Leg, main: Leg): Boolean {
    if (ride.walking || ride.cancelled) return false
    val sameRun = if (ride.tripId != null && main.tripId != null) {
        ride.tripId == main.tripId
    } else {
        ride.product == main.product && ride.line != null && main.line != null &&
            normalLine(ride.line) == normalLine(main.line)
    }
    if (!sameRun) return false
    val reach = (ride.plannedArrival ?: ride.arrival).toInstant()
    val mainReach = (main.plannedArrival ?: main.arrival).toInstant()
    return reach == mainReach && sameStation(ride.toPlace, ride.to, main.toPlace, main.to)
}

/**
 * [journeys] without a cancelled variant of a way that another one of them goes (#233): a
 * cancelled journey is left out when a journey that is not cancelled rides the same train as
 * its main ride (see [mainRide]) to the same station at the same planned time and gets to the
 * destination no later. That is one way with one honest status, the one that runs; a train
 * that is cancelled all along stays visible in every journey that takes it, as does a
 * cancelled journey that would have got there earlier. Journeys whose rest the user swapped
 * ([Journey.userSwap]) stay; journeys the app put together compete like any other (r44). The order is kept.
 */
fun withoutCancelledVariants(journeys: List<Journey>): List<Journey> {
    if (journeys.size < 2 || journeys.none { it.cancelled }) return journeys
    val running = journeys.filter { !it.cancelled && it.rides.isNotEmpty() }
    if (running.isEmpty()) return journeys
    val kept = journeys.filter { journey ->
        if (!journey.cancelled || journey.userSwap) return@filter true
        val main = mainRide(journey) ?: return@filter true
        val arrives = journey.arrival.toInstant()
        running.none { other ->
            !other.arrival.toInstant().isAfter(arrives) && other.rides.any { ridesTheSameTrainTo(it, main) }
        }
    }
    return if (kept.size == journeys.size) journeys else kept
}
