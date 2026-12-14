package io.github.jnbp.nextstop.data

/*
 * rv81: what a suggested way changes against the plan, for the suggestion view of a faster way
 * ("Statt X um 10:12: Y um 10:14, an 10:30 statt 10:34"). The legs both have at the start and
 * at the end are the common part (shown folded); what lies between is the part that changes:
 * [SuggestionDiff.added] in the suggestion, [SuggestionDiff.dropped] of the plan.
 */

/** The plan and a suggestion side by side: common [before], the changing part ([dropped] of the plan, [added] of the suggestion), common [after]. */
data class SuggestionDiff(
    val before: List<Leg>,
    val dropped: List<Leg>,
    val added: List<Leg>,
    val after: List<Leg>,
) {
    /** The common part: the legs both ways share at the start and at the end. */
    val common: List<Leg> get() = before + after

    /**
     * The first ride of the plan given up, the one "instead of" names: not a ride the suggestion
     * keeps in part (left earlier or later); null where none is given up.
     */
    val givenUp: Leg? get() = dropped.firstOrNull { ride -> !ride.walking && added.none { sameVehicle(it, ride) } }

    /** The first ride of the suggestion that is new (not one of the plan, see [givenUp]); null where none is. */
    val taken: Leg? get() = added.firstOrNull { ride -> !ride.walking && dropped.none { sameVehicle(it, ride) } }
}

/**
 * The common start and end of [plan] and [suggested] and the part between that differs (see
 * [SuggestionDiff]). Two legs are the same where both are walks between the same stations, or
 * rides of one vehicle (see [sameVehicle]) between the same stations; a ride left at another
 * stop (getting off earlier) is a change.
 */
fun suggestionDiff(plan: Journey, suggested: Journey): SuggestionDiff {
    val a = plan.legs
    val b = suggested.legs
    var head = 0
    while (head < a.size && head < b.size && sameLegForDiff(a[head], b[head])) head++
    var tail = 0
    while (tail < a.size - head && tail < b.size - head && sameLegForDiff(a[a.size - 1 - tail], b[b.size - 1 - tail])) tail++
    return SuggestionDiff(
        before = b.take(head),
        dropped = a.subList(head, a.size - tail),
        added = b.subList(head, b.size - tail),
        after = b.takeLast(tail),
    )
}

private fun sameLegForDiff(first: Leg, second: Leg): Boolean {
    if (first.walking != second.walking) return false
    if (!sameStation(first.fromPlace, first.from, second.fromPlace, second.from)) return false
    if (!sameStation(first.toPlace, first.to, second.toPlace, second.to)) return false
    return first.walking || sameVehicle(first, second) || (first.tripId != null && first.tripId == second.tripId)
}
