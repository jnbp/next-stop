package io.github.jnbp.nextstop.ui

/*
 * The live vehicles switch between their small dot (further out) and their badge with the line
 * (closer in) at one zoom, VEHICLE_BADGE_ZOOM: never both half seen, as in the cross-fade
 * until 0.3. Crossing it, the side that goes shrinks and fades out quickly while the side that
 * comes in pops: it fades in over VEHICLE_POP_MILLIS and grows (dots and badges alike) from
 * VEHICLE_POP_FROM_SCALE a little past its size and settles (see VehicleLayer). With
 * animations off or the battery saver on it is there at once.
 *
 * When all vehicles go at once (the setting "Dynamic" zoomed out past its zoom, a course
 * opened) they pop out instead of vanishing: see VehicleLeave.
 *
 * rv146: the pop at the crossing is solid now, never half seen (see TierPop.kt): the side that
 * comes grows in at full strength, the side that goes shrinks and is gone. The curves below stay
 * for the vehicles that come into or leave the fetched set (VehicleArrivals.kt).
 */

/** From this zoom on the vehicles are badges with their line, below it small dots. The same as NEIGHBOURHOOD_ZOOM. */
const val VEHICLE_BADGE_ZOOM = 14.0

/** How long the pop of the side that comes in lasts (scaled by the animator duration scale). */
const val VEHICLE_POP_MILLIS = 240L

/** How large a dot starts its pop, of its size. */
const val VEHICLE_POP_FROM_SCALE = 0.5f

// How far the pop of a dot goes past its size before it settles (the "back" of an ease out back).
private const val VEHICLE_POP_OVERSHOOT = 1.7f

// Share of the pop by which the side that comes in is fully seen.
private const val VEHICLE_POP_OPAQUE_AT = 0.6f

// Share of the pop by which the side that goes is gone: quicker than the one that comes.
private const val VEHICLE_POP_OUT_AT = 0.55f

/** How small the side that goes ends, of its size. */
const val VEHICLE_POP_TO_SCALE = 0.35f

/** How long all vehicles take to pop out when they go at once (scaled by the animator duration scale). */
const val VEHICLE_LEAVE_MILLIS = 220L

/** True where the vehicles are drawn as badges at [zoom], false where as dots. */
fun vehicleBadgesShown(zoom: Double): Boolean = zoom >= VEHICLE_BADGE_ZOOM

/** Tells when the camera crossed [VEHICLE_BADGE_ZOOM]. Main thread only. */
class VehicleTierWatch {
    private var badges: Boolean? = null

    /** True when at [zoom] the other side shows than at the last look; the first look is no crossing. */
    fun crossed(zoom: Double): Boolean {
        val now = vehicleBadgesShown(zoom)
        val before = badges
        badges = now
        return before != null && before != now
    }

    /** Forgets the last look (a new map or style: nothing to pop). */
    fun reset() {
        badges = null
    }
}

/** How far a pop is after [elapsed] ms of [duration] ms: 0 to 1, at once 1 without a duration. */
fun vehiclePopShare(elapsed: Long, duration: Long): Float =
    if (duration <= 0L) 1f else (elapsed.toFloat() / duration).coerceIn(0f, 1f)

/** The opacity of the side that comes in at [share] of its pop: quickly up, full from VEHICLE_POP_OPAQUE_AT on. */
fun vehiclePopOpacity(share: Float): Float = (share / VEHICLE_POP_OPAQUE_AT).coerceIn(0f, 1f)

/** The size of a dot at [share] of its pop, of its own: from VEHICLE_POP_FROM_SCALE a little past 1 and back to 1. */
fun vehiclePopScale(share: Float): Float {
    val t = share.coerceIn(0f, 1f) - 1f
    val back = 1f + (VEHICLE_POP_OVERSHOOT + 1f) * t * t * t + VEHICLE_POP_OVERSHOOT * t * t
    return VEHICLE_POP_FROM_SCALE + (1f - VEHICLE_POP_FROM_SCALE) * back
}

/** How far the side that goes is gone at [share] of the pop: 0 (all there) to 1 (gone), eased in. */
private fun vehiclePopOutShare(share: Float): Float {
    val t = (share / VEHICLE_POP_OUT_AT).coerceIn(0f, 1f)
    return t * t
}

/** The opacity of the side that goes at [share] of the pop: from full to nothing by VEHICLE_POP_OUT_AT. */
fun vehiclePopOutOpacity(share: Float): Float = 1f - vehiclePopOutShare(share)

/** The size of the side that goes at [share] of the pop, of its own: it shrinks to VEHICLE_POP_TO_SCALE. */
fun vehiclePopOutScale(share: Float): Float = 1f - (1f - VEHICLE_POP_TO_SCALE) * vehiclePopOutShare(share)

/**
 * The opacity and size of the side that goes at [share] of the pop. At the end of the pop
 * (share 1) it is back at full strength and size: by then it is out of its zoom range and not
 * drawn, and the next time it comes in without a pop of its own (animations off, battery saver
 * on, the pop cut off) it must not stay faded out.
 */
fun vehiclePopOutSide(share: Float): Pair<Float, Float> =
    if (share >= 1f) 1f to 1f else vehiclePopOutOpacity(share) to vehiclePopOutScale(share)

/**
 * The moment a vehicle has to have been born at for its fade in (eased out over [appearMillis],
 * see appearShare in MapLayers.kt) to stand at [share] at [now]: vehicles that come back while
 * they pop out go on from where their leave was cut off instead of from nothing.
 */
fun vehicleBornFor(now: Long, share: Float, appearMillis: Float): Long {
    if (appearMillis <= 0f) return now
    val t = 1f - kotlin.math.sqrt(1f - share.coerceIn(0f, 1f))
    return now - (t * appearMillis).toLong()
}

/**
 * How far a vehicle is still there while all of them pop out, at [share] of the leave: its "op"
 * (1 to 0, eased in). The vehicle layers turn the "op" into opacity and size (see
 * appearPopScale in MapLayers.kt): it swells a touch, then shrinks away.
 */
fun vehicleLeaveOp(share: Float): Float {
    val t = share.coerceIn(0f, 1f)
    return 1f - t * t
}

/**
 * Keeps the last vehicles on the map for a short pop out when the list of vehicles turns
 * empty at once (instead of the layer emptied in one frame). Main thread only.
 */
class VehicleLeave<T> {
    private var leaving: List<T>? = null
    private var startedAt = 0L

    /** The share ("op") the vehicles were at when a leave was cut off by vehicles coming back; 1 for none. */
    var cutAt = 1f
        private set

    /** True while vehicles pop out. */
    val active: Boolean get() = leaving != null

    /**
     * The vehicles to draw at [now] and their "op" (1: as they are): [current] where it has
     * vehicles; else, for [duration] ms after it turned empty, [lastShown] popping out
     * (a [duration] of 0, animations off, empties at once).
     */
    fun step(current: List<T>, lastShown: List<T>?, now: Long, duration: Long): Pair<List<T>, Float> {
        val was = leaving
        if (current.isNotEmpty()) {
            cutAt = if (was != null) vehicleLeaveOp(share(now, duration)) else 1f
            leaving = null
            return current to 1f
        }
        cutAt = 1f
        if (was == null) {
            if (duration <= 0L || lastShown.isNullOrEmpty()) return current to 1f
            leaving = lastShown
            startedAt = now
            return lastShown to 1f
        }
        val share = share(now, duration)
        if (share >= 1f) {
            leaving = null
            return current to 1f
        }
        return was to vehicleLeaveOp(share)
    }

    /** Forgets a leave (a new map or style). */
    fun reset() {
        leaving = null
        cutAt = 1f
    }

    private fun share(now: Long, duration: Long): Float =
        if (duration <= 0L) 1f else ((now - startedAt).toFloat() / duration).coerceIn(0f, 1f)
}
