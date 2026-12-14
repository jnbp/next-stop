package io.github.jnbp.nextstop.data

/**
 * The journeys of a search the watch asked for, as the phone's own search list would offer them
 * at [level]: none with a change tighter than the level (see [withinLevel], the rule of
 * journeySelection), the first [results] by the time to set off. A search at "knapp" asks the
 * provider for changes of 0 minutes and more, and a change shorter than 2 minutes is a sprint
 * by the rule (see [paceTightness]): without this the watch offered such journeys at "knapp".
 * As on the phone (r43), those that cannot be done (see journeyReachable) are left out, unless
 * none is left, and so are those another one hides: r44, the final pass of the phone (see
 * selectionPass: the outrun rule and rule 4) at [now]; rule 3 needs the follow-up searches only
 * the phone's results screen makes, so a set the phone shows is answered as it is where it can
 * be (see PhoneSelectionShare).
 */
fun watchJourneys(found: List<Journey>, level: TransferComfort, results: Int, now: java.time.OffsetDateTime? = null): List<Journey> {
    // r50: the levels of this list (more changes than needed: "Normal" at best, see ChangeCaps).
    return watchSelection(found, level, results, now).shown
}

/** What [watchSelection] gives: the journeys for the watch and (r59) the earlier start folded into each, by its id. */
class WatchSelection(val shown: List<Journey>, val earlierStarts: Map<String, Journey>)

/**
 * [watchJourneys] with what the pass folded (r59): at Normal the twin of an earlier start is one
 * row with its later start, as on the phone's chart (see selectionPass), and the watch names it
 * in the details of that journey. The watch has no setting "Gleiche Wege zusammenfassen" of its
 * own: the phone, which runs this search for it, passes its setting as [foldSameWays] (rv59;
 * off: no earlier start folded, as on the phone's chart).
 */
fun watchSelection(found: List<Journey>, level: TransferComfort, results: Int, now: java.time.OffsetDateTime? = null, foldSameWays: Boolean = true): WatchSelection {
    val journeys = withChangeCaps(found)
    val within = journeys.filter { withinLevel(it, level) }
    val reachable = within.filter { journeyReachable(it) }.ifEmpty { within }
    val pass = selectionPass(reachable.sortedWith(searchOrder), level, SelectionRules(rule3 = false, earlierStart = earlierStartFolds(level, foldSameWays)), now = now)
    val shown = pass.shown.take(results)
    val ids = shown.mapTo(HashSet()) { it.id }
    return WatchSelection(shown, pass.earlierStarts.filterKeys { it in ids })
}

/**
 * How many journeys to ask the source for, for [results] at [level]: a few more where the level
 * may leave some out (see [watchJourneys]), at most [max]; at "Sprint" none is left out.
 */
fun watchSearchCount(results: Int, level: TransferComfort, max: Int): Int =
    if (level == TransferComfort.VeryRisky) results else (results + WATCH_EXTRA_RESULTS).coerceAtMost(max).coerceAtLeast(results)

private const val WATCH_EXTRA_RESULTS = 3

/**
 * The rating of every change of [journey] by the index of the leg it leads to (see
 * [journeyChangesOf]): sent to the watch with the leg, so its overview, trip pages and the
 * filter of its results rate a change as the phone does.
 */
fun changeRatingsByLeg(journey: Journey): Map<Int, Tightness> =
    journeyChangesOf(journey).filter { it.nextIndex >= 0 }.associate { it.nextIndex to it.tightness }
