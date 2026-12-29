package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey

/*
 * How often the watch for a faster way (see FasterWatch) searches: often while a change of the
 * trip is near and the app is in front, calmly otherwise. Pure logic, no Android.
 */

/** A search this often while a change is near and the app is in front (ms)… */
const val FASTER_NEAR_ROUND_MILLIS = 75_000L

/** …and this often otherwise: no change soon, or the app in the background (ms). */
const val FASTER_CALM_ROUND_MILLIS = 150_000L

/**
 * …and this often while nothing can be changed for a long time (no change nor arrival within
 * [FASTER_FAR_CHANGE_MILLIS]) and the app is not in front (ms). Each search brings the full ways
 * of several long journeys, some hundred KB: every 2.5 min for hours of one long ride added up.
 */
const val FASTER_FAR_ROUND_MILLIS = 10 * 60_000L

/** Without a change nor the arrival within this long the watch rests between its searches (ms). */
const val FASTER_FAR_CHANGE_MILLIS = 60 * 60_000L

/** A change counts as near within this long (ms). */
const val FASTER_NEAR_CHANGE_MILLIS = 15 * 60_000L

/**
 * True when a change of [journey] (the end of a leg that another one follows, or the start of
 * that next one) lies between [nowMillis] and [windowMillis] later.
 */
fun changeNear(journey: Journey, nowMillis: Long, windowMillis: Long = FASTER_NEAR_CHANGE_MILLIS): Boolean {
    val legs = journey.legs
    val until = nowMillis + windowMillis
    for (index in 0 until legs.size - 1) {
        val arrival = legs[index].arrival.toInstant().toEpochMilli()
        val departure = legs[index + 1].departure.toInstant().toEpochMilli()
        if (arrival in nowMillis..until || departure in nowMillis..until) return true
    }
    return false
}

/** True when neither a change nor the end of [journey] comes within [FASTER_FAR_CHANGE_MILLIS] of [nowMillis], and it has begun. */
fun changeFar(journey: Journey, nowMillis: Long): Boolean {
    val first = journey.legs.firstOrNull() ?: return false
    val last = journey.legs.last()
    val until = nowMillis + FASTER_FAR_CHANGE_MILLIS
    return first.departure.toInstant().toEpochMilli() <= nowMillis &&
        last.arrival.toInstant().toEpochMilli() > until &&
        !changeNear(journey, nowMillis, FASTER_FAR_CHANGE_MILLIS)
}

/** How long (ms) the watch waits between two searches: [changeIsNear] and [foreground] keep the short pace, [far] in the background the longest. */
fun fasterRoundMillis(changeIsNear: Boolean, foreground: Boolean, far: Boolean = false): Long = when {
    changeIsNear && foreground -> FASTER_NEAR_ROUND_MILLIS
    far && !foreground -> FASTER_FAR_ROUND_MILLIS
    else -> FASTER_CALM_ROUND_MILLIS
}

/**
 * The wait (ms) before the connections of the change ahead are searched again on the page of the
 * trip: [millis] while the change is within a quarter of an hour of [nowMillis] (or lies behind),
 * every 2 minutes up to an hour before, else every 5. A search brings the ways of several
 * journeys to the destination; hours before a change nobody picks one of them by the half minute,
 * and a tap on the age of the data asks at once.
 */
fun offerRefreshMillis(millis: Long, changeAtMillis: Long, nowMillis: Long): Long = when {
    changeAtMillis - nowMillis <= FASTER_NEAR_CHANGE_MILLIS -> millis
    changeAtMillis - nowMillis <= FASTER_FAR_CHANGE_MILLIS -> maxOf(millis, 2 * 60_000L)
    else -> maxOf(millis, 5 * 60_000L)
}

/** "Jede Minute zählt" asks for the live times of the followed trip at most this often (ms). */
const val EVERY_MINUTE_MIN_REFRESH_MILLIS = 15_000L

/**
 * The wait (ms) before the next refresh of the live times of the followed trip: [millis] as
 * usual, half of it with "Jede Minute zählt" ([everyMinute]) but not below
 * [EVERY_MINUTE_MIN_REFRESH_MILLIS] (a wait already shorter stays as it is). Only for the
 * loops that run while the trip does (the trip service, the companion in front): the battery
 * rule allows nothing else.
 */
fun everyMinuteRefreshMillis(millis: Long, everyMinute: Boolean): Long =
    if (everyMinute) maxOf(millis / 2, minOf(millis, EVERY_MINUTE_MIN_REFRESH_MILLIS)) else millis
