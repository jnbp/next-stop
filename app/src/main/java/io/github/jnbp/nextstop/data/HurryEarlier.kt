package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import kotlin.math.ceil

/*
 * rv134 (owner): "Frühere Verbindungen zeigen". A search from now shows as its first column the
 * first journey whose walk to the first ride has not begun yet (see journeyBegun): leave 18:21 at
 * 18:14. But one whose walk was due at 18:13 can still be made by hurrying. With this setting
 * (0 to HURRY_EARLIER_MAX_MINUTES minutes, HURRY_EARLIER_DEFAULT_MINUTES unless set, 0 is off) a
 * search from now also shows the journeys whose walk was due up to that many minutes ago, as long
 * as the first ride can still be reached on foot at a brisk pace (Knapp) or running (Sprint):
 *
 * - Knapp: the walk to the first ride at a brisk pace (x BRISK_WALK_FACTOR, as the changes rated
 *   Knapp, see WalkPace.kt) still ends before the ride leaves (live times);
 * - Sprint: only running makes it, the walk x HURRY_RUN_FACTOR;
 * - faster than that: none.
 *
 * rv143 (owner): with "Langsamer unterwegs" (a walk factor above 1) or step-free walks nobody is
 * assumed to run (see hurryMayRun): the walk of the journey is searched at the user's own pace
 * already, so the most is that pace sped up modestly (x BRISK_WALK_FACTOR, Knapp); there is no
 * Sprint, and a journey that needs more is not shown.
 *
 * The words (owner, rv143), the same in every mode and with or without the levels: "jetzt los"
 * where a brisk pace makes it (Knapp), "hopp hopp" where it only just does (Sprint); in English
 * "go now" and "quick, quick" ("quick!" in a column). Never "rennen" (see hurryWordRes).
 *
 * A journey whose walk was due less than JOURNEY_BEGUN_GRACE_SECONDS ago is an ordinary column
 * (it has not begun, see journeyBegun), but it is marked all the same: 18:13 at 18:14 says
 * "jetzt los". Such a journey is never shown, and one shown goes by itself once
 *   running would no longer make it (see SelectionSession).
 *
 * These columns are never the pick of the chart (defaultJourney takes the first that has not
 * begun), never the watch's (watchShownFrom), never counted for "+N", and no notification or
 * alarm starts from them; they are marked "jetzt los" / "hopp hopp" (see hurryWordRes).
 * Only for a search from now: not at a picked time, not for an arrival time.
 */

/** The default of the setting: also journeys whose walk was due up to 3 minutes ago (agreed with the owner). */
const val HURRY_EARLIER_DEFAULT_MINUTES = 3

/** The most the setting takes. */
const val HURRY_EARLIER_MAX_MINUTES = 10

/**
 * Running: a walk takes this share of its usual time (about 2 m/s against the usual 1.25 m/s,
 * with crossings and stairs). The bound of Sprint for the walk to the first ride: what not even
 * running makes is never shown.
 */
const val HURRY_RUN_FACTOR = 0.6

/**
 * rv143: whether a journey to hurry for may be one that only running makes (Sprint): not with
 * "Langsamer unterwegs" ([slower] chosen, also with an own factor of 1 or less; or [walkFactor],
 * the factor in use, above 1; see walkFactor) and not with step-free walks ([stepFree]). Then the
 * hurry pace is the user's own pace sped up modestly.
 */
fun hurryMayRun(walkFactor: Double = walkSpeedFactor, stepFree: Boolean = stepFreeWalks, slower: Boolean = slowerWalksChosen): Boolean =
    !stepFree && !slower && walkFactor <= 1.0 + 1e-6

/**
 * rv143 review: "Langsamer unterwegs" is chosen (1.3 or "Eigener Faktor", whatever the factor; see
 * SearchOptions.slower, ownWalkFactor). Set with [walkSpeedFactor] by AppPrefs (applyWalkSettings).
 */
@Volatile
var slowerWalksChosen: Boolean = false

/** [minutes] as the setting takes them: 0 (off) to [HURRY_EARLIER_MAX_MINUTES]. */
fun hurryEarlierOf(minutes: Int): Int = minutes.coerceIn(0, HURRY_EARLIER_MAX_MINUTES)

/**
 * The setting as read from what is stored ([stored], null where nothing is): the default for
 * everyone who never changed it, those who had the app before this setting included.
 */
fun storedHurryEarlier(stored: Int?): Int = hurryEarlierOf(stored ?: HURRY_EARLIER_DEFAULT_MINUTES)

/**
 * The seconds of the walk to the first ride of [journey] (its first leg on foot, live times);
 * null where it starts with a ride or has none (a journey on foot only, or by bike).
 */
fun accessWalkSeconds(journey: Journey): Long? {
    val first = journey.legs.firstOrNull() ?: return null
    if (!first.walking || first.cycling) return null
    if (journey.rides.isEmpty()) return null
    return java.time.Duration.between(first.departure, first.arrival).seconds.coerceAtLeast(0L)
}

/**
 * How [journey] can still be made at [now] although its walk to the first ride was due already:
 * [TransferComfort.Risky] (Knapp) at a brisk pace, [TransferComfort.VeryRisky] (Sprint) only
 * running, and that only where [mayRun] (see hurryMayRun; else a brisk pace is the most); null where it is no column "only if you hurry": [minutes] is 0, its walk is not due
 * yet, its walk was due more than [minutes] ago, its first
 * ride left, it is cancelled or a change of it cannot be made, it has no walk to the first ride,
 * or not even running makes it (see the comment above).
 */
fun hurryPace(journey: Journey, now: OffsetDateTime, minutes: Int, mayRun: Boolean = hurryMayRun()): TransferComfort? {
    val window = hurryEarlierOf(minutes)
    if (window <= 0) return null
    if (!journey.departure.isBefore(now) || firstRideLeft(journey, now)) return null
    if (journey.departure.isBefore(now.minusMinutes(window.toLong()))) return null
    if (!journeyReachable(journey)) return null
    val walk = accessWalkSeconds(journey) ?: return null
    val first = journey.rides.firstOrNull() ?: return null
    val left = java.time.Duration.between(now, first.departure).seconds
    return when {
        left >= ceil(walk * BRISK_WALK_FACTOR - 1e-9).toLong() -> TransferComfort.Risky
        mayRun && left >= ceil(walk * HURRY_RUN_FACTOR - 1e-9).toLong() -> TransferComfort.VeryRisky
        else -> null
    }
}

/**
 * The time a search from now asks the providers for with the setting at [minutes]: [now] less
 * those minutes, so that the journeys whose walk was due then come with the first page. The
 * providers count a search from where the walk starts (and some from the first ride, which lies
 * later still), so a page asked at that time holds them either way. Null (ask for now, as before)
 * where the setting is off.
 */
fun hurrySearchStart(now: OffsetDateTime, minutes: Int): OffsetDateTime? {
    val window = hurryEarlierOf(minutes)
    return if (window <= 0) null else now.minusMinutes(window.toLong())
}
