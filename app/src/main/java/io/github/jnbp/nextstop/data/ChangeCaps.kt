package io.github.jnbp.nextstop.data

/*
 * r50, the owner's rule: the number of changes counts for how relaxed a journey is, but in
 * proportion. A journey is "Normal" at best when it has MORE changes than the journeys around it
 * need: more than the fewest changes among the journeys of the same search that can be done, are
 * not cancelled and leave within CHANGE_CAP_WINDOW_MINUTES of it (itself included; where none is
 * in that window, among all of the list), and more than one (CHANGE_CAP_FREE_CHANGES: a single
 * change is never too many). With as many changes as the fewest it is not capped:
 * where every way needs five changes, the one with five can be relaxed. Staying on board is no
 * change (see journeyChangesOf). The rating of each change is untouched.
 *
 * Worked out once per result from the whole list of a search (the merged list, before the level
 * filter: at the start of journeySelection, and where the level words are made) and kept with
 * the ratings of each journey (RatedChanges.moreChanges), so the chart, the list, the level
 * filter and the level words agree and a copy of a journey has it too. Nothing of a Journey
 * changes (its id and equality stay). A journey outside a search (a list of one) keeps what it had.
 *
 * r51: and so does the journey rated anew or opened alone. The cap is of the list, but a journey
 * leaves its list: fresh live data is a new journey object, other rating settings rate every
 * journey again, the details and the followed trip refresh one journey by itself. Each of them
 * started without the cap, so the details and the header of the followed trip said "entspannt"
 * where the chart said "Normal" until its list was looked at again. What the last list said of a
 * journey is remembered by what stays of it over its refreshes (journeyStableKey, see
 * ChangeCapMemory), and every new rating of it starts with that (see carryChangeCap).
 */

/**
 * r51: the journeys the list they were last seen in gave more changes than needed, by
 * journeyStableKey: what a new rating of the same journey starts with (see the comment above).
 * The latest [LIMIT] of them; a journey a list no longer caps is forgotten.
 */
internal object ChangeCapMemory {
    private const val LIMIT = 512
    private val capped = LinkedHashSet<String>()

    @Volatile
    var size = 0
        private set

    @Synchronized
    fun note(key: String, more: Boolean) {
        if (key.isEmpty()) return
        if (more) {
            if (capped.add(key) && capped.size > LIMIT) capped.iterator().let { it.next(); it.remove() }
        } else {
            capped.remove(key)
        }
        size = capped.size
    }

    @Synchronized
    fun has(key: String): Boolean = key in capped

    /** r66 review: what it holds, oldest first (see [restore]; selectionCaptureReplay leaves it as it was). */
    @Synchronized
    fun snapshot(): List<String> = capped.toList()

    /** r66 review: holds exactly [keys] again (a [snapshot]). */
    @Synchronized
    fun restore(keys: List<String>) {
        capped.clear()
        capped.addAll(keys)
        size = capped.size
    }

    /** Forgets everything (for the tests). */
    @Synchronized
    fun clear() {
        capped.clear()
        size = 0
    }
}

/**
 * r51: the cap of the list [journey] was last seen in, for its new rating [rated] (see
 * ChangeCapMemory). Nothing to look up for a journey that can never be capped (at most
 * CHANGE_CAP_FREE_CHANGES changes), nor while no journey is capped at all.
 */
internal fun carryChangeCap(journey: Journey, rated: RatedChanges): RatedChanges {
    if (rated.changes.size > CHANGE_CAP_FREE_CHANGES && ChangeCapMemory.size > 0 && ChangeCapMemory.has(journeyStableKey(journey))) rated.moreChanges = true
    return rated
}

/** Journeys that leave at most this many minutes before or after a journey are the ones it is compared with. */
const val CHANGE_CAP_WINDOW_MINUTES = 60L

/**
 * A journey with at most this many changes is never capped, whatever the others need: the owner's
 * first rule was "relaxed needs at most one change", and a single change beside a direct line is
 * not "more changes than needed" in that sense. 0 would cap every journey with a change wherever
 * a direct one leaves within the hour.
 */
const val CHANGE_CAP_FREE_CHANGES = 1

/**
 * Which journeys of [journeys] have more changes than needed (see the comment above), by
 * position: pure, for the tests. [changes] the number of changes of each, [leaves] its departure
 * (epoch seconds), [counts] whether it can be done and is not cancelled.
 */
internal fun moreChangesThanNeeded(changes: IntArray, leaves: LongArray, counts: BooleanArray): BooleanArray {
    val n = changes.size
    var fewestOfAll = Int.MAX_VALUE
    for (at in 0 until n) if (counts[at] && changes[at] < fewestOfAll) fewestOfAll = changes[at]
    if (fewestOfAll == Int.MAX_VALUE) return BooleanArray(n)
    // By departure, so each journey looks only at those within its window.
    val order = (0 until n).filter { counts[it] }.sortedBy { leaves[it] }
    val window = CHANGE_CAP_WINDOW_MINUTES * 60L
    return BooleanArray(n) { at ->
        var low = 0
        var high = order.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (leaves[order[mid]] < leaves[at] - window) low = mid + 1 else high = mid
        }
        var fewest = Int.MAX_VALUE
        var k = low
        while (k < order.size && leaves[order[k]] <= leaves[at] + window) {
            if (changes[order[k]] < fewest) fewest = changes[order[k]]
            k++
        }
        if (fewest == Int.MAX_VALUE) fewest = fewestOfAll
        changes[at] > fewest && changes[at] > CHANGE_CAP_FREE_CHANGES
    }
}

/**
 * Sets for every journey of [journeys] whether it has more changes than needed in this list
 * (see the comment above and journeyMoreChanges), and returns the list. A list of one or none
 * is left as it is. Cheap where the journeys are rated already (no rating is worked out twice).
 * r51: what it says of each journey is remembered for the ratings to come (see ChangeCapMemory).
 */
fun withChangeCaps(journeys: List<Journey>): List<Journey> {
    val n = journeys.size
    if (n <= 1) return journeys
    val rated = journeys.map { ChangeRatings.of(it) }
    val more = moreChangesThanNeeded(
        IntArray(n) { rated[it].changes.size },
        LongArray(n) { if (journeys[it].legs.isEmpty()) 0L else journeys[it].departure.toEpochSecond() },
        BooleanArray(n) { journeys[it].legs.isNotEmpty() && !journeys[it].cancelled && journeyReachable(journeys[it]) },
    )
    for (at in 0 until n) {
        if (rated[at].moreChanges != more[at]) rated[at].moreChanges = more[at]
        if (more[at] || (ChangeCapMemory.size > 0 && rated[at].changes.size > CHANGE_CAP_FREE_CHANGES)) ChangeCapMemory.note(journeyStableKey(journeys[at]), more[at])
    }
    return journeys
}
