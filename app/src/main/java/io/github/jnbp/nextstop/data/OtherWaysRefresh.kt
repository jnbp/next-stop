package io.github.jnbp.nextstop.data

/*
 * 2A (the owner 20.11.): "Andere Wege" searches again by itself while its list is open and really on
 * screen (the app in the front, its page in front and not covered, the change in view, no
 * preview over it; the battery rule): every minute, and soon after the realtime data of the
 * journey changed, never closer than 20 s and never two at once. At the right end of the chip
 * row the age of the result ("40 s", from a minute on "2′") and a round button to search now.
 * The rules here are free of Compose, so they can be tested; times are elapsed millis.
 */

/** An automatic search at most this long after the last one began. */
const val WAYS_REFRESH_EVERY_MILLIS = 60_000L

/** Never two searches closer than this, a change of the realtime data included. */
const val WAYS_REFRESH_GAP_MILLIS = 20_000L

// The age of the result counts in steps of this many seconds below a minute.
private const val WAYS_AGE_STEP_MILLIS = 5_000L
private const val MINUTE_MILLIS = 60_000L

/**
 * Whether "Andere Wege" may search again by itself: its list is open ([listOpen]), the app is in
 * the front ([appInFront]), its page is the page in front ([pageInFront], not underneath another
 * page or the walk view), the change is at least partly in view ([inView]) and no preview of a
 * way lies over it ([previewOpen]). When any of them stops, the timer stops.
 */
fun waysRefreshRuns(listOpen: Boolean, appInFront: Boolean, pageInFront: Boolean, inView: Boolean, previewOpen: Boolean): Boolean =
    listOpen && appInFront && pageInFront && inView && !previewOpen

/**
 * When the next automatic search is due: a minute after the last one began ([lastStart]), or
 * sooner where the realtime data of the journey changed since ([realtimeAt], null for never),
 * though not before [WAYS_REFRESH_GAP_MILLIS] after the last start. Null while a search runs
 * ([inFlight]): never two at once. A time already past means at once (as when the view comes
 * back after more than a minute).
 */
fun waysNextSearchAt(lastStart: Long, realtimeAt: Long?, inFlight: Boolean): Long? {
    if (inFlight) return null
    val periodic = lastStart + WAYS_REFRESH_EVERY_MILLIS
    if (realtimeAt == null || realtimeAt <= lastStart) return periodic
    return minOf(periodic, maxOf(realtimeAt, lastStart + WAYS_REFRESH_GAP_MILLIS))
}

/** The age of a result as shown: [amount] seconds in steps of 5 below a minute, else whole minutes ([minutes]). */
data class WaysAge(val amount: Long, val minutes: Boolean)

/** The age of a result [ageMillis] old (see [WaysAge]); a negative age (a clock step) counts as 0. */
fun waysAge(ageMillis: Long): WaysAge {
    val age = ageMillis.coerceAtLeast(0L)
    return if (age < MINUTE_MILLIS) {
        WaysAge(age / WAYS_AGE_STEP_MILLIS * (WAYS_AGE_STEP_MILLIS / 1000L), minutes = false)
    } else {
        WaysAge(age / MINUTE_MILLIS, minutes = true)
    }
}

/** Millis until the age shown for a result [ageMillis] old changes next (see [waysAge]). */
fun waysAgeNextChange(ageMillis: Long): Long {
    val age = ageMillis.coerceAtLeast(0L)
    val step = if (age < MINUTE_MILLIS) WAYS_AGE_STEP_MILLIS else MINUTE_MILLIS
    return step - age % step
}

/**
 * What tells a newer state of the realtime data of the rest of [legs] from the change keeping
 * [keepLegs] legs on (the ride arriving there included): times, platforms, cancellations.
 */
fun waysRealtimeStamp(legs: List<Leg>, keepLegs: Int): String =
    legs.drop((keepLegs - 1).coerceAtLeast(0)).joinToString("|") { leg ->
        "${leg.departure.toInstant()}/${leg.arrival.toInstant()}/${leg.departurePlatform}/${leg.arrivalPlatform}/${leg.cancelled}"
    }

/**
 * rv59 (review finding 6): a tap on the freshness control of a change within this long after the
 * last reload of the connections began (by a tap or by their own loop) asks nothing again.
 */
const val OFFER_RELOAD_DEBOUNCE_MILLIS = 2_000L

/** Whether a reload asked for at [now] (elapsed millis) starts, the last one having started at [lastStart] (null: none yet). */
fun offerReloadAccepts(now: Long, lastStart: Long?): Boolean =
    lastStart == null || now < lastStart || now - lastStart >= OFFER_RELOAD_DEBOUNCE_MILLIS

/**
 * The rows of a list while it changes (2A), so a row that goes can fade out at its place: every
 * key of [now] in its order (not leaving), and each key of [before] that is not in [now] again
 * at the place it had (leaving). [before] is what was shown, rows still leaving included.
 */
fun <K> rowsWithLeaving(before: List<K>, now: List<K>): List<Pair<K, Boolean>> {
    val staying = now.toSet()
    val rows = now.map { it to false }.toMutableList()
    before.forEachIndexed { index, key ->
        if (key !in staying) rows.add(index.coerceAtMost(rows.size), key to true)
    }
    return rows
}

/**
 * Where the folded part of a list starts (2A, "Weitere anzeigen"): after the first [shown] rows
 * that are not leaving ([leaving] per row); a leaving row before that stays where it was seen.
 */
fun foldedFrom(leaving: List<Boolean>, shown: Int): Int {
    if (shown <= 0) return 0
    var counted = 0
    leaving.forEachIndexed { index, gone ->
        if (!gone) counted++
        if (counted == shown) return index + 1
    }
    return leaving.size
}
