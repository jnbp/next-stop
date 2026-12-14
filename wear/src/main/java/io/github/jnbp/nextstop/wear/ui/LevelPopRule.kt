package io.github.jnbp.nextstop.wear.ui

/*
 * The pop of the rating of a change on the watch ("6′ · knapp"), as plain arithmetic: how far it
 * grows and when it pops. The phone's level pill pops alike (app ui/LevelPop.kt).
 */

/** How far the rating grows in its pop, before it springs back to its size. */
const val WATCH_LEVEL_POP_SCALE = 1.08f

/** How long it takes to grow to [WATCH_LEVEL_POP_SCALE], in milliseconds; the way back is a spring. */
const val WATCH_LEVEL_POP_GROW_MILLIS = 130

/** No level popped yet: the rating has just appeared. */
const val WATCH_LEVEL_POP_NONE = -1

/**
 * Whether the rating pops now that it shows [level] (an ordinal, or below 0 for none), after it
 * last showed [previous] ([WATCH_LEVEL_POP_NONE] when it has just appeared): once when it
 * appears and whenever its level changes, never in ambient mode ([ambient]) and never for no level.
 */
fun watchLevelPopDue(previous: Int, level: Int, ambient: Boolean): Boolean = !ambient && level >= 0 && level != previous
