package io.github.jnbp.nextstop.ui

/*
 * rv146 (the owner: "no semi-transparent in-between states"): a change of tier of the map is a
 * clean pop. What comes in is there at full strength at once and grows from TIER_POP_FROM_SCALE a
 * little past its size (TIER_POP_PEAK) and settles, in TIER_POP_MILLIS; what goes stays solid and
 * shrinks quickly, then is gone. Never half transparent. Used by the vehicles crossing
 * VEHICLE_BADGE_ZOOM (dots and badges) only: since rv163 the lines and the station signs fade
 * softly by the zoom instead (see ZoomTiers.kt). With animations off or the battery saver on the
 * vehicles switch at once, as on a phone too weak for it (rv150, MapMotion.kt).
 * No Android: tested on the JVM (TierPopTest).
 */

/** How long a pop of a tier change lasts (scaled by the animator duration scale). */
const val TIER_POP_MILLIS = 200L

/** How large what comes in starts, of its size. */
const val TIER_POP_FROM_SCALE = 0.6f

/** How far past its size what comes in grows before it settles. */
const val TIER_POP_PEAK = 1.08f

// The "back" of the ease out back that peaks at TIER_POP_PEAK from TIER_POP_FROM_SCALE.
private const val TIER_POP_OVERSHOOT = 2.5924f

/** Share of the pop by which what goes has shrunk and is gone: quicker than what comes. */
const val TIER_POP_OUT_AT = 0.5f

/** How small what goes gets before it is gone, of its size. */
const val TIER_POP_TO_SCALE = 0.4f

/** The size of what comes in at [share] of the pop: from TIER_POP_FROM_SCALE to TIER_POP_PEAK and back to 1. */
fun tierPopInScale(share: Float): Float {
    if (share >= 1f) return 1f
    val t = share.coerceIn(0f, 1f) - 1f
    val back = 1f + (TIER_POP_OVERSHOOT + 1f) * t * t * t + TIER_POP_OVERSHOOT * t * t
    return TIER_POP_FROM_SCALE + (1f - TIER_POP_FROM_SCALE) * back
}

/** Whether what goes is still seen at [share] of the pop: solid until TIER_POP_OUT_AT, then gone. */
fun tierPopOutShown(share: Float): Boolean = share < TIER_POP_OUT_AT

/** The size of what goes at [share] of the pop: it shrinks, eased in, to TIER_POP_TO_SCALE by TIER_POP_OUT_AT; 1 again at the end. */
fun tierPopOutScale(share: Float): Float {
    if (share >= 1f) return 1f
    val t = (share / TIER_POP_OUT_AT).coerceIn(0f, 1f)
    return 1f - (1f - TIER_POP_TO_SCALE) * t * t
}

/**
 * The opacity and size of the side that goes at [share] of a tier pop: solid while it shrinks,
 * then 0. At the end (share 1, out of its zoom range by then) back at full strength and size, so
 * it does not stay hidden when it comes back without a pop.
 */
fun tierPopOutSide(share: Float): Pair<Float, Float> = when {
    share >= 1f -> 1f to 1f
    tierPopOutShown(share) -> 1f to tierPopOutScale(share)
    else -> 0f to tierPopOutScale(share)
}
