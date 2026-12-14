package io.github.jnbp.nextstop.data

import java.time.Duration

/*
 * Journeys no one would take. Of two journeys between the same places, one that leaves no
 * earlier, gets there no later, changes no more often, at a transfer level at least as relaxed,
 * with no more walking (within a small tolerance) and no worse in the features of its rides
 * (step-free, bicycles) makes the other one pointless, whatever lines either takes. Unlike
 * withoutDominated (the same lines only) this compares journeys on different lines too. A
 * conservative post-filter of the shown list (see journeySelection): only clear cases go.
 */

/** Extra minutes on foot a journey may have and still make another one pointless. */
const val CLEARLY_WORSE_WALK_TOLERANCE_MINUTES = 2L

/**
 * True when [better] makes [worse] pointless (see above): both can be done (see journeyReachable) and not swapped by
 * the user ([Journey.userSwap]); [better] leaves (from the start, walk included) no earlier and
 * arrives no later, and is strictly better in at least one of the two; no more changes; a
 * transfer level (see [journeyComfort]) at least as relaxed; at most
 * [CLEARLY_WORSE_WALK_TOLERANCE_MINUTES] more on foot; and for every [RideFeature], no more
 * rides without it. Variants that only differ in their short last bus or tram (see
 * feederPrefix) are left to groupFeederAlternatives, which shows them as one column with
 * "+N Alternativen".
 */
fun clearlyBetter(better: Journey, worse: Journey): Boolean = ClearFacts(better).beats(ClearFacts(worse))

/**
 * [journeys] without those another one of them makes pointless (see [clearlyBetter]). Kept in
 * any case: journeys whose id is in [keep] (the followed trip, say), those the user swapped
 * ([Journey.userSwap]) and those that carry a kept identity ([Journey.keptId]). Of journeys just as
 * good as each other none goes; a journey goes only where one that stays beats it. The order is kept; [journeys] itself where nothing goes.
 */
fun withoutClearlyWorse(journeys: List<Journey>, keep: Set<String> = emptySet()): List<Journey> {
    if (journeys.size < 2) return journeys
    // Worked out once per journey, not once per pair.
    val facts = journeys.map { ClearFacts(it) }
    fun kept(journey: Journey) = journey.userSwap || journey.keptId != null || journey.id in keep
    val rivals = Rivals(facts)
    val beaten = BooleanArray(journeys.size) { index -> rivals.any(index) { true } }
    // Only a journey that stays makes another one pointless: the walking tolerance does not add
    // up, so of A beating B beating C, C goes only where A (shown) beats it too.
    val kept = journeys.filterIndexed { index, journey ->
        kept(journey) || !beaten[index] ||
            !rivals.any(index) { other -> !beaten[other] || kept(journeys[other]) }
    }
    return if (kept.size == journeys.size) journeys else kept
}

/**
 * The journeys that may beat another one (see [ClearFacts.beats]): only one that leaves while
 * the other is under way can, as it leaves no earlier and arrives no later. Sorted by the time
 * they leave, so each journey is compared with the few that leave within its own time, not
 * with every one of the hundreds that hours of pages load.
 */
private class Rivals(private val facts: List<ClearFacts>) {
    private val order = facts.indices.filter { facts[it].departure != null }.sortedBy { facts[it].departure!!.toInstant() }
    private val leaves = order.map { facts[it].departure!!.toInstant() }

    /** Whether a journey [also] accepts (by its index) beats the one at [index]. */
    fun any(index: Int, also: (Int) -> Boolean): Boolean {
        val worse = facts[index]
        val from = worse.departure?.toInstant() ?: return false
        val until = worse.arrival?.toInstant() ?: return false
        var at = firstLeavingFrom(from)
        while (at < order.size && !leaves[at].isAfter(until)) {
            val other = order[at]
            if (other != index && also(other) && facts[other].beats(worse)) return true
            at++
        }
        return false
    }

    // The first place in [order] that leaves at [from] or later.
    fun firstLeavingFrom(from: java.time.Instant): Int {
        var low = 0
        var high = leaves.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (leaves[mid].isBefore(from)) low = mid + 1 else high = mid
        }
        return low
    }
}

/** What [clearlyBetter] compares of one journey. */
private class ClearFacts(val journey: Journey) {
    // A journey with a missed change (see journeyReachable) beats none and goes for none.
    val usable = !journey.userSwap && journeyReachable(journey)
    val departure = if (usable) journey.departure else null
    val arrival = if (usable) journey.arrival else null
    val transfers = journey.transfers
    val level = journeyComfort(journey).ordinal
    val walkMinutes = journey.legs.filter { it.walking }.sumOf { Duration.between(it.departure, it.arrival).toMinutes().coerceAtLeast(0) }
    val ridesWithout = RideFeature.values().map { feature -> journey.rides.count { feature !in it.features } }
    val feederKey = feederPrefix(journey)

    fun beats(worse: ClearFacts): Boolean {
        if (journey === worse.journey || !usable || !worse.usable) return false
        // Another last bus to the same trains: one column with alternatives, not a pointless one.
        if (feederKey != null && feederKey == worse.feederKey) return false
        val leaves = departure ?: return false
        val arrives = arrival ?: return false
        if (leaves.isBefore(worse.departure) || arrives.isAfter(worse.arrival)) return false
        if (!leaves.isAfter(worse.departure) && !arrives.isBefore(worse.arrival)) return false
        if (transfers > worse.transfers || level > worse.level) return false
        if (walkMinutes > worse.walkMinutes + CLEARLY_WORSE_WALK_TOLERANCE_MINUTES) return false
        return ridesWithout.indices.all { ridesWithout[it] <= worse.ridesWithout[it] }
    }
}
