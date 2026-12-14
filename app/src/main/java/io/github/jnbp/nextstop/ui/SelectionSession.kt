package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.withChangeCaps
import io.github.jnbp.nextstop.data.HideRule
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.MissInputs
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.journeyChangesOf
import io.github.jnbp.nextstop.data.journeyComfort
import io.github.jnbp.nextstop.data.journeyReachable
import io.github.jnbp.nextstop.data.journeyStableKey
import io.github.jnbp.nextstop.data.hurryPace
import io.github.jnbp.nextstop.data.leftBeforeShown
import java.time.OffsetDateTime

/*
 * The chart selection of one search over its refreshes: journeySelection with everything that
 * keeps the columns where they are from one result to the next. Pure logic; one caller at a
 * time (the chart works it out off the main thread, one result after the other, see
 * SelectionHolder.kt), and every result is the one shown: the memories below are those of what
 * the chart showed last.
 *
 * Why columns jumped between refreshes (owner's tests of r47), and the rule for each:
 *
 * 1. Ids. Journey.id holds the times of the walks, live ones where a walk has no planned time,
 *    so a refresh that timed the walk from the door anew gave the same rides another id, and the
 *    memory of the selection, the kept columns and the pick were lost. The session knows a
 *    journey by journeyStableKey (its rides): the memory and the kept ids of the time before are
 *    carried over to the ids of the new list ([SessionResult.moved], for the pick).
 * 2. Sprint extras. The cap (newExtras: a few per hour) was taken in order, so a journey that a
 *    delay made a Sprint one pushed a later Sprint column out. The columns shown the time before
 *    are sticky: the cap only limits what comes new.
 * 3. Boards. The departures boards of rule 3 come in one by one for many seconds, and each took
 *    columns away while the chart was on screen; a refresh forgot them all and brought them back
 *    one by one. They are applied in batches: the first once all boards asked for are there or
 *    SELECTION_BOARDS_FIRST_MILLIS after they began to load; after that only with a
 *    result that is due anyway (another list, another minute, another level) or once loading has
 *    ended. While the boards of a refresh load, those of the time before stay, each replaced by
 *    its new one as that is applied.
 * 4. Hysteresis, by time (r49). The first one counted results: a column went when a rule hid it
 *    in two results in a row. But a refresh brings a result per journey (replaceJourney, up to
 *    eight in a round, 400 ms apart), each board another and each minute one more: two results
 *    were less than a second and nothing was damped. Now, with a steady clock:
 *    - A column on screen stays SELECTION_HOLD_MILLIS after the first result whose rules hide
 *      it (the rules of the pass, a journey better in every way), then goes if they still do.
 *      Held, it hides nothing.
 *    - A journey not on screen shows once the rules have shown it for SELECTION_APPEAR_MILLIS
 *      without a break; waiting, it hides as if shown (nothing comes in its place meanwhile).
 *      At once where the column that hid it is gone (its place would be empty), and where
 *      nothing else would show.
 *    - A column on screen that live times made tighter than the level (shown at Knapp, a Sprint
 *      journey now) does not vanish: it stays where it is with its new level word for the same
 *      hold, and after it while no column shown replaces it (leaves no earlier and gets there no
 *      later): it is what the user was looking at. Where nothing but such columns is left the
 *      level standing in shows them as its own, with its note (JourneySelection.tighterShown).
 *    - At once, always: a journey that cannot be done any more (missed, cancelled) goes, the
 *      same rides twice are one, a journey new in the list (another page) shows. And everything
 *      at the first result of a search, after another level or setting and after a refresh of
 *      the user ([SelectionRequest.refresh]).
 *    The Sprint extras shown stay as in 2 (never capped away while on screen).
 *    r66 review: no wait for what repairs the chart rather than adds to it (see selectionRepairs):
 *    a column of the hole guard, and a column an earlier start is folded into.
 * 5. Another search (r49). The session is of one search ([SelectionRequest.search]: from, to,
 *    time, options): another one starts afresh, whatever rides the two share.
 */

/** The step of journeySelection (its trace) that takes out a journey another one beats in every way. */
internal const val SELECTION_STEP_CLEARLY_WORSE = "clearlyWorse"

/** How long a column on screen stays after the rules began to hide it (ms): longer than a round of refreshes (30 s). */
const val SELECTION_HOLD_MILLIS = 45_000L

/** How long the rules must show a journey that is not on screen before it appears (ms). */
const val SELECTION_APPEAR_MILLIS = 20_000L

/** How long the first boards of a search may hold back the hides of rule 3 (ms). */
const val SELECTION_BOARDS_FIRST_MILLIS = 2_000L

/** How long the boards of the time before stand in after a refresh forgot them and none came (ms). */
const val SELECTION_BOARDS_STALE_MILLIS = 15_000L

/** How long requests are gathered before a selection is worked out (ms): the boards of a search coming in. */
const val SELECTION_GATHER_MILLIS = 150L

/** At most one selection per this long (ms), the last request of it: a round of refreshes brings a list per journey. */
const val SELECTION_PACE_MILLIS = 1_000L

/**
 * How long the worker waits before it works a request out (see SelectionHolder; a newer request
 * takes its place and waits by the same rule, so the last one is worked out): not at all where
 * it applies [atOnce] (the first of a search, another level or setting, a refresh of the user),
 * else SELECTION_GATHER_MILLIS, and so long that SELECTION_PACE_MILLIS lie between two
 * selections ([workedMillis]: when the last one was worked out, on the clock of [nowMillis]).
 */
fun selectionWaitMillis(atOnce: Boolean, nowMillis: Long, workedMillis: Long): Long =
    if (atOnce) 0L else maxOf(SELECTION_GATHER_MILLIS, SELECTION_PACE_MILLIS - (nowMillis - workedMillis))

/** What a selection is asked for (the arguments of journeySelection, and whether boards are still loading). */
class SelectionRequest(
    val journeys: List<Journey>?,
    val level: TransferComfort,
    val keep: Set<String> = emptySet(),
    val relaxedBufferMinutes: Int = 0,
    val now: OffsetDateTime? = null,
    val showMissed: Boolean = false,
    val missInputs: MissInputs = MissInputs.EMPTY,
    val foldSameWays: Boolean = true,
    val boardsLoading: Boolean = false,
    /** The names of the places of the search as on screen, for the developer capture only. */
    val from: String? = null,
    val to: String? = null,
    /** r49: what the search is of (from, to, time, options; compared with equals): another one starts afresh. Null: told by the rides alone. */
    val search: Any? = null,
    /** r49: counts the refreshes of the user (pull, "Jetzt"): after another one everything applies at once. */
    val refresh: Int = 0,
    /**
     * rv99: a search from now (no picked time): a journey that has begun comes in as no new
     * column (see leftBeforeShown); one on screen stays while only the times change. rv103: false
     * once the user asked for earlier journeys (the list's row, a scroll or pull at the chart's
     * start): then they show, at once.
     */
    val dropLeft: Boolean = false,
    /**
     * rv134: "Frühere Verbindungen zeigen" (minutes, 0 off): with [dropLeft], a journey whose walk
     * was due up to that long ago still comes in while it can be made by hurrying (see hurryPace),
     * marked ([JourneySelection.hurry]); it goes by itself once not even running makes it.
     */
    val hurryMinutes: Int = 0,
    /** rv143: whether such a journey may need running (see hurryMayRun): not when slower or step-free. */
    val hurryMayRun: Boolean = io.github.jnbp.nextstop.data.hurryMayRun(),
)

/** A result of [SelectionSession.select]. */
class SessionResult(
    val selection: JourneySelection,
    /** The arguments the selection shown was made with (the developer capture). */
    val args: SelectionCaptureArgs,
    /** Ids of the list before to those of the same journeys in this one, where they changed. */
    val moved: Map<String, String>,
    /** Ask again after this many ms where nothing else asks before (boards waiting); null: no need. */
    val wakeMillis: Long?,
    /** Columns of the result before that are gone, and new ones, among journeys in both lists (for the tests and the lab). */
    val left: Int = 0,
    val came: Int = 0,
    /** How often journeySelection ran for this result (twice where a journey that waited shows at once after all). */
    val runs: Int = 1,
    /** The stable keys of the journeys of the list (see journeyStableKey). */
    val keys: Set<String> = emptySet(),
    /** rv99: the journeys the selection was made of (the list without what had left, see SelectionRequest.dropLeft), for the capture. */
    val pool: List<Journey>? = null,
)

class SelectionSession {
    // The list before: stable key to id (keys that stand for one journey only), and its identity.
    private var keys: Map<String, String> = emptyMap()
    private var list: List<Journey>? = null
    private var level: TransferComfort? = null
    private var settings: List<Any?> = emptyList()
    private var minute = Long.MIN_VALUE
    private var memory: Set<String> = emptySet()
    // The stable keys of the columns shown before, and of those a rule hid then (to the key of its hider).
    private var shownKeys: Set<String> = emptySet()
    private var hiddenKeys: Map<String, String?> = emptyMap()
    // Since when (steady clock) the rules hide a column that is on screen, since when one is tighter
    // than the level (and was not on its way out by a rule then), and since when the rules show a journey that is not on screen.
    private var hiddenSince: Map<String, Long> = emptyMap()
    private var tighterSince: Map<String, Long> = emptyMap()
    private var shownSince: Map<String, Long> = emptyMap()
    private var search: Any? = null
    private var refresh = 0
    // rv103: whether the result before dropped what had left (another value: everything at once, see goneKeys).
    private var dropLeft = false
    // r59: a column of this search named an earlier start at this level and these settings: the chart keeps the room of that hint.
    private var startRoom = false
    // rv99: the stable keys of the journeys that had left when the search or the level was new (see SelectionRequest.dropLeft).
    private var goneKeys: Set<String> = emptySet()
    // rv134: the stable keys of the journeys that had begun when they came in but could be made by
    // hurrying (see SelectionRequest.hurryMinutes): they show until not even running makes them.
    private var hurryKeys: Set<String> = emptySet()
    private var hurryMinutes = 0
    private var hurryMayRun = true
    // Boards: when the list came and its boards began to load, whether its first batch was applied, those applied and what they were made from.
    private var listSince = 0L
    private var firstBatch = false
    private var loadingSince = -1L
    private var applied = MissInputs.EMPTY
    private var appliedFrom: MissInputs? = null

    /** Whether [journeys] go on the search of the result before (some journey of both): no first result to wait for. */
    @Synchronized
    fun continues(journeys: List<Journey>?): Boolean {
        if (journeys == null || keys.isEmpty()) return false
        if (journeys === list) return true
        return journeys.any { keys[journeyStableKey(it)] != null }
    }

    private fun reset(nowMillis: Long) {
        keys = emptyMap()
        list = null
        level = null
        memory = emptySet()
        shownKeys = emptySet()
        hiddenKeys = emptyMap()
        hiddenSince = emptyMap()
        tighterSince = emptyMap()
        shownSince = emptyMap()
        startRoom = false
        goneKeys = emptySet()
        hurryKeys = emptySet()
        firstBatch = false
        loadingSince = -1L
        applied = MissInputs.EMPTY
        appliedFrom = null
    }

    /** The selection for [request] at [nowMillis] (a steady clock), and the session moved on to it. */
    @Synchronized
    fun select(request: SelectionRequest, nowMillis: Long): SessionResult {
        val journeys = request.journeys
        if (journeys == null) {
            reset(nowMillis)
            search = request.search
            refresh = request.refresh
            val args = SelectionCaptureArgs(request.level)
            return SessionResult(journeySelection(null, request.level), args, emptyMap(), null)
        }
        // Each stable key that stands for one journey of the list.
        val now = HashMap<String, String>(journeys.size * 2)
        val twice = HashSet<String>()
        for (journey in journeys) {
            val key = journeyStableKey(journey)
            if (key.isEmpty() || key in twice) continue
            if (now.put(key, journey.id) != null) {
                now.remove(key)
                twice += key
            }
        }
        // r49: journeys that share their rides with another one of the list (the same trains with
        // another walk or change) are known by their id while that stays: they are held and wait too.
        if (twice.isNotEmpty()) for (journey in journeys) if (journeyStableKey(journey) in twice) now[TWIN_KEY + journey.id] = journey.id
        val keyOf = HashMap<String, String>(now.size * 2)
        for ((key, id) in now) keyOf[id] = key
        val same = request.search == search && (journeys === list || (keys.isNotEmpty() && now.keys.any { it in keys }))
        if (!same) reset(nowMillis)
        if (journeys !== list) listSince = nowMillis
        val moved = HashMap<String, String>()
        if (journeys !== list) for ((key, old) in keys) now[key]?.let { if (it != old) moved[old] = it }
        val nowSettings = listOf<Any?>(request.relaxedBufferMinutes, request.showMissed, request.foldSameWays, request.hurryMinutes, request.hurryMayRun)
        val nowMinute = request.now?.let { Math.floorDiv(it.toEpochSecond(), 60L) } ?: 0L
        val steady = same && level == request.level && settings == nowSettings && refresh == request.refresh && dropLeft == request.dropLeft
        val due = journeys !== list || !steady || minute != nowMinute
        val (inputs, boardsWake) = boards(request, nowMillis, due)
        // rv99: after another level the passes start from nothing (no hides of the level before,
        // no sticky extras of it): one level shows the same columns however it was reached.
        val sameLevel = level == request.level
        val before = if (!sameLevel) emptySet() else if (moved.isEmpty()) memory else movedMemory(memory, moved)
        val keep = if (moved.isEmpty()) request.keep else request.keep + request.keep.mapNotNull { moved[it] }
        val sticky = if (same && sameLevel) shownKeys.mapNotNullTo(HashSet()) { now[it] } else emptySet()
        // What the chart showed before (see SelectionHolds): only while nothing but the times changed.
        val hold = HashSet<String>()
        val stay = HashSet<String>()
        var wait: Set<String> = emptySet()
        if (steady) {
            val waits = HashSet<String>()
            // r50: with the levels of this list (a journey with more changes than needed, see withChangeCaps).
            for (journey in withChangeCaps(journeys)) {
                val id = journey.id
                val key = keyOf[id] ?: continue
                if (key in shownKeys) {
                    // Hidden by a rule: for the hold, then it goes (also where it became tighter
                    // meanwhile: it was on its way out). Tighter than the level: for the hold, then
                    // while nothing replaces it.
                    val since = hiddenSince[key]
                    val tighter = tighterSince[key]
                    when {
                        since != null -> if (nowMillis - since < SELECTION_HOLD_MILLIS) hold += id
                        tighter != null && nowMillis - tighter >= SELECTION_HOLD_MILLIS && tighterThan(journey, request.level) -> stay += id
                        else -> hold += id
                    }
                } else if (key in keys) {
                    // Not on screen and no newcomer (another page shows at once).
                    val since = shownSince[key]
                    if (since == null || nowMillis - since < SELECTION_APPEAR_MILLIS) waits += id
                }
            }
            wait = waits
        }
        // rv99: what had left when the search or the level was new is no column (see
        // leftBeforeShown); those columns on screen then stay. rv103: nor what comes later in a
        // page loaded by itself (the earlier page asked for up front at the open, a refresh) and
        // has begun by then: a departed S-Bahn of that page became the first column after a
        // level change, and a journey whose walk had begun before the search beat the columns
        // still to catch at the same level (walkthrough of 10.12., 15:13). It stays out over the
        // refreshes, until the user asks for earlier journeys himself (dropLeft false then).
        val requestNow = request.now
        // rv134: of what has begun, what can still be made by hurrying comes in all the same (see hurryPace).
        val hurryOn = request.dropLeft && requestNow != null && request.hurryMinutes > 0
        fun hurried(journey: Journey) = hurryOn && hurryPace(journey, requestNow!!, request.hurryMinutes, request.hurryMayRun) != null
        // The keys of [left] (ids that have begun) split into those to hurry for and those gone.
        fun split(left: Set<String>, among: List<Journey>): Pair<Set<String>, Set<String>> {
            if (left.isEmpty()) return emptySet<String>() to emptySet()
            val hurry = HashSet<String>()
            val out = HashSet<String>()
            for (journey in among) {
                if (journey.id !in left) continue
                val key = keyOf[journey.id] ?: continue
                if (hurried(journey)) hurry += key else out += key
            }
            return hurry to out
        }
        if (!request.dropLeft || requestNow == null) {
            goneKeys = emptySet()
            hurryKeys = emptySet()
        } else if (!sameLevel || request.hurryMinutes != hurryMinutes || request.hurryMayRun != hurryMayRun) {
            // A column on screen to hurry for is no column that left while looked at: it is judged anew.
            val onScreen = if (same) shownKeys.mapNotNullTo(HashSet()) { key -> now[key]?.takeIf { key !in hurryKeys } } else emptySet()
            val (hurry, out) = split(leftBeforeShown(journeys, requestNow, keep, onScreen), journeys)
            goneKeys = out
            hurryKeys = hurry
        } else if (journeys !== list) {
            // New in the list: a key not known before, and no journey of the list before under another key (its rides re-timed).
            val known = keys.values.toHashSet()
            val fresh = journeys.filter { journey -> journey.id !in known && keyOf[journey.id].let { it != null && it !in keys } }
            if (fresh.isNotEmpty()) {
                val (hurry, out) = split(leftBeforeShown(fresh, requestNow, keep, emptySet()), fresh)
                if (out.isNotEmpty()) goneKeys = goneKeys + out
                if (hurry.isNotEmpty()) hurryKeys = hurryKeys + hurry
            }
        }
        // rv134: one to hurry for that not even running makes any more goes, and stays out (unless kept).
        if (hurryKeys.isNotEmpty()) {
            var over: HashSet<String>? = null
            for (journey in journeys) {
                val key = keyOf[journey.id] ?: continue
                if (key !in hurryKeys || journey.id in keep || hurried(journey)) continue
                if (over == null) over = HashSet()
                over += key
            }
            if (over != null) {
                hurryKeys = hurryKeys - over
                goneKeys = goneKeys + over
            }
        }
        val gone = if (goneKeys.isEmpty()) emptySet() else journeys.mapNotNullTo(HashSet()) { journey -> journey.id.takeIf { it !in keep && keyOf[it] in goneKeys } }
        val pool = if (gone.isEmpty()) journeys else journeys.filter { it.id !in gone }
        fun run(wait: Set<String>) = journeySelection(
            pool, request.level, emptyMap(), keep, request.relaxedBufferMinutes, request.now, request.showMissed,
            before, inputs, request.foldSameWays, null, sticky, wait, hold, stay,
        )
        // r59: the room of the hint of an earlier start is of one level and its settings.
        if (!same || level != request.level || settings != nowSettings) startRoom = false
        var selection = run(wait)
        var runs = 1
        if (selection.waiting.isNotEmpty()) {
            // The column that hid it is gone (missed, cancelled, out of the list): its place would be empty.
            val shownIds = selection.shown.orEmpty().mapTo(HashSet()) { it.id }
            val atOnce = selection.waiting.filterTo(HashSet()) { id ->
                val key = keyOf[id]
                key != null && key in hiddenKeys && hiddenKeys[key].let { hider -> hider != null && now[hider].let { it == null || it !in shownIds } }
            }
            // r66 review: a column of the hole guard, or one an earlier start is folded into, repairs the chart: at once.
            atOnce += selectionRepairs(selection, journeys, request.now)
            if (atOnce.isNotEmpty()) {
                wait = wait - atOnce
                selection = run(wait)
                runs = 2
            }
        }
        // r59: once a column named an earlier start the chart keeps the room of that hint: live
        // times that make the start "Normal" for a minute take the words away, not the height.
        if (selection.earlierStarts.isNotEmpty()) startRoom = true else if (startRoom) selection = selection.withEarlierStartRoom()
        // rv134: the columns shown only if you hurry, marked (never a pick, see defaultJourney).
        if (hurryOn) {
            val hurry = HashMap<String, TransferComfort>()
            for (journey in selection.shown.orEmpty()) hurryPace(journey, requestNow!!, request.hurryMinutes, request.hurryMayRun)?.let { hurry[journey.id] = it }
            if (hurry.isNotEmpty()) selection = selection.withHurry(hurry)
        }
        // The memories of what is shown now.
        val shownNow = selection.shown.orEmpty().mapNotNullTo(HashSet()) { keyOf[it.id] }
        var leftCount = 0
        var came = 0
        if (same) {
            for (key in shownKeys) if (key in now && key !in shownNow) leftCount++
            for (key in shownNow) if (key in keys && key !in shownKeys) came++
        }
        val hidden = HashMap<String, String?>()
        for ((id, _) in selection.hideRules) if (id !in selection.held) keyOf[id]?.let { hidden[it] = selection.hiders[id]?.let { hider -> keyOf[hider] } }
        // One that waits is still known by the column that hid it (gone meanwhile: at once).
        for (id in selection.waiting) keyOf[id]?.let { key -> hiddenKeys[key]?.let { hidden[key] = it } }
        // The clocks: of the columns held (when their hold ends), of the journeys that wait (when they show).
        var wake = boardsWake
        val nowHidden = HashMap<String, Long>()
        val nowTighter = HashMap<String, Long>()
        val nowShown = HashMap<String, Long>()
        if (selection.held.isNotEmpty()) {
            val byId = HashMap<String, Journey>()
            for (journey in selection.shown.orEmpty()) if (journey.id in selection.held) byId[journey.id] = journey
            for (id in selection.held) {
                val key = keyOf[id] ?: continue
                val journey = byId[id]
                val tighter = journey != null && tighterThan(journey, request.level)
                val since = if (tighter && key !in hiddenSince) {
                    (tighterSince[key] ?: nowMillis).also { nowTighter[key] = it }
                } else {
                    (hiddenSince[key] ?: nowMillis).also { nowHidden[key] = it }
                }
                val rest = SELECTION_HOLD_MILLIS - (nowMillis - since)
                if (rest > 0) wake = minOf(wake ?: Long.MAX_VALUE, rest)
            }
        }
        for (id in selection.waiting) {
            val key = keyOf[id] ?: continue
            val since = shownSince[key] ?: nowMillis
            nowShown[key] = since
            wake = minOf(wake ?: Long.MAX_VALUE, (SELECTION_APPEAR_MILLIS - (nowMillis - since)).coerceAtLeast(1L))
        }
        keys = now
        list = journeys
        level = request.level
        settings = nowSettings
        minute = nowMinute
        memory = selection.remembered
        shownKeys = shownNow
        hiddenKeys = hidden
        hiddenSince = nowHidden
        tighterSince = nowTighter
        shownSince = nowShown
        search = request.search
        refresh = request.refresh
        dropLeft = request.dropLeft
        hurryMinutes = request.hurryMinutes
        hurryMayRun = request.hurryMayRun
        val args = SelectionCaptureArgs(request.level, keep, request.relaxedBufferMinutes, request.now, request.showMissed, before, inputs, request.foldSameWays, sticky, wait, hold, stay)
        return SessionResult(selection, args, moved, wake, leftCount, came, runs, now.keys, pool)
    }

    /** The boards and connecting searches to apply now (rule 3 of the comment above), and when to ask again. */
    private fun boards(request: SelectionRequest, nowMillis: Long, due: Boolean): Pair<MissInputs, Long?> {
        val offered = request.missInputs
        if (!request.foldSameWays || request.level.ordinal < TransferComfort.Risky.ordinal) {
            // No rule 3 at this level: nothing to hold back.
            applied = offered
            appliedFrom = offered
            firstBatch = false
            loadingSince = -1L
            return offered to null
        }
        // A refresh forgot the boards and asks for them again: until some came, those before stand in.
        val forgotten = offered.isEmpty && !applied.isEmpty && nowMillis - listSince < SELECTION_BOARDS_STALE_MILLIS
        if (!request.boardsLoading && !forgotten) {
            applied = offered
            appliedFrom = offered
            if (!offered.isEmpty) firstBatch = true
            loadingSince = -1L
            return offered to null
        }
        if (loadingSince < 0L) loadingSince = nowMillis
        val waited = nowMillis - loadingSince
        val apply = if (!firstBatch) waited >= SELECTION_BOARDS_FIRST_MILLIS else due
        if (apply) {
            if (appliedFrom !== offered && !offered.isEmpty) {
                // Those applied before stay, each replaced by its new one.
                applied = if (applied.isEmpty) offered else MissInputs(applied.boards + offered.boards, applied.pages + offered.pages)
            }
            appliedFrom = offered
            if (!applied.isEmpty) firstBatch = true
            return applied to null
        }
        return applied to if (!firstBatch) (SELECTION_BOARDS_FIRST_MILLIS - waited).coerceAtLeast(1L) else null
    }
}

/**
 * r66 review: the journeys of [selection] that wait (new to the screen, SELECTION_APPEAR_MILLIS)
 * although they repair the chart rather than add to it, so they show at once: a column the hole
 * guard shows (fillHoles; waiting, its gap stayed empty for that long), and a column an earlier
 * start is folded into while that start is not on screen itself and is still to leave (waiting,
 * neither of the two showed, nor the hint of the start). Their waiting is no damping: the selection
 * check of the UI walkthrough found both on recorded searches.
 */
internal fun selectionRepairs(selection: JourneySelection, journeys: List<Journey>, now: OffsetDateTime?): Set<String> {
    val waiting = selection.waiting
    if (waiting.isEmpty()) return emptySet()
    val out = HashSet<String>()
    for (id in selection.filled) if (id in waiting) out += id
    // The earlier starts folded into a column that waits, to the column (a start held on screen stands in for it).
    var starts: HashMap<String, String>? = null
    for ((id, rule) in selection.hideRules) {
        if (rule != HideRule.EarlierStart || id in selection.held) continue
        val into = selection.hiders[id] ?: continue
        if (into !in waiting || into in out) continue
        if (starts == null) starts = HashMap()
        starts[id] = into
    }
    if (starts != null) {
        for (journey in journeys) {
            val into = starts[journey.id] ?: continue
            if (journeyReachable(journey) && (now == null || !journey.departure.isBefore(now))) out += into
        }
    }
    return out
}

/** True when [journey] is tighter than [level] (a journey without a change never is). */
private fun tighterThan(journey: Journey, level: TransferComfort): Boolean =
    journeyComfort(journey).ordinal > level.ordinal && journeyChangesOf(journey).isNotEmpty()

/** The mark of a key that is the id of a journey whose stable key stands for several of the list. */
private const val TWIN_KEY = "\u0000id:"

/** [memory] of a selection (see selectionPass: ids cut by NUL, rule-3 hides and slots with a mark first) with the ids of [moved] replaced. */
internal fun movedMemory(memory: Set<String>, moved: Map<String, String>): Set<String> {
    if (memory.isEmpty() || moved.isEmpty()) return memory
    return memory.mapTo(HashSet(memory.size * 2)) { key ->
        val marked = key.isNotEmpty() && key[0] < ' ' && key[0] != '\u0000'
        val parts = (if (marked) key.substring(1) else key).split('\u0000')
        if (parts.none { it in moved }) key else (if (marked) key.substring(0, 1) else "") + parts.joinToString("\u0000") { moved[it] ?: it }
    }
}
