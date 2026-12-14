package io.github.jnbp.nextstop.wear.data

/**
 * The third of the train to board in, 0 rear, 1 middle, 2 front, and whether it is an
 * estimate: as the phone sends it, else read from its hint text (an older phone app, or the
 * last ride to a place, whose third an older phone app did not send, r37wear).
 */
fun boardPartOf(trip: TripSnapshot): Pair<Int, Boolean>? {
    if (trip.kind != StepKind.Board) return null
    if (trip.boardPart in 0..2) return trip.boardPart to trip.boardEstimated
    // Only the part before the dash: the way after it may name an exit ("... zum Ausgang Mitte").
    val hint = trip.hint?.substringBefore(" – ")?.lowercase() ?: return null
    val estimated = "eher" in hint || "towards" in hint || "around" in hint
    val part = when {
        "vorne" in hint || "front" in hint -> 2
        "hinten" in hint || "rear" in hint -> 0
        "mitte" in hint || "middle" in hint -> 1
        else -> return null
    }
    return part to estimated
}
