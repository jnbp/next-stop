package io.github.jnbp.nextstop.wear.data

/*
 * The phases of the action page of the live trip on the watch (r37wlive): one page whose ring
 * and lines change with the phase, beside the overview. The phase follows the trip state by
 * itself (autoStageOf); the label at the top of the page is a button that moves one phase on
 * when the app lags behind (PhaseOverride.advance), with "Back" for a few seconds to undo it.
 * The automatic phase wins as soon as it is as far or further along; it never takes the page
 * back behind a manual step. Pure, so the rules are tested.
 */

/** What the action page shows. */
enum class LivePhase {
    /** On the way to the first ride ("Zum Einstieg"). */
    ToStart,

    /** At a change, on the way to the next ride ("Umstieg"). */
    Change,

    /** At the platform, the ride about to leave ("Einsteigen"). */
    Boarding,

    /** On board ("An Bord"). */
    OnBoard,

    /** On the way from the last ride to the destination ("Zum Ziel"). */
    WalkToEnd,

    /** At the destination ("Angekommen"). */
    Arrived,
}

/**
 * A phase of the trip at ride [ride] of its plan (the number of rides for the walk to the end
 * and the arrival), with its place in the order of the trip ([rank]).
 */
data class LiveStage(val phase: LivePhase, val ride: Int) {
    val rank: Int
        get() = ride * 3 + when (phase) {
            LivePhase.ToStart, LivePhase.Change, LivePhase.WalkToEnd -> 0
            LivePhase.Boarding, LivePhase.Arrived -> 1
            LivePhase.OnBoard -> 2
        }
}

/**
 * The phase the trip state says: before a ride the way to it (to the first stop, or a change)
 * until the traveller is at the stop by position ([waiting]) or the ride leaves within
 * [BOARDING_LEAD_MILLIS] ([left] the millis until it leaves; never while it is still time to
 * set off, [leave]), then boarding; straight to boarding without a way before the first
 * ride ([walkAhead]); on board, the walk to the end, arrived. [ride] the ride of the step in
 * the plan (planIndex, -1 unknown: 0), [rides] how many there are.
 */
fun autoStageOf(
    kind: StepKind,
    ride: Int,
    rides: Int,
    atChange: Boolean,
    walkAhead: Boolean,
    waiting: Boolean,
    leave: Boolean,
    left: Long,
    changeAlert: Boolean = false,
): LiveStage {
    val index = ride.coerceAtLeast(0)
    return when (kind) {
        StepKind.Board -> {
            val approach = atChange || walkAhead || leave
            val atStop = !leave && (waiting || left <= BOARDING_LEAD_MILLIS)
            when {
                !approach || atStop -> LiveStage(LivePhase.Boarding, index)
                atChange -> LiveStage(LivePhase.Change, index)
                else -> LiveStage(LivePhase.ToStart, index)
            }
        }
        // From the get-off alert before a change (the stop before it) the change shows, as before 0.3.1.
        StepKind.GetOff -> if (changeAlert && index + 1 < rides) LiveStage(LivePhase.Change, index + 1) else LiveStage(LivePhase.OnBoard, index)
        StepKind.WalkToEnd -> LiveStage(LivePhase.WalkToEnd, rides.coerceAtLeast(index))
        StepKind.Arrived -> LiveStage(LivePhase.Arrived, rides.coerceAtLeast(index))
    }
}

/** [autoStageOf] for [trip] at [now]. */
fun autoStageOf(trip: TripSnapshot, now: Long): LiveStage = autoStageOf(
    kind = trip.kind,
    ride = trip.planIndex,
    rides = ridesOf(trip),
    atChange = trip.kind == StepKind.Board && (trip.rating != null || trip.planIndex > 0),
    walkAhead = trip.walk != null || trip.map != null,
    waiting = trip.waiting,
    leave = trip.leave,
    left = (if (trip.leave) trip.departure else trip.time) - now,
    changeAlert = trip.kind == StepKind.GetOff && trip.change && trip.alert,
)

/** The rides of [trip]: its plan, else (an older phone app) the ride of now and one more where a change follows. */
fun ridesOf(trip: TripSnapshot): Int {
    if (trip.plan.isNotEmpty()) return trip.plan.size
    val ride = trip.planIndex.coerceAtLeast(0)
    return when (trip.kind) {
        StepKind.Board, StepKind.GetOff -> ride + 1 + if (trip.next != null || trip.change) 1 else 0
        else -> ride
    }
}

/**
 * The phase after [stage] as the label's "›" steps on: at the stop ("Bin am Gleis"), in the
 * train ("Bin im Zug", from a change too), off it to the change after, the walk to the end
 * ([endWalk]) or the arrival, and arrived after the walk. Null after the arrival.
 */
fun nextStage(stage: LiveStage, rides: Int, endWalk: Boolean): LiveStage? = when (stage.phase) {
    LivePhase.ToStart -> LiveStage(LivePhase.Boarding, stage.ride)
    LivePhase.Change, LivePhase.Boarding -> LiveStage(LivePhase.OnBoard, stage.ride)
    LivePhase.OnBoard -> when {
        stage.ride + 1 < rides -> LiveStage(LivePhase.Change, stage.ride + 1)
        endWalk -> LiveStage(LivePhase.WalkToEnd, stage.ride + 1)
        else -> LiveStage(LivePhase.Arrived, stage.ride + 1)
    }
    LivePhase.WalkToEnd -> LiveStage(LivePhase.Arrived, stage.ride)
    LivePhase.Arrived -> null
}

/**
 * The manual steps of the user on the action page: the phase stepped to ([stage], null: none,
 * the automatic phase shows), and for [UNDO_MILLIS] after a step the one to go back to
 * ([undoTo], null: the automatic phase) until [undoUntil] (0: nothing to undo). [key] the trip
 * the steps belong to: another trip starts without them.
 */
data class PhaseOverride(
    val stage: LiveStage? = null,
    val undoTo: LiveStage? = null,
    val undoUntil: Long = 0,
    val key: String? = null,
) {
    /** The phase the page shows: the manual one while it is ahead of [auto], else [auto]. */
    fun shown(auto: LiveStage): LiveStage = stage?.takeIf { it.rank > auto.rank } ?: auto

    /** Whether "Back" is offered at [now]. */
    fun undoOpen(now: Long): Boolean = undoUntil > now

    /** One phase on from what shows at [now]; unchanged where nothing follows. */
    fun advance(auto: LiveStage, rides: Int, endWalk: Boolean, now: Long): PhaseOverride {
        val next = nextStage(shown(auto), rides, endWalk) ?: return this
        return copy(stage = next, undoTo = stage?.takeIf { it.rank > auto.rank }, undoUntil = now + UNDO_MILLIS)
    }

    /** Back to the phase before the last step, while "Back" is open at [now]. */
    fun undo(now: Long): PhaseOverride = if (!undoOpen(now)) this else copy(stage = undoTo, undoTo = null, undoUntil = 0)

    /**
     * Brought in line with the automatic phase [auto] of the trip [tripKey] at [now]: another
     * trip drops the steps; once [auto] is as far as the manual phase it takes over (nothing to
     * undo then); "Back" closes after its time.
     */
    fun settle(auto: LiveStage, tripKey: String?, now: Long): PhaseOverride = when {
        tripKey != key -> PhaseOverride(key = tripKey)
        stage != null && auto.rank >= stage.rank -> PhaseOverride(key = key)
        undoUntil in 1..now -> copy(undoTo = null, undoUntil = 0)
        else -> this
    }
}

/**
 * How far the way before a ride is gone by the clock at [now] (0..1, the ring of "Zum
 * Einstieg"): its [walkMinutes] end [BOARDING_LEAD_MILLIS] before the ride leaves at
 * [departure]; the watch asks for no position for it.
 */
fun approachFraction(now: Long, departure: Long, walkMinutes: Int): Float {
    val window = walkMinutes.coerceAtLeast(1) * 60_000L + BOARDING_LEAD_MILLIS
    return spanFraction(now, departure - window, departure)
}

/** The share of the span [from]..[to] behind at [now], 0..1; 0 for an empty span. */
fun spanFraction(now: Long, from: Long, to: Long): Float {
    if (to <= from || from <= 0L) return 0f
    return ((now - from).toFloat() / (to - from)).coerceIn(0f, 1f)
}

/** Where to board a ride and the sunny side in it, for the car strip: [part] 0 rear, 1 middle, 2 front. */
data class BoardMark(val part: Int, val estimated: Boolean, val sunLeft: Boolean?)

/**
 * Where to board ride [ride] of [trip] and its sunny side: of the step of now where it is that
 * ride (boardPartOf, sunLeft), else as the plan says (r37wlive); null where neither is known.
 * The one source of the car strip of every page (r39whint): the overview, the way to the ride,
 * the change and the boarding page. Each half on its own: a step that knows only the sun keeps
 * the third of the plan, so no page drops the strip the overview shows.
 */
fun boardMarkOf(trip: TripSnapshot, ride: Int): BoardMark? {
    val ofStep = trip.kind == StepKind.Board && (trip.planIndex == ride || (trip.planIndex < 0 && ride == 0))
    val stepPart = if (ofStep) boardPartOf(trip) else null
    val planned = trip.plan.getOrNull(ride)
    val part = stepPart ?: planned?.takeIf { it.boardPart in 0..2 }?.let { it.boardPart to it.boardEstimated }
    val sun = (if (ofStep) trip.sunLeft else null) ?: planned?.sunLeft
    if (part == null && sun == null) return null
    return BoardMark(part?.first ?: -1, part?.second ?: false, sun)
}

/** r45fb: the line of the boarding page under the direction that says where to board (see [boardLineOf]). */
sealed class BoardLine {
    /** The car strip of [mark] (the third of the train, the sunny side). */
    data class Strip(val mark: BoardMark) : BoardLine()

    /** The first words of the phone's hint ("Mitte einsteigen"). */
    data class Words(val text: String) : BoardLine()
}

/**
 * r45fb: what the boarding page shows under the direction for where to board: the car strip of
 * [mark] where it knows the third of the train (or only the sun and no words came), else the
 * phone's [hint] in its first words ("Mitte einsteigen", without "– kurzer Weg zur U3": one
 * line on a round 41 mm screen); null for nothing.
 */
fun boardLineOf(mark: BoardMark?, hint: String?): BoardLine? {
    val words = hint?.substringBefore(" – ")?.trim()?.takeIf { it.isNotEmpty() }
    return when {
        mark != null && (mark.part in 0..2 || words == null) -> BoardLine.Strip(mark)
        words != null -> BoardLine.Words(words)
        else -> null
    }
}

/** The ride before departure is boarded from this long before it leaves (see autoStageOf). */
const val BOARDING_LEAD_MILLIS = 3 * 60_000L

/** "Back" stays this long after a manual step. */
const val UNDO_MILLIS = 5_000L
