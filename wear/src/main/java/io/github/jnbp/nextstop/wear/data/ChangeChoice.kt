package io.github.jnbp.nextstop.wear.data

/*
 * r35wanschluss: "Anschluss" and "Andere Wege" at a change of a connection on the watch, the
 * twins of the phone's chips under a change (ChangeChips, ConnectionPick, OtherWays there).
 * One search from the change stop to the destination, leaving a little before the arrival at
 * the change (as the phone's offerStart), feeds both lists: "Anschluss" the departures of the
 * next line from there (alternatives for the onward ride), "Andere Wege" whole other ways to the
 * destination. "Nehmen" keeps the connection up to the change and puts the chosen way after it
 * (the phone's spliceJourney). Pure, so it is tested; times are epoch milliseconds.
 */

/**
 * A change of a connection: [ride] the index of the ride after it among the rides (as in the
 * plan of the overview), [keepLegs] the legs kept up to and with the ride [arriving] there,
 * [next] the ride the connection goes on with.
 */
data class ChangePoint(val ride: Int, val keepLegs: Int, val arriving: Leg, val next: Leg)

/** The changes of [journey], one between every two rides, in their order. */
fun changePoints(journey: Journey): List<ChangePoint> {
    val points = ArrayList<ChangePoint>()
    var rides = 0
    var lastRide = -1
    journey.legs.forEachIndexed { at, leg ->
        if (leg.walking) return@forEachIndexed
        if (lastRide >= 0) points.add(ChangePoint(rides, lastRide + 1, journey.legs[lastRide], leg))
        lastRide = at
        rides++
    }
    return points
}

/** The change before the ride [ride] (index among the rides) of [journey]; null for the first ride or none. */
fun changePointAt(journey: Journey, ride: Int): ChangePoint? = changePoints(journey).firstOrNull { it.ride == ride }

/**
 * Where a search from the change after [arriving] starts: the stop it arrives at by its id, else
 * its position (as an address); null without either.
 */
fun changeStopPlace(arriving: Leg): Place? {
    val position = arriving.toPosition
    arriving.toId?.let { id -> return Place(id, arriving.to, position?.first, position?.second, PlaceKind.Stop) }
    if (position == null) return null
    return Place("address:${position.first},${position.second}", arriving.to, position.first, position.second, PlaceKind.Address)
}

/** The end of [journey] as a place to search to, where the destination chosen is not known; null without id or position. */
fun journeyEndPlace(journey: Journey): Place? = journey.legs.lastOrNull()?.let { changeStopPlace(it) }

/** A search from a change leaves this long before the arrival there: a delay on either side can still make an earlier one the next (the phone's OFFER_EARLY_MINUTES). */
const val CHANGE_SEARCH_EARLY_MILLIS = 6 * 60_000L

/** How many ways a search from a change asks for (the phone's OFFER_RESULTS). */
const val CHANGE_SEARCH_RESULTS = 8

/** When a search from the change after [arriving] leaves: the earlier of its planned and live arrival, a little before. */
fun changeSearchStart(arriving: Leg): Long {
    val planned = arriving.arrival - arriving.arrivalDelayMinutes * 60_000L
    return minOf(planned, arriving.arrival) - CHANGE_SEARCH_EARLY_MILLIS
}

/** The rest of [journey] after the change [point]: the way the connection goes on now. */
fun restAfter(journey: Journey, point: ChangePoint): Journey = Journey(journey.legs.drop(point.keepLegs), null)

/**
 * [journey] as far as its first [keepLegs] legs, then [option]: the rest swapped for another way
 * from the change on (the phone's spliceJourney, without its handles: the new journey has none).
 */
fun spliceAtChange(journey: Journey, keepLegs: Int, option: Journey): Journey =
    Journey(journey.legs.take(keepLegs) + option.legs, refreshToken = null)

/** One row of a list at a change: [option] the way on from there, [chosen] whether it is the one the connection takes now. */
data class ChangeChoice(val option: Journey, val chosen: Boolean, val compare: WayCompare? = null)

/** The line of a ride in one form ("STR 3", "Tram 3" and "3" alike; the phone's normalLine). */
fun choiceLine(leg: Leg): String = (badgeLine(leg.line) ?: "").uppercase().replace(" ", "")

/** When a ride leaves by the timetable (its live time less the delay). */
private fun plannedDeparture(leg: Leg): Long = leg.departure - leg.departureDelayMinutes * 60_000L

/** Two rides are the same choice: the same line, leaving in the same minute by the timetable (the phone's sameChoiceRide). */
fun sameChoiceRide(a: Leg, b: Leg): Boolean =
    choiceLine(a) == choiceLine(b) && plannedDeparture(a) / 60_000L == plannedDeparture(b) / 60_000L

/**
 * The list "Anschluss" at [point]: the departures of the next line ([ChangePoint.next]) among
 * [options] that leave once the arriving ride is there, each run once, by their departure, the
 * one the connection takes now ([current]) among them and marked; at most [limit], the chosen
 * one always kept. Where the search found no other run of that line, every first ride as the
 * phone's connection tiles offer them.
 */
fun connectionChoices(options: List<Journey>, current: Journey, point: ChangePoint, limit: Int = 6): List<ChangeChoice> {
    val next = point.next
    fun usable(option: Journey): Boolean {
        val ride = option.rides.firstOrNull() ?: return false
        return !ride.cancelled && ride.departure >= point.arriving.arrival
    }
    val found = options.filter { usable(it) && it.rides.firstOrNull()?.let { ride -> sameChoiceRide(ride, next) } != true }
    val sameLine = found.filter { choiceLine(it.rides.first()) == choiceLine(next) }
    val others = if (sameLine.isNotEmpty()) sameLine else found
    val kept = ArrayList<Journey>()
    for (option in others.sortedBy { it.rides.first().departure }) {
        val ride = option.rides.first()
        if (kept.none { sameChoiceRide(it.rides.first(), ride) }) kept.add(option)
    }
    val rows = (kept.map { ChangeChoice(it, chosen = false) } + ChangeChoice(current, chosen = true))
        .sortedBy { it.option.rides.firstOrNull()?.departure ?: Long.MAX_VALUE }
    return keepChosen(rows, limit)
}

/** What tells two ways apart: their rides by line and planned departure (the phone's wayKey). */
fun wayKey(journey: Journey): String = journey.rides.joinToString("|") { "${choiceLine(it)}@${plannedDeparture(it) / 60_000L}" }

/** How a way compares with the rest of the plan: minutes later at the destination (below 0: earlier) and changes more (below 0: fewer). */
data class WayCompare(val arrivalMinutes: Long, val changes: Int)

/** [option] compared with [current] (see [WayCompare]). */
fun compareWay(current: Journey, option: Journey): WayCompare = WayCompare(
    arrivalMinutes = Math.floorDiv(option.arrival - current.arrival, 60_000L),
    changes = option.rides.size - current.rides.size,
)

/**
 * The list "Andere Wege" at a change: the way on now ([current], marked) and the other ways of
 * [options] worth offering instead (the phone's otherWays): each once, none worse in both (later
 * and with more changes), no cancelled ride; earliest arrival first, then fewer changes; at most
 * [limit] others.
 */
fun otherWayChoices(options: List<Journey>, current: Journey, limit: Int = 4): List<ChangeChoice> {
    val own = wayKey(current)
    val others = options
        .filter { option -> option.rides.isNotEmpty() && option.rides.none { it.cancelled } && wayKey(option) != own }
        .distinctBy { wayKey(it) }
        .map { it to compareWay(current, it) }
        .filterNot { (_, compare) -> compare.arrivalMinutes > 0 && compare.changes > 0 }
        .sortedWith(compareBy<Pair<Journey, WayCompare>> { it.second.arrivalMinutes }.thenBy { it.second.changes })
        .take(limit)
        .map { (option, compare) -> ChangeChoice(option, chosen = false, compare = compare) }
    return (others + ChangeChoice(current, chosen = true, compare = WayCompare(0, 0)))
        .sortedWith(compareBy<ChangeChoice> { it.compare?.arrivalMinutes ?: 0L }.thenBy { it.compare?.changes ?: 0 }.thenBy { !it.chosen })
}

/** The first [limit] of [rows], the chosen one among them where it would fall off (in place of the last). */
private fun keepChosen(rows: List<ChangeChoice>, limit: Int): List<ChangeChoice> {
    if (rows.size <= limit) return rows
    val head = rows.take(limit)
    if (head.any { it.chosen }) return head
    val chosen = rows.firstOrNull { it.chosen } ?: return head
    return (head.dropLast(1) + chosen).sortedBy { it.option.rides.firstOrNull()?.departure ?: Long.MAX_VALUE }
}
