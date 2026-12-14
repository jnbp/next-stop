package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.OffsetDateTime

/*
 * r44: the last step of the chart selection (shownAt in JourneySelection.kt), one pass in a fixed
 * order over the journeys left after the relaxed buffer. Each journey is decided only by the
 * journeys already decided and kept, so every journey that hides another is itself shown:
 *
 * 1. the outrun rule of r43 (see outrunHides in OutrunTighter.kt);
 * 2. else rule 3: the journey is the miss journey of a kept better one (see MissFallback.kt);
 *    only where [SelectionRules.rule3] (Knapp and Sprint with "Gleiche Wege zusammenfassen");
 * 3. else rule 4: a journey more relaxed than the chosen level that a tighter kept one on other
 *    lines beats in time stays only with a comfort advantage (fewer changes, or at least
 *    RULE4_WALK_MINUTES less walking).
 *
 * The order: arrival minute, then level (more relaxed first), then arrival, then later departure,
 * then position in the list. A journey that was hidden before counts OUTRUN_HYSTERESIS_SECONDS
 * later in it (the band of the hysteresis, as in r43). Kept without a check, and free to hide
 * others: direct journeys, those in keep, the user's swaps (Journey.userSwap) and those with a
 * kept identity. Fixed point by construction: no hider is hidden later.
 *
 * Realtime (the slot, spec 2.7): a better journey B and the miss journey A it hides share one
 * column. When B's change is missed by the live times, A shows in its place with a note; B comes
 * back only once its change has MISS_SLOT_BACK_SPARE_MINUTES more than it needs on
 * MISS_SLOT_BACK_REFRESHES refreshes in a row (a refresh: another minute of the list clock).
 * Kept in the memory of the selection with the other hides.
 *
 * r49, after the rules (none of this changes what a rule decides, or the memory):
 * - The hole guard (see fillHoles): no rule leaves a gap between two departures shown that is
 *   longer than HOLE_MINUTES and twice the headway of the journeys hidden inside it; the best of
 *   them shows (it hides nothing).
 * - Stability over the refreshes of a search (see SelectionSession, [SelectionHolds]): a column on
 *   screen that a rule hides stays for a while, one that a rule shows again waits a moment, and a
 *   column on screen that became tighter than the level stays while no column shown replaces it.
 *   A column held hides nothing; one that waits hides as if shown (so nothing comes in its place).
 */

/** The hole guard: a gap between two departures shown may be this long whatever is hidden inside (minutes). */
const val HOLE_MINUTES = 20L

/**
 * What the chart showed before, for the pass (ids of this list; see SelectionSession): [hold]
 * the columns on screen that stay although a rule hides them or they became tighter than the
 * level; [stay] those on screen whose hold is over: one that is tighter than the level stays
 * while no column shown replaces it (leaves no earlier and gets there no later), the others go;
 * [wait] the journeys not on screen that do not show yet although the rules show them.
 */
class SelectionHolds(val hold: Set<String> = emptySet(), val stay: Set<String> = emptySet(), val wait: Set<String> = emptySet()) {
    val none: Boolean get() = hold.isEmpty() && stay.isEmpty() && wait.isEmpty()

    companion object {
        val NONE = SelectionHolds()
    }
}

/** A more relaxed journey stays beside a tighter one that beats it with at least this much less walking (minutes). */
const val RULE4_WALK_MINUTES = 5.0

/**
 * What the rules of the pass may do at this level; [relaxedBufferMinutes] above 0: the relaxed
 * buffer (see withinRelaxedBuffer) is decided in the pass, against journeys kept.
 */
class SelectionRules(
    val rule3: Boolean,
    val rule4: Boolean = true,
    val relaxedBufferMinutes: Int = 0,
    /** r59: the earlier start of a column of the level is folded into it (see selectionPass; only at Normal, see [earlierStartFolds]). */
    val earlierStart: Boolean = false,
)

/**
 * r59: whether the twin of an earlier start is folded at [level] (see selectionPass): only at
 * Normal, and only with the setting "Gleiche Wege zusammenfassen" ([foldSameWays]). Measured on
 * the recorded searches: at Normal it frees one column in twenty and opens no gap; at Knapp and
 * Sprint the earlier start is often the only column for a while (7 searches with a new gap).
 */
fun earlierStartFolds(level: TransferComfort, foldSameWays: Boolean = true): Boolean = foldSameWays && level == TransferComfort.Normal

/** Why a journey went in the pass, by the id of the one that hid it. */
enum class HideRule { Outrun, MissJourney, Comfort, Slot, Simpler, Buffer, EarlierStart }

/** The note of a slot that shows the miss journey: "Umstieg in [station] verpasst, weiter mit [line] [departure]". */
data class MissNote(val station: String, val line: String?, val departure: OffsetDateTime)

/**
 * The fallbacks of a journey (see missFallbacks) and what they were worked out from: the board and
 * the connecting search of each of its changes, as the very lists ([sources], compared by
 * identity: a board that comes in is a new list, the others stay the same objects).
 */
class KeptFallbacks(val sources: List<Any?>, val fallbacks: List<ChangeFallback>)

/** What the pass shows, what it hid and why, and its memory for the next time. */
class SelectionPassResult(
    val shown: List<Journey>,
    /** The memory (hiddenBefore of the next selection). */
    val memory: Set<String>,
    /** Hidden id to the id of the journey that hid it. */
    val hiders: Map<String, String>,
    val rules: Map<String, HideRule>,
    /** The fallbacks per change of each shown journey worked out (only where rule 3 applies). */
    val fallbacks: Map<String, List<ChangeFallback>>,
    /** The tail of each shown column with a known fallback at every change. */
    val tails: Map<String, OffsetDateTime>,
    /** Notes of the slots that show a miss journey, by its id. */
    val notes: Map<String, MissNote>,
    /** r49: the ids shown although the rules hide them (see [SelectionHolds]); [rules] and [hiders] say what hides them. */
    val held: Set<String> = emptySet(),
    /** r49: the ids the rules show that do not show yet (see [SelectionHolds.wait]). */
    val waiting: Set<String> = emptySet(),
    /** r49: the ids the hole guard shows (see fillHoles). */
    val filled: Set<String> = emptySet(),
    /** r51: for each shown column rule 3 folded a miss journey into, the changes it was folded at (as keepLegs). */
    val foldLegs: Map<String, Set<Int>> = emptyMap(),
    /**
     * r59: for each shown column an earlier start was folded into ([HideRule.EarlierStart]), that
     * start: the latest of them that is still to leave and does not show itself (one the hole
     * guard shows or the session holds is a column of its own and no hint).
     */
    val earlierStarts: Map<String, Journey> = emptyMap(),
)

private const val R3_MARK = '\u0001'
private const val SLOT_MARK = '\u0002'

private fun r3Key(a: String, b: String, keepLegs: Int) = "$R3_MARK$a$OUTRUN_MEMORY_CUT$b$OUTRUN_MEMORY_CUT$keepLegs"
private fun slotKey(a: String, b: String, keepLegs: Int, good: Int, minute: Long) =
    "$SLOT_MARK$a$OUTRUN_MEMORY_CUT$b$OUTRUN_MEMORY_CUT$keepLegs$OUTRUN_MEMORY_CUT$good$OUTRUN_MEMORY_CUT$minute"

/** A slot of the memory: [a] hidden by [b] at its change after [keepLegs] legs; [r3] a plain rule-3 hide, else a slot showing A. */
private class SlotMemory(val a: String, val b: String, val keepLegs: Int, val good: Int, val minute: Long?, val r3: Boolean)

/** The slots and rule-3 hides of [memory] (see r3Key, slotKey), by the id of the hidden journey. */
private fun slotMemories(memory: Set<String>): Map<String, SlotMemory> {
    val out = HashMap<String, SlotMemory>()
    for (key in memory) {
        if (key.isEmpty() || (key[0] != R3_MARK && key[0] != SLOT_MARK)) continue
        val parts = key.substring(1).split(OUTRUN_MEMORY_CUT)
        val keepLegs = parts.getOrNull(2)?.toIntOrNull() ?: continue
        if (key[0] == SLOT_MARK) {
            out[parts[0]] = SlotMemory(parts[0], parts[1], keepLegs, parts.getOrNull(3)?.toIntOrNull() ?: 0, parts.getOrNull(4)?.toLongOrNull(), r3 = false)
        } else if (parts[0] !in out) {
            out[parts[0]] = SlotMemory(parts[0], parts[1], keepLegs, 0, null, r3 = true)
        }
    }
    return out
}

/** Minutes on foot of [journey], walks before, between and after the rides. */
internal fun walkingMinutes(journey: Journey): Double =
    journey.legs.filter { it.walking }.sumOf { Duration.between(it.departure, it.arrival).seconds } / 60.0

/**
 * The pass (see the comment above) over [journeys] at [level]. [pool] holds every journey of
 * the search the slot may need to look at (also those that cannot be done), and the journeys a
 * fallback may continue with; [inputs] the boards and connecting searches of the fallbacks.
 */
fun selectionPass(
    journeys: List<Journey>,
    level: TransferComfort,
    rules: SelectionRules,
    keep: Set<String> = emptySet(),
    now: OffsetDateTime? = null,
    hiddenBefore: Set<String> = emptySet(),
    inputs: MissInputs = MissInputs.EMPTY,
    pool: List<Journey> = journeys,
    fallbackCache: MutableMap<String, KeptFallbacks> = HashMap(),
    /** r49: ids of [journeys] a step before the pass took out (beaten in every way): they show only held or to fill a hole. */
    benched: Set<String> = emptySet(),
    /** r49: ids of [journeys] tighter than [level]: they show only held (see [SelectionHolds]). */
    tighter: Set<String> = emptySet(),
    holds: SelectionHolds = SelectionHolds.NONE,
): SelectionPassResult {
    val n = journeys.size
    fun direct(journey: Journey) = journeyChangesOf(journey).isEmpty()
    // Out of the rules: they neither hide nor are decided (see the end of the pass).
    val aside = BooleanArray(n) { index -> (benched.isNotEmpty() && journeys[index].id in benched) || (tighter.isNotEmpty() && journeys[index].id in tighter) }
    val candidate = BooleanArray(n) { index ->
        val journey = journeys[index]
        !aside[index] && journey.legs.isNotEmpty() && !journey.userSwap && journey.keptId == null && journey.id !in keep && !direct(journey)
    }
    val facts = journeys.map { if (it.legs.isEmpty()) null else OutrunFacts(it, journeyComfort(it).ordinal, journeyReachable(it), now) }
    val index = HashMap<String, Int>()
    journeys.forEachIndexed { at, journey -> index.putIfAbsent(journey.id, at) }
    // The memory: plain ids (any hider), hidden-and-hider entries, rule-3 hides and slots.
    val hidersBefore = HashMap<String, HashSet<String>>()
    for (key in hiddenBefore) {
        if (key.isEmpty() || key[0] == R3_MARK || key[0] == SLOT_MARK) continue
        val cut = key.indexOf(OUTRUN_MEMORY_CUT)
        if (cut >= 0) hidersBefore.getOrPut(key.substring(0, cut)) { HashSet() } += key.substring(cut + 1)
    }
    // r47: worked out once per journey and pass, and kept across passes and selections while the
    // boards and connecting searches of its changes are the same lists (see KeptFallbacks).
    val passFallbacks = HashMap<String, List<ChangeFallback>>()
    val knownRides by lazy(LazyThreadSafetyMode.NONE) { KnownRides(pool) }
    fun fallbacksOf(b: Journey): List<ChangeFallback> = passFallbacks.getOrPut(b.id) {
        if (direct(b)) return@getOrPut emptyList()
        val sources = missChanges(b).flatMap { listOf(inputs.boardFor(it), inputs.pages[it.key]) }
        val kept = fallbackCache[b.id]
        if (kept != null && kept.sources.size == sources.size && kept.sources.indices.all { kept.sources[it] === sources[it] }) {
            kept.fallbacks
        } else {
            missFallbacks(b, inputs, pool, knownRides).also { fallbackCache[b.id] = KeptFallbacks(sources, it) }
        }
    }
    // r50: what rule 3 asks of a kept B for every candidate, once per B and pass: its fallbacks
    // that are known, each with the ride after its change. (It was worked out for every pair:
    // the changes of B, the rides of both and the ride features, a square of the journeys.)
    val knownOf = arrayOfNulls<List<Pair<ChangeFallback, Int>>>(n)
    fun knownFallbacks(o: Int): List<Pair<ChangeFallback, Int>> = knownOf[o] ?: run {
        val b = journeys[o]
        val list = fallbacksOf(b)
        val out = if (list.none { it.known }) {
            emptyList()
        } else {
            val changes = missChanges(b)
            list.mapNotNull { f -> if (!f.known) null else changes.getOrNull(f.change)?.rideIndex?.takeIf { it >= 0 }?.let { f to it } }
        }
        knownOf[o] = out
        out
    }
    val nowMinute = now?.let { Math.floorDiv(it.toEpochSecond(), 60L) } ?: 0L

    // The slots: B held out while its slot shows A (see the comment above).
    val held = HashMap<String, String>()
    val notes = HashMap<String, MissNote>()
    val memory = HashSet<String>()
    if (rules.rule3) {
        for (slot in slotMemories(hiddenBefore).values) {
            val at = index[slot.a] ?: continue
            if (!candidate[at]) continue
            val b = journeys.getOrNull(index[slot.b] ?: -1) ?: pool.firstOrNull { it.id == slot.b } ?: continue
            if (b.id in keep || b.userSwap) continue
            val change = missChanges(b).firstOrNull { it.keepLegs == slot.keepLegs } ?: continue
            val a = journeys[at]
            if (b.cancelled || !journeyReachable(b)) {
                // B's change is missed: A takes the slot, with the note.
                val ride = a.legs.filter { !it.walking }.getOrNull(change.rideIndex)
                if (ride != null) notes[a.id] = MissNote(change.stop.name, ride.line, ride.departure)
                memory += slotKey(a.id, b.id, slot.keepLegs, 0, nowMinute)
                continue
            }
            if (slot.r3) continue
            // B can be done again: back only after enough spare on two refreshes in a row.
            val spare = changeGapMinutes(change.arriving, change.next) - change.needMinutes
            val good = when {
                spare < MISS_SLOT_BACK_SPARE_MINUTES -> 0
                slot.minute != nowMinute || slot.good == 0 -> slot.good + 1
                else -> slot.good
            }
            if (good >= MISS_SLOT_BACK_REFRESHES) continue
            val bAt = index[b.id]
            if (bAt != null && candidate[bAt]) {
                held[b.id] = a.id
                memory += slotKey(a.id, b.id, slot.keepLegs, good, if (good != slot.good || spare < MISS_SLOT_BACK_SPARE_MINUTES) nowMinute else (slot.minute ?: nowMinute))
            }
        }
    }

    fun remembered(at: Int): Boolean = journeys[at].id.let { it in hiddenBefore || it in hidersBefore }
    fun band(at: Int): Long = if (remembered(at)) OUTRUN_HYSTERESIS_SECONDS else 0L
    val order = (0 until n).filter { candidate[it] && facts[it] != null }.sortedWith(
        compareBy<Int>(
            { Math.floorDiv(facts[it]!!.arrives + band(it), 60L) },
            { facts[it]!!.level },
            // r47: of one minute and level, fewer changes first (they may hide the others, see simplerHides).
            { facts[it]!!.changeCount },
            { facts[it]!!.arrives + band(it) },
            { -facts[it]!!.leaves },
            { it },
        ),
    )
    val stays = BooleanArray(n) { !aside[it] && (!candidate[it] || facts[it] == null) }
    val by = IntArray(n) { -1 }
    val rule = arrayOfNulls<HideRule>(n)
    val keptOrder = ArrayList<Int>()
    // A journey that stays though it is tighter than the level (the followed, open or selected
    // one, see shownAt) hides nothing: the rules compare the journeys of the level.
    (0 until n).filterTo(keptOrder) { at -> stays[at] && !(journeys[at].id in keep && (facts[at]?.level ?: 0) > level.ordinal) }
    fun arriveMin(f: OutrunFacts) = Math.floorDiv(f.arrives, 60L)
    fun leaveMin(f: OutrunFacts) = Math.floorDiv(f.leaves, 60L)
    // r50: the journeys rule 3 folded into a kept one (their index; by[] says into which). A
    // folded journey still stands behind its column (its "sonst" time, where the missColumnTail of r51 gives one): what it would hide
    // as a column of its own (outrun rule, simpler journey) stays hidden, in the name of that
    // column. Without this, folding A brought back the journeys only A had hidden (the bus two
    // minutes later to the same trains).
    val folded = ArrayList<Int>()
    // r51: where each was folded: the id of the column and the change (keepLegs). That column says "sonst" for it.
    val foldLegs = HashMap<String, MutableSet<Int>>()
    for (at in order) {
        val j = facts[at]!!
        val journey = journeys[at]
        held[journey.id]?.let { a ->
            index[a]?.let { by[at] = it }
            rule[at] = HideRule.Slot
        }
        if (rule[at] == null) {
            // 1. The outrun rule, with the band only against the one that hid it before.
            val anyBand = journey.id in hiddenBefore
            val hiders = hidersBefore[journey.id]
            for (o in keptOrder) {
                val of = facts[o] ?: continue
                if (o == at) continue
                val withBand = remembered(at) && (anyBand || hiders?.contains(journeys[o].id) == true)
                if (outrunHides(of, j, o < at, withBand)) {
                    by[at] = o
                    rule[at] = HideRule.Outrun
                    break
                }
            }
            if (rule[at] == null) for (o in folded) {
                val of = facts[o] ?: continue
                if (by[o] != at && outrunHides(of, j, o < at, false)) {
                    by[at] = by[o]
                    rule[at] = HideRule.Outrun
                    break
                }
            }
        }
        if (rule[at] == null && rules.relaxedBufferMinutes > 0 && j.level < level.ordinal && level.ordinal > 0) {
            // 0. r47: the relaxed buffer (see withinRelaxedBuffer), only by a kept journey of the
            // level that leaves at most RELAXED_BUFFER_EARLIER_MINUTES earlier (review: "no earlier"
            // let a relaxed one stay beside a journey of the level five minutes before it that gets
            // there half an hour earlier) and gets there more than the buffer earlier. Decided here
            // and not before the pass, so the journey that makes one go is always shown (a journey
            // of the level hidden later took relaxed ones away with it and left a gap in the chart).
            val buffer = rules.relaxedBufferMinutes * 60L
            for (o in keptOrder) {
                val of = facts[o] ?: continue
                if (o == at || of.level != level.ordinal || !of.rival) continue
                if (of.leaves < j.leaves - RELAXED_BUFFER_EARLIER_MINUTES * 60L || of.arrives + buffer >= j.arrives) continue
                by[at] = o
                rule[at] = HideRule.Buffer
                break
            }
        }
        if (rule[at] == null) {
            // 1b. r47: one with fewer changes that leaves a little earlier and gets there no later.
            for (o in keptOrder) {
                val of = facts[o] ?: continue
                if (o != at && simplerHides(of, j)) {
                    by[at] = o
                    rule[at] = HideRule.Simpler
                    break
                }
            }
            if (rule[at] == null) for (o in folded) {
                val of = facts[o] ?: continue
                if (by[o] != at && simplerHides(of, j)) {
                    by[at] = by[o]
                    rule[at] = HideRule.Simpler
                    break
                }
            }
        }
        if (rule[at] == null && rules.rule3) {
            // 2. Rule 3: the miss journey of a kept B that can be done (no departure condition).
            val ar = journey.rides
            for (o in keptOrder) {
                val of = facts[o] ?: continue
                // The cheap checks first: most pairs end at the arrival or the number of rides.
                if (o == at || arriveMin(of) >= arriveMin(j) || !of.canBeDone || of.changeCount == 0) continue
                val b = journeys[o]
                val br = b.rides
                if (br.size != ar.size || b.cancelled) continue
                val known = knownFallbacks(o)
                if (known.isEmpty()) continue
                val hit = known.firstOrNull { (fallback, k) -> missJourneyRides(ar, br, k, fallback.run!!) }?.first ?: continue
                if (!missFeaturesOk(b, journey)) continue
                by[at] = o
                rule[at] = HideRule.MissJourney
                memory += r3Key(journey.id, b.id, hit.keepLegs)
                folded += at
                foldLegs.getOrPut(b.id) { HashSet() } += hit.keepLegs
                break
            }
        }
        if (rule[at] == null && rules.rule4 && j.level < level.ordinal) {
            // 3. Rule 4: a more relaxed one beaten in time by a tighter one on other lines, without a comfort advantage.
            val walk = walkingMinutes(journey)
            val hiders = hidersBefore[journey.id]
            for (o in keptOrder) {
                val of = facts[o] ?: continue
                if (o == at || !of.rivalOf(j) || of.level <= j.level) continue
                val other = journeys[o]
                if (sameRideLines(other, journey) || leaveMin(of) < leaveMin(j)) continue
                val earlier = if (hiders?.contains(other.id) == true) of.arrives < j.arrives + OUTRUN_HYSTERESIS_SECONDS else arriveMin(of) < arriveMin(j)
                if (!earlier) continue
                if (j.changeCount < of.changeCount || walk <= walkingMinutes(other) - RULE4_WALK_MINUTES) continue
                by[at] = o
                rule[at] = HideRule.Comfort
                break
            }
        }
        if (rule[at] == null) {
            stays[at] = true
            keptOrder += at
        }
    }
    // r47: rule 4 in the same arrival minute, where the better journey comes after the worse one
    // in the order above (it is tighter): a tighter one on other lines that leaves in a later
    // minute, gets there in the same minute and has fewer changes. Decided after the pass, only
    // for journeys that hid none, by journeys kept (each one that hides here stays).
    // r47: a slot holds B out only for an A that is shown: where A went too (another journey
    // beats it), B shows again, else the column of the slot was gone from the chart.
    for (at in 0 until n) {
        if (rule[at] != HideRule.Slot || (by[at] >= 0 && stays[by[at]])) continue
        rule[at] = null
        by[at] = -1
        stays[at] = true
        keptOrder += at
    }
    val hidSome = BooleanArray(n)
    for (at in 0 until n) if (by[at] >= 0) hidSome[by[at]] = true
    if (rules.rule4) for (at in order) {
        if (!stays[at] || hidSome[at]) continue
        val j = facts[at]!!
        val walk = walkingMinutes(journeys[at])
        for (o in keptOrder) {
            if (o == at || !stays[o]) continue
            val of = facts[o] ?: continue
            if (!of.rivalOf(j) || of.bike != j.bike || of.changeCount >= j.changeCount || arriveMin(of) != arriveMin(j)) continue
            val comfort = j.level < level.ordinal && of.level > j.level && leaveMin(of) > leaveMin(j) &&
                !sameRideLines(journeys[o], journeys[at]) && walk > walkingMinutes(journeys[o]) - RULE4_WALK_MINUTES
            if (!comfort) continue
            by[at] = o
            rule[at] = HideRule.Comfort
            stays[at] = false
            hidSome[o] = true
            break
        }
    }
    // r59: the twin of an earlier start. A column B of the chosen level and a journey A that is B
    // begun one run of its first line earlier (see isEarlierRunTwin), gets there in the same
    // minute and is more relaxed, are one column: B (what a user of this level takes), with A
    // as its hint ("entspannt ab 14:31"). Decided after the loop, as A comes before B in its
    // order (the same minute, more relaxed first), only by a B that stays. What A hid stays
    // hidden, in the name of B's column (as a journey rule 3 folds, r50); the memory keeps A as
    // its hider too, so the band of the hysteresis goes on against A. The hole guard below may
    // still show A where its column would leave a gap, and the session holds an A on screen.
    val starts = HashMap<Int, MutableList<Int>>()
    if (rules.earlierStart) for (at in order) {
        if (!stays[at]) continue
        val j = facts[at]!!
        if (!j.canBeDone || j.level >= level.ordinal) continue
        for (o in keptOrder) {
            if (o == at || !stays[o]) continue
            val of = facts[o] ?: continue
            if (of.level != level.ordinal || !of.canBeDone || of.bike != j.bike || arriveMin(of) != arriveMin(j) || leaveMin(of) <= leaveMin(j)) continue
            if (!isEarlierRunTwin(journeys[at], journeys[o])) continue
            // rv59: a long wait at the first change is no relaxed start (see earlierStartWaitsLong).
            if (earlierStartWaitsLong(journeys[at])) break
            by[at] = o
            rule[at] = HideRule.EarlierStart
            stays[at] = false
            starts.getOrPut(o) { ArrayList() } += at
            for (x in 0 until n) if (by[x] == at) {
                by[x] = o
                memory += outrunMemoryKey(journeys[x].id, journeys[at].id)
            }
            break
        }
    }
    // r49: the hole guard, then what the chart showed before (see the comment above).
    val filled = fillHoles(journeys, facts, stays, BooleanArray(n) { tighter.isNotEmpty() && journeys[it].id in tighter || rule[it] == HideRule.Slot }, holds)
    var filledIds: Set<String> = emptySet()
    if (filled.isNotEmpty()) {
        filledIds = filled.mapTo(HashSet()) { journeys[it].id }
        // r50 (review): what hid it stays known (rule, by) for the memory below: the guard changes
        // what shows, not what the rules decided, so their hysteresis goes on for a column it shows.
        for (at in filled) stays[at] = true
    }
    var heldIds: Set<String> = emptySet()
    var waitingIds: Set<String> = emptySet()
    val visible = if (holds.none) stays else stays.copyOf()
    if (!holds.none) {
        val held = HashSet<String>()
        val waiting = HashSet<String>()
        for (at in 0 until n) {
            val id = journeys[at].id
            val f = facts[at] ?: continue
            if (stays[at]) {
                if (id in holds.wait && id !in keep) waiting += id
                continue
            }
            if (!f.canBeDone) continue
            val stay = when {
                id in holds.hold -> true
                // Tighter than the level and on screen for longer: while no column shown replaces it.
                id in holds.stay && tighter.isNotEmpty() && id in tighter -> (0 until n).none { o ->
                    val of = facts[o]
                    o != at && stays[o] && of != null && of.canBeDone && of.bike == f.bike && leaveMin(of) >= leaveMin(f) && arriveMin(of) <= arriveMin(f)
                }
                else -> false
            }
            if (stay) {
                held += id
                visible[at] = true
            }
        }
        // Never an empty chart for a column that waits.
        if (waiting.isNotEmpty() && (0 until n).any { visible[it] && journeys[it].id !in waiting && facts[it]?.canBeDone == true }) {
            for (at in 0 until n) if (visible[at] && journeys[at].id in waiting) visible[at] = false
            waitingIds = waiting
        }
        heldIds = held
    }
    val shown = journeys.filterIndexed { at, _ -> visible[at] }
    val hiderIds = HashMap<String, String>()
    val rules0 = HashMap<String, HideRule>()
    for (at in 0 until n) {
        val r = rule[at] ?: continue
        // A column the hole guard shows is not hidden for the views (no rule, no hider), only remembered.
        val shownByGuard = filledIds.isNotEmpty() && journeys[at].id in filledIds
        if (!shownByGuard) rules0[journeys[at].id] = r
        val hider = by[at].takeIf { it >= 0 }?.let { journeys[it].id } ?: continue
        if (!shownByGuard) hiderIds[journeys[at].id] = hider
        memory += outrunMemoryKey(journeys[at].id, hider)
    }
    val fallbacks = HashMap<String, List<ChangeFallback>>()
    val tails = HashMap<String, OffsetDateTime>()
    if (rules.rule3) {
        for (journey in shown) {
            if (direct(journey)) continue
            val list = fallbacksOf(journey)
            fallbacks[journey.id] = list
            missColumnTail(journey, list, foldLegs[journey.id].orEmpty())?.let { tails[journey.id] = it }
        }
    }
    val earlierStarts = HashMap<String, Journey>()
    for ((o, folded) in starts) {
        if (!visible[o]) continue
        // One that has left is nothing to name any more.
        folded.filter { !visible[it] && facts[it]!!.rival }.maxByOrNull { facts[it]!!.leaves }?.let { earlierStarts[journeys[o].id] = journeys[it] }
    }
    return SelectionPassResult(if (shown.size == n) journeys else shown, memory, hiderIds, rules0, fallbacks, tails, notes, heldIds, waitingIds, filledIds, foldLegs, earlierStarts)
}

/**
 * r49, the hole guard: the journeys (indices of [journeys]) that show although a rule hid them,
 * because without them the chart had a hole. Between two departures in a row of the journeys
 * shown ([stays]; only those that can be done and have not left) the gap may be HOLE_MINUTES, or
 * twice the median headway of the journeys hidden inside it (their departures, each minute once)
 * where that is more (hidden journeys every quarter of an hour may leave half an hour; one
 * hidden journey, or several of one minute, have no headway: HOLE_MINUTES). Where a gap is longer, the best of the hidden journeys
 * inside it shows: the one that gets there first, then with the fewest changes (one on screen
 * before the others of the same arrival, see [holds]: it stays the one), and the two gaps beside
 * it are looked at again. Hidden journeys: those a rule of the pass hid or a step before it
 * (benched), that can be done and have not left; never those of [never] (tighter than the level,
 * or held out by a slot), a missed or cancelled one or the same rides twice (not in the pass).
 * Review (r47): 57 minutes between two columns at night with a journey of 01:36 the relaxed
 * buffer had hidden, and an hour with four journeys of 02:05.
 */
internal fun fillHoles(journeys: List<Journey>, facts: List<OutrunFacts?>, stays: BooleanArray, never: BooleanArray, holds: SelectionHolds = SelectionHolds.NONE): List<Int> {
    val n = journeys.size
    fun minute(at: Int) = Math.floorDiv(facts[at]!!.leaves, 60L)
    val hidden = (0 until n).filter { !stays[it] && !never[it] && facts[it]?.rival == true }
    if (hidden.isEmpty()) return emptyList()
    val line = (0 until n).filter { stays[it] && facts[it]?.rival == true }.mapTo(java.util.TreeSet()) { minute(it) }
    if (line.size < 2) return emptyList()
    val left = hidden.toMutableList()
    val out = ArrayList<Int>()
    fun onScreen(at: Int) = journeys[at].id.let { it in holds.hold || it in holds.stay }
    var from = line.first()
    while (true) {
        val to = line.higher(from) ?: break
        val inside = if (to - from > HOLE_MINUTES) left.filter { minute(it) in (from + 1) until to } else emptyList()
        if (inside.isEmpty()) {
            from = to
            continue
        }
        val departures = inside.map { minute(it) }.distinct().sorted()
        val headways = departures.zipWithNext { a, b -> b - a }.sorted()
        val median = when {
            headways.isEmpty() -> 0.0
            headways.size % 2 == 1 -> headways[headways.size / 2].toDouble()
            else -> (headways[headways.size / 2 - 1] + headways[headways.size / 2]) / 2.0
        }
        if (to - from <= maxOf(HOLE_MINUTES.toDouble(), 2 * median)) {
            from = to
            continue
        }
        val best = inside.minWithOrNull(
            compareBy<Int>({ Math.floorDiv(facts[it]!!.arrives, 60L) }, { facts[it]!!.changeCount }, { if (onScreen(it)) 0 else 1 }, { facts[it]!!.arrives }, { -facts[it]!!.leaves }, { it }),
        ) ?: break
        out += best
        left -= best
        // The gap before it again (from stays), then the one after it.
        line += minute(best)
    }
    return out
}
