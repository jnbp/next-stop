package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.PathJoin

/*
 * rv81 (the owner, on foot to a main station with the train coming in): the map showed the own marker
 * on the train's badge and the dotted walk as a loop from the station's label around the train.
 * The walk under way is drawn from the traveller's real position (the device's dot) to the
 * platform, the part already walked grey; a way on foot that comes back to where it was (a loop
 * through a station hall, stairs drawn around a platform) is drawn without that loop.
 */

/** Two points of a way on foot closer than this (m) close a loop. */
const val WALK_LOOP_METRES = 25.0

/** The own position counts for the walk only this close to its way (m): farther it is no part of it. */
const val WALK_OWN_NEAR_METRES = 250.0

/** A loop is only a loop once the way went at least this far (m) before it came back. */
const val WALK_LOOP_MIN_ALONG_METRES = 100.0

/**
 * [path] without loops: where a later point comes back within [metres] of an earlier one after
 * the way went at least [WALK_LOOP_MIN_ALONG_METRES] from it, the points between go. A dense
 * way (a point every few metres) is no loop. The ends stay.
 */
fun withoutLoops(path: List<Pair<Double, Double>>, metres: Double = WALK_LOOP_METRES): List<Pair<Double, Double>> {
    if (path.size < 4) return path
    val out = ArrayList<Pair<Double, Double>>(path.size)
    // How far along the kept way each kept point lies.
    val along = ArrayList<Double>(path.size)
    for (point in path) {
        val here = if (out.isEmpty()) 0.0 else along.last() + PathJoin.meters(out.last(), point)
        val back = out.indices.firstOrNull { here - along[it] >= WALK_LOOP_MIN_ALONG_METRES && PathJoin.meters(out[it], point) < metres }
        if (back != null) {
            while (out.size > back + 1) {
                out.removeAt(out.size - 1)
                along.removeAt(along.size - 1)
            }
            if (point != out.last()) {
                along.add(along.last() + PathJoin.meters(out.last(), point))
                out.add(point)
            }
        } else {
            out.add(point)
            along.add(here)
        }
    }
    return out
}

/**
 * The part of a walk still ahead, drawn from [own] (the device's position) on: [own], then
 * [ahead] (the way from the point of the walk nearest to it), without loops. [ahead] as it is
 * without a position, or where the position is farther than [WALK_OWN_NEAR_METRES] from it.
 */
fun walkAheadFrom(own: Pair<Double, Double>?, ahead: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
    if (own == null || ahead.isEmpty()) return ahead
    if (PathJoin.meters(own, ahead.first()) > WALK_OWN_NEAR_METRES) return ahead
    return withoutLoops(listOf(own) + ahead)
}
