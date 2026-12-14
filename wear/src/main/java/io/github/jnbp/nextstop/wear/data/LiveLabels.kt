package io.github.jnbp.nextstop.wear.data

/*
 * The words of the action page of the live trip (r38wlive): short enough that the phase label,
 * the hint where to board and the rest never end in "…" on a small round watch. Pure, so the
 * choices are tested; the UI maps them to its strings.
 */

/** The word of the phase label at the top of the action page ("Zum Gleis ›"). */
enum class PhaseWord { ToTrack, ToBus, ToTram, ToFerry, ToStop, Change, Board, OnBoard, ToDestination, Arrived }

/**
 * The phase label of [phase] for a ride of [product]: on the way to the first ride where to go
 * by the kind of ride ("Zum Gleis", "Zum Bus", "Zur Tram", "Zur Fähre"; "Zum Einstieg" where
 * the kind is unknown), else the short name of the phase.
 */
fun phaseWordOf(phase: LivePhase, product: String?): PhaseWord = when (phase) {
    LivePhase.ToStart -> when (product) {
        "bus", "coach" -> PhaseWord.ToBus
        "tram" -> PhaseWord.ToTram
        "ferry" -> PhaseWord.ToFerry
        in RAIL_PRODUCTS -> PhaseWord.ToTrack
        else -> PhaseWord.ToStop
    }
    LivePhase.Change -> PhaseWord.Change
    LivePhase.Boarding -> PhaseWord.Board
    LivePhase.OnBoard -> PhaseWord.OnBoard
    LivePhase.WalkToEnd -> PhaseWord.ToDestination
    LivePhase.Arrived -> PhaseWord.Arrived
}

private val RAIL_PRODUCTS = setOf("suburban", "subway", "regional", "regionalExp", "express", "national", "nationalExpress", "train")

/** The small caption of the ride page, with the label "An Bord ›" above everything. */
enum class RideCaption { StopsToChange, StopsToEnd, ChangeIn, GetOffIn, ChangeAt, GetOffAt, NextStation }

/**
 * The caption of the ride page with [left] stops to go ([longHop]: one long hop, the minutes
 * shown; [change]: a change follows) and whether it stands under the big value ("10" over
 * "Halte bis Umstieg") rather than over it ("Aussteigen in" over "4′"). Where the value of a long
 * hop is a clock time ([atClock], from an hour on) it says "at" ("Aussteigen um" over "10:34").
 */
fun rideCaptionOf(left: Int, longHop: Boolean, change: Boolean, atClock: Boolean = false): Pair<RideCaption, Boolean> = when {
    left != 1 -> (if (change) RideCaption.StopsToChange else RideCaption.StopsToEnd) to true
    longHop && atClock -> (if (change) RideCaption.ChangeAt else RideCaption.GetOffAt) to false
    longHop -> (if (change) RideCaption.ChangeIn else RideCaption.GetOffIn) to false
    else -> RideCaption.NextStation to false
}

/** The short words of where to board ("Hinten", "Eher hinten"). */
enum class BoardWord { Rear, RearEstimated, Middle, MiddleEstimated, Front, FrontEstimated }

/**
 * Where to board part [part] (0 rear, 1 middle, 2 front) beside the car strip, the fullest
 * first for one line (r38wlive): "Eher hinten" only where it fits, else "Hinten" (an estimated
 * part shows paler in the strip). Never "Eher" alone.
 */
fun boardHintWords(part: Int, estimated: Boolean): List<BoardWord> {
    val plain = when (part) {
        0 -> BoardWord.Rear
        2 -> BoardWord.Front
        else -> BoardWord.Middle
    }
    if (!estimated) return listOf(plain)
    val about = when (plain) {
        BoardWord.Rear -> BoardWord.RearEstimated
        BoardWord.Front -> BoardWord.FrontEstimated
        else -> BoardWord.MiddleEstimated
    }
    return listOf(about, plain)
}

// The row of the boarding hint on the way to a ride, in dp (r38wlive): the car strip, the sun
// car beside it (its drawing is 22 by 16) and the gaps between the three.
const val BOARD_STRIP_DP = 30f
const val BOARD_STRIP_HEIGHT_DP = 11f
const val BOARD_SUN_DP = 12f
const val BOARD_SUN_WIDTH_DP = BOARD_SUN_DP * 22f / 16f
const val BOARD_GAP_DP = 4f

/** The width left for the words of the boarding hint on a line [lineWidth] dp wide, the room of the sun car kept where it shows ([sun]). */
fun boardHintRoom(lineWidth: Float, sun: Boolean): Float =
    lineWidth - BOARD_STRIP_DP - BOARD_GAP_DP - if (sun) BOARD_GAP_DP + BOARD_SUN_WIDTH_DP else 0f

/** How far the words of the boarding hint shrink before they would end in an ellipsis. */
const val BOARD_HINT_MIN_SCALE = 0.7f

/**
 * The ring of [sweep] degrees from [start] (as drawArc counts: clockwise from three o'clock)
 * with a gap of [gapHalf] degrees on each side of six o'clock for an edge button (r38wlive, the
 * arrival page; the tile does the same, see ringGapHalfDegrees): the arcs as (start, sweep), the
 * one right of the button first; one arc where there is no gap, none of no length.
 */
fun arcsAroundEdgeButton(start: Float, sweep: Float, gapHalf: Float): List<Pair<Float, Float>> {
    val end = start + sweep
    if (gapHalf <= 0f || 90f + gapHalf <= start || 90f - gapHalf >= end) return listOf(start to sweep)
    return listOf(start to (90f - gapHalf - start), (90f + gapHalf) to (end - 90f - gapHalf)).filter { it.second > 0f }
}

/** The choices of "Plan B" on the overview of the watch, as the phone's Plan B menu has them. */
enum class WatchPlanB { MissedRide, MissedChange, Late, WrongRide }

/**
 * The Plan B choices of a trip at the step [kind] (r38wlive), as the phone offers them: before
 * the first ride "missed it", at a change ([atChange]) "missed the connection" instead; on board
 * "missed the connection" while a change lies ahead ([changeAhead]) and "on the wrong one";
 * "late or cancelled" until the last ride is boarded. None on the walk to the end or once
 * arrived. On the watch each starts the new search from here to the destination.
 */
fun watchPlanBItems(kind: StepKind, atChange: Boolean, changeAhead: Boolean): List<WatchPlanB> = when (kind) {
    StepKind.Board -> listOf(if (atChange) WatchPlanB.MissedChange else WatchPlanB.MissedRide, WatchPlanB.Late)
    StepKind.GetOff -> listOfNotNull(WatchPlanB.MissedChange.takeIf { changeAhead }, WatchPlanB.Late.takeIf { changeAhead }, WatchPlanB.WrongRide)
    StepKind.WalkToEnd, StepKind.Arrived -> emptyList()
}

/**
 * [watchPlanBItems] for the phase the action page shows ([phase] of ride [ride] of [rides]):
 * where the label was stepped on by hand into the train while the phone still says boarding,
 * the choices of the ride ("on the wrong one" among them), not those of the stop.
 */
fun watchPlanBItemsShown(kind: StepKind, phase: LivePhase, ride: Int, rides: Int, atChange: Boolean, changeAhead: Boolean): List<WatchPlanB> =
    if (kind == StepKind.Board && phase == LivePhase.OnBoard) {
        watchPlanBItems(StepKind.GetOff, atChange = false, changeAhead = ride.coerceAtLeast(0) + 1 < rides)
    } else {
        watchPlanBItems(kind, atChange, changeAhead)
    }

/** The word of a kind of ride in the Plan B choices ("U-Bahn verpasst"). */
enum class RideNoun { Bus, Tram, UBahn, SBahn, Train, Ferry }

fun rideNounOf(product: String?): RideNoun = when (product) {
    "bus", "coach" -> RideNoun.Bus
    "tram" -> RideNoun.Tram
    "subway" -> RideNoun.UBahn
    "suburban" -> RideNoun.SBahn
    "ferry" -> RideNoun.Ferry
    else -> RideNoun.Train
}
