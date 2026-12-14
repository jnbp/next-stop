package io.github.jnbp.nextstop.ui

import org.maplibre.android.style.expressions.Expression

/*
 * rv146 made every change of tier of the map a hard switch with a pop. rv163 (the owner, 12 Dec,
 * night): the whole network of lines and stations switching at once is too harsh. So:
 * - the lines (S- and U-Bahn overview, trams, long-distance) and the station signs (signs, the
 *   "H" of bus stops and their names, the disruption marks on them, the marked stop's pills) fade
 *   softly over a short range of zoom again ([zoomFade], 0.5 to 0.8 levels, as before rv146);
 * - only the vehicles switch by a step at their tiers ([zoomSwitch]) and pop (VehicleTierPop).
 * Symbols that give way to each other fade with MapLibre's placement fade (see MapMotion.kt).
 */

/**
 * A paint value that switches by the zoom: [below] under the first of [stops], from each stop's
 * zoom on its value (a number or an expression). Never anything in between.
 */
internal fun zoomSwitch(below: Any, vararg stops: Pair<Double, Any>): Expression = Expression.step(
    Expression.zoom(),
    below as? Expression ?: Expression.literal(below as Number),
    *stops.map { (zoom, value) -> Expression.stop(zoom, value) }.toTypedArray(),
)

/** Where a fade out over the zoom from [start] to [gone] now switches: in its middle, where it was half gone. */
internal fun fadeOutSwitchZoom(start: Double, gone: Double): Double = (start + gone) / 2

/**
 * rv163: a paint value that fades by the zoom through [stops] (zoom to value, a number or an
 * expression), linearly between them: for the lines and the station signs, which come and go
 * softly over a short range of zoom.
 */
internal fun zoomFade(vararg stops: Pair<Double, Any>): Expression = Expression.interpolate(
    Expression.linear(),
    Expression.zoom(),
    *stops.map { (zoom, value) -> Expression.stop(zoom, value as? Expression ?: Expression.literal(value as Number)) }.toTypedArray(),
)
