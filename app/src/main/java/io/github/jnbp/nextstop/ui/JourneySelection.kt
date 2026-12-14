package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.withChangeCaps
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.journeyChangesOf
import io.github.jnbp.nextstop.data.journeyComfort
import io.github.jnbp.nextstop.data.groupFeederAlternatives
import io.github.jnbp.nextstop.data.journeyReachable
import io.github.jnbp.nextstop.data.newExtras
import io.github.jnbp.nextstop.data.withoutCancelledVariants
import io.github.jnbp.nextstop.data.withoutClearlyWorse
import io.github.jnbp.nextstop.data.withoutDominated
import io.github.jnbp.nextstop.data.withoutDuplicateRides
import io.github.jnbp.nextstop.data.SourceTwinIndex
import io.github.jnbp.nextstop.data.ChangeFallback
import io.github.jnbp.nextstop.data.HideRule
import io.github.jnbp.nextstop.data.KeptFallbacks
import io.github.jnbp.nextstop.data.journeyStableKey
import io.github.jnbp.nextstop.data.MissInputs
import io.github.jnbp.nextstop.data.MissNote
import io.github.jnbp.nextstop.data.SelectionHolds
import io.github.jnbp.nextstop.data.SelectionPassResult
import io.github.jnbp.nextstop.data.SelectionRules
import io.github.jnbp.nextstop.data.selectionPass
import io.github.jnbp.nextstop.data.earlierStartFolds
import io.github.jnbp.nextstop.data.tightChangeLegs
import java.time.OffsetDateTime

/**
 * The journeys of a search as every view of it shows them (chart, list and plan), and those
 * the category chips hide right now. All views take the same lists, so they agree on whether
 * anything is left to show.
 */
class JourneySelection(
    /** The journeys to show; null while there is no result. */
    val shown: List<Journey>?,
    /** The journeys found but tighter than the chosen level. */
    val filtered: List<Journey>,
    /** The categories of the hidden journeys. */
    val filteredLevels: Set<TransferComfort>,
    /** The next tighter level that holds hidden journeys; null when nothing is hidden. */
    val nextLevel: TransferComfort?,
    /** How many hidden journeys of [nextLevel] that level would add (only those still to leave, see journeySelection). */
    val nextCount: Int,
    /** The ids the last rule hid (see withoutOutrunTighter). */
    val outrun: Set<String> = emptySet(),
    /** True when every journey left could not be done and they show anyway, so the chart is never empty (r43). */
    val onlyMissed: Boolean = false,
    /**
     * The tighter level whose journeys show because none that can be done is at the chosen one
     * (r43 review: never an empty chart); null where the chosen level shows its own.
     */
    val tighterShown: TransferComfort? = null,
    /**
     * The memory of the last rule (see outrunMemory: each hidden one with the journey that hid
     * it): the hiddenBefore of the next selection, for its hysteresis.
     */
    val remembered: Set<String> = emptySet(),
    /**
     * How many journeys shown now [nextLevel] would no longer show (r44: rules 3 and 4 hide them
     * there, or the tighter level replaces them). Only those that can be done and are still to
     * leave, as [nextCount]. r51: no longer shown (the owner read "+4 · −2" as minutes saved):
     * the level bar says only "+N" (see levelOffer); kept for the capture.
     */
    val nextRemoved: Int = 0,
    /** For each journey the last rule hid, the id of the one that hid it (see levelAnchor). */
    val hiders: Map<String, String> = emptyMap(),
    /** For each journey the last step hid, the rule that hid it. */
    val hideRules: Map<String, HideRule> = emptyMap(),
    /** The tail of each shown column with a tight change (r44, r51: the arrival when a change rated Knapp or Sprint does not work, see missColumnTail). */
    val tails: Map<String, OffsetDateTime> = emptyMap(),
    /** The fallback of every change of each shown column, where rule 3 applies (Knapp and Sprint). */
    val fallbacks: Map<String, List<ChangeFallback>> = emptyMap(),
    /** The note of a column that shows the miss journey of a missed change, by its id (the slot, spec 2.7). */
    val missNotes: Map<String, MissNote> = emptyMap(),
    /** r51: for each shown column a miss journey was folded into, the changes it was folded at (as keepLegs, see missColumnTail). */
    val foldLegs: Map<String, Set<Int>> = emptyMap(),
    /**
     * r49, stability (see SelectionSession): the ids shown although the rules hide them or they
     * are tighter than the level now (held for a while), and the ids the rules show that do not
     * show yet. Both empty without [SelectionHolds].
     */
    val held: Set<String> = emptySet(),
    val waiting: Set<String> = emptySet(),
    /**
     * r49: the level this selection was made for. The chart works its selection out off the main
     * thread, so for a moment after another level is chosen the last result is that of the level
     * before: whoever pairs the columns with a level takes this one (see [forLevel]).
     */
    val level: TransferComfort? = null,
    /** r49: the ids shown by the hole guard although a rule hid them (see fillHoles; for the developer capture). */
    val filled: Set<String> = emptySet(),
    /**
     * r59: for each shown column the earlier start folded into it (only at Normal, see
     * selectionPass: the same journey begun one run of its first line earlier, more relaxed, the
     * same arrival). The column says "entspannt ab 14:31" and its details offer that start.
     */
    val earlierStarts: Map<String, Journey> = emptyMap(),
    /**
     * r59: true while the chart keeps the lines of that hint under its arrivals although no
     * column has one right now (see SelectionSession: live times make the earlier start
     * "Normal" for a minute and relaxed again; the chart must not change its height each time).
     */
    val earlierStartRoom: Boolean = false,
    /**
     * rv134: the columns shown only if you hurry (see hurryPace: their walk to the first ride was
     * due already), by id, with how: Knapp (a brisk pace) or Sprint (running). Set by
     * SelectionSession for a search from now; empty otherwise.
     */
    val hurry: Map<String, TransferComfort> = emptyMap(),
)

/** rv134: this selection with the columns to hurry for marked ([JourneySelection.hurry]). */
fun JourneySelection.withHurry(marks: Map<String, TransferComfort>): JourneySelection =
    JourneySelection(
        shown, filtered, filteredLevels, nextLevel, nextCount, outrun, onlyMissed, tighterShown, remembered, nextRemoved,
        hiders, hideRules, tails, fallbacks, missNotes, foldLegs, held, waiting, level, filled, earlierStarts, earlierStartRoom, marks,
    )

/** r59: this selection with the room of the hint of an earlier start kept ([JourneySelection.earlierStartRoom]). */
fun JourneySelection.withEarlierStartRoom(): JourneySelection =
    if (earlierStartRoom || shown == null) {
        this
    } else {
        JourneySelection(
            shown, filtered, filteredLevels, nextLevel, nextCount, outrun, onlyMissed, tighterShown, remembered, nextRemoved,
            hiders, hideRules, tails, fallbacks, missNotes, foldLegs, held, waiting, level, filled, earlierStarts, true, hurry,
        )
    }

/**
 * r49: this selection for a chart whose chosen level is [chosen]. While it is still the result of
 * another level (see [JourneySelection.level]) its columns stay as they are, each with what
 * belongs to it (tails, fallbacks, notes), but what speaks of the level is left out until the
 * result of the chosen one is there: the journeys hidden as tighter, the "+N" of the next level
 * and the note of a level standing in (review: "+N" of the level before stood beside the new one).
 */
fun JourneySelection.forLevel(chosen: TransferComfort): JourneySelection =
    if (level == null || level == chosen || shown == null) {
        this
    } else {
        JourneySelection(
            shown, emptyList(), emptySet(), null, 0, outrun, onlyMissed, null, remembered,
            hiders = hiders, hideRules = hideRules, tails = tails, fallbacks = fallbacks, missNotes = missNotes, foldLegs = foldLegs, held = held, waiting = waiting, level = level, filled = filled,
            earlierStarts = earlierStarts, earlierStartRoom = earlierStartRoom, hurry = hurry,
        )
    }

/**
 * Splits [journeys] into those shown and those hidden by the chosen [threshold], the tightest
 * level of change the user accepts: a journey is shown when its category is at that level or
 * more relaxed, never when it is tighter. The category always comes from the very journey that
 * is drawn (see [journeyComfort]), so the filter can never disagree with its tag or the marks
 * of its changes; [levels] is not asked for it. A journey without a change (also two rides
 * of one trip, staying on board) has no risk of missing one and is always shown. Of journeys
 * that only differ in a tighter change the one with more room is kept (see withoutDominated);
 * the same rides found twice show once, and variants with only another short last bus or tram
 * are one column (see groupFeederAlternatives, #57). A journey that another one beats in every
 * way (leaves no earlier, arrives no later, no more changes, walking or tighter changes) goes
 * too (see withoutClearlyWorse), except those in [keep] (the followed trip). With
 * [relaxedBufferMinutes] above 0 (a fixed level chosen), a journey more relaxed than [threshold]
 * shows only while it arrives at most that many minutes after the best one at [threshold] (see
 * withinRelaxedBuffer; with [now] a journey of the level that has left counts for none); [keep] stays here too. Last, one
 * rule for every level (r43): a journey goes where another one shown leaves no earlier,
 * arrives no later and is at a level no tighter (see withoutOutrunTighter); direct ones and
 * those in [keep] stay. A journey that cannot be done (cancelled, or a change missed by the live
 * times: see journeyReachable) is nobody's rival anywhere and is left out, unless
 * [showMissed] (the setting "Verpasste Verbindungen anzeigen") or it is in [keep]; where no
 * journey that can be done is left at all they show anyway, greyed (never an empty chart:
 * [JourneySelection.onlyMissed]). [hiddenBefore] holds what the last rule hid the time before
 * ([JourneySelection.outrun]) for its hysteresis. "+N" of the
 * next level ([JourneySelection.nextCount]) counts the journeys that level would really show
 * beside these: that can be done, and with [now] only those that leave at [now] or later (as
 * the default pick of the chart, see defaultJourney): a journey that has left already is no
 * reason to pick a tighter level.
 *
 * Stability (see SelectionSession): the journeys of [sticky] (ids, shown the time before) are
 * never capped away as Sprint extras; those of [exclude] do not show yet although the rules show
 * them (a journey that came back waits a moment; it hides as if shown), unless in [keep] or
 * nothing else would show; those of [hold] (on screen) show although a rule hides them or they
 * became tighter than the level, and those of [stay] (on screen, the hold over) only while
 * tighter than the level and no column shown replaces them (see SelectionHolds). The rules
 * themselves, their memory and the hole guard (see fillHoles) do not depend on any of these.
 *
 * r44 (docs/journey-selection.md): the journeys the app puts together compete like any other;
 * only the user's swaps ([Journey.userSwap]) stay. The last step is one pass (see selectionPass):
 * the outrun rule, then at Knapp and Sprint with [foldSameWays] rule 3 (a miss journey of a
 * shown better one is its fallback, not a column; worked out from [missInputs]), then rule 4 (a
 * more relaxed column a tighter one beats in time stays only with a comfort advantage).
 *
 * r59: at Normal with [foldSameWays] the twin of an earlier start (the same journey begun one
 * run of its first line earlier, more relaxed, the same arrival) is folded into its column
 * ([JourneySelection.earlierStarts]); it is none of the "+N" of the next level, which shows it
 * as a column of its own again.
 */
fun journeySelection(
    list: List<Journey>?,
    threshold: TransferComfort,
    @Suppress("UNUSED_PARAMETER") levels: Map<String, TransferComfort> = emptyMap(),
    keep: Set<String> = emptySet(),
    relaxedBufferMinutes: Int = 0,
    now: OffsetDateTime? = null,
    showMissed: Boolean = false,
    hiddenBefore: Set<String> = emptySet(),
    missInputs: MissInputs = MissInputs.EMPTY,
    foldSameWays: Boolean = true,
    trace: MutableMap<String, String>? = null,
    sticky: Set<String> = emptySet(),
    exclude: Set<String> = emptySet(),
    hold: Set<String> = emptySet(),
    stay: Set<String> = emptySet(),
): JourneySelection {
    if (list == null) return JourneySelection(null, emptyList(), emptySet(), null, 0, level = threshold)
    // r50: the level of a journey also depends on the journeys around it (more changes than
    // needed: "Normal" at best), worked out once per list, before anything reads a level.
    val journeys = withChangeCaps(list)
    // r47: what each step took out, for the developer capture (see SelectionCapture.kt); off (null) in normal use.
    fun note(before: List<Journey>, after: List<Journey>, why: String) {
        if (trace == null || before.size == after.size) return
        val left = after.mapTo(HashSet()) { it.id }
        for (journey in before) if (journey.id !in left) trace.putIfAbsent(journey.id, why)
    }
    // A twin with a tighter change than another of the same lines and times is no choice of its
    // own (see withoutDominated); the one kept has at least as much room, so it is shown at every
    // level the twin would be.
    // The same rides found twice are one journey, whatever the walks (see withoutDuplicateRides, #57).
    // r44: no step of its own for "knapp" twins of a looser journey (#130 was withoutTightTwins): it
    // also took the later-leaving journey with fewer changes; the final pass decides them now.
    // A cancelled way to a train that another journey rides to the same stop and arrival goes (see withoutCancelledVariants, #233).
    // Then one call to take out again: a journey another one beats in every way goes (see withoutClearlyWorse).
    val step1 = withoutCancelledVariants(journeys).also { note(journeys, it, "cancelledVariant") }
    val step2 = withoutDominated(step1, keep).also { note(step1, it, "dominated") }
    // rv123: of the same rides from two sources the copy shown the time before stays (see withoutDuplicateRides).
    val step3 = withoutDuplicateRides(step2, prefer = sticky).also { note(step2, it, "duplicateRides") }
    val kept = withoutClearlyWorse(step3, keep).also { note(step3, it, SELECTION_STEP_CLEARLY_WORSE) }
    // r43: a journey that cannot be done shows only with the setting, or as the open or followed one.
    val reachable = (if (showMissed) kept else kept.filter { it.id in keep || journeyReachable(it) }).also { note(kept, it, "missed") }
    val usable = reachable
    // r49: those beaten in every way, and those a journey of the same lines beats (withoutDominated:
    // it weighs times too, and flips with a minute of delay), stay beside the pass: one of them
    // may fill a hole or be held (see selectionPass). Not the same rides twice, nor what cannot be done.
    val benched = if (kept.size == step3.size && step2.size == step1.size) {
        emptyList()
    } else {
        val ids = kept.mapTo(HashSet()) { it.id }
        val twice = if (step3.size == step2.size) emptySet() else step3.mapTo(HashSet()) { it.id }.let { left -> step2.mapNotNullTo(HashSet()) { it.id.takeIf { id -> id !in left } } }
        // rv123: nor a copy of a journey kept from another source (taken out as dominated before the copies are).
        val twins = SourceTwinIndex(kept)
        step1.filter { it.id !in ids && it.id !in twice && journeyReachable(it) && !twins.hasTwinOf(it) }
    }
    val holds = if (exclude.isEmpty() && hold.isEmpty() && stay.isEmpty()) SelectionHolds.NONE else SelectionHolds(hold, stay, exclude)
    val plain = PassContext(keep, relaxedBufferMinutes, now, hiddenBefore, missInputs, journeys, foldSameWays, FallbackMemo.cacheFor(journeys), sticky = sticky, benched = benched, order = step1)
    val context = if (holds.none) plain else plain.copy(holds = holds)
    val (found, tighterFound, pass) = shownAt(usable, threshold, context.copy(trace = trace))
    // Never an empty chart (r43 review): where nothing shows at this level, the journeys that can
    // be done of the next tighter level that has some show, with their level word as the extras
    // of a tighter level do; only where none can be done at all, the missed ones (greyed, "zu spät").
    var shown = found
    var shownPass = pass
    var tighterShown: TransferComfort? = null
    var onlyMissed = false
    // r49: also where only columns held show (they became tighter): the level standing in shows them as its own.
    if (found.isEmpty() || (pass.result.waiting.isEmpty() && found.all { it.id in pass.result.held })) {
        shown = emptyList()
        for (level in TransferComfort.values().filter { it.ordinal > threshold.ordinal }) {
            val levelPass = shownAt(usable, level, context)
            val atLevel = levelPass.first
            if (atLevel.any { journeyReachable(it) }) {
                shown = atLevel
                shownPass = levelPass.third
                tighterShown = level
                break
            }
        }
        // A column held is better than none (nothing of a tighter level can be done either).
        if (tighterShown == null && found.isNotEmpty()) shown = found
        if (tighterShown == null && found.isEmpty() && kept.none { journeyReachable(it) }) {
            val missed = shownAt(kept, TransferComfort.VeryRisky, plain.copy(hiddenBefore = emptySet(), benched = emptyList())).first
            if (missed.isNotEmpty()) {
                shown = missed
                onlyMissed = true
            }
        }
    }
    // r49: a column held although tighter than the level is shown, not one of the "+N".
    val shownResult = shownPass.result
    val filtered = if (shownResult.held.isEmpty()) tighterFound else shown.mapTo(HashSet()) { it.id }.let { ids -> tighterFound.filter { it.id !in ids } }
    val filteredLevels = filtered.map { journeyComfort(it) }
    val next = filteredLevels.minByOrNull { it.ordinal }
    // "+N" counts what the next level really shows beside these (the same rules, see shownAt):
    // new ones only, that can be done, and only those still to leave.
    // r44: and what it would no longer show: those it hides or replaces (r51: for the capture only).
    fun counts(journey: Journey) = journeyReachable(journey) && (now == null || !journey.departure.isBefore(now))
    var nextCount = 0
    var nextRemoved = 0
    if (next != null) {
        val ids = shown.mapTo(HashSet()) { it.id }
        val atNext = shownAt(usable, next, plain).first
        val nextIds = atNext.mapTo(HashSet()) { it.id }
        // r59: an earlier start folded into a column shown is on the chart already (its hint):
        // the next level shows it as a column again, but adds no journey with it.
        val foldedNow = if (shownResult.earlierStarts.isEmpty()) emptySet() else shownResult.rules.entries.mapNotNullTo(HashSet()) { (id, rule) -> id.takeIf { rule == HideRule.EarlierStart && shownResult.hiders[id] in ids } }
        nextCount = atNext.count { journey -> journey.id !in ids && journey.id !in foldedNow && counts(journey) }
        nextRemoved = shown.count { journey -> journey.id !in nextIds && counts(journey) }
    }
    // What the last step did for the columns shown: of the chosen level, or of the level standing in.
    val outrun = if (shownResult.hiders.isEmpty()) emptySet() else shown.mapTo(HashSet()) { it.id }.let { ids -> shownPass.considered.mapNotNullTo(HashSet()) { it.id.takeIf { id -> id !in ids } } }
    return JourneySelection(
        shown, filtered, filteredLevels.toSet(), next, nextCount, outrun, onlyMissed, tighterShown, shownResult.memory,
        nextRemoved = nextRemoved,
        hiders = shownResult.hiders,
        hideRules = shownResult.rules,
        tails = shownResult.tails,
        fallbacks = shownResult.fallbacks,
        missNotes = shownResult.notes,
        foldLegs = shownResult.foldLegs,
        held = shownResult.held,
        waiting = shownResult.waiting,
        level = threshold,
        filled = shownResult.filled,
        earlierStarts = shownResult.earlierStarts,
    )
}

/** What every call of shownAt for one selection shares. */
private data class PassContext(
    val keep: Set<String>,
    val relaxedBufferMinutes: Int,
    val now: OffsetDateTime?,
    val hiddenBefore: Set<String>,
    val missInputs: MissInputs,
    /** Every journey of the search: what a fallback may continue with, and what a slot looks at. */
    val pool: List<Journey>,
    val foldSameWays: Boolean,
    /** The fallbacks worked out for these journeys, by journey id (see FallbackMemo). */
    val fallbackCache: MutableMap<String, KeptFallbacks>,
    /** Where shownAt notes what each of its steps took out (the developer capture); null: not noted. */
    val trace: MutableMap<String, String>? = null,
    /** The ids the chart showed the time before: never capped away as Sprint extras (see newExtras). */
    val sticky: Set<String> = emptySet(),
    /** r49: what the chart showed before (see SelectionHolds). */
    val holds: SelectionHolds = SelectionHolds.NONE,
    /** r49: the journeys withoutDominated and withoutClearlyWorse took out that can be done (see selectionPass: benched). */
    val benched: List<Journey> = emptyList(),
    /** r49: the journeys before those steps, for the order of the pass where some are put back. */
    val order: List<Journey> = emptyList(),
)

/**
 * r47: the fallbacks of rule 3 (see missFallbacks) depend only on the journey, the board and
 * connecting search of each of its changes and the journeys of the search; not on the level, the
 * clock or the memory. They are kept per list of journeys (by identity: both call sites in
 * AppRoot, each with its own list; the last few lists), each with the boards and searches it came
 * from (see KeptFallbacks), so the passes of one selection ("+N", the level standing in), the
 * selection of every minute and the one after each board that comes in work each out once.
 */
internal object FallbackMemo {
    private class Entry(val pool: List<Journey>, val cache: MutableMap<String, KeptFallbacks>)

    private val entries = ArrayList<Entry>()

    @Synchronized
    fun cacheFor(pool: List<Journey>): MutableMap<String, KeptFallbacks> {
        entries.firstOrNull { it.pool === pool }?.let { return it.cache }
        if (entries.size >= 4) entries.removeAt(0)
        val entry = Entry(pool, java.util.concurrent.ConcurrentHashMap())
        entries += entry
        return entry.cache
    }
}

/** What the last step had before it ([considered]) and what it did ([result], see selectionPass). */
private class LastRule(val considered: List<Journey>, val result: SelectionPassResult)

/**
 * The journeys of [kept] shown at [threshold], those hidden as tighter, and what the last rule
 * did (see outrunMemory): see journeySelection.
 */
private fun shownAt(
    kept: List<Journey>,
    threshold: TransferComfort,
    context: PassContext,
): Triple<List<Journey>, List<Journey>, LastRule> {
    val keep = context.keep
    val now = context.now
    fun levelOf(journey: Journey) = journeyComfort(journey)
    fun direct(journey: Journey) = journeyChangesOf(journey).isEmpty()
    val trace = context.trace
    fun note(before: List<Journey>, after: List<Journey>, why: String) {
        if (trace == null) return
        val left = after.mapTo(HashSet()) { it.id }
        for (journey in before) if (journey.id !in left) trace.putIfAbsent(journey.id, why)
    }
    // r50: the followed, the open and the selected journey ([keep]) stay whatever their level (a
    // selected column must not vanish when live times make it tighter, or at another level).
    fun pinned(journey: Journey) = keep.isNotEmpty() && journey.id in keep
    val (accepted, filtered) = kept.partition { direct(it) || levelOf(it).ordinal <= threshold.ordinal || pinned(it) }
    if (trace != null) for (journey in filtered) trace.putIfAbsent(journey.id, "level")
    // The tightest level adds only what is new beside the others, and only a few (see newExtras):
    // its journeys are mostly made in the app from every connection at every change (TightJourneys).
    val sprint = threshold == TransferComfort.VeryRisky
    val base = if (sprint) accepted.filter { direct(it) || levelOf(it) != TransferComfort.VeryRisky || pinned(it) } else accepted
    // rv127: a kept journey (followed, open, selected) is never counted into another column.
    val grouped = groupFeederAlternatives(base, keep)
    val extras = if (sprint) newExtras(accepted.filter { !direct(it) && levelOf(it) == TransferComfort.VeryRisky && !pinned(it) }, grouped, sticky = context.sticky) else emptyList()
    val listed = if (extras.isEmpty()) grouped else inOrderOf(kept, grouped + extras)
    note(accepted, listed, if (sprint) "groupedOrSprintExtra" else "grouped")
    // r47: the relaxed buffer is decided in the pass (HideRule.Buffer), against journeys shown.
    // r49: beside them, out of the rules: those beaten in every way of this level (hole guard,
    // held), and the columns on screen that became tighter than it (held).
    val holds = context.holds
    val back = context.benched.filter { direct(it) || levelOf(it).ordinal <= threshold.ordinal }
    val flipped = if (holds.none) emptyList() else filtered.filter { it.id in holds.hold || it.id in holds.stay }
    val buffered = if (back.isEmpty() && flipped.isEmpty()) listed else inOrderOf(context.order, listed + back + flipped)
    val benchedIds = if (back.isEmpty()) emptySet() else back.mapTo(HashSet()) { it.id }
    val tighterIds = if (flipped.isEmpty()) emptySet() else flipped.mapTo(HashSet()) { it.id }
    // r44: one pass of the outrun rule and rules 3 and 4 (rule 3 only at Knapp and Sprint, and
    // only with the setting "Gleiche Wege zusammenfassen").
    val rules = SelectionRules(
        rule3 = context.foldSameWays && threshold.ordinal >= TransferComfort.Risky.ordinal,
        relaxedBufferMinutes = context.relaxedBufferMinutes,
        earlierStart = earlierStartFolds(threshold, context.foldSameWays),
    )
    val pass = selectionPass(buffered, threshold, rules, keep, now, context.hiddenBefore, context.missInputs, context.pool, context.fallbackCache, benchedIds, tighterIds, holds)
    if (trace != null) for (journey in buffered) {
        if (journey.id in pass.waiting) trace.putIfAbsent(journey.id, "waits")
        val rule = pass.rules[journey.id] ?: continue
        trace.putIfAbsent(journey.id, "pass:" + rule.name + (pass.hiders[journey.id]?.let { ":" + it } ?: ""))
    }
    return Triple(pass.shown, filtered, LastRule(listed, pass))
}

/**
 * [picked] in the order of [order] (the search order), by the position of each journey there or
 * of the journey it was made from (a grouped copy has the id of its original); unknown ones last.
 */
private fun inOrderOf(order: List<Journey>, picked: List<Journey>): List<Journey> {
    val position = HashMap<String, Int>()
    order.forEachIndexed { index, journey -> position.putIfAbsent(journey.id, index) }
    return picked.sortedBy { position[it.id] ?: Int.MAX_VALUE }
}

/**
 * The journey of [shown] to keep in view when another transfer level is chosen: [anchor] itself
 * where the new list still has it (by its id), else the one that hid it there ([hiders], see
 * JourneySelection.hiders), else the first that leaves no earlier than it,
 * else the last that leaves before it. So the list stays where it was instead of jumping to its
 * start. Null without an anchor or journeys.
 */
fun levelAnchor(anchor: Journey?, shown: List<Journey>, hiders: Map<String, String> = emptyMap()): Journey? {
    if (anchor == null || shown.isEmpty()) return null
    shown.firstOrNull { it.id == anchor.id }?.let { return it }
    // The same rides under another id (a refresh timed its walks anew, see journeyStableKey).
    journeyStableKey(anchor).let { key -> shown.firstOrNull { journeyStableKey(it) == key }?.let { return it } }
    // r44: hidden at the new level by another column (rule 3, rule 4 or the outrun rule): that one.
    hiders[anchor.id]?.let { hider -> shown.firstOrNull { it.id == hider }?.let { return it } }
    return shown.firstOrNull { !it.departure.isBefore(anchor.departure) }
        ?: shown.lastOrNull { it.departure.isBefore(anchor.departure) }
}

/**
 * The column the chart starts at after another transfer level, so that [anchorIndex] (the
 * column kept in place, at its new index) stands about [offsetPx] from the start of the view as
 * before, in whole columns of [pitchPx] (a column and the gap after it): the row starts at a
 * column's edge, never halfway through one. Never before the first column.
 */
fun levelStartColumn(anchorIndex: Int, offsetPx: Int, pitchPx: Int): Int {
    if (anchorIndex <= 0) return 0
    if (pitchPx <= 0) return anchorIndex
    val columns = Math.round(offsetPx.toFloat() / pitchPx)
    return (anchorIndex - columns).coerceIn(0, anchorIndex)
}

/**
 * What the views show of rule 3 (r44): the tail of each column ([tails]), the fallback of each
 * change ([fallbacks]) and the note of a column that shows a miss journey ([notes]), by id.
 */
class JourneyMissView(
    val tails: Map<String, OffsetDateTime> = emptyMap(),
    val fallbacks: Map<String, List<ChangeFallback>> = emptyMap(),
    val notes: Map<String, MissNote> = emptyMap(),
    val foldLegs: Map<String, Set<Int>> = emptyMap(),
    /** r59: the earlier start folded into each column, by the id of the column (see JourneySelection.earlierStarts). */
    val earlierStarts: Map<String, Journey> = emptyMap(),
    /** r59: the chart keeps the room of that hint although no column has one right now. */
    val earlierStartRoom: Boolean = false,
    /** rv134: the columns shown only if you hurry, with how (see JourneySelection.hurry). */
    val hurry: Map<String, TransferComfort> = emptyMap(),
) {
    /** The line missed at the change whose fallback gives the tail of [id] (the latest one). */
    fun tailLine(id: String): String? {
        val tail = tails[id] ?: return null
        return fallbacks[id]?.lastOrNull { it.known && it.tail == tail }?.line
    }

    /**
     * The arrival when the change after [keepLegs] legs of [journey] does not work; null where it
     * is not known, and (r51) for a change that is not tight by itself (see tightChangeLegs) and
     * folded nothing: the details say it only at a change rated Knapp or Sprint, or where a miss
     * journey was folded into this column at that change ([foldLegs]).
     */
    fun fallbackArrival(journey: Journey, keepLegs: Int): OffsetDateTime? {
        val fallback = fallbacks[journey.id]?.firstOrNull { it.keepLegs == keepLegs && it.known } ?: return null
        return fallback.tail.takeIf { foldLegs[journey.id]?.contains(keepLegs) == true || keepLegs in tightChangeLegs(journey) }
    }

    /**
     * r50, r51: true while any column says "sonst 20:42" under its arrival: then the chart keeps
     * a line more below the arrivals, and every column keeps that line (empty where it has none),
     * so what follows (total time, level word) stands in one row across the columns.
     */
    val elseLine: Boolean get() = tails.isNotEmpty()

    /**
     * r59: the earlier start to name under the column [id] ("entspannt ab 14:31"); none where
     * the column says "sonst 20:42" (see [tails]). The two never meet by the rules (the hint
     * only at Normal, "sonst" only at Knapp and Sprint); if they ever did, "sonst" wins: it says
     * what happens when the change fails, the hint only what could be had more comfortably.
     */
    fun earlierStart(id: String): Journey? = if (id in tails) null else earlierStarts[id]

    /**
     * r59: how many small lines the chart keeps under the arrivals of its columns (each
     * ELSE_LINE_HEIGHT): two while a column names an earlier start ("entspannt" over "ab 14:31":
     * one line of it would have to shrink below what can be read in a column), one while a
     * column says "sonst", none otherwise. Every column keeps them, empty where it has none.
     */
    val hintLines: Int get() = if (earlierStarts.isNotEmpty() || earlierStartRoom) 2 else if (tails.isNotEmpty()) 1 else 0

    companion object {
        val EMPTY = JourneyMissView()
    }
}

/** The view of rule 3 of this selection (see JourneyMissView). */
val JourneySelection.missView: JourneyMissView
    get() = if (tails.isEmpty() && fallbacks.isEmpty() && missNotes.isEmpty() && earlierStarts.isEmpty() && !earlierStartRoom && hurry.isEmpty()) {
        JourneyMissView.EMPTY
    } else {
        JourneyMissView(tails, fallbacks, missNotes, foldLegs, earlierStarts, earlierStartRoom, hurry)
    }

/**
 * What the level bar offers at the next tighter level: the N of its "+N", the journeys that
 * level would add ([added], see JourneySelection.nextCount: shown by the rules there, not shown
 * now, can be done, still to leave); null where it adds none: then the bar offers nothing.
 * r51 (the owner): what that level would no longer show ([removed]) never shows, "+4 · −2" read
 * as minutes saved; a level that only takes journeys away is not offered at all.
 */
@Suppress("UNUSED_PARAMETER")
fun levelOffer(added: Int, removed: Int): Int? = added.takeIf { it > 0 }
