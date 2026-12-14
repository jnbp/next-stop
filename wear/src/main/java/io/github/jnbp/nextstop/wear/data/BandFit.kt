package io.github.jnbp.nextstop.wear.data

/*
 * r38wlist: the line band of a result card on the watch ("U9 · S5 · ICE 373 · U2 · 10") with no
 * badge cut mid-text. Each pill is at least as wide as its name; where the names do not fit,
 * long-distance trains (then regional ones) drop to their category ("ICE 373" as "ICE"), and
 * where even that does not fit, the last rides become the "+N" chip of the badge rows.
 */

/**
 * The category of a train's [badge] ("ICE 373" as "ICE", "RE 1" as "RE", "FLX 30" as "FLX") for
 * [product] express or regional, or null where there is nothing to drop (a bus, "FEX" alone).
 */
fun badgeCategory(badge: String?, product: String): String? {
    if (product != "express" && product != "regional") return null
    val match = CATEGORY_AND_NUMBER.matchEntire(badge?.trim() ?: return null) ?: return null
    return match.groupValues[1]
}

private val CATEGORY_AND_NUMBER = Regex("^(\\p{Lu}[\\p{L}]{0,4}) \\S+$")

/**
 * One leg of the band for [fitBand]: its [share] of the band (0 = not drawn), for a ride the
 * width of its pill with the [full] name and with the category only ([short], null for none),
 * [longDistance] whether it drops to its category first; for a walk [full] is null.
 */
data class BandLeg(val share: Float, val full: Float?, val short: Float? = null, val longDistance: Boolean = false) {
    val ride: Boolean get() = full != null
}

/**
 * How the band is drawn: the first [shown] legs (by index into the legs given), their [widths]
 * (0 for a leg not drawn), the rides by index drawn with the category only ([shortened]), and
 * [hidden] rides behind a "+N" chip at the end (0 for none).
 */
data class BandFit(val shown: Int, val widths: List<Float>, val shortened: Set<Int>, val hidden: Int)

/**
 * Fits [legs] into [available] width with [gap] between drawn legs, a walk at least [walkMin]
 * wide, and the chip "+N" [plusWidth] of N wide: every ride at least as wide as its name; the
 * names as they are where they fit, else trains by their category (long-distance first, the
 * widest saving first), else as many rides from the start as fit beside the chip. What is left
 * is shared out by the legs' shares, so the band keeps its proportions where it can.
 */
fun fitBand(legs: List<BandLeg>, available: Float, gap: Float, walkMin: Float, plusWidth: (Int) -> Float): BandFit {
    val drawn = legs.indices.filter { legs[it].share > 0f }
    val rides = drawn.filter { legs[it].ride }
    val shortened = HashSet<Int>()
    fun least(index: Int): Float {
        val leg = legs[index]
        val full = leg.full ?: return walkMin
        return if (index in shortened) leg.short ?: full else full
    }
    fun need(count: Int, hidden: Int): Float {
        val part = drawn.take(count)
        val chip = if (hidden > 0) plusWidth(hidden) + if (count > 0) gap else 0f else 0f
        return part.sumOf { least(it).toDouble() }.toFloat() + gap * (part.size - 1).coerceAtLeast(0) + chip
    }
    fun result(count: Int, hidden: Int): BandFit {
        val part = drawn.take(count)
        val chip = if (hidden > 0) plusWidth(hidden) + if (count > 0) gap else 0f else 0f
        val free = available - chip - gap * (part.size - 1).coerceAtLeast(0)
        val extra = (free - part.sumOf { least(it).toDouble() }.toFloat()).coerceAtLeast(0f)
        val shares = part.sumOf { legs[it].share.toDouble() }.toFloat()
        val widths = MutableList(legs.size) { 0f }
        part.forEach { widths[it] = least(it) + if (shares > 0f) extra * legs[it].share / shares else 0f }
        val last = part.lastOrNull()?.let { it + 1 } ?: 0
        return BandFit(last, widths, shortened.filter { it < last }.toSet(), hidden)
    }
    if (need(drawn.size, 0) <= available) return result(drawn.size, 0)
    val candidates = rides.filter { legs[it].short != null }
        .sortedWith(compareByDescending<Int> { legs[it].longDistance }.thenByDescending { legs[it].full!! - legs[it].short!! })
    for (index in candidates) {
        shortened.add(index)
        if (need(drawn.size, 0) <= available) return result(drawn.size, 0)
    }
    // Not all rides fit even so: as many from the start as fit beside "+N", walks after them dropped.
    for (keep in rides.size - 1 downTo 1) {
        val count = drawn.indexOf(rides[keep - 1]) + 1
        if (need(count, rides.size - keep) <= available) return result(count, rides.size - keep)
    }
    return result(0, rides.size)
}
