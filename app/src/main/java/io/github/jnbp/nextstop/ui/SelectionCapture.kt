package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.journeyMoreChanges
import io.github.jnbp.nextstop.data.ChangeCapMemory
import io.github.jnbp.nextstop.data.ChangeRatings
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.JourneyChange
import io.github.jnbp.nextstop.data.changeGapMinutes
import io.github.jnbp.nextstop.data.MissInputs
import io.github.jnbp.nextstop.data.NextRun
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.Tightness
import io.github.jnbp.nextstop.data.journeyChangesOf
import io.github.jnbp.nextstop.data.journeyComfort
import io.github.jnbp.nextstop.data.journeyReachable
import io.github.jnbp.nextstop.data.journeyStableKey
import io.github.jnbp.nextstop.data.keptJourneyJson
import io.github.jnbp.nextstop.data.keptJourneyOf
import java.time.OffsetDateTime
import org.json.JSONArray
import org.json.JSONObject

/*
 * r47: "Diagramm-Auswahl kopieren" (developer options). Everything the chart selection of a search
 * was made from, and what it decided for every journey, as one JSON for the clipboard: the
 * request (the names of start and destination as on screen), the level and the settings, the
 * clock, every journey (legs with lines, trip ids, stops, planned and live times, platforms;
 * the app's level, ratings of the changes and flags), the departures boards and connecting
 * searches of rule 3, the memory and per journey the decision (shown, or the step that took it
 * out and the journey that hid it). selectionCaptureReplay runs the selection again on it (the
 * harness and the tests), so a wrong chart never has to be guessed at again. Nothing is logged
 * or sent: the user copies it.
 */

/** The version of the capture's format. */
const val SELECTION_CAPTURE_VERSION = 1

/** What a capture holds besides the journeys: the arguments of journeySelection. */
class SelectionCaptureArgs(
    val level: TransferComfort,
    val keep: Set<String> = emptySet(),
    val relaxedBufferMinutes: Int = 0,
    val now: OffsetDateTime? = null,
    val showMissed: Boolean = false,
    val hiddenBefore: Set<String> = emptySet(),
    val missInputs: MissInputs = MissInputs.EMPTY,
    val foldSameWays: Boolean = true,
    /** Stability (see SelectionSession): the ids shown the time before, and those that wait one more result. */
    val sticky: Set<String> = emptySet(),
    val exclude: Set<String> = emptySet(),
    /** r49: the columns on screen that are held, and those whose hold is over (see SelectionHolds). */
    val hold: Set<String> = emptySet(),
    val stay: Set<String> = emptySet(),
)

/** Keys of a leg the selection does not read: left out of the capture (notices, drawn shapes). */
private val CAPTURE_DROPPED = setOf("warnings", "bikeNote", "path")

/** Keys whose `false` or empty value is left out (the reader takes them as false or empty). */
private const val CAPTURE_KEEP_FALSE = "walking"

/** The stops of a capture, each once ("stops"), referred to by their index. */
private class CaptureStops {
    val list = JSONArray()
    private val index = HashMap<String, Int>()
    fun ref(stop: JSONObject): Int {
        val text = stop.toString()
        return index.getOrPut(text) { list.put(stop); list.length() - 1 }
    }
}

/** [json] (a kept journey) made small: stops by reference, defaults and unread keys left out. */
private fun compactJourney(json: JSONObject, stops: CaptureStops, keepStopovers: Boolean = true): JSONObject {
    val legs = json.optJSONArray("legs") ?: return json
    for (index in 0 until legs.length()) {
        val leg = legs.optJSONObject(index) ?: continue
        for (key in leg.keys().asSequence().toList()) {
            val value = leg.opt(key)
            if (key in CAPTURE_DROPPED || (!keepStopovers && key == "stopovers") || (value == false && key != CAPTURE_KEEP_FALSE) || (value is JSONArray && value.length() == 0)) leg.remove(key)
        }
        leg.optJSONObject("fromPlace")?.let { leg.remove("fromPlace"); leg.put("fp", stops.ref(it)) }
        leg.optJSONObject("toPlace")?.let { leg.remove("toPlace"); leg.put("tp", stops.ref(it)) }
        leg.optJSONArray("stopovers")?.let { list ->
            for (at in 0 until list.length()) list.optJSONObject(at)?.let { stop -> stop.optJSONObject("place")?.let { stop.remove("place"); stop.put("pl", stops.ref(it)) } }
        }
    }
    return json
}

/** [json] of compactJourney as keptJourneyOf reads it. */
private fun inflateJourney(json: JSONObject, stops: JSONArray?): JSONObject {
    if (stops == null) return json
    val legs = json.optJSONArray("legs") ?: return json
    for (index in 0 until legs.length()) {
        val leg = legs.optJSONObject(index) ?: continue
        if (leg.has("fp")) leg.put("fromPlace", stops.optJSONObject(leg.optInt("fp")))
        if (leg.has("tp")) leg.put("toPlace", stops.optJSONObject(leg.optInt("tp")))
        leg.optJSONArray("stopovers")?.let { list ->
            for (at in 0 until list.length()) list.optJSONObject(at)?.let { stop -> if (stop.has("pl")) stop.put("place", stops.optJSONObject(stop.optInt("pl"))) }
        }
    }
    return json
}

/** A journey as the capture keeps it. */
private fun captureJourneyJson(journey: Journey, stops: CaptureStops, keepStopovers: Boolean = true): JSONObject =
    compactJourney(keptJourneyJson(journey), stops, keepStopovers)

/** A run of a departures board: its leg, with the stops after the boarding one as stopovers where its course is known. */
private fun runJson(run: NextRun, stops: CaptureStops, course: Boolean = true): JSONObject {
    val after = run.stopsAfter.takeIf { course }
    return captureJourneyJson(Journey(listOf(run.leg.copy(stopovers = after.orEmpty()))), stops).put("course", after != null)
}

private fun runOf(json: JSONObject, stops: JSONArray?): NextRun? {
    val leg = keptJourneyOf(inflateJourney(json, stops))?.legs?.firstOrNull() ?: return null
    return NextRun(leg.copy(stopovers = emptyList()), if (json.optBoolean("course")) leg.stopovers else null)
}

/** Above this many characters the capture goes to the clipboard zipped (see selectionCaptureText). */
const val SELECTION_CAPTURE_ZIP_CHARS = 300_000

/** The prefix of a zipped capture: gzip, then Base64. */
const val SELECTION_CAPTURE_ZIP_PREFIX = "NSGZ1:"

/** [json] as it goes to the clipboard: as it is, or zipped where it is long (the clipboard of Android holds about 1 MB). */
fun selectionCaptureText(json: String): String {
    if (json.length <= SELECTION_CAPTURE_ZIP_CHARS) return json
    val bytes = java.io.ByteArrayOutputStream()
    java.util.zip.GZIPOutputStream(bytes).use { it.write(json.toByteArray(Charsets.UTF_8)) }
    return SELECTION_CAPTURE_ZIP_PREFIX + java.util.Base64.getEncoder().encodeToString(bytes.toByteArray())
}

/** The JSON of a capture as copied (see selectionCaptureText). */
fun selectionCaptureUnzipped(text: String): String {
    val trimmed = text.trim()
    if (!trimmed.startsWith(SELECTION_CAPTURE_ZIP_PREFIX)) return trimmed
    val bytes = java.util.Base64.getMimeDecoder().decode(trimmed.removePrefix(SELECTION_CAPTURE_ZIP_PREFIX))
    return java.util.zip.GZIPInputStream(bytes.inputStream()).use { String(it.readBytes(), Charsets.UTF_8) }
}

/** The clipboard of Android takes about 1 MB in all: a capture longer than this (characters, as copied) is not put there. */
const val SELECTION_CAPTURE_CLIP_MAX_CHARS = 400_000

/**
 * How much a capture holds ("detail" in it): everything; without the stops on the way of the
 * journeys and connecting searches; without the courses of the departures boards too; without
 * boards and connecting searches at all. Below [SELECTION_CAPTURE_FULL] a replay may rate a
 * change or work out a fallback of rule 3 differently: the decisions noted per journey stay those
 * of the phone.
 */
const val SELECTION_CAPTURE_FULL = 0
const val SELECTION_CAPTURE_NO_STOPOVERS = 1
const val SELECTION_CAPTURE_NO_COURSES = 2
const val SELECTION_CAPTURE_NO_BOARDS = 3

/** The selection of a capture as made once on the phone (see selectionCaptureRun), written at any detail by captureJson. */
class SelectionCaptureRun internal constructor(
    val journeys: List<Journey>,
    val args: SelectionCaptureArgs,
    val selection: JourneySelection,
    internal val trace: Map<String, String>,
    internal val millis: Double,
    internal val ratingsComputed: Long,
)

/** Runs the selection of [journeys] with [args] once, with the trace of every step (review of r47: it ran twice per copy). */
fun selectionCaptureRun(journeys: List<Journey>, args: SelectionCaptureArgs): SelectionCaptureRun {
    val trace = LinkedHashMap<String, String>()
    val computed0 = ChangeRatings.computed
    val t0 = System.nanoTime()
    val selection = journeySelection(
        journeys, args.level, emptyMap(), args.keep, args.relaxedBufferMinutes, args.now, args.showMissed,
        args.hiddenBefore, args.missInputs, args.foldSameWays, trace, args.sticky, args.exclude, args.hold, args.stay,
    )
    return SelectionCaptureRun(journeys, args, selection, trace, (System.nanoTime() - t0) / 1_000_000.0, ChangeRatings.computed - computed0)
}

/**
 * The capture of the selection of [journeys] with [args] (see the comment above); [from] and
 * [to] the names of the search's places as the screen shows them, [label] what the chart showed
 * (e.g. the visible list or the pages).
 */
fun selectionCaptureJson(journeys: List<Journey>, args: SelectionCaptureArgs, from: String?, to: String?, label: String = "", detail: Int = SELECTION_CAPTURE_FULL): String =
    captureJson(selectionCaptureRun(journeys, args), from, to, label, detail)

/** [run] as the JSON of a capture at [detail] (see SELECTION_CAPTURE_FULL); the selection is not made again. */
internal fun captureJson(run: SelectionCaptureRun, from: String?, to: String?, label: String, detail: Int): String {
    val journeys = run.journeys
    val args = run.args
    val selection = run.selection
    val trace = run.trace
    val keepStopovers = detail < SELECTION_CAPTURE_NO_STOPOVERS
    val shown = selection.shown.orEmpty()
    val shownIds = shown.mapTo(HashSet()) { it.id }
    val root = JSONObject()
        .put("timing", JSONObject().put("ms", run.millis).put("ratingsComputed", run.ratingsComputed))
        .put("v", SELECTION_CAPTURE_VERSION)
        .put("detail", detail)
        .put("label", label)
        .put("request", JSONObject().putOpt("from", from).putOpt("to", to))
        .put("level", args.level.name)
        .putOpt("now", args.now?.toString())
        .put("relaxedBufferMinutes", args.relaxedBufferMinutes)
        .put("showMissed", args.showMissed)
        .put("foldSameWays", args.foldSameWays)
        .put("keep", JSONArray(args.keep.sorted()))
        .put("hiddenBefore", JSONArray(args.hiddenBefore.sorted()))
        .put("sticky", JSONArray(args.sticky.sorted()))
        .put("exclude", JSONArray(args.exclude.sorted()))
        .put("hold", JSONArray(args.hold.sorted()))
        .put("stay", JSONArray(args.stay.sorted()))
    val stops = CaptureStops()
    val list = JSONArray()
    for (journey in journeys) {
        val changes = capturedChanges(journey)
        // r49: a column held shows although the step named hid it; one that waits is "waits".
        val decision = when {
            journey.id in selection.held -> "held:" + (trace[journey.id] ?: "?")
            journey.id in shownIds -> "shown"
            else -> trace[journey.id] ?: "?"
        }
        list.put(
            JSONObject()
                .put("id", journey.id)
                .put("level", journeyComfort(journey).name)
                .put("reachable", journeyReachable(journey))
                .put("appMade", journey.split != null)
                .putOpt("moreChanges", true.takeIf { journeyMoreChanges(journey) })
                .put("userSwap", journey.userSwap)
                .put("keep", journey.id in args.keep)
                .put("changes", changes)
                .put("decision", decision)
                .putOpt("hider", selection.hiders[journey.id])
                .putOpt("holeFill", true.takeIf { journey.id in selection.filled })
                .putOpt("tail", selection.tails[journey.id]?.toString())
                // r59: the earlier start folded into this column (its id), named under it.
                .putOpt("earlierStart", selection.earlierStarts[journey.id]?.id)
                .putOpt("missNote", selection.missNotes[journey.id]?.let { "${it.station}|${it.line}|${it.departure}" })
                .put("journey", captureJourneyJson(journey, stops, keepStopovers)),
        )
    }
    root.put("journeys", list)
    if (detail < SELECTION_CAPTURE_NO_BOARDS) {
        val courses = detail < SELECTION_CAPTURE_NO_COURSES
        root.put("boards", JSONObject().apply { for ((key, runs) in args.missInputs.boards) put(key, JSONArray(runs.map { runJson(it, stops, courses) })) })
        // rv72: with the phone's ratings of their changes, as the journeys' (see selectionCaptureSeedPageRatings).
        root.put("pages", JSONObject().apply { for ((key, page) in args.missInputs.pages) put(key, JSONArray(page.map { journey -> captureJourneyJson(journey, stops, keepStopovers).also { json -> capturedChanges(journey).takeIf { it.length() > 0 }?.let { json.put("changes", it) } } })) })
    }
    root.put("stops", stops.list)
    root.put(
        "result",
        JSONObject()
            .put("shown", JSONArray(shown.map { it.id }))
            .putOpt("tighterShown", selection.tighterShown?.name)
            .put("onlyMissed", selection.onlyMissed)
            .put("nextLevel", selection.nextLevel?.name)
            .put("nextCount", selection.nextCount)
            .put("nextRemoved", selection.nextRemoved)
            .put("remembered", JSONArray(selection.remembered.sorted())),
    )
    return root.toString()
}

/** The changes of [journey] as the capture notes them: per change the index of its next leg, the minutes on foot, the spare and the rating. */
private fun capturedChanges(journey: Journey): JSONArray {
    val changes = JSONArray()
    for (change in journeyChangesOf(journey)) {
        changes.put(JSONObject().put("next", change.nextIndex).put("walk", change.walkMinutes).put("spare", change.spare).put("rating", change.tightness.name))
    }
    return changes
}

/** [changes] as noted by capturedChanges, by the index of the next leg; null where one is unreadable. */
private fun notedChanges(changes: JSONArray): Map<Int, Triple<Long, Long, Tightness>>? {
    val given = HashMap<Int, Triple<Long, Long, Tightness>>()
    for (at in 0 until changes.length()) {
        val change = changes.optJSONObject(at) ?: return null
        val rating = Tightness.entries.firstOrNull { it.name == change.optString("rating") } ?: return null
        given[change.optInt("next", -1)] = Triple(change.optLong("walk"), change.optLong("spare"), rating)
    }
    return given
}

/** The journeys and arguments of a capture (see selectionCaptureJson); null where it is none. */
fun selectionCaptureOf(text: String): Pair<List<Journey>, SelectionCaptureArgs>? {
    val root = try {
        JSONObject(selectionCaptureUnzipped(text))
    } catch (e: Exception) {
        return null
    }
    val stops = root.optJSONArray("stops")
    val level = TransferComfort.entries.firstOrNull { it.name == root.optString("level") } ?: return null
    val list = root.optJSONArray("journeys") ?: return null
    val journeys = (0 until list.length()).mapNotNull { index -> list.optJSONObject(index)?.optJSONObject("journey")?.let { keptJourneyOf(inflateJourney(it, stops)) } }
    fun strings(name: String): Set<String> = root.optJSONArray(name)?.let { array -> (0 until array.length()).mapTo(LinkedHashSet()) { array.optString(it) } }.orEmpty()
    val boards = HashMap<String, List<NextRun>>()
    root.optJSONObject("boards")?.let { all -> for (key in all.keys()) boards[key] = all.optJSONArray(key)?.let { runs -> (0 until runs.length()).mapNotNull { runs.optJSONObject(it)?.let { run -> runOf(run, stops) } } }.orEmpty() }
    val pages = HashMap<String, List<Journey>>()
    root.optJSONObject("pages")?.let { all -> for (key in all.keys()) pages[key] = all.optJSONArray(key)?.let { page -> (0 until page.length()).mapNotNull { page.optJSONObject(it)?.let { journey -> keptJourneyOf(inflateJourney(journey, stops)) } } }.orEmpty() }
    val now = root.optString("now").takeIf { it.isNotEmpty() }?.let { OffsetDateTime.parse(it) }
    return journeys to SelectionCaptureArgs(
        level, strings("keep"), root.optInt("relaxedBufferMinutes"), now, root.optBoolean("showMissed"),
        strings("hiddenBefore"), if (boards.isEmpty() && pages.isEmpty()) MissInputs.EMPTY else MissInputs(boards, pages), root.optBoolean("foldSameWays", true),
        strings("sticky"), strings("exclude"), strings("hold"), strings("stay"),
    )
}

/**
 * The selection of a capture made again (the harness, the tests): what it shows and, per journey
 * id, the decision (as in the capture: "shown", or the step and rule that took it out).
 */
fun selectionCaptureReplay(text: String): Pair<JourneySelection, Map<String, String>>? {
    val (journeys, args) = selectionCaptureOf(text) ?: return null
    val trace = LinkedHashMap<String, String>()
    // r66 review: with the caps of more changes than needed as the capture noted them (ChangeCapMemory
    // carries them from list to list, see carryChangeCap), whatever the memory held before, and the
    // memory as it was afterwards: a replay neither depends on what ran before it nor changes it.
    val capped = HashSet<String>()
    JSONObject(selectionCaptureUnzipped(text)).optJSONArray("journeys")?.let { list ->
        for (index in 0 until list.length()) list.optJSONObject(index)?.takeIf { it.optBoolean("moreChanges") }?.let { capped += it.optString("id") }
    }
    val saved = ChangeCapMemory.snapshot()
    ChangeCapMemory.clear()
    for (journey in journeys) if (journey.id in capped) ChangeCapMemory.note(journeyStableKey(journey), true)
    // r68: with the ratings of the phone (its station data), not those of the machine replaying.
    selectionCaptureSeedRatings(text, journeys)
    selectionCaptureSeedPageRatings(text, journeys, args.missInputs)
    val selection = try {
        journeySelection(
            journeys, args.level, emptyMap(), args.keep, args.relaxedBufferMinutes, args.now, args.showMissed,
            args.hiddenBefore, args.missInputs, args.foldSameWays, trace, args.sticky, args.exclude, args.hold, args.stay,
        )
    } finally {
        ChangeCapMemory.restore(saved)
    }
    val shown = selection.shown.orEmpty().mapTo(HashSet()) { it.id }
    return selection to journeys.associate { it.id to if (it.id in shown) "shown" else trace[it.id] ?: "?" }
}

/**
 * r68: rates [journeys] (read from the capture [text], see selectionCaptureOf) as the phone did:
 * the minutes on foot, spare and rating of each change as the capture noted them (see
 * ChangeRatings.seed). The phone measures a change by its station data (the walks of
 * OpenStreetMap, platform and stop positions); a replay elsewhere has none and needed up to three
 * minutes more or less at a change (Ostkreuz: the S3 to the S75), which made other twins
 * "dominated" and other levels. Call it after ChangeCapMemory holds the caps of the capture. The
 * ratings stay kept for these legs, as any worked out. Returns the ids of the journeys whose
 * changes this code finds otherwise than noted (an older app): those are rated here.
 */
fun selectionCaptureSeedRatings(text: String, journeys: List<Journey>): Set<String> {
    val list = try {
        JSONObject(selectionCaptureUnzipped(text)).optJSONArray("journeys")
    } catch (e: Exception) {
        null
    } ?: return journeys.mapTo(HashSet()) { it.id }
    val noted = HashMap<String, Map<Int, Triple<Long, Long, Tightness>>>()
    for (index in 0 until list.length()) {
        val entry = list.optJSONObject(index) ?: continue
        val changes = entry.optJSONArray("changes") ?: continue
        notedChanges(changes)?.takeIf { it.size == changes.length() }?.let { noted[entry.optString("id")] = it }
    }
    val otherwise = HashSet<String>()
    for (journey in journeys) {
        val given = noted[journey.id]
        if (given == null || !ChangeRatings.seed(journey, given)) otherwise += journey.id
    }
    return otherwise
}

/**
 * rv72: rates the journeys of the connecting searches of a capture ([inputs], read from [text] by
 * selectionCaptureOf) as the phone did, after selectionCaptureSeedRatings rated its journeys. A
 * fallback of rule 3 continues with such a journey only where its later changes are at the
 * level of the column or looser (see missFallbacks): rated on a machine without the phone's
 * station data, the same change at Bornholmer Str. (S85 to S26, two minutes) was Sprint here and
 * Normal on the phone, the fallback was unknown and the column lost its "sonst" time in the
 * replay (live check of 8 Dec). Captures since rv72 note the ratings of these journeys too; in
 * older ones a change counts as rated like the very same change of a captured journey (the same
 * stops, lines, platforms and minutes between the two rides), and one without such a twin stays
 * rated here. Returns how many page journeys stay rated here.
 */
fun selectionCaptureSeedPageRatings(text: String, journeys: List<Journey>, inputs: MissInputs): Int {
    if (inputs.pages.isEmpty()) return 0
    val root = try {
        JSONObject(selectionCaptureUnzipped(text))
    } catch (e: Exception) {
        return inputs.pages.values.sumOf { it.size }
    }
    // The phone's rating of each change of the captured journeys, by what makes it that change.
    // Where two of them disagree (an estimate, other data meanwhile) the change has no twin.
    val twins = HashMap<String, Triple<Long, Long, Tightness>?>()
    for (journey in journeys) for (change in journeyChangesOf(journey)) {
        val shape = changeShape(change)
        val rated = Triple(change.walkMinutes, change.spare, change.tightness)
        if (shape !in twins) twins[shape] = rated else if (twins[shape] != rated) twins[shape] = null
    }
    val pages = root.optJSONObject("pages")
    var left = 0
    for ((key, page) in inputs.pages) {
        val noted = pages?.optJSONArray(key)
        page.forEachIndexed { at, journey ->
            val changes = journeyChangesOf(journey)
            if (changes.isEmpty()) return@forEachIndexed
            // Read in order by selectionCaptureOf; a journey that could not be read would shift them: then by twins only.
            val own = noted?.takeIf { it.length() == page.size }?.optJSONObject(at)?.optJSONArray("changes")?.let { notedChanges(it) }
            val given = own ?: changes.associate { change -> change.nextIndex to (twins[changeShape(change)] ?: run { left++; return@forEachIndexed }) }
            if (!ChangeRatings.seed(journey, given)) left++
        }
    }
    return left
}

/** What makes a change the same change to the rating, for selectionCaptureSeedPageRatings. */
private fun changeShape(change: JourneyChange): String {
    val a = change.arriving
    val n = change.next
    return listOf(a.toPlace?.id, a.line, a.arrivalPlatform?.trim()?.lowercase(), a.arrivalEstimated, n.fromPlace?.id, n.line, n.departurePlatform?.trim()?.lowercase(), changeGapMinutes(a, n)).joinToString("|")
}

/** The inputs of the last selection of the visible chart, for "Diagramm-Auswahl kopieren" (see selectionCaptureJson). */
object SelectionCaptureLatest {
    private class Noted(val journeys: List<Journey>, val args: SelectionCaptureArgs, val from: String?, val to: String?, val boardsLoading: Boolean)

    @Volatile
    private var noted: Noted? = null

    /** r66: how many selections were noted so far (the selection check of the UI walkthrough waits for a new one). */
    @Volatile
    var notes: Long = 0L
        private set

    /** Keeps the inputs (only references; the capture is made when copied). */
    fun note(journeys: List<Journey>, args: SelectionCaptureArgs, from: String?, to: String?, boardsLoading: Boolean = false) {
        noted = Noted(journeys, args, from, to, boardsLoading)
        notes++
    }

    /** r66: the level of the last selection noted; null without one. */
    fun level(): TransferComfort? = noted?.args?.level

    /** rv138: true while the departures boards of rule 3 were still coming in for the last selection noted (the walkthrough waits for them). */
    fun boardsLoading(): Boolean = noted?.boardsLoading == true

    /** r66: the names of start and destination of the last selection noted, as on screen; null without one. */
    fun places(): Pair<String?, String?>? = noted?.let { it.from to it.to }

    /** r66: the departures of the journeys of the last selection noted (the selection check tells a later search by them). */
    fun departures(): List<OffsetDateTime> = noted?.journeys?.map { it.departure }.orEmpty()

    /**
     * r66: the capture of the last selection noted at full detail and of any length (not for the
     * clipboard: the selection check of the UI walkthrough writes it to a file, see
     * docs/ui-walkthrough.md); null without one. Off the main thread, as [clip].
     */
    fun full(label: String = "visible"): String? = noted?.let { captureJson(selectionCaptureRun(it.journeys, it.args), it.from, it.to, label, SELECTION_CAPTURE_FULL) }

    /**
     * The capture of the last selection noted as it goes to the clipboard (see selectionCaptureClip);
     * null without one. Reads and rates every journey: call it off the main thread.
     */
    fun clip(): SelectionClip? = noted?.let { selectionCaptureClip(selectionCaptureRun(it.journeys, it.args), it.from, it.to, "visible") }
}

/** What "Diagramm-Auswahl kopieren" puts on the clipboard: [text], or null where the search is too large at every detail. */
class SelectionClip(val text: String?, val detail: Int)

/**
 * [run] for the clipboard: at the fullest detail whose text (zipped where long, see
 * selectionCaptureText) stays within [maxChars]; with a null text where even the smallest is
 * longer (review of r47: a search leafed through for hours went over the clipboard's megabyte,
 * and setPrimaryClip threw).
 */
fun selectionCaptureClip(run: SelectionCaptureRun, from: String?, to: String?, label: String = "", maxChars: Int = SELECTION_CAPTURE_CLIP_MAX_CHARS): SelectionClip {
    for (detail in SELECTION_CAPTURE_FULL..SELECTION_CAPTURE_NO_BOARDS) {
        val text = selectionCaptureText(captureJson(run, from, to, label, detail))
        if (text.length <= maxChars) return SelectionClip(text, detail)
    }
    return SelectionClip(null, SELECTION_CAPTURE_NO_BOARDS)
}
