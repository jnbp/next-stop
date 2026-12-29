package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.OffsetDateTime
import kotlin.math.roundToLong

/*
 * rv76, "Plan B" (the owner, canvas of 9.12.): under a change of the followed trip one block takes the
 * place of the two chips "Anschluss" and "Andere Wege". It gathers every way on from here:
 *  - the connecting departures loaded for the change (the next run of the same line among them,
 *    the old "Anschluss"),
 *  - the other ways searched from the change stop (the old "Andere Wege"), journeys with further
 *    changes included,
 *  - where the change broke by the live times, the repair of BrokenChangeRepair.kt (the best way
 *    on that can still be caught),
 *  - and new: getting off the ride on board EARLIER, at one of its next stops not yet passed, and
 *    going on from there ("In X aussteigen · dann …", see [planBExitPoints]).
 * Each becomes the whole journey it would make ([PlanBOption.whole]); the same way found twice is
 * one option, the plan itself is none, and they are sorted by their arrival. Deltas are against
 * the CURRENT expected arrival of the followed journey ("4′ früher" than now), never the old plan.
 * Pure; the searches are made by the Live-Fahrt while the block is on screen (PlanBSearch).
 */

/**
 * Where an option of Plan B comes from (the order is the preference among equal ones). rv96:
 * [LaterExit] stays on the ride beyond the change and changes at a later stop of it.
 */
enum class PlanBSource { Repair, SameLine, Connection, OtherWay, EarlyExit, LaterExit }

/**
 * rv148: the setting "Plan B anzeigen als": [List] (the default; the owner 12.12.: the list reads
 * more easily than the chart), [Chart], or [AsConnections] (the view the connections overview is set to).
 */
enum class PlanBView { List, Chart, AsConnections }

/** How Plan B shows its options unfolded: rv148: the rows of the connections list ([Cards]) or the small chart ([Columns], F). */
enum class PlanBForm { Cards, Columns }

/** The most options the block under a change shows; the sheet shows all. */
const val PLAN_B_INLINE = 6

/** The most next stops of the ride on board searched from for an early exit. */
const val PLAN_B_EXIT_STOPS = 3

/** rv96: the most stops of the ride after the change searched from for staying on and changing later. */
const val PLAN_B_LATER_STOPS = 3

/** The most early-exit searches per [PLAN_B_EXIT_WINDOW_MILLIS]. */
const val PLAN_B_EXIT_CAP = 3

/** The window the early-exit searches are counted in (see [planBExitAsks]). */
const val PLAN_B_EXIT_WINDOW_MILLIS = 120_000L

/**
 * One way on of Plan B: [whole] is the followed journey with it ([rest], as searched from the
 * change stop or from the stop of an early [exit]); [keepLegs] the legs kept before [rest] at a
 * change. [deltaMinutes] is its arrival against the current expected one (negative: sooner).
 * [level] the level of the changes from the ride now on, the one at the change or exit included.
 * rv96: [arrival] is the arrival of [whole] on the plan's basis (as the shortcut suggestions
 * compare, see onPlanBasis): a timetable-only run of a line the plan rides late is taken to be
 * as late; [deltaMinutes] is made from it. [whole] stays the journey as found.
 */
class PlanBOption(
    val key: String,
    val whole: Journey,
    val rest: Journey,
    val keepLegs: Int,
    val exit: ReplanPoint?,
    val source: PlanBSource,
    val deltaMinutes: Long,
    val level: TransferComfort,
    val arrival: OffsetDateTime = whole.arrival,
) {
    /** The stop of an early or (rv96) later exit ("In X aussteigen", "Weiterfahren bis X"), null for a way on from the change. */
    val exitName: String? get() = exit?.kept?.lastOrNull()?.to

    /** rv96: true where the way stays on the ride beyond the change and changes at [exitName] (see [planBLaterPoints]). */
    val staysOn: Boolean get() = exit?.stage?.startsWith(LATER_STAGE) == true
}

// The stage of a later exit (see planBLaterPoints), apart from the "ride" of an early one.
private const val LATER_STAGE = "later"

/** What the folded block says: how many ways and the best delta (see [planBDeltaMinutes]). */
data class PlanBSummary(val count: Int, val bestDeltaMinutes: Long)

/** rv148: the form of the unfolded block for the setting [view] and the view the connections are set to ([connectionsList]). */
fun planBForm(view: PlanBView, connectionsList: Boolean): PlanBForm = when (view) {
    PlanBView.List -> PlanBForm.Cards
    PlanBView.Chart -> PlanBForm.Columns
    PlanBView.AsConnections -> if (connectionsList) PlanBForm.Cards else PlanBForm.Columns
}

/** Minutes from [current] to [option], rounded to the nearest minute (negative: sooner). */
fun planBDeltaMinutes(option: OffsetDateTime, current: OffsetDateTime): Long =
    (Duration.between(current, option).seconds / 60.0).roundToLong()

/** The options the block under a change shows (the sheet shows all of them). */
fun planBInline(options: List<PlanBOption>): List<PlanBOption> = options.take(PLAN_B_INLINE)

/** The folded line's numbers; null without an option. Given the ways shown ([planBShown]), it counts those. */
fun planBSummary(options: List<PlanBOption>): PlanBSummary? =
    if (options.isEmpty()) null else PlanBSummary(options.size, options.minOf { it.deltaMinutes })

/*
 * rv95 (the owner: "zu viele Relaxed, die nur später und später sind"): the block shows the ways that
 * matter. Every way that arrives sooner or at the same time; then later ones only while they add
 * something (another route, or a more relaxed change than any shown and than the plan), at most
 * [PLAN_B_LATER_MAX] of them and none more than [PLAN_B_LATER_MINUTES] later, unless nothing
 * else is there (then the soonest later one). The rest stays in "Alle in der Verbindungsübersicht".
 * The folded row counts what the block shows.
 */

/** The most later ways the block shows. */
const val PLAN_B_LATER_MAX = 2

/** How much later than the plan a shown way may arrive, unless nothing better is there. */
const val PLAN_B_LATER_MINUTES = 30L

/** The route of a way from the change or exit on: its lines in order (walks left out). */
fun planBRoute(journey: Journey): String = journey.rides.joinToString(">") { it.line ?: it.product }

/** The route of the plan from the change keeping [keepLegs] legs on (see [planBRoute]). */
fun planBPlanRoute(followed: Journey, keepLegs: Int): String = planBRoute(Journey(followed.legs.drop(keepLegs)))

/** The level of the plan's changes from the ride into the change keeping [keepLegs] legs on, as [PlanBOption.level] is made. */
fun planBPlanLevel(followed: Journey, keepLegs: Int): TransferComfort {
    val lastKept = followed.legs.take(keepLegs).indexOfLast { !it.walking }
    return journeyComfort(Journey(followed.legs.drop(lastKept.coerceAtLeast(0))))
}

/**
 * The ways the block under a change shows of [options] (sorted by arrival, see [planBOptions]):
 * see above. [planRoute] and [planLevel]: the plan's own (a later way on the plan's route with
 * no easier change adds nothing); null where not known. At most [PLAN_B_INLINE]. Staying on
 * beyond the change ([PlanBOption.staysOn]) for a way more than [PLAN_B_LATER_MINUTES] later (the
 * long-distance train to the next city and back) is only shown where the plan itself no longer
 * works ([planBroken]), never because nothing else was found yet.
 */
fun planBShown(
    options: List<PlanBOption>,
    planRoute: String? = null,
    planLevel: TransferComfort? = null,
    planBroken: Boolean = false,
): List<PlanBOption> {
    val shown = options.filter { it.deltaMinutes <= 0 }.toMutableList()
    val routes = HashSet<String>()
    planRoute?.let { routes += it }
    shown.forEach { routes += planBRoute(it.rest) }
    var easiest = (shown.map { it.level.ordinal } + listOfNotNull(planLevel?.ordinal)).minOrNull() ?: Int.MAX_VALUE
    var later = 0
    for (option in options) {
        if (option.deltaMinutes <= 0) continue
        if (later >= PLAN_B_LATER_MAX) break
        val nothingElse = shown.isEmpty()
        if (option.staysOn && option.deltaMinutes > PLAN_B_LATER_MINUTES && !planBroken) continue
        if (option.deltaMinutes > PLAN_B_LATER_MINUTES && !nothingElse) break
        val route = planBRoute(option.rest)
        if (!nothingElse && route in routes && option.level.ordinal >= easiest) continue
        shown += option
        routes += route
        easiest = minOf(easiest, option.level.ordinal)
        later++
    }
    return shown.sortedWith(compareBy<PlanBOption>({ it.arrival.toInstant() }, { it.whole.rides.size }, { it.source.ordinal })).take(PLAN_B_INLINE)
}

/**
 * The ways of the sheet "Alle in der Verbindungsübersicht" of [options] (sorted by arrival, see
 * [planBOptions]): those the block shows ([inline], see [planBShown]) and every other one from the
 * change stop or an earlier exit, by arrival; after them staying on beyond the change, and that
 * only where it arrives sooner than the plan, the block shows it as well, or the plan no longer
 * works and nothing else is left ([planBroken]). The sheet took all options as they came: on a
 * long-distance train they were mostly the way to the next city and back, hours later, while
 * the block of the same change offered ways some minutes sooner.
 */
fun planBSheetWays(options: List<PlanBOption>, inline: List<PlanBOption>, planBroken: Boolean = false): List<PlanBOption> {
    val block = inline.mapTo(HashSet()) { it.key }
    val (on, here) = options.partition { it.staysOn }
    return here + on.filter { it.deltaMinutes < 0 || it.key in block || (planBroken && here.isEmpty()) }
}

/** True where the change keeping [keepLegs] legs of [followed] no longer works by the live times: the plan's own arrival is out of reach. */
fun planBPlanBroken(followed: Journey, keepLegs: Int): Boolean = brokenChange(followed)?.keepLegs == keepLegs

/** How the folded row fits its words: the count of ways and the gain, or the gain alone where both do not fit. */
enum class PlanBHeadFit { Both, GainOnly }

/** [available] the width the words have; [bothWidth] that of "5 Wege · bis 7′ früher" (any unit, the same for both). */
fun planBHeadFit(available: Float, bothWidth: Float): PlanBHeadFit =
    if (bothWidth <= available) PlanBHeadFit.Both else PlanBHeadFit.GainOnly

/** The folded row's words after "Plan B ·": [count] ("5 Wege") and [gain] ("bis 7′ früher") as [fit] allows. */
fun planBHeadDetail(count: String, gain: String, fit: PlanBHeadFit): String =
    if (fit == PlanBHeadFit.Both) "$count · $gain" else gain

/**
 * rv124 review: how the age at the right of the head of Plan B is written: "vor 10 s", "10 s".
 * rv132: or not at all ([Hidden]): the age is plain quiet text, without the refresh mark that stayed before.
 */
enum class PlanBAgeForm { Full, Short, Hidden }

/** rv124 review: the words of the head of Plan B ([fit]) and the form of the age beside them ([age]). */
data class PlanBHeadLayout(val fit: PlanBHeadFit, val age: PlanBAgeForm)

/**
 * rv124 review: the head of Plan B shares [available] (any unit, the same for all) between its
 * words and the age before the arrow. [bothWidth] the words with the count ("· 5 Wege · bis 7′
 * früher"; null: no count, e.g. "· sucht …"), [wordsWidth] those without it ("· bis 7′ früher");
 * [ageFull], [ageShort] the room each form of the age takes with its gap (null [ageFull]: no age
 * shown). The gain is what matters, so in this order: the count goes, then the age gets shorter
 * ("10 s"), then the age goes (rv132: it has no mark or button that would have to stay; the whole
 * head folds, a long press reloads); only then the gain is cut (by the ellipsis).
 */
fun planBHeadLayout(
    available: Float,
    bothWidth: Float?,
    wordsWidth: Float,
    ageFull: Float?,
    ageShort: Float,
): PlanBHeadLayout {
    val full = ageFull ?: 0f
    if (bothWidth != null && bothWidth + full <= available) return PlanBHeadLayout(PlanBHeadFit.Both, PlanBAgeForm.Full)
    if (ageFull == null) return PlanBHeadLayout(PlanBHeadFit.GainOnly, PlanBAgeForm.Full)
    return when {
        wordsWidth + ageFull <= available -> PlanBHeadLayout(PlanBHeadFit.GainOnly, PlanBAgeForm.Full)
        wordsWidth + ageShort <= available -> PlanBHeadLayout(PlanBHeadFit.GainOnly, PlanBAgeForm.Short)
        else -> PlanBHeadLayout(PlanBHeadFit.GainOnly, PlanBAgeForm.Hidden)
    }
}

/** Tells ways apart by their rides: line, from, departure minute and where it is left; the same way from two searches is one. */
fun planBRidesKey(journey: Journey): String = journey.rides.joinToString(";") { ride ->
    "${ride.line ?: ride.product}|${ride.from}|${Math.floorDiv(ride.departure.toEpochSecond(), 60L)}|${ride.to}"
}

/**
 * The same way by the runs taken: the trip id and the stop left at of every ride; null where a
 * ride has no trip id. Catches the same run loaded at two moments with another live minute.
 */
fun planBTripsKey(journey: Journey): String? {
    val rides = journey.rides
    if (rides.isEmpty() || rides.any { it.tripId.isNullOrEmpty() }) return null
    return rides.joinToString(";") { "${it.tripId}|${it.to}" }
}

/** rv96 review: the runs a way rides, by trip id alone (wherever boarded); null where a ride has none. */
fun planBRunsKey(journey: Journey): String? {
    val rides = journey.rides
    if (rides.isEmpty() || rides.any { it.tripId.isNullOrEmpty() }) return null
    return rides.joinToString(";") { it.tripId!! }
}

/**
 * rv99 (walkthrough of 10.12.: "6 Wege · gleiche Ankunft", every one off the own S-Bahn a stop
 * early, a parallel line to the change stop, then the plan's own S-Bahn there): true where the
 * way [option] (from a change or an exit) ends on the very runs the plan takes after the change,
 * left at the same stops ([planRuns], see [planBTripsKey] and [planBRejoinRuns]), whatever it
 * rides before them. It arrives with the plan's vehicle, so as the plan does: no way of its own
 * unless its changes are easier (the callers check that). False where a ride has no trip id
 * (nothing is known), and where it leaves one of those runs elsewhere (it may arrive sooner).
 */
fun planBRejoinsPlanRuns(option: Journey, planRuns: String?): Boolean {
    if (planRuns == null) return false
    val own = planBTripsKey(option) ?: return false
    return own == planRuns || own.endsWith(";" + planRuns)
}

/**
 * rv99 review: the runs of the plan after the change keeping [keepLegs] legs of [followed] for
 * [planBRejoinsPlanRuns]; null where that change is broken (the plan's own arrival is out of
 * reach there: a way that still catches the plan's train, further on or by a detour, is the
 * repair, not the plan) or a ride has no trip id.
 */
fun planBRejoinRuns(followed: Journey, keepLegs: Int): String? {
    if (brokenChange(followed)?.keepLegs == keepLegs) return null
    return planBTripsKey(Journey(followed.legs.drop(keepLegs)))
}

/**
 * The stops of the ride on board before the change keeping [keepLegs] legs of [journey] where
 * the traveller could get off earlier at [now]: those not yet passed (half a minute ahead at
 * least, as replanPoint), never the change itself, the next [max] of them. Where the ride names
 * no stops between its ends, those of the run of its vehicle ([course], as the Live-Fahrt has
 * it) up to the change. Empty while not on board of that ride, unless [anyTime] (rv96: the
 * detail before the trip, where getting off earlier is planned ahead).
 */
fun planBExitPoints(
    journey: Journey,
    keepLegs: Int,
    now: OffsetDateTime,
    max: Int = PLAN_B_EXIT_STOPS,
    course: TripCourse? = null,
    anyTime: Boolean = false,
): List<ReplanPoint> {
    val legs = journey.legs
    val index = legs.take(keepLegs).indexOfLast { !it.walking }
    if (index < 0 || max <= 0) return emptyList()
    val leg = legs[index]
    // rv96: before the trip ([anyTime], the detail) every stop of the ride ahead counts, not only on board.
    if (!anyTime && (now.isBefore(leg.departure) || !now.isBefore(leg.arrival))) return emptyList()
    if (!now.isBefore(leg.arrival)) return emptyList()
    val own = leg.stopovers.size >= 3
    val stops = if (own || course == null) {
        leg.stopovers
    } else {
        // The run from the boarding stop on, as far as the stop the ride ends at.
        val run = vehicleStops(leg, course)
        val end = (1 until run.size).firstOrNull { sameStation(run[it].place, run[it].name, leg.toPlace, leg.to) } ?: return emptyList()
        run.take(end + 1)
    }
    val limit = now.plusSeconds(GET_OFF_MARGIN_SECONDS)
    return (1 until stops.size - 1)
        .filter { position ->
            val stop = stops[position]
            stop.place != null && stop.place.id.isNotEmpty() && (stop.arrival ?: stop.departure)?.isAfter(limit) == true
        }
        .take(max)
        .map { position ->
            val stop = stops[position]
            ReplanPoint(
                place = stop.place!!.copy(distanceMeters = null),
                time = stop.arrival ?: stop.departure!!,
                kept = legs.take(index) + if (own) cutLeg(leg, position) else rideUntil(leg, stops, position, course),
                cut = true,
                stage = "ride$index@$position",
            )
        }
}

/**
 * rv96: the stops of the ride into the change keeping [keepLegs] legs of [journey] AFTER the
 * change, where the traveller could stay on and change later: the next [max] stops of the run of
 * its vehicle ([course]) beyond the change, not passed at [now] (half a minute ahead at least),
 * each with the ride kept on to it (see rideUntil). Empty without a run that goes on beyond the
 * change. Whether the vehicle connects to anything there is for the search to tell: a stop where
 * it finds no way but the own vehicle adds no option (see [planBOptions]).
 */
fun planBLaterPoints(journey: Journey, keepLegs: Int, course: TripCourse?, now: OffsetDateTime, max: Int = PLAN_B_LATER_STOPS): List<ReplanPoint> {
    if (course == null || max <= 0) return emptyList()
    val legs = journey.legs
    val index = legs.take(keepLegs).indexOfLast { !it.walking }
    if (index < 0 || keepLegs >= legs.size) return emptyList()
    val leg = legs[index]
    val stops = vehicleStops(leg, course)
    val change = (1 until stops.size).firstOrNull { sameStation(stops[it].place, stops[it].name, leg.toPlace, leg.to) } ?: return emptyList()
    val limit = now.plusSeconds(GET_OFF_MARGIN_SECONDS)
    return (change + 1 until stops.size)
        .filter { position ->
            val stop = stops[position]
            stop.place != null && stop.place.id.isNotEmpty() && (stop.arrival ?: stop.departure)?.isAfter(limit) == true
        }
        .take(max)
        .map { position ->
            val stop = stops[position]
            ReplanPoint(
                place = stop.place!!.copy(distanceMeters = null),
                time = stop.arrival ?: stop.departure!!,
                kept = legs.take(index) + rideUntil(leg, stops, position, course),
                cut = true,
                stage = "$LATER_STAGE$index@$position",
            )
        }
}

/** The key an early-exit search is kept by: the ride, the stop and the live minute there, so a grown delay asks again (as repairKey). */
fun planBExitKey(point: ReplanPoint): String =
    "exit|${point.kept.lastOrNull()?.tripId ?: point.kept.lastOrNull()?.line}|${point.place.id}|${Math.floorDiv(point.time.toEpochSecond(), 60L)}"

/** The ride and the stop of an early exit without the live minute: what a folded block asks once (see [planBExitAsks]). */
fun planBExitStopKey(point: ReplanPoint): String =
    "exit|${point.kept.lastOrNull()?.tripId ?: point.kept.lastOrNull()?.line}|${point.place.id}"

/**
 * The early-exit searches to make now: those of [points] not [asked] yet, at most as many as
 * [PLAN_B_EXIT_CAP] less those sent within the last [PLAN_B_EXIT_WINDOW_MILLIS] ([sentAt], ms).
 * While the block is folded ([fresh] false) a stop already asked at another live minute
 * ([askedStops], by [planBExitStopKey]) is not asked again: the folded row lives on what it has.
 */
fun planBExitAsks(
    points: List<ReplanPoint>,
    asked: Set<String>,
    sentAt: List<Long>,
    nowMillis: Long,
    fresh: Boolean = true,
    askedStops: Set<String> = emptySet(),
): List<ReplanPoint> {
    val recent = sentAt.count { nowMillis - it < PLAN_B_EXIT_WINDOW_MILLIS }
    val budget = (PLAN_B_EXIT_CAP - recent).coerceAtLeast(0)
    return points
        .filter { planBExitKey(it) !in asked && (fresh || planBExitStopKey(it) !in askedStops) }
        .take(budget)
}

/**
 * Every way on of Plan B at the change keeping [keepLegs] legs of [followed] (see the top of the
 * file): [connections] (the departures loaded for the change), [ways] (the other ways from the
 * change stop) and [exits] (each early-exit point with what its search found). Only ways that
 * can be made by the live times; one option per way; not the plan itself; sorted by arrival.
 */
fun planBOptions(
    followed: Journey,
    keepLegs: Int,
    connections: List<Journey>,
    ways: List<Journey>,
    exits: List<Pair<ReplanPoint, List<Journey>>>,
    laters: List<Pair<ReplanPoint, List<Journey>>> = emptyList(),
): List<PlanBOption> {
    if (keepLegs <= 0 || keepLegs >= followed.legs.size) return emptyList()
    val current = followed.arrival
    val planKey = planBRidesKey(followed)
    val planTrips = planBTripsKey(followed)
    // The key a way was first kept by, under the runs it takes (see planBTripsKey).
    val byTrips = HashMap<String, String>()
    val next = followed.legs.drop(keepLegs).firstOrNull { !it.walking }
    val lastKept = followed.legs.take(keepLegs).indexOfLast { !it.walking }
    val repair = if (brokenChange(followed)?.keepLegs == keepLegs) repairedJourney(followed, keepLegs, connections + ways) else null
    val repairKey = repair?.let { planBRidesKey(it) }
    val repairTrips = repair?.let { planBTripsKey(it) }
    val found = LinkedHashMap<String, PlanBOption>()
    val planRuns = planBRejoinRuns(followed, keepLegs)
    val planLevel = planBPlanLevel(followed, keepLegs)
    fun add(whole: Journey, rest: Journey, exit: ReplanPoint?, source: PlanBSource, joinedFrom: Int, raw: List<Leg>) {
        // rv81: meaningfully different, as every suggestion (see SuggestionRule.kt): no re-split of
        // one line. On the legs as found ([raw]: from the ride arrived on), before any joining.
        if (addsSameLineSplit(followed.legs.drop(joinedFrom.coerceAtLeast(0)), raw)) return
        val trips = planBTripsKey(whole)
        // The plan itself, also where its live minute moved since these ways were loaded.
        if (trips != null && trips == planTrips) return
        val key = trips?.let { byTrips[it] } ?: planBRidesKey(whole)
        if (key == planKey) return
        if (trips != null) byTrips.putIfAbsent(trips, key)
        val joined = Journey(whole.legs.drop(joinedFrom.coerceAtLeast(0)))
        val shown = if (key == repairKey || (trips != null && trips == repairTrips)) PlanBSource.Repair else source
        // rv96: compared on one basis, as every suggestion (see SuggestionRule.kt, onPlanBasis).
        val arrival = onPlanBasis(followed.legs.drop(joinedFrom.coerceAtLeast(0)), whole).arrival
        val option = PlanBOption(key, whole, rest, if (exit == null) keepLegs else exit.kept.size, exit, shown, planBDeltaMinutes(arrival, current), journeyComfort(joined), arrival)
        // The very same vehicles under other names of another feed (one RJ came twice, 18:11 and
        // 18:21, each with its own live times): one way, as in the chart (see sameRidesAcrossSources).
        val before = found[key] ?: found.values.firstOrNull { sameRidesAcrossSources(it.whole, whole) }
        if (before == null) {
            if (!sameRidesAcrossSources(followed, whole)) found[key] = option
        } else if (option.source.ordinal < before.source.ordinal || (before.key != key && option.source == before.source && liveRides(whole) > liveRides(before.whole))) {
            found.remove(before.key)
            found[key] = option
        }
    }
    for ((list, source) in listOf(connections to PlanBSource.Connection, ways to PlanBSource.OtherWay)) {
        for (option in list) {
            val first = option.rides.firstOrNull() ?: continue
            if (option.cancelled) continue
            // Staying in the vehicle the traveller arrives with is the plan, not another way.
            if (first.tripId != null && first.tripId == followed.legs.getOrNull(lastKept)?.tripId) continue
            val whole = spliceJourney(followed, keepLegs, option)
            val joined = Journey(whole.legs.drop(lastKept.coerceAtLeast(0)))
            if (!journeyReachable(joined)) continue
            // rv99: onto the plan's own runs again by a detour: the plan's arrival, nothing easier.
            if (planBRejoinsPlanRuns(option, planRuns) && journeyComfort(joined).ordinal >= planLevel.ordinal) continue
            val sameLine = next != null && first.line != null && first.line == next.line && first.tripId != next.tripId
            add(whole, option, null, if (sameLine) PlanBSource.SameLine else source, lastKept, followed.legs.subList(lastKept.coerceAtLeast(0), keepLegs) + option.legs)
        }
    }
    // rv96: getting off earlier, and staying on beyond the change to change at a later stop.
    // rv96 review: such a way onto the very runs of the plan after the change (lines that share
    // their tracks) arrives as the plan does: it adds something only with an easier change.
    // rv99: also where it rides another vehicle first and gets on the plan's runs again (see planBRejoinsPlanRuns).
    for ((points, source) in listOf(exits to PlanBSource.EarlyExit, laters to PlanBSource.LaterExit)) {
        for ((point, list) in points) {
            val onBoard = point.kept.lastOrNull()?.tripId
            for (option in list) {
                val first = option.rides.firstOrNull() ?: continue
                if (option.cancelled) continue
                // Staying in the own vehicle is the plan (or the later exit itself), not another way.
                if (onBoard != null && first.tripId == onBoard) continue
                if (option.departure.isBefore(point.time.minusSeconds(GET_OFF_MARGIN_SECONDS))) continue
                if (!reachableAt(point, option, TransferComfort.VeryRisky)) continue
                val whole = spliceAt(followed, point, option)
                if (planBRejoinsPlanRuns(option, planRuns) &&
                    journeyComfort(Journey(whole.legs.drop((point.kept.size - 1).coerceAtLeast(0)))).ordinal >= planLevel.ordinal
                ) {
                    continue
                }
                add(whole, option, point, source, point.kept.size - 1, suggestedLegsAt(point, option))
            }
        }
    }
    return found.values.sortedWith(compareBy<PlanBOption>({ it.arrival.toInstant() }, { it.whole.rides.size }, { it.source.ordinal }))
}

private fun liveRides(journey: Journey): Int = journey.rides.count { it.realtime }

/** The followed journey [latest] (as the trip holds it now) switched over to [option]. */
fun planBTaken(latest: Journey, option: PlanBOption): Journey {
    val exit = option.exit
    val taken = if (exit != null) spliceAt(latest, exit, option.rest) else spliceJourney(latest, option.keepLegs, option.rest)
    return taken.copy(userSwap = true)
}

/** The time axis of the bars: from [now] to the latest arrival of [journeys]. */
fun planBAxis(now: OffsetDateTime, journeys: List<Journey>): Pair<OffsetDateTime, OffsetDateTime> {
    val end = journeys.maxOfOrNull { it.arrival } ?: now
    return now to if (end.isAfter(now)) end else now.plusMinutes(1)
}

/** One part of a bar: a ride or a walk of the leg [leg], from [from] to [to] as shares of the axis. */
data class PlanBSegment(val from: Float, val to: Float, val walking: Boolean, val leg: Int)

/** The parts of [journey] still ahead on the axis [start] … [end] (legs over left out, the one under way from [start]). */
fun planBSegments(journey: Journey, start: OffsetDateTime, end: OffsetDateTime): List<PlanBSegment> {
    val span = Duration.between(start, end).seconds.toFloat().coerceAtLeast(1f)
    fun share(time: OffsetDateTime) = (Duration.between(start, time).seconds / span).coerceIn(0f, 1f)
    return journey.legs.mapIndexedNotNull { index, leg ->
        if (!leg.arrival.isAfter(start)) return@mapIndexedNotNull null
        val from = share(if (leg.departure.isBefore(start)) start else leg.departure)
        PlanBSegment(from, share(leg.arrival), leg.walking, index)
    }
}

/**
 * [journey] from [now] on, for the small chart and the sheet: legs over left out, the one under
 * way starting at [now] (its planned start with it, so it shows no delay there).
 */
fun planBShownJourney(journey: Journey, now: OffsetDateTime): Journey {
    val ahead = journey.legs.filter { it.arrival.isAfter(now) }
    if (ahead.isEmpty()) return journey
    val first = ahead.first()
    val legs = if (first.departure.isBefore(now)) listOf(first.copy(departure = now, plannedDeparture = now)) + ahead.drop(1) else ahead
    return Journey(legs, foundLevel = journey.foundLevel)
}

/*
 * rv90: Plan B in the journey detail before the trip (the connection overview's journey and the
 * detail opened from search results), in place of the chips "Anschluss" and "Andere Wege". The
 * same block as in the Live-Fahrt, folded by default; what differs is said by the functions below.
 */

/** Which word the best delta of the folded row takes: "früher", "später" or "gleich" am Ziel. */
enum class PlanBGoal { Earlier, Later, Same }

/** The word for [delta] minutes against the current arrival (see [planBDeltaMinutes]). */
fun planBGoal(delta: Long): PlanBGoal = when {
    delta < 0 -> PlanBGoal.Earlier
    delta > 0 -> PlanBGoal.Later
    else -> PlanBGoal.Same
}

/** What the folded row says after "Plan B": the ways and the best delta, "sucht …", "keine" or nothing yet. */
sealed interface PlanBHeadWords {
    data class Ways(val summary: PlanBSummary) : PlanBHeadWords
    data object Searching : PlanBHeadWords
    data object None : PlanBHeadWords
    data object Blank : PlanBHeadWords
    /** rv103: ways found, but some are searched only once the block is unfolded: "…", no count yet. */
    data object Partial : PlanBHeadWords
}

/**
 * The folded row's words for [options]: the ways found first (also while more are searched),
 * else "sucht …" while a search runs, "keine" once the other ways were searched and gave none,
 * else nothing (not searched yet: the detail before the trip searches only when unfolded).
 */
fun planBHeadWords(options: List<PlanBOption>, searching: Boolean, search: WaysSearch, partial: Boolean = false): PlanBHeadWords {
    val summary = planBSummary(options)
    return when {
        // rv103: folded "1 Weg", unfolded "2 Wege" (walkthrough of 10.12.): no count the open block would contradict.
        summary != null && partial -> PlanBHeadWords.Partial
        summary != null -> PlanBHeadWords.Ways(summary)
        searching -> PlanBHeadWords.Searching
        search == WaysSearch.Done -> PlanBHeadWords.None
        else -> PlanBHeadWords.Blank
    }
}

/**
 * rv103: whether the folded row of Plan B knows only part of the ways the unfolded block shows,
 * so it gives no count yet: folded ([expanded] false) and never unfolded ([opened]) where the
 * unfold searches more, namely the other ways from the change stop in the detail before the trip
 * ([lazy]) or wherever they were not searched yet ([search]), and staying on beyond the change
 * while the run of the vehicle is not known ([laterKnown] false; it is loaded on the unfold).
 * Once unfolded the results stay, and the folded row counts what the open block showed.
 */
fun planBHeadPartial(expanded: Boolean, opened: Boolean, lazy: Boolean, search: WaysSearch, laterKnown: Boolean): Boolean =
    !expanded && !opened && (lazy || search == WaysSearch.None || !laterKnown)

/**
 * Whether Plan B under a change searches the other ways from the change stop now: never while
 * the block is off screen or a search is done or under way. In the Live-Fahrt once the block of
 * the change ahead ([active]) is on screen, or any block unfolded. In the detail before the trip
 * ([lazy]) only once its row is unfolded: folded, it lives on the connecting departures the page
 * loads for the picked journey anyway (one request per change), so opening a detail costs no
 * search per change.
 */
fun planBSearchWaysNow(onScreen: Boolean, active: Boolean, expanded: Boolean, search: WaysSearch, lazy: Boolean): Boolean =
    onScreen && search == WaysSearch.None && (expanded || (active && !lazy))

/**
 * Where the bars of variant E start in the detail before the trip: at the departure of the ride
 * that arrives at the change keeping [keepLegs] legs (what comes before it is the same for every
 * way), or at [now] once that has passed. The Live-Fahrt starts them at now.
 */
fun planBAxisStart(journey: Journey, keepLegs: Int, now: OffsetDateTime): OffsetDateTime {
    val arriving = journey.legs.take(keepLegs).lastOrNull { !it.walking }
    val from = arriving?.departure ?: journey.departure
    return if (from.isAfter(now)) from else now
}

/**
 * "Übernehmen" in the detail before the trip: the change (legs kept) and the rest from it that
 * replace the journey on the page (as a connection picked there does, see adaptJourney). rv96: an
 * early or later exit replaces it as the whole way ([ALT_CHANGE_SWITCH]: the ride is cut or
 * ridden on, which no rest from a change can say).
 */
fun planBDetailTake(option: PlanBOption): Pair<Int, Journey>? =
    if (option.exit != null) ALT_CHANGE_SWITCH to option.whole else option.keepLegs to option.rest

/*
 * rv96: "Übernehmen" in Plan B before the trip did nothing when the overview list no longer held
 * the journey under its id (adaptJourney returned silently): the list is loaded again with fresh
 * live times, which give the same journey another id. Now the list's own copy of it is found by
 * its runs ([adaptBase]), and where none is there the chosen way is added ([withAdapted]).
 */

/**
 * What stays of a journey when its live times move: per ride the trip id, else the line and the
 * planned minute; and where it is boarded and left (rv96 review: the same runs changed at another
 * stop, as the variants of switchToAltChange, are another journey).
 */
private fun adaptKey(journey: Journey): String = journey.rides.joinToString(";") { ride ->
    val run = ride.tripId?.takeIf { it.isNotEmpty() }
        ?: "${ride.line ?: ride.product}|${Math.floorDiv((ride.plannedDeparture ?: ride.departure).toEpochSecond(), 60L)}"
    "$run|${stationNameKey(ride.fromPlace?.name ?: ride.from)}>${stationNameKey(ride.toPlace?.name ?: ride.to)}"
}

/** The journey of [list] that [journey] is: the same id, else the same runs (see [adaptKey]) with as many legs; null for none. */
fun adaptBase(list: List<Journey>, journey: Journey): Journey? {
    list.firstOrNull { it.id == journey.id }?.let { return it }
    val key = adaptKey(journey)
    return list.firstOrNull { it.legs.size == journey.legs.size && adaptKey(it) == key }
}

/** [list] with [changed] in place of the journey [replacedId] (none: [changed] added), sorted by [order]. */
fun withAdapted(list: List<Journey>, replacedId: String?, changed: Journey, order: Comparator<Journey>): List<Journey> {
    val replaced = replacedId != null && list.any { it.id == replacedId }
    val out = if (replaced) list.map { if (it.id == replacedId) changed else it } else list + changed
    return out.sortedWith(order)
}

/*
 * rv99 (walkthrough of 10.12.: the chart set back to Normal, Plan B's level bar on Sprint): Plan B
 * follows the level of transfer times chosen for the connections, as the chart does; its own bar
 * (the small chart, the sheet) only widens or narrows it for the block.
 */

/** The level Plan B starts at: the one chosen for the connections ([chosen]); Normal without the setting "Umstiegszeiten wählen" ([transferChoice]), as the chart. */
fun planBStartLevel(transferChoice: Boolean, chosen: TransferComfort?): TransferComfort =
    if (transferChoice) chosen ?: TransferComfort.Normal else TransferComfort.Normal

/**
 * The options of [options] at [level] (their changes at most as tight), and the level they are
 * of: where none is at [level] but some are tighter, those of the next tighter level that has
 * any, as the chart's level standing in (a broken change must not end in "keine" only because its
 * repair is tight). Folded row and unfolded content both take this list.
 */
fun planBAtLevel(options: List<PlanBOption>, level: TransferComfort): Pair<TransferComfort, List<PlanBOption>> {
    val at = options.filter { it.level.ordinal <= level.ordinal }
    if (at.isNotEmpty() || options.isEmpty()) return level to at
    for (tighter in TransferComfort.entries.filter { it.ordinal > level.ordinal }) {
        val some = options.filter { it.level.ordinal <= tighter.ordinal }
        if (some.isNotEmpty()) return tighter to some
    }
    return level to at
}

/**
 * rv99 review: what the block shows at its level. Until the user picks one on its bar
 * ([picked] null) the level chosen for the connections ([chosen]) with the tighter stand-in of
 * [planBAtLevel]; [standIn] then says so, and the block names both levels (no tighter way under
 * the user's level word without a word). A level the user picks is taken as it is, also where
 * it has no way (the block says "keine"): the bar never jumps back.
 */
class PlanBLevelView(val level: TransferComfort, val options: List<PlanBOption>, val standIn: Boolean)

fun planBLevelView(options: List<PlanBOption>, chosen: TransferComfort, picked: TransferComfort?): PlanBLevelView {
    if (picked != null) return PlanBLevelView(picked, options.filter { it.level.ordinal <= picked.ordinal }, false)
    val (level, at) = planBAtLevel(options, chosen)
    return PlanBLevelView(level, at, level != chosen)
}
