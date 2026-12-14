package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.OffsetDateTime

/*
 * r44, rule 3 of the chart selection (see docs/journey-selection.md): a journey that is only
 * what the traveller gets when a change of a better journey is missed (the same trips up to that
 * change, then the next run of the same line, then the same way on) is no choice of its own. It
 * is the fallback of the better journey and shows as its tail in the chart, not as a column.
 *
 * Everything here is pure: the departures boards and connecting searches it works with are
 * loaded by the app in the foreground (see AppRoot.loadMissBoards and loadTighterJourneys) and
 * handed in as [MissInputs]. Whatever is not known gives no fallback ("unknown"): then nothing is
 * hidden at that change and the column gets no tail (fail safe).
 */

/** Two stops this close count as one stop for the rule (metres): one station's parts, never a whole complex by name. */
const val MISS_SAME_STOP_METERS = 200.0

/** B's slot shows B again once its change has at least this much more than it needs (minutes)… */
const val MISS_SLOT_BACK_SPARE_MINUTES = 1L

/** …on this many refreshes in a row (see missSlotStep). */
const val MISS_SLOT_BACK_REFRESHES = 2

/**
 * One run of a line at a stop that may take over when a change is missed: [leg] as a ride from
 * the stop (line, product, trip, live and planned departure, the stop as [Leg.fromPlace], the
 * terminus as [Leg.direction]); [stopsAfter] its stops after that one where they are known
 * (from its course), else null.
 */
data class NextRun(val leg: Leg, val stopsAfter: List<Stopover>? = null)

/**
 * What the selection knows to work out the fallbacks of a change, by [missChangeKey]: the
 * departures of the stop of the next ride ([boards]) and the connecting search from the station
 * of the change to the destination that the app made for tighter journeys ([pages]).
 */
class MissInputs(
    val boards: Map<String, List<NextRun>> = emptyMap(),
    val pages: Map<String, List<Journey>> = emptyMap(),
) {
    val isEmpty: Boolean get() = boards.isEmpty()

    // The boards by the ids of the stops their runs leave from (see boardFor).
    private val byStop: Map<String, List<List<NextRun>>> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val out = HashMap<String, ArrayList<List<NextRun>>>()
        for (key in boards.keys.sorted()) {
            val board = boards[key] ?: continue
            val ids = HashSet<String>()
            for (run in board) run.leg.fromPlace?.id?.takeIf { it.isNotEmpty() }?.let { ids += it }
            for (id in ids) out.getOrPut(id) { ArrayList() } += board
        }
        out
    }

    /**
     * The departures board for [change]: its own (by [missChangeKey]), else (r50) another board
     * of the same stop that covers the time of the change (see [boardCovers]). The boards are
     * asked for per change and capped per search (MISS_BOARD_CAP), so in a long chart the later
     * changes had none, though the board of an earlier change at the same station held the very
     * runs: a column got no "sonst" time and its miss journey stood beside it.
     */
    fun boardFor(change: MissChange): List<NextRun>? {
        boards[change.key]?.let { return it }
        if (boards.isEmpty()) return null
        val id = change.next.fromPlace?.id?.takeIf { it.isNotEmpty() } ?: return null
        return byStop[id]?.filter { boardCovers(it, change.next) }?.maxByOrNull { board -> board.count { it.leg.departure.isAfter(change.next.departure) } }
    }

    /** True when a board loaded already serves [change] well enough not to ask for one of its own (see boardFor; stricter). */
    fun covered(change: MissChange): Boolean {
        val id = change.next.fromPlace?.id?.takeIf { it.isNotEmpty() } ?: return false
        return byStop[id]?.any { boardCovers(it, change.next, MISS_BOARD_SHARE_MINUTES) } == true
    }

    companion object {
        val EMPTY = MissInputs()
    }
}

/** A board of another change is not asked for again where it holds runs of the line this long after the ride (minutes). */
const val MISS_BOARD_SHARE_MINUTES = 20L

/**
 * True when [board] (the departures of a stop in order of time, one window without holes) holds
 * the time of [ride]: a run of its line from its stop that leaves no later than it (the ride
 * itself, mostly), and one that leaves after it, at least [reachMinutes] after it where that is
 * above 0. Every run of the line between the two is on the board then.
 */
internal fun boardCovers(board: List<NextRun>, ride: Leg, reachMinutes: Long = 0): Boolean {
    var before = false
    var after = false
    val reach = ride.departure.plusMinutes(reachMinutes)
    for (run in board) {
        val leg = run.leg
        if (!missLineEq(leg, ride) || !missSameStop(leg.fromPlace, leg.from, ride.fromPlace, ride.from)) continue
        if (!leg.departure.isAfter(ride.departure)) before = true else if (!leg.departure.isBefore(reach)) after = true
        if (before && after) return true
    }
    return false
}

/**
 * The fallback of change [change] of a journey (0 is the first change; [keepLegs] legs lie
 * before it, see [missChanges]) at [station]: what the traveller gets when that change does not
 * work. [threshold] is the arrival there plus what the change needs ([needMinutes]); [run] the
 * next run of the line taken there ([line]); [arrival] the arrival of the same way on from that
 * run; [tail] the earlier of that and the provider's best journey from the station. A fallback
 * without a [tail] is unknown: nothing is hidden at that change.
 */
data class ChangeFallback(
    val change: Int,
    val keepLegs: Int,
    val station: String,
    val line: String?,
    val needMinutes: Long,
    val threshold: OffsetDateTime,
    val run: Leg?,
    val arrival: OffsetDateTime?,
    val tail: OffsetDateTime?,
) {
    val known: Boolean get() = run != null && tail != null
}

/**
 * The key of a change for [MissInputs]: the station and the ride that arrives there, the same key
 * as the requests for tighter journeys (see TightJourneys.tightRequests), so each connecting
 * search serves both.
 */
fun missChangeKey(stop: Stop, arriving: Leg): String =
    "${stop.id}@${arriving.line}:${arriving.plannedArrival ?: arriving.arrival}"

/**
 * One change of a journey for the rule: the station [stop], the legs before it ([keepLegs]),
 * the ride that arrives ([arriving]) and the one taken there ([next], the ride at [rideIndex]
 * among the rides), and what the change needs ([needMinutes], see JourneyChange.walkMinutes).
 */
class MissChange(
    val index: Int,
    val stop: Stop,
    val keepLegs: Int,
    val arriving: Leg,
    val next: Leg,
    val rideIndex: Int,
    val needMinutes: Long,
) {
    val key: String get() = missChangeKey(stop, arriving)
    val threshold: OffsetDateTime get() = arriving.arrival.plusMinutes(needMinutes)
}

/** The real changes of [journey] (staying on board is none, see journeyChangesOf), in order. */
fun missChanges(journey: Journey): List<MissChange> {
    val legs = journey.legs
    val rideIndices = legs.indices.filter { !legs[it].walking }
    val changes = journeyChangesOf(journey)
    val out = ArrayList<MissChange>()
    for (change in changes) {
        val nextIndex = change.nextIndex.takeIf { it >= 0 } ?: legs.indexOfFirst { it === change.next }
        if (nextIndex < 0) continue
        val arrivingIndex = rideIndices.lastOrNull { it < nextIndex } ?: continue
        val stop = legs[arrivingIndex].toPlace ?: legs[nextIndex].fromPlace ?: continue
        out += MissChange(out.size, stop, arrivingIndex + 1, legs[arrivingIndex], legs[nextIndex], rideIndices.indexOf(nextIndex), change.walkMinutes.coerceAtLeast(0))
    }
    return out
}

private fun ridesOf(journey: Journey): List<Leg> = journey.rides

private fun nameKey(name: String?): String = (name ?: "").trim().lowercase()

private fun near(a: Stop?, b: Stop?): Boolean {
    val pa = a?.position ?: return false
    val pb = b?.position ?: return false
    return groundDistance(pa, pb) <= MISS_SAME_STOP_METERS
}

/** The same stop for the rule: the same id, the same name, or two stops at most MISS_SAME_STOP_METERS apart. */
internal fun missSameStop(a: Stop?, aName: String, b: Stop?, bName: String): Boolean =
    (a != null && b != null && a.id.isNotEmpty() && a.id == b.id) || nameKey(a?.name ?: aName).let { it.isNotEmpty() && it == nameKey(b?.name ?: bName) } || near(a, b)

private fun sameBoard(a: Leg, b: Leg) = missSameStop(a.fromPlace, a.from, b.fromPlace, b.from)

private fun sameAlight(a: Leg, b: Leg) = missSameStop(a.toPlace, a.to, b.toPlace, b.to)

/** One line for the rule: the same name; trains named by their number count as one line per product. */
internal fun missLineEq(a: Leg, b: Leg): Boolean =
    a.line == b.line || (trainRunOf(a) != null && trainRunOf(b) != null && a.product == b.product)

/** Runs of one trip id boarded this far apart (planned) are other laps of it: ring lines (S41/S42) keep their trip id. */
private const val SAME_RUN_SLACK_SECONDS = 120L

/**
 * The same run boarded at the same stop: the same trip id (or, without ids, the same line), the
 * same boarding stop and the same planned departure there. The time and the stop keep two laps of
 * a ring line (S41/S42, whose runs keep their trip id all day) and two stops of one trip apart.
 */
internal fun missSameTrip(a: Leg, b: Leg): Boolean {
    val same = if (a.tripId != null && b.tripId != null) a.tripId == b.tripId else a.line == b.line
    if (!same) return false
    // The time before the stop: numbers before names (the stop may need its name made plain).
    val at = (a.plannedDeparture ?: a.departure).toEpochSecond()
    val bt = (b.plannedDeparture ?: b.departure).toEpochSecond()
    return kotlin.math.abs(at - bt) <= SAME_RUN_SLACK_SECONDS && sameBoard(a, b)
}

/**
 * True when the rides [a] go the same way as [b]: as many, each of the same line from the same
 * stop, and each but the last to the same stop (the last may end elsewhere: short-turns).
 */
internal fun missSameWay(a: List<Leg>, b: List<Leg>): Boolean {
    if (a.size != b.size) return false
    return a.indices.all { i -> missLineEq(a[i], b[i]) && sameBoard(a[i], b[i]) && (i == a.lastIndex || sameAlight(a[i], b[i])) }
}

/** True when [run] is known to go where [ride] gets off: by its stops after the stop, else by the same terminus. */
internal fun runServes(run: NextRun, ride: Leg): Boolean {
    val stops = run.stopsAfter
    if (stops != null && stops.any { missSameStop(it.place, it.name, ride.toPlace, ride.to) }) return true
    val a = run.leg.direction
    val b = ride.direction
    return a != null && b != null && stationNameKey(a) == stationNameKey(b)
}

/**
 * r50: the rides of the journeys of a search by their trip id, to tell where a run of a board goes
 * without its course (see [servesBy]). A line whose runs end at several termini in turn (a U-Bahn
 * in the evening: every other run a short-turn) and whose board holds both directions gave no
 * next run at all: the terminus of the run after B's is another one, and its course is asked for
 * only a few times per search. But the miss journey itself rides that run to B's stop, and so
 * may any other journey of the search: that is as good as its course.
 */
class KnownRides(private val journeys: List<Journey>) {
    private val byTrip = HashMap<String, ArrayList<Leg>>()
    private val journeysByTrip = HashMap<String, ArrayList<Journey>>()
    private val noTrip = ArrayList<Journey>()

    init {
        for (journey in journeys) for (leg in journey.legs) {
            if (leg.walking) continue
            val trip = leg.tripId
            if (trip == null) {
                // A ride without a trip id is told by its line (see missSameTrip): it may be any run.
                if (noTrip.lastOrNull() !== journey) noTrip += journey
                continue
            }
            byTrip.getOrPut(trip) { ArrayList(2) } += leg
            journeysByTrip.getOrPut(trip) { ArrayList(2) }.let { if (it.lastOrNull() !== journey) it += journey }
        }
    }

    /** The rides of the trip of [run] (boarded anywhere). */
    fun of(run: Leg): List<Leg> = run.tripId?.let { byTrip[it] }.orEmpty()

    /** The journeys that may ride [run], in their order: those with a ride of its trip or one without a trip id; all of them where the run has none. */
    fun journeysWith(run: Leg): List<Journey> {
        val trip = run.tripId ?: return journeys
        val with = journeysByTrip[trip].orEmpty()
        if (noTrip.isEmpty()) return with
        if (with.isEmpty()) return noTrip
        return journeys.filter { journey -> with.any { it === journey } || noTrip.any { it === journey } }
    }

    companion object {
        val NONE = KnownRides(emptyList())
    }
}

/** True when [leg], a ride of a journey, is [run] boarded at its stop and passes or ends where [ride] gets off. */
private fun rideShows(leg: Leg, run: Leg, ride: Leg): Boolean =
    !leg.walking && !leg.cancelled && missSameTrip(leg, run) &&
        (sameAlight(leg, ride) || leg.stopovers.any { missSameStop(it.place, it.name, ride.toPlace, ride.to) })

/**
 * True when [run] is known to go where [ride] gets off: by its course or terminus (see
 * [runServes]), or because a journey of the search ([known]) or of the connecting search of the
 * change ([page]) rides that very run from the same stop to that stop.
 */
internal fun servesBy(run: NextRun, ride: Leg, known: KnownRides, page: List<Journey>): Boolean =
    runServes(run, ride) || known.of(run.leg).any { rideShows(it, run.leg, ride) } ||
        (run.leg.tripId != null && page.any { journey -> journey.legs.any { it.tripId == run.leg.tripId && rideShows(it, run.leg, ride) } })

/** The changes of [journey] after the ride at [legIndex] are all at [level] or looser. */
private fun laterChangesWithin(journey: Journey, legIndex: Int, level: Int): Boolean =
    journeyChangesOf(journey).zip(journeyChangeRatings(journey)).all { (change, rating) ->
        change.nextIndex <= legIndex || transferComfort(rating).ordinal <= level
    }

/** How often the fallbacks of a journey had to be worked out (see missFallbacks): for the tests of the selection's cost. */
object MissFallbackWork {
    private val calls = java.util.concurrent.atomic.AtomicLong()
    val computed: Long get() = calls.get()
    internal fun count() {
        calls.incrementAndGet()
    }
}

/**
 * The fallback of every real change of [b] (see [missChanges] and the file comment), from
 * [inputs]; [pool] the other journeys of the search, which may continue from the next run.
 */
fun missFallbacks(b: Journey, inputs: MissInputs, pool: List<Journey>, known: KnownRides = KnownRides(pool)): List<ChangeFallback> {
    MissFallbackWork.count()
    val rides = ridesOf(b)
    // By the changes themselves (r50: the level of a journey also counts its changes, which says nothing of one change).
    fun changesLevel(journey: Journey) = tightestChange(journey)?.let { transferComfort(it).ordinal } ?: 0
    val level = changesLevel(b)
    val trailingWalk = b.legs.takeLastWhile { it.walking }.sumOf { Duration.between(it.departure, it.arrival).seconds }
    return missChanges(b).map { change ->
        val next = change.next
        val threshold = change.threshold
        fun unknown(run: Leg? = null) = ChangeFallback(change.index, change.keepLegs, change.stop.name, next.line, change.needMinutes, threshold, run, null, null)
        val board = inputs.boardFor(change) ?: return@map unknown()
        val k = change.rideIndex
        if (k < 0) return@map unknown()
        val page = inputs.pages[change.key].orEmpty()
        // The next run: the same line from the same stop, not B's own trip, after B's own run (so
        // where B takes the first run after it gets there, the one after that) and not before the
        // traveller can be there, and known to go where B's ride gets off (r50: also by a journey
        // of the search that rides it there, see KnownRides).
        val run = board.asSequence()
            .filter { r -> !r.leg.cancelled && missLineEq(r.leg, next) && sameBoard(r.leg, next) && !missSameTrip(r.leg, next) }
            .filter { r -> r.leg.departure.isAfter(next.departure) && !r.leg.departure.isBefore(threshold) }
            .filter { r -> servesBy(r, next, known, page) }
            .minByOrNull { it.leg.departure } ?: return@map unknown()
        val tail = rides.drop(k)
        // The same way on from that run: a journey of the connecting search or of the search itself
        // that boards it, with B's remaining changes at B's level or looser.
        val continuation = (page.asSequence() + known.journeysWith(run.leg).asSequence()).filter { j ->
            val legIndex = j.legs.indexOfFirst { !it.walking && missSameTrip(it, run.leg) }
            if (legIndex < 0) return@filter false
            val jr = ridesOf(j)
            val idx = jr.indexOfFirst { it === j.legs[legIndex] }
            idx >= 0 && missSameWay(jr.drop(idx), tail) && laterChangesWithin(j, legIndex, level)
        }.minByOrNull { it.arrival }
        // On B's last ride the run's own arrival where B gets off does, where its course is known.
        val arrival = continuation?.arrival ?: if (k == rides.lastIndex) {
            run.stopsAfter?.firstOrNull { missSameStop(it.place, it.name, next.toPlace, next.to) }?.let { it.arrival ?: it.departure }?.plusSeconds(trailingWalk)
        } else {
            null
        } ?: return@map unknown(run.leg)
        // The provider's best journey from there at B's level or looser, that can be done: not on
        // B's own run nor on one that leaves before it (missed as well when B's run is), and not
        // before the traveller can be there.
        val best = page.asSequence().filter { j ->
            val first = j.legs.firstOrNull { !it.walking } ?: return@filter false
            !missSameTrip(first, next) && first.departure.isAfter(next.departure) && !first.departure.isBefore(threshold) &&
                journeyReachable(j) && changesLevel(j) <= level
        }.minByOrNull { it.arrival }?.arrival
        val end = if (best != null && best.isBefore(arrival)) best else arrival
        ChangeFallback(change.index, change.keepLegs, change.stop.name, next.line, change.needMinutes, threshold, run.leg, arrival, end)
    }
}

/**
 * r51: the tight changes of [journey], each as the number of legs before it (see
 * [ChangeFallback.keepLegs]): those rated Knapp or Sprint by themselves ([Tightness.Risky],
 * [Tightness.VeryRisky], see journeyChangeRatings). Only they say what happens when they do not
 * work: a change of ten minutes that "may not work" is no news (the owner: "sonst" under a
 * relaxed journey is pointless).
 */
fun tightChangeLegs(journey: Journey): Set<Int> {
    val changes = journeyChangesOf(journey)
    val ratings = journeyChangeRatings(journey)
    var out: MutableSet<Int>? = null
    val legs = journey.legs
    for (at in changes.indices) {
        if ((ratings.getOrNull(at) ?: continue).ordinal < Tightness.Risky.ordinal) continue
        val nextIndex = changes[at].nextIndex.takeIf { it >= 0 } ?: legs.indexOfFirst { it === changes[at].next }
        var arriving = nextIndex - 1
        while (arriving >= 0 && legs[arriving].walking) arriving--
        if (arriving < 0) continue
        (out ?: HashSet<Int>().also { out = it }) += arriving + 1
    }
    return out ?: emptySet()
}

/**
 * The [fallbacks] of [journey] that say something: at its tight changes (see [tightChangeLegs])
 * and at the changes where a miss journey was folded into its column ([folded], as keepLegs: a
 * journey that is no column of its own must leave a trace, also at a change rated Normal).
 */
fun tightFallbacks(journey: Journey, fallbacks: List<ChangeFallback>, folded: Set<Int> = emptySet()): List<ChangeFallback> {
    if (fallbacks.isEmpty()) return fallbacks
    val tight = tightChangeLegs(journey)
    return if (tight.isEmpty() && folded.isEmpty()) emptyList() else fallbacks.filter { it.keepLegs in tight || it.keepLegs in folded }
}

/**
 * The tail of a column ("sonst 20:42"): the latest arrival when one of the tight changes of
 * [journey] does not work (r51: only changes rated Knapp or Sprint by themselves count, see
 * [tightChangeLegs]; a journey of normal and relaxed changes has none), and only where each of
 * those has a known fallback. A change where a miss journey was folded into the column
 * ([folded], as keepLegs) counts as well, whatever its rating: no information is lost by folding.
 */
fun missColumnTail(journey: Journey, fallbacks: List<ChangeFallback>, folded: Set<Int> = emptySet()): OffsetDateTime? {
    val tight = tightFallbacks(journey, fallbacks, folded)
    if (tight.isEmpty() || tight.any { !it.known }) return null
    return tight.maxOf { it.tail!! }
}

/**
 * True when [a] is the miss journey of [b] at [fallback]: B's trips up to the change, then the
 * fallback's run, then B's way on.
 */
fun isMissJourney(a: Journey, b: Journey, fallback: ChangeFallback): Boolean {
    val run = fallback.run ?: return false
    if (!fallback.known) return false
    val k = missChanges(b).getOrNull(fallback.change)?.rideIndex ?: return false
    return missJourneyRides(ridesOf(a), ridesOf(b), k, run)
}

/** [isMissJourney] by the rides [ar] of A and [br] of B, the index [k] of B's ride after the change and the fallback's [run]. */
internal fun missJourneyRides(ar: List<Leg>, br: List<Leg>, k: Int, run: Leg): Boolean {
    if (ar.size != br.size || k < 0 || k >= ar.size) return false
    for (i in 0 until k) if (!missSameTrip(ar[i], br[i])) return false
    if (!missSameTrip(ar[k], run)) return false
    for (i in k until ar.size) {
        if (!missLineEq(ar[i], br[i]) || !sameBoard(ar[i], br[i]) || (i != ar.lastIndex && !sameAlight(ar[i], br[i]))) return false
    }
    return true
}

/**
 * True when [a] is a safer start of [b]: it leaves in an earlier minute onto the very same last
 * trip(s) (the same runs, boarded at the same stops, see missSameTrip). Never hidden by rule 3 (it is no miss journey), only named in the documentation.
 */
fun isSaferStart(a: Journey, b: Journey): Boolean {
    val ar = ridesOf(a)
    val br = ridesOf(b)
    if (ar.isEmpty() || br.size < 2) return false
    if (Math.floorDiv(a.departure.toEpochSecond(), 60L) >= Math.floorDiv(b.departure.toEpochSecond(), 60L)) return false
    val n = minOf(ar.size, br.size)
    var same = 0
    while (same < n && missSameTrip(ar[ar.size - 1 - same], br[br.size - 1 - same])) same++
    return same >= 1 && same < br.size
}

/**
 * r59, the twin of an earlier start: true when [a] is [b] begun one run of its first line
 * earlier. As many rides (two at least); the first of the same line between the same two stops,
 * [a]'s on another run that leaves earlier; every later ride the very same run, boarded at the
 * same stop and left at the same stop. Nothing else: another feeder line, a ride more or fewer
 * or another stop to change at is another way, not this journey started earlier. The caller
 * compares the arrivals and the levels (see selectionPass: only at Normal, only where [a] is the
 * more relaxed one).
 */
fun isEarlierRunTwin(a: Journey, b: Journey): Boolean {
    val ar = ridesOf(a)
    val br = ridesOf(b)
    if (ar.size < 2 || ar.size != br.size) return false
    val first = ar[0]
    val other = br[0]
    if (!missLineEq(first, other) || !sameBoard(first, other) || !sameAlight(first, other)) return false
    if (missSameTrip(first, other) || !first.departure.isBefore(other.departure)) return false
    for (i in 1 until ar.size) if (!missSameTrip(ar[i], br[i]) || !sameAlight(ar[i], br[i])) return false
    return true
}

/**
 * rv59 (review finding 4): true when the first change of [a] is a long wait on the platform
 * (WaitTone.LongWait, as every screen colours it, see JourneyChange.time): a 26-minute wait is
 * no "entspannt" start but a wait, so such an earlier start is never folded into its later one
 * (see selectionPass) and stays a column of its own.
 */
fun earlierStartWaitsLong(a: Journey): Boolean = journeyChangesOf(a).firstOrNull()?.time?.tone == WaitTone.LongWait

/**
 * rv59 (review finding 3): the clock time an earlier start is named by, everywhere: the
 * departure of its first ride, what the user has to catch ("entspannt ab 14:30" in the chart and
 * the list, "U2 schon 14:30 nehmen" in the details, "relaxed" for the watch); a walk before it
 * is the user's own. The start of the journey where it has no ride.
 */
fun earlierStartCatch(start: Journey): java.time.OffsetDateTime = start.rides.firstOrNull()?.departure ?: start.departure

/**
 * rv104: the time to leave for an earlier start, as the chart and the list name it ("Relaxed:
 * 14:26 los", "Relaxed if you leave at 14:26"): the start of the journey, a walk to its first
 * ride included, what the user acts on. The details name the ride itself (see [earlierStartCatch]).
 */
fun earlierStartLeave(start: Journey): java.time.OffsetDateTime = start.departure

/** B may stand for A: the same bike flag, and for every ride feature no more rides of B without it than of A. */
fun missFeaturesOk(b: Journey, a: Journey): Boolean {
    if (b.legs.any { it.cycling } != a.legs.any { it.cycling }) return false
    val rb = ridesOf(b)
    val ra = ridesOf(a)
    return RideFeature.values().all { f -> rb.count { f !in it.features } <= ra.count { f !in it.features } }
}

/**
 * A departure of a board as a run for [missFallbacks], boarded at [stop] (the stop of the
 * board where the departure names none).
 */
fun nextRunOf(departure: Departure, stop: Stop, stopsAfter: List<Stopover>? = null): NextRun? {
    val time = departure.time ?: departure.plannedTime ?: return null
    val at = departure.stop ?: stop
    return NextRun(
        Leg(
            line = departure.line,
            product = departure.product,
            walking = false,
            from = at.name,
            to = departure.direction,
            departure = time,
            plannedDeparture = departure.plannedTime,
            arrival = time,
            plannedArrival = null,
            departurePlatform = departure.platform,
            arrivalPlatform = null,
            direction = departure.direction,
            cancelled = departure.cancelled,
            fromPlace = at,
            tripId = departure.tripId,
        ),
        stopsAfter,
    )
}

/** The stops of a course [stops] after the one at [stop] that the run leaves at [leaves]; null where it is not on it. */
fun stopsAfterBoarding(stops: List<Stopover>, stop: Stop, leaves: OffsetDateTime?): List<Stopover>? {
    val at = stops.indexOfFirst { s ->
        missSameStop(s.place, s.name, stop, stop.name) && (leaves == null || s.departure == null || kotlin.math.abs(Duration.between(s.departure, leaves).toMinutes()) <= 2)
    }.takeIf { it >= 0 } ?: stops.indexOfFirst { missSameStop(it.place, it.name, stop, stop.name) }.takeIf { it >= 0 } ?: return null
    return stops.drop(at + 1)
}

/** At most this many departures boards are asked for per search (r44: foreground only, see AppRoot.loadMissBoards). */
const val MISS_BOARD_CAP = 30

/** At most this many courses of runs are asked for per search, to tell where a run goes. */
const val MISS_COURSE_CAP = 12

/** Departures asked for per board. */
const val MISS_BOARD_RESULTS = 30

/** One departures board to ask for: the stop [stop] of the ride [ride] taken at the change [key], from [from] on. */
class MissBoardRequest(val key: String, val stop: Stop, val ride: Leg, val from: OffsetDateTime, val threshold: OffsetDateTime)

/**
 * The boards the fallbacks of [journeys] (the columns shown) need: one per change (see
 * missChangeKey), those in [asked] left out and those a board of [loaded] covers, at most [left],
 * in the order of the journeys.
 */
fun missBoardRequests(journeys: List<Journey>, asked: Set<String>, left: Int, loaded: MissInputs = MissInputs.EMPTY): List<MissBoardRequest> {
    if (left <= 0) return emptyList()
    val out = LinkedHashMap<String, MissBoardRequest>()
    for (journey in journeys) for (change in missChanges(journey)) {
        if (out.size >= left) return out.values.toList()
        val key = change.key
        if (key in asked || key in out) continue
        // r50: a board of the same stop loaded already holds these runs (see MissInputs.boardFor).
        if (!loaded.isEmpty && loaded.covered(change)) continue
        val stop = change.next.fromPlace ?: continue
        if (stop.id.isEmpty()) continue
        val threshold = change.threshold
        val from = if (change.next.departure.isBefore(threshold)) change.next.departure else threshold
        out[key] = MissBoardRequest(key, stop, change.next, from, threshold)
    }
    return out.values.toList()
}

/**
 * The first [max] runs of [runs] that could take over from [ride] after [threshold] but that
 * neither their terminus nor a known course places on its way (see runServes): their course is
 * asked for (short-turns, ring lines).
 */
fun runsWithoutCourse(runs: List<NextRun>, ride: Leg, threshold: OffsetDateTime, max: Int = 2): List<NextRun> =
    runs.asSequence()
        .filter { r -> !r.leg.cancelled && r.leg.tripId != null && missLineEq(r.leg, ride) && !missSameTrip(r.leg, ride) }
        .filter { r -> r.leg.departure.isAfter(ride.departure) && !r.leg.departure.isBefore(threshold) }
        .sortedBy { it.leg.departure }
        .take(max + 1)
        .takeWhile { !runServes(it, ride) }
        .filter { it.stopsAfter == null }
        .take(max)
        .toList()

/**
 * The rescue offered at a broken change of a followed journey (#98; r44, spec 2.8): the option
 * that boards [run], the next run of the line taken there (the fallback of that change, see
 * missFallbacks), where it still works; else the one rescueChoice picks. Null while the chosen
 * option ([chosen]) still works.
 */
fun fallbackRescueChoice(chosen: Int, times: List<ChangeTime>, options: List<Journey>, run: Leg?): Int? {
    val base = rescueChoice(chosen, times) ?: return null
    if (run == null) return base
    return options.indices.firstOrNull { index ->
        index != chosen && times.getOrNull(index)?.possible == true &&
            options[index].legs.firstOrNull { !it.walking }?.let { missSameTrip(it, run) } == true
    } ?: base
}
