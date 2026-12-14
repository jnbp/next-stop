package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime

/*
 * r44 (spec 2.8, test 19): the watch shows the columns the phone shows. The phone's results
 * screen publishes its selected set (with the tails of rule 3) here while it is on screen; a
 * search of the watch for the same start, destination and level answers with that set instead
 * of a selection of its own (PhoneBridge). Otherwise the watch's own search has no follow-up
 * searches and so no fallbacks: watchJourneys then applies the same final pass without rule 3.
 */

/** The phone's selected set for one search: what its chart shows at [level], with the [tails] of its columns. */
class SharedSelection(
    val fromId: String,
    val toId: String,
    val level: TransferComfort,
    val atMillis: Long,
    val journeys: List<Journey>,
    val tails: Map<String, OffsetDateTime>,
    /** r59: when the earlier start folded into a column leaves (see JourneySelection.earlierStarts), by the id of the column. */
    val earlierStarts: Map<String, OffsetDateTime> = emptyMap(),
)

/** The last selected set the phone's results screen showed (see the comment above). */
object PhoneSelectionShare {
    @Volatile
    var latest: SharedSelection? = null
}

/** A shared set is answered to the watch for this long after the phone last showed it (ms). */
const val SHARED_SELECTION_MAX_AGE_MILLIS = 3 * 60_000L

/** [shared] where it is the phone's set for [fromId] to [toId] at [level], fresh at [nowMillis]; else null. */
fun sharedSelectionFor(shared: SharedSelection?, fromId: String, toId: String, level: TransferComfort, nowMillis: Long): SharedSelection? =
    shared?.takeIf {
        it.fromId == fromId && it.toId == toId && it.level == level &&
            nowMillis - it.atMillis in 0..SHARED_SELECTION_MAX_AGE_MILLIS
    }

/** The first [results] of [shared] for the watch: those that can be done and have not left at [now], in the phone's order. */
fun watchShownFrom(shared: SharedSelection, results: Int, now: OffsetDateTime): List<Journey> =
    shared.journeys.filter { journeyReachable(it) && !it.departure.isBefore(now) }.take(results)
