package io.github.jnbp.nextstop.wear.ui

/*
 * The results of the last route search kept while the app runs (r36wear): back from the overview
 * of a journey, the list was empty and loaded again, as the page forgets everything once another
 * page covers it. Now it shows the kept results at once, and only searches again (in the
 * background, the kept results staying) once they are older than [KEPT_RESULTS_FRESH_MILLIS].
 */

/** Results [value] of the search [key] (start, destination, change time), found at [savedAt]. */
class KeptResults<T>(val key: Any?, val value: T, val savedAt: Long)

/** How long kept results count as fresh: within it, back to the list searches nothing. */
const val KEPT_RESULTS_FRESH_MILLIS = 60_000L

/** The kept results of the search [key]; null when none or those of another search. */
fun <T> keptResultsFor(kept: KeptResults<T>?, key: Any?): KeptResults<T>? = kept?.takeIf { it.key == key }

/** Whether results kept at [savedAt] are to be searched again at [now] (also when the clock went back). */
fun keptResultsStale(savedAt: Long, now: Long, maxAgeMillis: Long = KEPT_RESULTS_FRESH_MILLIS): Boolean =
    now < savedAt || now - savedAt >= maxAgeMillis
