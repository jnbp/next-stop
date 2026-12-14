package io.github.jnbp.nextstop.ui

/*
 * rv118map (the owner, 11 December 2026, on his phone): panned into a new part of the map, the live
 * vehicles loaded for it "just appear". They did fade in, each by its "op" over 260 ms, but the
 * map takes them as GeoJSON pushed at most every 33 ms, every 100 ms where they are dots (and
 * spaced further while the camera moves): two or three steps of a fade read as a blink. Now a
 * vehicle that comes into the fetched set pops in the way the vehicles pop at the zoom threshold
 * (VehicleTierPop.kt: the same curves, VEHICLE_POP_MILLIS), and one that leaves it pops out, each
 * by its own opacity ("op") and size ("pz"). While any of them pops the layer is fed at the quick
 * pace, and only then. With animations off or the battery saver on they come and go at once.
 *
 * When all vehicles go at once (the list turned empty) VehicleLeave pops them out instead.
 * No Android: tested on the JVM (VehicleArrivalsTest).
 */

/**
 * The opacity and size (of its own) of a vehicle at [now] whose pop started at [startedAt]: a pop
 * in, or a pop out where [leaving]. Null where it has none: never started (a negative
 * [startedAt]), no [duration] (animations off, battery saver), or over.
 */
fun vehicleArrivalLook(startedAt: Long, now: Long, duration: Long, leaving: Boolean): Pair<Float, Float>? {
    if (startedAt < 0L || duration <= 0L) return null
    val share = vehiclePopShare(now - startedAt, duration)
    if (share >= 1f) return null
    return if (leaving) {
        vehiclePopOutOpacity(share) to vehiclePopOutScale(share)
    } else {
        vehiclePopOpacity(share) to vehiclePopScale(share)
    }
}

/**
 * When the pop in of a vehicle that comes back at [now] while it pops out (since [leftAt]) has
 * to have started, so it goes on from the opacity its pop out had reached instead of from nothing.
 */
fun vehicleReturnStart(now: Long, leftAt: Long, duration: Long): Long {
    val opacity = vehicleArrivalLook(leftAt, now, duration, leaving = true)?.first ?: return now
    // The share of the pop in at which it is as strong: vehiclePopOpacity rises steadily.
    var low = 0f
    var high = 1f
    repeat(24) {
        val middle = (low + high) / 2
        if (vehiclePopOpacity(middle) < opacity) low = middle else high = middle
    }
    return now - (high * duration).toLong()
}

/**
 * Whether a vehicle new to the fetched set at [now] pops in: only once the start of the map has
 * brought the vehicles in ([appearFrom] a time, not held or "at once", at least [introMillis]
 * ago: until then they fade in with the start) and where a pop has a duration ([popMillis]:
 * 0 with animations off or the battery saver on).
 */
fun vehiclePopsIn(appearFrom: Long, now: Long, introMillis: Float, popMillis: Long): Boolean =
    popMillis > 0L && appearFrom != Long.MIN_VALUE && appearFrom != Long.MAX_VALUE && now - appearFrom >= introMillis

/**
 * Whether vehicles that leave the fetched set pop out one by one: only where some are still
 * drawn ([drawn] above 0: a list turned empty is VehicleLeave's), no leave of all of them runs
 * ([leaveOp] 1) and a pop has a duration ([popMillis]). Not on the first push after the layer
 * starts again ([restarted]: shown again, zoomed back in from beyond the dots, a new style):
 * the map held none of them then, and a vehicle that went meanwhile would pop out where nobody
 * saw it (rv118map review).
 */
fun vehiclesPopOut(drawn: Int, leaveOp: Float, popMillis: Long, restarted: Boolean = false): Boolean =
    !restarted && drawn > 0 && leaveOp >= 1f && popMillis > 0L

/**
 * Up to this many vehicles popping at once the layer is fed at the quick pace (every 33 ms, dots
 * too); more of them (a whole new part of the city at once) pop at the layer's own pace, so one
 * pan never costs several hundred fresh features 30 times a second (rv118map review).
 */
const val VEHICLE_POP_QUICK_MAX = 150

/** Whether the pops of [popping] vehicles (in and out together) are fed at the quick pace. */
fun vehiclePopsQuick(popping: Int): Boolean = popping in 1..VEHICLE_POP_QUICK_MAX

/*
 * rv118map (the owner): a vehicle standing at a station is drawn right of the station's sign, where
 * its badge stands closer in; he likes that. Zoomed out to where the signs are no longer drawn
 * (below CITY_ZOOM: only the lines and the dots), its dot stood beside a station nobody sees,
 * off its line. Now the row comes in with the sign: none of it where the signs are not drawn
 * (the dot sits on its line, at the station), all of it once the sign has faded in, eased over
 * the sign's own fade in between. The marked stop keeps its sign at every zoom, and its vehicles
 * their row as before (see dotRowScale).
 */

/**
 * How much of the offset of its row the dot of a vehicle standing at a station keeps at [zoom],
 * where the station signs are drawn from [signsFrom] on and fade in over [fade] zoom levels:
 * 0 below [signsFrom], 1 from [signsFrom] + [fade] on, eased in between.
 */
fun dotRowOnLineScale(zoom: Double, signsFrom: Double, fade: Double): Float {
    if (zoom >= signsFrom + fade) return 1f
    if (zoom <= signsFrom || fade <= 0.0) return 0f
    val t = ((zoom - signsFrom) / fade).toFloat()
    return t * t * (3f - 2f * t)
}

/**
 * How far, in dp, a dot placed [reachDp] (at full scale) from its station at [fromZoom] is off
 * at [zoom], with its row scaled by dotRowOnLineScale: the drift of the zoom and the change of
 * the scale together (as dotRowDriftDp for dotRowScale).
 */
fun dotRowOnLineDriftDp(reachDp: Float, fromZoom: Double, zoom: Double, signsFrom: Double, fade: Double): Double {
    if (reachDp <= 0f || fromZoom.isNaN()) return 0.0
    val placed = dotRowOnLineScale(fromZoom, signsFrom, fade) * Math.pow(2.0, zoom - fromZoom)
    return reachDp * kotlin.math.abs(placed - dotRowOnLineScale(zoom, signsFrom, fade))
}
