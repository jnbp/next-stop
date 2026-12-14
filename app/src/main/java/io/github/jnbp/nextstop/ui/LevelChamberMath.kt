package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.TransferComfort
import kotlin.math.roundToInt

/*
 * rv100 (design B4, "gefüllte Kammer"): the arithmetic of the level bar (see LevelSelector), kept
 * free of Compose so it can be tested. The bar has [count] stops, one per level, each at the
 * centre of the column of its name; the fill runs from the left end of the track to the stop of
 * the chosen level, where the thumb sits.
 */

/** Where the stop at [position] (0 for Relaxed up to count-1 for Sprint, in between while it moves) lies on a track [width] wide. */
fun levelStopX(position: Float, width: Float, count: Int): Float {
    if (count <= 0 || width <= 0f || position.isNaN()) return 0f
    return (position.coerceIn(0f, (count - 1).toFloat()) + 0.5f) / count * width
}

/**
 * The position (in stops, 0 to count-1) under [x] on a track [width] wide: the inverse of [levelStopX], held to the ends.
 * [x] is measured from the left edge; with [rtl] the stops run from the right (Relaxed at the right end), as the names do.
 */
fun levelTrackPosition(x: Float, width: Float, count: Int, rtl: Boolean = false): Float {
    if (count <= 0 || width <= 0f || x.isNaN()) return 0f
    val fromStart = if (rtl) width - x else x
    return (fromStart / width * count - 0.5f).coerceIn(0f, (count - 1).toFloat())
}

/** The stop a drag or a tap at [x] (from the left edge) snaps to: the nearest one, so each name's column picks its own level. */
fun levelStopAt(x: Float, width: Float, count: Int, rtl: Boolean = false): Int = levelTrackPosition(x, width, count, rtl).roundToInt()

/** Where the separators between the stops lie as shares of the width: between each two columns of names. */
fun levelSeparators(count: Int): List<Float> = (1 until count.coerceAtLeast(1)).map { it.toFloat() / count }

/** The colour stops of the fill's gradient: each level's colour at the share of the width of its stop. */
fun levelGradientStops(count: Int): List<Float> = (0 until count.coerceAtLeast(0)).map { (it + 0.5f) / count }

/**
 * The "+N" after the name of [entry] while [level] is chosen: what [tighterLevel] (by default the
 * next tighter level) would add, [tighterCount]; 0 for any other level, and never beside a level
 * that is shown already (r51: only what a level adds, never what it takes away).
 */
fun levelOfferCount(entry: TransferComfort, level: TransferComfort, tighterLevel: TransferComfort?, tighterCount: Int): Int {
    val offerLevel = tighterLevel ?: TransferComfort.entries.getOrNull(level.ordinal + 1)
    if (entry != offerLevel || entry.ordinal <= level.ordinal) return 0
    return levelOffer(tighterCount, 0) ?: 0
}

/** What a level's name says to accessibility services beside its name (its stateDescription, unchanged since r51). */
enum class LevelSpoken { None, Included, Offer }

/** The stateDescription of [entry]: nothing for the chosen level, "included" for a more relaxed one, the "+N" of [offerCount] otherwise. */
fun levelSpoken(entry: TransferComfort, level: TransferComfort, offerCount: Int): LevelSpoken = when {
    entry == level -> LevelSpoken.None
    entry.ordinal < level.ordinal -> LevelSpoken.Included
    offerCount > 0 -> LevelSpoken.Offer
    else -> LevelSpoken.None
}

/** True when the name of [entry] is drawn bold and in ink: its journeys are shown at [level]. */
fun levelNameIncluded(entry: TransferComfort, level: TransferComfort): Boolean = entry.ordinal <= level.ordinal
