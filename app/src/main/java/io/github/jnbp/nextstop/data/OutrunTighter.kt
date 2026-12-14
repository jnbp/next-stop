package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime

/*
 * A journey is only worth showing when no other one shown is at least as good: leaves no
 * earlier, gets there no later and is not tighter. At first only for "Knapp" and "Sprint" (r41: a
 * knapp change beside a journey of the same departure that got there ten minutes earlier at no
 * tighter level); since r43 for every level, the one final filter of journeySelection (and of
 * the results sent to the watch, see watchJourneys).
 *
 * r43: a "Sprint" journey of 15:23 stayed beside a "Knapp" one of the same bus that got there
 * five minutes earlier. The walks to that bus were timed to the second (by each search, from
 * where the phone was then): one began some seconds before the other, which then counted as
 * leaving earlier although the chart shows the same minute. Departures now count the same
 * within OUTRUN_LEAVE_SLACK_SECONDS.
 *
 * What is compared: the departure is the time the traveller must leave (the start of the first
 * walk), the arrival the live one at the end (the last walk included). The rule of r43, case by
 * case:
 * - Only a journey that can be done hides another (see journeyReachable: no cancelled ride, which
 *   also stands for a stop of boarding or alighting that is cancelled, and no change missed by
 *   the live times), and only one that has not left yet where the time is known.
 * - It must be at a level no tighter, leave no earlier and arrive no later; a journey with a bike
 *   ridden on its own is only compared with such journeys.
 * - An uncertain arrival (an estimate of the app for a change, or only timetable times beside a
 *   live journey) counts OUTRUN_UNCERTAIN_SECONDS later for the one that would hide: the
 *   conservative choice of the two, a timetable journey never hides a live one by a minute's
 *   jitter, nor by the same arrival.
 * - A journey with fewer changes stays beside a faster one while its door-to-door time is at
 *   most SIMPLER_SLACK_SHARE of the faster one's longer per change saved, at least
 *   SIMPLER_SLACK_MIN_MINUTES per change (one long bus instead of five changes, a long ICE ride).
 *   Direct journeys always stay.
 * - Of two with the same times (within the slack) and the same level, both stay on different
 *   lines (two choices); on the same lines the one that gets there first stays, of the same
 *   arrival the one that leaves later, of the same times the first (r43 review: "the first"
 *   alone went round in a circle with the slack, see below).
 * - Hysteresis against realtime jitter: a journey shown so far goes only where the other one
 *   arrives at least OUTRUN_HYSTERESIS_SECONDS earlier (or in the same minute); one hidden so far
 *   ([hiddenBefore] of withoutOutrunTighter) comes back only once it arrives that much earlier
 *   than the other one. The memory names the journey that hid it (see outrunMemoryKey): another
 *   one, or the same at another level, gets no band (r43 review: a journey hidden by a sprint
 *   one stayed hidden at "Normal" behind one that gets there later).
 *
 * - Only a journey that stays shown hides another (r43 review, see outrunMemory).
 *
 * r43 review: the slack of 59 seconds does not add up. Three walks to one bus from 14:00:00,
 * 14:00:50 and 14:01:40, all there at the same time: the last one hid the first (leaves later),
 * the first the second and the second the last (each the first of two in the same minutes), and
 * the bus was gone from the chart. Without the band of the hysteresis a journey now only hides
 * one that comes later in one order (more relaxed, then there earlier, then leaving later, then
 * first in the list); the journeys are decided in that order, each by those kept before it, so
 * the first always stays and the order of the list does not matter.
 */

/** Departures (and arrivals) closer than this count as the same (seconds; less than the minute the chart shows). */
const val OUTRUN_LEAVE_SLACK_SECONDS = 59L

/** How much later an uncertain arrival counts for the journey that would hide another (seconds). */
const val OUTRUN_UNCERTAIN_SECONDS = 60L

/** The band of the hysteresis (seconds): see the comment above. */
const val OUTRUN_HYSTERESIS_SECONDS = 60L

/** A journey with fewer changes stays while it takes at most this much longer per change saved (minutes)… */
const val SIMPLER_SLACK_MIN_MINUTES = 5L

/** …or this share of the door-to-door time of the faster journey per change saved, where that is more. */
const val SIMPLER_SLACK_SHARE = 0.15

/** simplerHides: at most this much later per change saved, whatever the share (minutes). */
const val SIMPLER_SLACK_MAX_MINUTES = 10L

/** simplerHides: the simpler journey may walk at most this much more (minutes). */
const val SIMPLER_WALK_MORE_MINUTES = 12L

/**
 * True when [journey] can be done as shown: not cancelled (no cancelled ride; the sources mark
 * a ride cancelled where its stop of boarding or alighting is), with legs, and every change
 * still possible by the live times (the next ride does not leave before the traveller can be
 * there, see ChangeTime.possible: "zu spät" in the detail).
 */
fun journeyReachable(journey: Journey): Boolean =
    !journey.cancelled && journey.legs.isNotEmpty() &&
        journeyChangesOf(journey).none { changeGapMinutes(it.arriving, it.next) < it.walkMinutes.coerceAtLeast(0) }

/** What the rule compares of one journey, worked out once per journey. */
internal class OutrunFacts(val journey: Journey, val level: Int, reachable: Boolean, now: OffsetDateTime?) {
    val leaves: Long = journey.departure.toEpochSecond()
    val arrives: Long = journey.arrival.toEpochSecond()
    val duration: Long = arrives - leaves
    private val changes = journeyChangesOf(journey)
    val changeCount = changes.size
    val bike = journey.legs.any { it.cycling }
    val live = journeyArrivalLive(journey)
    val estimated = changes.any { it.uncertain }
    /** True when the journey has left already (by [now], where that is known). */
    val left = now != null && journey.departure.isBefore(now)
    /** True when the journey can be done as shown (see journeyReachable). */
    val canBeDone = reachable
    // A journey that has left already is no rival any more: it cannot be taken.
    val rival = reachable && !left

    /**
     * Whether this journey may hide [other]: it can be done, and has not left yet. r49: one that
     * has left still hides a journey that left with it or before it (no earlier than
     * OUTRUN_LEAVE_SLACK_SECONDS before [other] leaves): what it hid while both could be taken
     * stays hidden once both are gone (review: the column with three changes came back beside the
     * one with one change of the same train the minute both had left).
     */
    fun rivalOf(other: OutrunFacts): Boolean = canBeDone && (!left || leaves >= other.leaves - OUTRUN_LEAVE_SLACK_SECONDS)
    /** Seconds on foot (walks before, between and after the rides), worked out when asked. */
    val walkSeconds: Long by lazy(LazyThreadSafetyMode.NONE) {
        journey.legs.filter { it.walking }.sumOf { java.time.Duration.between(it.departure, it.arrival).seconds }
    }
}

/**
 * r47: a journey with fewer changes that leaves a little earlier and gets there no later makes
 * one with more changes pointless: leaving SIMPLER_SLACK_MIN_MINUTES (or SIMPLER_SLACK_SHARE of
 * its time) later per extra change is not worth the changes. The mirror of the allowance of
 * [outrunHides] (there the simpler one stays beside a faster one). [o] must be at a level no
 * tighter, of the same bike flag and a rival (can be done, not left), and get there in the same
 * minute or earlier (the pass, see selectionPass, decides it before [j]: arrival minute, level,
 * then fewer changes first). Leaving no earlier is the outrun rule's case. Walking up to
 * SIMPLER_WALK_MORE_MINUTES more is not weighed (the owner, r47: 11 minutes on foot to one train beat
 * a bus and a change to the same train two minutes later); beyond that it is no simpler journey
 * (review: a walk-only way of 30 minutes hid a bus and a train). The share is capped at
 * SIMPLER_SLACK_MAX_MINUTES per change saved (review: a long-distance journey half an hour later).
 */
internal fun simplerHides(o: OutrunFacts, j: OutrunFacts): Boolean {
    if (o === j || !o.rival) return false
    if (o.level > j.level || o.bike != j.bike || o.changeCount >= j.changeCount) return false
    if (Math.floorDiv(o.arrives, 60L) > Math.floorDiv(j.arrives, 60L)) return false
    val later = j.leaves - o.leaves
    if (later <= OUTRUN_LEAVE_SLACK_SECONDS) return false
    // Review: the share is capped (a long-distance journey leaving half an hour later is a choice
    // of its own), and a much longer walk is no simpler journey (a walk-only way, 25' on foot).
    if (o.walkSeconds > j.walkSeconds + SIMPLER_WALK_MORE_MINUTES * 60L) return false
    val perChange = maxOf(SIMPLER_SLACK_MIN_MINUTES * 60.0, minOf(SIMPLER_SLACK_SHARE * j.duration, SIMPLER_SLACK_MAX_MINUTES * 60.0))
    return later <= (j.changeCount - o.changeCount) * perChange
}

/**
 * True when [o] hides [j] (see the comment above); [otherFirst] when [o] comes first in the
 * list, [hidden] when [j] was hidden so far by [o] (the band of the hysteresis).
 */
internal fun outrunHides(o: OutrunFacts, j: OutrunFacts, otherFirst: Boolean, hidden: Boolean): Boolean {
    if (o === j || !o.rivalOf(j)) return false
    if (o.level > j.level || o.bike != j.bike) return false
    if (o.leaves < j.leaves - OUTRUN_LEAVE_SLACK_SECONDS) return false
    // Fewer changes are worth some minutes (r43): per change saved a share of the faster time.
    if (j.changeCount < o.changeCount) {
        val perChange = maxOf(SIMPLER_SLACK_MIN_MINUTES * 60.0, SIMPLER_SLACK_SHARE * o.duration)
        if (j.duration - o.duration <= (o.changeCount - j.changeCount) * perChange) return false
    }
    // r49: only timetable times beside a live journey are no doubt where [o] is more relaxed
    // (review: a Sprint journey stayed beside a Knapp one of the same arrival that leaves two
    // minutes later, its last ride without live times); an estimate of the app stays one.
    val margin = if (o.estimated || (!o.live && j.live && o.level >= j.level)) OUTRUN_UNCERTAIN_SECONDS else 0L
    // Seconds [o] gets there before [j].
    val gain = j.arrives - o.arrives
    val sameArrival = kotlin.math.abs(gain) <= OUTRUN_LEAVE_SLACK_SECONDS
    val sameTimes = sameArrival && o.leaves <= j.leaves + OUTRUN_LEAVE_SLACK_SECONDS
    if (sameTimes) {
        // In the same minutes: the more relaxed one stays; of two at one level on the same lines
        // the one there first, then the one leaving later, then the first (one order, no circle).
        // r47: of the same times, the one with fewer changes (not much more walking): other lines
        // are no choice of their own when they only add a change. r49: also where its times are
        // the timetable's and the other's live (the changes saved are worth more than the minute
        // in doubt, see SIMPLER_SLACK_MIN_MINUTES; review: [S7A>S7>RE1] beside [S7A>S7] of the
        // same minutes), and with as much more walking as simplerHides allows (review: three
        // changes beside two of the same times and nine minutes more on foot; it was the two
        // minutes of withoutClearlyWorse).
        if (!o.estimated && o.changeCount < j.changeCount && o.walkSeconds <= j.walkSeconds + SIMPLER_WALK_MORE_MINUTES * 60L) return true
        if (margin > 0) return false
        if (o.level < j.level) return true
        if (!sameRideLines(o.journey, j.journey)) return false
        return when {
            o.arrives != j.arrives -> o.arrives < j.arrives
            o.leaves != j.leaves -> o.leaves > j.leaves
            else -> otherFirst
        }
    }
    return if (hidden) {
        gain > margin - OUTRUN_HYSTERESIS_SECONDS
    } else {
        // At least the band earlier, or in the same minute (not later).
        gain >= margin + OUTRUN_HYSTERESIS_SECONDS || (sameArrival && gain >= 0 && margin == 0L)
    }
}

/** True when [a] and [b] ride the same lines in the same order (walks left aside). */
internal fun sameRideLines(a: Journey, b: Journey): Boolean {
    val ridesA = a.rides
    val ridesB = b.rides
    if (ridesA.size != ridesB.size) return false
    return ridesA.indices.all { ridesA[it].line == ridesB[it].line }
}

/** The entry of the memory of the hysteresis for a journey [hidden] by the one with the id [hider]. */
fun outrunMemoryKey(hidden: String, hider: String): String = hidden + OUTRUN_MEMORY_CUT + hider

internal const val OUTRUN_MEMORY_CUT = '\u0000'

/** What withoutOutrunTighter shows, and its memory for the next time (see outrunMemory). */
class OutrunPass(val shown: List<Journey>, val hidden: Set<String>)

/**
 * [journeys] (the shown list) without those another of them hides (see the comment above), at
 * every level. Rivals are only journeys that can be done ([reachable]) and, with [now], have not
 * left yet. [hiddenBefore]: what this rule hid the last time, for the hysteresis: entries of
 * outrunMemoryKey (the band only against the journey that hid it, see [OutrunPass.hidden]) or
 * plain ids (against any). Kept in any case: [direct] ones and, as in withoutClearlyWorse, journeys
 * whose id is in [keep] (open, followed or picked), those the user swapped ([Journey.userSwap]) and
 * those with a kept identity ([Journey.keptId]). The order is kept; [journeys] itself where
 * nothing goes. Each journey is compared only with those leaving while it is under way (sorted
 * by departure).
 */
fun withoutOutrunTighter(
    journeys: List<Journey>,
    keep: Set<String> = emptySet(),
    levelOf: (Journey) -> TransferComfort = ::journeyComfort,
    direct: (Journey) -> Boolean = { journeyChangesOf(it).isEmpty() },
    reachable: (Journey) -> Boolean = ::journeyReachable,
    now: OffsetDateTime? = null,
    hiddenBefore: Set<String> = emptySet(),
): List<Journey> = outrunPass(journeys, keep, levelOf, direct, reachable, now, hiddenBefore, remember = false).shown

/**
 * withoutOutrunTighter with its memory: [OutrunPass.hidden] holds an outrunMemoryKey for every
 * journey that went, with one that hid it, the [hiddenBefore] of the next time.
 */
fun outrunMemory(
    journeys: List<Journey>,
    keep: Set<String> = emptySet(),
    levelOf: (Journey) -> TransferComfort = ::journeyComfort,
    direct: (Journey) -> Boolean = { journeyChangesOf(it).isEmpty() },
    reachable: (Journey) -> Boolean = ::journeyReachable,
    now: OffsetDateTime? = null,
    hiddenBefore: Set<String> = emptySet(),
): OutrunPass = outrunPass(journeys, keep, levelOf, direct, reachable, now, hiddenBefore, remember = true)

private fun outrunPass(
    journeys: List<Journey>,
    keep: Set<String>,
    levelOf: (Journey) -> TransferComfort,
    direct: (Journey) -> Boolean,
    reachable: (Journey) -> Boolean,
    now: OffsetDateTime?,
    hiddenBefore: Set<String>,
    remember: Boolean,
): OutrunPass {
    val none = OutrunPass(journeys, emptySet())
    if (journeys.size < 2) return none
    val candidate = BooleanArray(journeys.size) { index ->
        val journey = journeys[index]
        journey.legs.isNotEmpty() && !journey.userSwap && journey.keptId == null && journey.id !in keep && !direct(journey)
    }
    if (candidate.none { it }) return none
    val facts = journeys.map { journey ->
        if (journey.legs.isEmpty()) null else OutrunFacts(journey, levelOf(journey).ordinal, reachable(journey), now)
    }
    val order = journeys.indices.filter { facts[it] != null }.sortedBy { facts[it]!!.leaves }
    val leaves = LongArray(order.size) { facts[order[it]]!!.leaves }
    // The memory by hidden id: the ids of the journeys that hid it (see outrunMemoryKey).
    val hidersBefore = HashMap<String, HashSet<String>>()
    for (key in hiddenBefore) {
        val cut = key.indexOf(OUTRUN_MEMORY_CUT)
        if (cut >= 0) hidersBefore.getOrPut(key.substring(0, cut)) { HashSet() } += key.substring(cut + 1)
    }
    // The index of one that hides [index] (-1: none); [band] for the hysteresis, only by one [may].
    fun hider(index: Int, band: Boolean, may: (Int) -> Boolean): Int {
        val journey = facts[index] ?: return -1
        val from = journey.leaves - OUTRUN_LEAVE_SLACK_SECONDS
        // One arriving up to the band later may still hide one hidden so far: it left before that.
        val until = journey.arrives + OUTRUN_HYSTERESIS_SECONDS
        var low = 0
        var high = leaves.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (leaves[mid] < from) low = mid + 1 else high = mid
        }
        val id = journeys[index].id
        val anyBand = band && id in hiddenBefore
        val hiders = if (band) hidersBefore[id] else null
        var at = low
        while (at < order.size && leaves[at] <= until) {
            val other = order[at]
            if (may(other)) {
                val withBand = band && (anyBand || hiders?.contains(journeys[other].id) == true)
                if (outrunHides(facts[other]!!, journey, other < index, withBand)) return other
            }
            at++
        }
        return -1
    }
    // r43 review: only a journey that stays shown hides another (else a journey with one change
    // went for one with two that one with three hid, and nothing showed it). One pass in the
    // order of strength (more relaxed, then there earlier, then leaving later, then first in the
    // list): every one that may hide another without the band comes before it, so each journey
    // is decided by those already kept. A journey hidden so far counts the band later there: the
    // one that hid it, if it still gets there that much earlier, comes first and hides it again.
    val n = journeys.size
    val remembered = BooleanArray(n) { index -> journeys[index].id.let { it in hiddenBefore || it in hidersBefore } }
    val strength = journeys.indices.filter { candidate[it] }.sortedWith(
        // r49: of one arrival and level, fewer changes first (it may hide the others, see outrunHides).
        compareBy<Int>({ facts[it]!!.level }, { facts[it]!!.arrives + if (remembered[it]) OUTRUN_HYSTERESIS_SECONDS else 0L }, { facts[it]!!.changeCount }, { -facts[it]!!.leaves }, { it }),
    )
    val stays = BooleanArray(n) { !candidate[it] }
    val by = IntArray(n) { -1 }
    for (index in strength) {
        by[index] = hider(index, remembered[index]) { stays[it] }
        stays[index] = by[index] < 0
    }
    if (by.all { it < 0 }) return none
    val kept = journeys.filterIndexed { index, _ -> by[index] < 0 }
    val memory = HashSet<String>()
    if (remember) for (index in journeys.indices) if (by[index] >= 0) memory += outrunMemoryKey(journeys[index].id, journeys[by[index]].id)
    return OutrunPass(kept, memory)
}
