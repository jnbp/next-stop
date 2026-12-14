package io.github.jnbp.nextstop.ui

/**
 * Whether the selected stop is marked on the map after another stop became the selected one
 * by itself (the nearest stop around a new position): with [preselect] ("Haltestelle beim
 * Öffnen vorauswählen", on by default) it is marked, as before; off, the mark stays as it was
 * ([marked]) until a stop is picked, which marks it on its own. A [pinned] place keeps its card.
 * rv114: [onMapTab] the app marks no stop by itself either: the tab stays idle, its search
 * docked at the bottom (see mapSearchAtTop), until a stop is tapped or picked.
 */
fun stopMarkedAfterSelect(preselect: Boolean, pinned: Boolean, marked: Boolean, onMapTab: Boolean = false): Boolean =
    if (pinned || !preselect || onMapTab) marked else true

/**
 * rv114: whether the marked stop stays marked as the map tab opens. Only a stop marked by hand
 * ([byHand]: tapped, picked in a search or list, "Station on map") keeps its card there; the
 * stop the app marked by itself (the nearest, "Haltestelle beim Öffnen vorauswählen") lets go,
 * so the tab opens idle with its search docked at the bottom (rv109map) instead of the card of
 * the nearest stop pushing the search to the top.
 */
fun stopMarkedOnMapTab(marked: Boolean, byHand: Boolean): Boolean = marked && byHand

/**
 * rv114 review: whether the stop is marked again as the user leaves the map tab, after the map
 * tab let go of the mark the app had set by itself ([stopMarkedOnMapTab]): with [preselect], as
 * before on the other tabs (its ring on the start page's map), unless a place is [pinned].
 */
fun stopMarkedAfterMapTab(marked: Boolean, preselect: Boolean, pinned: Boolean): Boolean = marked || (preselect && !pinned)

/** Whether the selected stop is marked when the app opens: only with [preselect]. */
fun stopMarkedAtOpen(preselect: Boolean): Boolean = preselect
