package io.github.jnbp.nextstop.wear.data

/** rv191: how long a new map picture fades in over the one shown before ("Karte weich einblenden"). */
const val MAP_FADE_MILLIS = 280

/** rv191: the default of "Karte weich einblenden" (on). */
const val MAP_FADE_DEFAULT = true

/**
 * rv191: whether [new] fades in over [old]: only with the setting [on] (off for slow watches),
 * not in ambient mode, only between two different pictures, and only for a [fresh] picture (one
 * that just came from the phone or the watch's own drawing; a kept one from the cache is known
 * already and simply shows, as without the setting).
 */
fun mapFadeWanted(on: Boolean, ambient: Boolean, old: Any?, new: Any?, fresh: Boolean): Boolean =
    on && !ambient && fresh && old != null && new != null && old !== new
