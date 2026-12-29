package io.github.jnbp.nextstop.data

import java.time.Instant

/*
 * When a whole realtime feed (see RealtimeOverlays) is worth its download. The feed of the VBB
 * alone is about 8 MB unpacked and some MB packed, and it changes all the time, so asking
 * "changed since?" saves nothing. Read every 45 to 60 s for as long as a journey with one
 * Berlin ride was followed, also hours after that ride, it cost hundreds of MB an hour and
 * kept the phone busy in the background. Pure logic, no Android.
 */

/** A feed is asked for a ride only from this long before its departure (ms) ... */
const val FEED_AHEAD_MILLIS = 60 * 60_000L

/** ... until this long after its arrival (ms), by its live times. */
const val FEED_AFTER_MILLIS = 5 * 60_000L

/** Over mobile data a feed comes at most this often (ms); between two the times of Transitous stand (it reads the same feeds). */
const val METERED_FEED_MILLIS = 5 * 60_000L

/** Over mobile data the feeds take at most this many bytes a day. */
const val METERED_FEED_DAY_BYTES = 20_000_000L

/** True while a feed can tell something useful of [leg] at [nowMillis]: it is on, or leaves soon. */
fun overlayAskWorth(leg: Leg, nowMillis: Long): Boolean {
    val now = Instant.ofEpochMilli(nowMillis)
    // Live or planned, whichever is wider: a ride called over or far off by a wrong live time still counts.
    val leaves = minOf(leg.departure.toInstant(), (leg.plannedDeparture ?: leg.departure).toInstant())
    val ends = maxOf(leg.arrival.toInstant(), (leg.plannedArrival ?: leg.arrival).toInstant())
    return !now.isBefore(leaves.minusMillis(FEED_AHEAD_MILLIS)) && !now.isAfter(ends.plusMillis(FEED_AFTER_MILLIS))
}

/**
 * True when a feed last asked [sinceLastMillis] ago is due: after its own [intervalMillis], over a
 * [metered] network after [METERED_FEED_MILLIS] and only while the feeds took less than
 * [METERED_FEED_DAY_BYTES] there today ([meteredToday]).
 */
fun feedDue(sinceLastMillis: Long, intervalMillis: Long, metered: Boolean, meteredToday: Long): Boolean =
    if (metered) {
        sinceLastMillis >= maxOf(intervalMillis, METERED_FEED_MILLIS) && meteredToday < METERED_FEED_DAY_BYTES
    } else {
        sinceLastMillis >= intervalMillis
    }

/** The same for a row of a departure board that leaves at [time] (null: not known): on within the hour, or just gone. */
fun boardAskWorth(time: java.time.OffsetDateTime?, nowMillis: Long): Boolean =
    time == null || time.toInstant().toEpochMilli() - nowMillis in -FEED_AFTER_MILLIS..FEED_AHEAD_MILLIS
