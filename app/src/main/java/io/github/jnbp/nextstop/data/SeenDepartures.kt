package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.OffsetDateTime

/*
 * Departures the user saw on a live board and that have left since: they stay above the next
 * ones as "vor x Min." for a while instead of vanishing with the next refresh (the provider's
 * answer starts at the current time). Kept in memory for the page only, without any request.
 */

/** How long a departure the user saw stays on the board after it left, in minutes. */
const val SEEN_DEPARTED_KEEP_MINUTES = 10L

/**
 * Whether [departure] has left by [now]: its time on the board (see departureOrderTime) is a
 * whole minute or more ago, where its pill says "vor x Min." (a row of the last minute still
 * says "jetzt"). A departure without any time never leaves.
 */
fun hasDeparted(departure: Departure, now: OffsetDateTime): Boolean {
    val time = departureOrderTime(departure) ?: return false
    return Duration.between(now, time).toMinutes() < 0
}

/** Whether [departure] left more than [keepMinutes] ago: it goes from the board then. */
fun departedLongAgo(departure: Departure, now: OffsetDateTime, keepMinutes: Long = SEEN_DEPARTED_KEEP_MINUTES): Boolean {
    val time = departureOrderTime(departure) ?: return false
    return Duration.between(time, now).toMinutes() >= keepMinutes
}

/** The key of one departure, as [departureKeys] gives it to the first of its kind in a list. */
fun seenDepartureKey(departure: Departure): String = departureKeys(listOf(departure)).first()

/**
 * The departures the user has seen, by [seenDepartureKey], in their latest known state: [seen]
 * with the rows [visible] now added, every seen row that [board] still holds in its version
 * there, and those that left more than [keepMinutes] before [now] left out.
 */
fun updateSeenDepartures(
    seen: Map<String, Departure>,
    board: List<Departure>,
    visible: Set<String>,
    now: OffsetDateTime,
    keepMinutes: Long = SEEN_DEPARTED_KEEP_MINUTES,
): Map<String, Departure> {
    val result = LinkedHashMap(seen)
    board.forEach { departure ->
        val key = seenDepartureKey(departure)
        if (key in visible || key in seen) result[key] = departure
    }
    result.entries.removeAll { (_, departure) -> departedLongAgo(departure, now, keepMinutes) }
    return result
}

/**
 * [board] (as loaded) with the departures of [seen] that it no longer holds, that have left
 * (see [hasDeparted]) and not more than [keepMinutes] ago: each at its place by time, before
 * the first row of the board that leaves after it. The board keeps its own order.
 */
fun withSeenDeparted(
    board: List<Departure>,
    seen: Map<String, Departure>,
    now: OffsetDateTime,
    keepMinutes: Long = SEEN_DEPARTED_KEEP_MINUTES,
): List<Departure> {
    if (seen.isEmpty()) return board
    val onBoard = board.mapTo(HashSet()) { seenDepartureKey(it) }
    val kept = inDepartureOrder(
        seen.filter { (key, departure) ->
            key !in onBoard && hasDeparted(departure, now) && !departedLongAgo(departure, now, keepMinutes)
        }.values.toList(),
    )
    if (kept.isEmpty()) return board
    val result = ArrayList<Departure>(board.size + kept.size)
    var next = 0
    board.forEach { departure ->
        val time = departureOrderTime(departure)
        while (next < kept.size && (time == null || !departureOrderTime(kept[next])!!.isAfter(time))) {
            result += kept[next++]
        }
        result += departure
    }
    while (next < kept.size) result += kept[next++]
    return result
}

/**
 * The index of the first row of [rows] that has not left by [now] (see [hasDeparted]), where
 * a live board keeps its top; -1 when all have left.
 */
fun firstUpcomingIndex(rows: List<Departure>, now: OffsetDateTime): Int = rows.indexOfFirst { !hasDeparted(it, now) }
