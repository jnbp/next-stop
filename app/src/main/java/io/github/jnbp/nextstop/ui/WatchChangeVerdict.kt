package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.JourneyChange
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Tightness
import io.github.jnbp.nextstop.data.changeMinutesShown

/*
 * rv78: the change of the watch reads the verdict of the phone's change card. The watch got the
 * rating and the minutes of the change without the re-routed walk the card applies
 * (detouredChange), and the minutes of a change already lost as a number: the card said
 * "zu spät", the watch "Sprint · 2′".
 */

/**
 * What the watch gets for a change: its [rating], the minutes to [spare], the minutes to change
 * ([gap]) as every place of the live trip shows them (none where it cannot be made), and [late]
 * where it cannot be made ("zu spät", as the change card says).
 */
data class WatchChangeVerdict(val rating: Tightness, val spare: Long, val gap: Long?, val late: Boolean)

/**
 * The [WatchChangeVerdict] of [change] of the journey of [legs], with the re-routed walk
 * [detour] where one belongs to it: the time the change card shows (see detouredChangeTime and
 * changeMinutesShown), so phone and watch say the same.
 */
fun watchChangeVerdict(change: JourneyChange, legs: List<Leg>, detour: WalkDetour?): WatchChangeVerdict {
    val base = change.time
    val keepLegs = legs.indexOfFirst { it === change.arriving } + 1
    val time = detouredChangeTime(base, change.arriving.arrival, keepLegs, change.nextIndex, detour)?.first ?: base
    // The walk the detour adds is taken from the minutes to spare, as from the gap.
    val extraWalk = (time.walk - base.walk).coerceAtLeast(0)
    return WatchChangeVerdict(time.tightness, change.spare - extraWalk, changeMinutesShown(time), !time.possible)
}

/**
 * The re-routed walk of the live trip the phone shows (see WalkDetour), for the trip state of the
 * watch, which is written outside the page: set by the live trip page, read for the journey of
 * the same id only.
 */
object LiveWalkDetour {
    @Volatile
    private var held: Pair<String, WalkDetour?>? = null

    fun publish(journeyId: String, detour: WalkDetour?) {
        held = journeyId to detour
    }

    fun of(journeyId: String): WalkDetour? = held?.takeIf { it.first == journeyId }?.second
}
