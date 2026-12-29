package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.JourneyChange
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Tightness
import io.github.jnbp.nextstop.data.activeWalkIndex
import io.github.jnbp.nextstop.data.changeMinutesShown
import io.github.jnbp.nextstop.data.routeFix
import io.github.jnbp.nextstop.data.walkMinutesFor
import io.github.jnbp.nextstop.data.walkMissesRide
import java.time.OffsetDateTime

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
 * This re-routed walk of [journey] with the traveller at [position] at [now]: the minutes along
 * the new way from there. As it is where the way is not known or [position] is farther than
 * [WALK_OWN_NEAR_METRES] from it; null once the walk is over (the next leg is under way).
 */
fun WalkDetour.walkedOn(journey: Journey, position: Pair<Double, Double>, now: OffsetDateTime): WalkDetour? {
    if (activeWalkIndex(journey, now) != legIndex) return null
    val fix = routeFix(way, position)?.takeIf { it.offMeters <= WALK_OWN_NEAR_METRES } ?: return this
    val left = walkMinutesFor(fix.remainingMeters)
    val end = now.plusMinutes(left)
    return copy(minutes = left, arrival = end, late = walkMissesRide(journey, legIndex, end))
}

/**
 * The re-routed walk of the live trip the phone shows (see WalkDetour), for everything outside
 * the page: the time to set off (see leaveTime) in the notification, the widgets and the trip
 * state of the watch, and the verdict of its change. Set by the live trip page, moved on by the
 * positions of the companion while the page is closed, read for the journey of the same id only.
 */
object LiveWalkDetour {
    @Volatile
    private var held: Pair<String, WalkDetour?>? = null

    fun publish(journeyId: String, detour: WalkDetour?) {
        held = journeyId to detour
    }

    fun of(journeyId: String): WalkDetour? = held?.takeIf { it.first == journeyId }?.second

    /** The traveller is at [position] on the followed [journey] now (see [walkedOn]). */
    fun moved(journey: Journey, position: Pair<Double, Double>, now: OffsetDateTime) {
        val detour = of(journey.id) ?: return
        publish(journey.id, detour.walkedOn(journey, position, now))
    }

    /** The trip ended. */
    fun clear() {
        held = null
    }
}
