package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.ChangeCapMemory
import io.github.jnbp.nextstop.data.ChangeRatings
import io.github.jnbp.nextstop.data.HOLE_MINUTES
import io.github.jnbp.nextstop.data.HURRY_EARLIER_MAX_MINUTES
import io.github.jnbp.nextstop.data.hurryPace
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.OutrunFacts
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.journeyChangesOf
import io.github.jnbp.nextstop.data.journeyComfort
import io.github.jnbp.nextstop.data.journeyReachable
import io.github.jnbp.nextstop.data.journeyStableKey
import io.github.jnbp.nextstop.data.outrunHides
import io.github.jnbp.nextstop.data.rideEndsWithoutOverlap
import io.github.jnbp.nextstop.data.ridesKey
import io.github.jnbp.nextstop.data.sameRidesAcrossSources
import io.github.jnbp.nextstop.data.ridesOverlap
import io.github.jnbp.nextstop.data.simplerHides
import io.github.jnbp.nextstop.data.withChangeCaps
import java.io.File
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.json.JSONObject

/*
 * r66: the analysis of the selection check (part 2 of the UI walkthrough, docs/ui-walkthrough.md):
 * reads the captures (NSGZ1 or plain JSON of "Diagramm-Auswahl kopieren") and checks each with
 * the rules of the suites, by the app's own code wherever there is one:
 *
 * - replay: selectionCaptureReplay (as SelectionCaptureTest) makes the same columns, decisions,
 *   "+N", tails, folds and memory (only at full detail; below it a replay may decide otherwise),
 * - the same rides or the same journey twice (ridesKey, as BigSearchInvariantsTest and
 *   ChartSanityTest; rv123 also from two sources under other names, sameRidesAcrossSources), a ride that runs into the next one (ridesOverlap, as there),
 * - a hole: two departures shown more than HOLE_MINUTES apart (and twice the headway of what is
 *   hidden inside) while a journey of the level that could be taken was hidden inside (fillHoles);
 *   not one the outrun rule hid behind the column at the hole's end (rv121: it leaves earlier for
 *   the same arrival, often the same rides under another name: no column of its own is missing),
 * - a column that another one shown would hide by the outrun rule or as the simpler journey
 *   (outrunHides, simplerHides of OutrunTighter.kt: no column is dominated by one beside it),
 * - level: a column tighter than the level only where it is held, kept, direct or stands in for
 *   an empty level; "+N" is the next level's count of the same rules (journeySelection again)
 *   and, where the walkthrough read the level bar, what the bar said,
 * - earlier starts folded only at Normal (and with the setting), each column that folds one
 *   still to leave names it (the hint),
 * - "sonst" (rule 3): tails only at Knapp and Sprint, never before the column's own arrival,
 * - over the captures of one level held (the walkthrough's 6 captures 20 s apart): columns
 *   that go and come back, columns of unchanged times that swap places, and the span of the
 *   chart (its height) as it changes: from where its axis starts (chartWindowStart, as for a search
 *   from now: a few minutes above the first departure, at "now" only for a short wait) to the
 *   last arrival.
 *
 * Findings are "violation" (against a rule) or "note" (worth a look, by design possible).
 *
 * rv127: the rules (twice, holes, dominated, level, "+N", earlier starts, "sonst", and over a
 * series flicker and order) judge what this build's replay of each capture shows and decides, with
 * the phone's inputs (journeys, ratings, holds, memory). A replay that differs from the phone is a
 * note then (REPLAY_DIFFERS: a change of the logic since the capture), and so is a finding of the
 * phone's own columns that the replay does not have. With "--phone" (onReplay = false) the rules
 * judge the phone's capture and a replay that differs is a violation: for captures of this very build.
 *
 * rv115: the pairs of the pool (ids "p01…", SelectionPool.kt) come in a table and lists of their
 * own, after the eleven fixed ones; how the run picked them (report.json: "mode", "runDate",
 * "poolPick") heads the report. Pairs outside the networks with station data ("worldPairs" of
 * report.json: only Transitous answers): where their data is missing (a capture without journeys
 * or one this code cannot read), a note, not a violation.
 * SelectionCheckRunTest runs it on a folder; SelectionCaptureFixturesTest on the fixtures.
 */

/**
 * rv115: what the walkthrough's report.json says about how the run picked its pairs (all empty
 * for a folder of an older run, or without report.json).
 */
class SelectionRunInfo(val mode: String? = null, val runDate: String? = null, val pairs: List<String> = emptyList(), val poolPick: List<String> = emptyList(), val worldPairs: Set<String> = emptySet())

/** rv115: a pair of the pool ("p01spandau"), not one of the eleven fixed ones. */
fun isPoolPair(id: String): Boolean = Regex("""p\d\d\w*""").matches(id)

/**
 * rv127: how a replay that decides otherwise than the phone is named when the rules judge this
 * build's replay (see SelectionCheck.checkCapture): a note, what a change of the logic since the capture does.
 */
const val REPLAY_DIFFERS = "this build decides otherwise than the phone (expected after a change of the logic): "

/** One finding about a capture or a series of them. */
class SelectionFinding(val file: String, val kind: String, val violation: Boolean, val text: String)

/** One capture read: its file, what the walkthrough noted beside it (manifest.tsv), the JSON. */
class SelectionCaptureFile(val file: String, val text: String, val noted: Map<String, String> = emptyMap()) {
    val root: JSONObject by lazy { JSONObject(selectionCaptureUnzipped(text)) }
    val level: TransferComfort? get() = TransferComfort.entries.firstOrNull { it.name == root.optString("level") }
    val pair: String get() = noted["pair"]?.takeIf { it.isNotEmpty() } ?: nameParts()?.first ?: file.substringBeforeLast('.')
    val n: String get() = noted["n"]?.takeIf { it.isNotEmpty() } ?: nameParts()?.third ?: "1"
    val kind: String get() = noted["kind"]?.takeIf { it.isNotEmpty() } ?: if (n == "later") "later" else "single"
    val screenshot: String? get() = noted["screenshot"]?.takeIf { it.isNotEmpty() }

    /** "sel-<pair>-<level>-<n>" as the walkthrough names its files; null for another name. */
    private fun nameParts(): Triple<String, String, String>? {
        val parts = file.substringBeforeLast('.').split('-')
        if (parts.size < 4 || parts[0] != "sel") return null
        return Triple(parts.subList(1, parts.size - 2).joinToString("-"), parts[parts.size - 2], parts.last())
    }
}

object SelectionCheck {
    private val clock = DateTimeFormatter.ofPattern("HH:mm")
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun hm(time: OffsetDateTime): String = time.atZoneSameInstant(berlin).format(clock)

    /** A column as the report names it: its departure, rides and arrival ("12:03 S5>U7 12:41"). */
    fun label(journey: Journey): String =
        hm(journey.departure) + " " + journey.rides.joinToString(">") { it.line ?: it.product } + " " + hm(journey.arrival)

    /** The captures of [dir] (*.nsgz, and capture*.txt / *.json of the clipboard), with manifest.tsv where there is one. */
    fun read(dir: File): List<SelectionCaptureFile> {
        val manifest = File(dir, "manifest.tsv").takeIf { it.isFile }?.readLines()?.filter { it.isNotBlank() }.orEmpty()
        val head = manifest.firstOrNull()?.split('\t').orEmpty()
        val noted = manifest.drop(1).map { line -> head.zip(line.split('\t')).toMap() }.associateBy { it["file"].orEmpty() }
        val files = dir.listFiles().orEmpty().filter { file ->
            file.isFile && (file.name.endsWith(".nsgz") || (file.name.startsWith("capture") && (file.name.endsWith(".txt") || file.name.endsWith(".json"))))
        }.sortedBy { it.name }
        return files.map { SelectionCaptureFile(it.name, it.readText(), noted[it.name].orEmpty()) }
    }

    /**
     * Everything about one capture (see the comment above). [next]: the capture after it at the same
     * level held, if any (rv86: a level bar read while the list still grew is judged against it).
     */
    fun checkCapture(capture: SelectionCaptureFile, next: SelectionCaptureFile? = null, world: Boolean = false, onReplay: Boolean = true): List<SelectionFinding> {
        val out = ArrayList<SelectionFinding>()
        // rv115: a pair abroad (only Transitous answers) missing its data: worth a look, no fault of the selection.
        if (world) {
            val found = try {
                checkCapture(capture, next, world = false, onReplay = onReplay)
            } catch (e: Exception) {
                listOf(SelectionFinding(capture.file, "unreadable", true, "the analysis could not read the capture: $e"))
            }
            return found.map { finding ->
                val missing = finding.kind == "unreadable" || (finding.kind == "replay" && finding.text == "the capture could not be replayed")
                if (finding.violation && missing) SelectionFinding(finding.file, "unreadable", false, finding.text + " [a pair abroad: its data is missing, a note]") else finding
            } + listOfNotNull(allCancelledAbroad(capture))
        }
        // Set once the phone rated journeys otherwise than this code (an older app, or other change
        // times in its settings): what this code decides anew is then a note, not a violation.
        var drift = false
        fun add(kind: String, violation: Boolean, text: String) {
            val byCode = kind == "replay" || kind == "dominated" || kind == "plus"
            out += if (drift && violation && byCode) {
                SelectionFinding(capture.file, kind, false, "$text [not judged: the phone rated journeys otherwise than this code]")
            } else {
                SelectionFinding(capture.file, kind, violation, text)
            }
        }
        val root = try {
            capture.root
        } catch (e: Exception) {
            add("unreadable", true, "not a capture: $e")
            return out
        }
        val read = selectionCaptureOf(capture.text)
        if (read == null) {
            add("unreadable", true, "the capture has no level or journeys")
            return out
        }
        val (journeys, args) = read
        val level = args.level
        // The ratings are kept across lists (ChangeRatings by content, ChangeCapMemory by journey): each
        // capture from a clean slate, with the caps the phone noted, as the selection rates its own list.
        ChangeRatings.clear()
        ChangeCapMemory.clear()
        val captured = root.getJSONArray("journeys")
        for (at in 0 until captured.length()) {
            val entry = captured.getJSONObject(at)
            if (entry.optBoolean("moreChanges")) journeys.firstOrNull { it.id == entry.optString("id") }?.let { ChangeCapMemory.note(journeyStableKey(it), true) }
        }
        // r68: the phone rates a change by its station data (the walks of OpenStreetMap, platform and stop
        // positions), which this machine does not have: a minute or three more or less needed at a change
        // (the S3 to the S75 at Ostkreuz) gave other spares, so other twins "dominated" and other levels.
        // What this machine makes of them is noted; the checks and the replay go by the phone's ratings.
        val here = journeys.associate { journey -> journey.id to journeyChangesOf(journey).map { Triple(it.walkMinutes, it.spare, it.tightness.name) } }
        ChangeRatings.clear()
        val otherwise = selectionCaptureSeedRatings(capture.text, journeys)
        withChangeCaps(journeys)
        val byId = journeys.associateBy { it.id }
        val now = args.now
        val result = root.getJSONObject("result")
        val shownIds = result.getJSONArray("shown").let { array -> (0 until array.length()).map { array.getString(it) } }
        val shown = shownIds.mapNotNull { byId[it] }
        val list = root.getJSONArray("journeys")
        val entries = (0 until list.length()).map { list.getJSONObject(it) }.associateBy { it.getString("id") }
        val decisions = entries.mapValues { it.value.optString("decision") }
        // The level of each journey as the phone rated it (the change times of its settings): the rules below judge by it.
        fun levelOf(journey: Journey): TransferComfort =
            entries[journey.id]?.optString("level")?.let { name -> TransferComfort.entries.firstOrNull { it.name == name } } ?: journeyComfort(journey)
        // A decision as the report names it: the hider by its label, never by its id (ids hold the places of the walks).
        fun said(decision: String?): String {
            if (decision == null) return "?"
            val cut = decision.indexOf(':', decision.indexOf(':') + 1)
            if (!decision.startsWith("pass:") && !decision.startsWith("held:")) return decision
            if (cut < 0) return decision
            return decision.substring(0, cut) + ":" + (byId[decision.substring(cut + 1)]?.let(::label) ?: "another journey")
        }
        val held = decisions.filterValues { it.startsWith("held:") }.keys
        val filled = entries.filterValues { it.optBoolean("holeFill") }.keys
        val detail = root.optInt("detail")
        val tighterShown = result.optString("tighterShown").takeIf { it.isNotEmpty() }
        val onlyMissed = result.optBoolean("onlyMissed")
        capture.noted["level"]?.takeIf { it.isNotEmpty() && it != level.name }?.let { add("level", true, "the walkthrough asked for $it, the capture is of ${level.name}") }
        if (shown.size != shownIds.size) add("unreadable", true, "${shownIds.size - shown.size} shown ids are not among the journeys")

        // The levels of the journeys as the phone rated them, against this code (an older app, or
        // other change times in the settings of the phone).
        val stations = entries.count { (id, entry) ->
            val noted = entry.optJSONArray("changes")?.let { array -> (0 until array.length()).map { array.getJSONObject(it).let { change -> Triple(change.optLong("walk"), change.optLong("spare"), change.optString("rating")) } } }
            id !in otherwise && noted != null && here[id] != null && noted != here[id]
        }
        if (stations > 0) add("stations", false, "$stations of ${entries.size} journeys have changes this machine rates otherwise (without the phone's station data: walks of OpenStreetMap, platform and stop positions): judged by the phone's ratings")
        val rated = entries.count { (id, entry) -> byId[id]?.let { journeyComfort(it).name != entry.optString("level") } == true }
        if (rated > 0 || otherwise.isNotEmpty()) {
            drift = true
            add("ratings", false, "${maxOf(rated, otherwise.size)} of ${entries.size} journeys have other changes or another level here than on the phone (an older app): replay, outrun and \"+N\" are not judged")
        }

        // 1. Replay (determinism).
        val replay = sessionReplay(capture.text)
        if (replay == null) {
            add("replay", true, "the capture could not be replayed")
        } else if (detail == SELECTION_CAPTURE_FULL) {
            val (selection, again) = replay
            // rv127: judged on this build's replay (onReplay), a replay that differs from the phone is what a
            // change of the logic since the capture does: a note. Judged on the phone (the strict mode for
            // captures of this very build), the replay is the check of determinism: a violation.
            fun differs(text: String) = if (onReplay) add("replay", false, REPLAY_DIFFERS + text) else add("replay", true, text)
            val replayed = selection.shown.orEmpty().map { it.id }
            if (replayed != shownIds) {
                differs("the replay shows other columns: only in the capture " + (shownIds - replayed.toSet()).map { byId[it]?.let(::label) ?: "?" } + ", only in the replay " + (replayed - shownIds.toSet()).map { byId[it]?.let(::label) ?: "?" })
            }
            val changed = decisions.entries.filter { (id, decision) -> (if (decision.startsWith("held:")) "shown" else decision) != again[id] }
            if (changed.isNotEmpty()) {
                differs("${changed.size} decisions differ in the replay, e.g. " + changed.take(3).joinToString("; ") { (id, decision) -> (byId[id]?.let(::label) ?: "a journey") + ": " + said(decision) + " -> " + said(again[id]) })
            }
            val nextLevel = result.optString("nextLevel").takeIf { it.isNotEmpty() && it != "null" }
            if (nextLevel != selection.nextLevel?.name || result.optInt("nextCount") != selection.nextCount) {
                differs("\"+N\" differs: captured $nextLevel +${result.optInt("nextCount")}, replayed ${selection.nextLevel} +${selection.nextCount}")
            }
            if (tighterShown != selection.tighterShown?.name || onlyMissed != selection.onlyMissed) differs("the level standing in differs: $tighterShown/$onlyMissed -> ${selection.tighterShown}/${selection.onlyMissed}")
            for ((id, entry) in entries) {
                val tail = entry.optString("tail").takeIf { it.isNotEmpty() }
                if (tail != selection.tails[id]?.toString()) differs("the \"sonst\" time of ${byId[id]?.let(::label) ?: "a journey"} differs: $tail -> ${selection.tails[id]}")
                val start = entry.optString("earlierStart").takeIf { it.isNotEmpty() }
                if (start != selection.earlierStarts[id]?.id) differs("the earlier start named under ${byId[id]?.let(::label) ?: "a journey"} differs")
            }
            val remembered = result.optJSONArray("remembered")?.let { array -> (0 until array.length()).mapTo(HashSet()) { array.getString(it) } }.orEmpty()
            if (remembered != selection.remembered) differs("the memory for the next selection differs (${remembered.size} -> ${selection.remembered.size} entries)")
        } else {
            add("replay", false, "detail $detail (less than everything): a replay may decide otherwise, not compared")
        }

        // rv127: the rules (2. to 7.) judge a view of the capture: what this build's replay shows and
        // decides (onReplay, at full detail), or what the phone showed and decided. A finding of the
        // phone that the replay does not have is a note: the logic changed since the capture.
        class View(
            val shownIds: List<String>,
            val decisions: Map<String, String>,
            val filled: Set<String>,
            val tails: Map<String, String?>,
            val starts: Map<String, String?>,
            val nextLevel: TransferComfort?,
            val nextCount: Int,
            val tighterShown: String?,
            val onlyMissed: Boolean,
        )
        fun rules(v: View, add: (String, Boolean, String) -> Unit) {
            val shownIds = v.shownIds
            val shown = shownIds.mapNotNull { byId[it] }
            val decisions = v.decisions
            val filled = v.filled
            val tighterShown = v.tighterShown
            val onlyMissed = v.onlyMissed
            // rv134: a column whose walk to the first ride was due already, shown because it can still
            // be made by hurrying ("Frühere Verbindungen zeigen", see hurryPace): by design, a note.
            // rv134 review: only a note; the rules below judge such a column as any other (one a column
            // shown would hide is still "dominated": the app's selection hides it as any other).
            if (now != null) for (journey in shown) {
                val pace = hurryPace(journey, now, HURRY_EARLIER_MAX_MINUTES) ?: continue
                add("hurry", false, "${label(journey)} is shown only if you hurry (" + (if (pace == TransferComfort.VeryRisky) "Sprint, \"hopp hopp\"" else "Knapp, \"jetzt los\"") + "): its walk was due at ${hm(journey.departure)}")
            }
            // 2. The same rides or the same journey twice; a ride into the next one.
            val keys = shown.groupBy { ridesKey(it) }.filterValues { it.size > 1 }
            for ((_, twice) in keys) add("twice", true, "the same rides in ${twice.size} columns: " + twice.joinToString(", ") { label(it) })
            // rv123: the same rides from two sources under other names ("FEX 605" and "FEX 021889").
            for ((i, a) in shown.withIndex()) for (b in shown.drop(i + 1)) {
                if (ridesKey(a) == ridesKey(b) || !sameRidesAcrossSources(a, b)) continue
                add("twice", true, "the same rides from two sources in two columns: ${label(a)}, ${label(b)}")
            }
            if (shownIds.size != shownIds.toSet().size) add("twice", true, "the same journey twice among the columns")
            for (journey in shown) {
                val legs = journey.legs
                val zero = legs.first().departure
                fun minutes(time: OffsetDateTime) = Duration.between(zero, time).seconds / 60f
                val starts = FloatArray(legs.size) { minutes(legs[it].departure) }
                val ends = FloatArray(legs.size) { minutes(legs[it].arrival) }
                if (ridesOverlap(legs, starts, rideEndsWithoutOverlap(legs, starts, ends))) add("overlap", true, "a ride runs into the next one in ${label(journey)}")
            }

            // 3. Holes (fillHoles): only journeys that can be done and have not left.
            fun live(journey: Journey) = journeyReachable(journey) && (now == null || !journey.departure.isBefore(now))
            val waiting = decisions.filterValues { it == "waits" }.keys
            val line = (shown + waiting.mapNotNull { byId[it] }).filter { live(it) }.map { Math.floorDiv(it.departure.toEpochSecond(), 60L) }.toSortedSet()
            val shownKeys = shown.mapTo(HashSet()) { ridesKey(it) }
            val hidden = journeys.filter { journey ->
                val decision = decisions[journey.id].orEmpty()
                (decision.startsWith("pass:") || decision == "dominated" || decision == SELECTION_STEP_CLEARLY_WORSE) &&
                    live(journey) && levelOf(journey).ordinal <= level.ordinal && ridesKey(journey) !in shownKeys
            }
            // rv121: a journey the outrun rule hid behind a column shown at the end of the gap is no hole
            // filler: that column leaves later and gets there no later (sel-p17dresden-normal-1 of 11 Dec:
            // 14:04 with a walk to the S1 of 14:07, the same S1, FEX and IC 2179 as the column of 14:07,
            // the FEX under another name and trip id from another source).
            val shownSet = shownIds.toHashSet()
            fun outrunBy(journey: Journey): Journey? {
                val decision = decisions[journey.id].orEmpty()
                if (!decision.startsWith("pass:Outrun:")) return null
                return byId[decision.removePrefix("pass:Outrun:")]?.takeIf { it.id in shownSet }
            }
            for ((from, to) in line.zipWithNext()) {
                if (to - from <= HOLE_MINUTES) continue
                val all = hidden.filter { Math.floorDiv(it.departure.toEpochSecond(), 60L) in (from + 1) until to }
                // It still counts for the headway, as in fillHoles (which knows no hole's end beyond its own line).
                val inside = all.filter { journey -> outrunBy(journey)?.let { Math.floorDiv(it.departure.toEpochSecond(), 60L) == to } != true }
                if (inside.isEmpty()) continue
                val departures = all.map { Math.floorDiv(it.departure.toEpochSecond(), 60L) }.distinct().sorted()
                val headways = departures.zipWithNext { a, b -> b - a }.sorted()
                val median = if (headways.isEmpty()) 0.0 else if (headways.size % 2 == 1) headways[headways.size / 2].toDouble() else (headways[headways.size / 2 - 1] + headways[headways.size / 2]) / 2.0
                if (to - from <= maxOf(HOLE_MINUTES.toDouble(), 2 * median)) continue
                val at = { minute: Long -> hm(OffsetDateTime.ofInstant(java.time.Instant.ofEpochSecond(minute * 60), berlin)) }
                // The hole guard picked one, but it waits as a journey new to the screen (SELECTION_APPEAR_MILLIS): a hole for that long.
                // r66 review: the session shows what the guard picks at once (selectionRepairs), so this is against the rule now.
                val fillWaits = inside.firstOrNull { it.id in filled }
                if (fillWaits != null) {
                    add("hole", true, "${to - from} min without a column between ${at(from)} and ${at(to)}: the hole guard shows ${label(fillWaits)}, but it waits ${SELECTION_APPEAR_MILLIS / 1000} s as a journey new to the screen")
                    continue
                }
                add("hole", true, "${to - from} min without a column between ${at(from)} and ${at(to)}, while ${inside.size} journeys of the level were hidden inside: " + inside.take(3).joinToString(", ") { label(it) + " (" + said(decisions[it.id]) + ")" })
            }

            // 4. A column another one shown would hide (outrun rule, simpler journey).
            fun direct(journey: Journey) = journeyChangesOf(journey).isEmpty()
            val keep = args.keep
            val facts = shown.map { OutrunFacts(it, levelOf(it).ordinal, journeyReachable(it), now) }
            for ((at, j) in facts.withIndex()) {
                val journey = j.journey
                if (journey.id in held || journey.id in filled || journey.id in keep || journey.userSwap || journey.keptId != null || direct(journey)) continue
                if (decisions[journey.id] != "shown") continue
                for ((other, o) in facts.withIndex()) {
                    if (other == at || o.journey.id in held) continue
                    // The pass decides in this order (selectionPass): only one decided before may hide.
                    val before = passOrder.compare(o, j) < 0
                    val outrun = before && outrunHides(o, j, other < at, false)
                    val simpler = before && !outrun && simplerHides(o, j)
                    val pareto = beatsInEveryWay(o, j)
                    if (outrun || simpler || pareto) {
                        val why = if (pareto) "no earlier, no later, no more changes, walking or tighter level" else if (outrun) "outrun rule" else "simpler journey"
                        add("dominated", true, "${label(journey)} is shown beside ${label(o.journey)}, which would hide it ($why)")
                        break
                    }
                }
            }

            // 5. Level, "+N".
            for (journey in shown) {
                val comfort = levelOf(journey)
                if (comfort.ordinal <= level.ordinal || direct(journey)) continue
                if (journey.id in held || journey.id in keep || tighterShown != null || onlyMissed) continue
                add("level", true, "${label(journey)} is ${comfort.name}, tighter than ${level.name}, and neither held nor kept")
            }
            val nextLevel = v.nextLevel
            val nextCount = v.nextCount
            if (nextLevel == null && nextCount != 0) add("plus", true, "+$nextCount without a next level")
            if (nextLevel != null && nextLevel.ordinal <= level.ordinal) add("plus", true, "the next level ${nextLevel.name} is not tighter than ${level.name}")
            if (nextLevel != null) {
                // What the next level shows beside these (journeySelection as the chart's "+N" counts it): new, can be done, still to leave.
                val atNext = journeySelection(journeys, nextLevel, emptyMap(), keep, args.relaxedBufferMinutes, now, args.showMissed, args.hiddenBefore, args.missInputs, args.foldSameWays)
                val ids = shownIds.toSet()
                val folded = decisions.filter { (_, d) -> d.startsWith("pass:EarlierStart:") && d.substringAfter("pass:EarlierStart:") in ids }.keys
                val count = atNext.shown.orEmpty().count { it.id !in ids && it.id !in folded && live(it) }
                if (count != nextCount) add("plus", true, "\"+$nextCount\" at ${nextLevel.name}, but that level shows $count more journeys that can still be taken")
            }
            // 6. Earlier starts (r59).
            val folds = decisions.filterValues { it.startsWith("pass:EarlierStart") }
            val foldsHere = level == TransferComfort.Normal && args.foldSameWays
            val named = v.starts.filterValues { !it.isNullOrEmpty() }
            if (!foldsHere && (folds.isNotEmpty() || named.isNotEmpty())) add("earlierStart", true, "earlier starts folded at ${level.name}" + if (!args.foldSameWays) " with the setting off" else "")
            if (foldsHere) {
                for ((column, starts) in folds.entries.groupBy({ it.value.substringAfter("pass:EarlierStart:") }, { it.key })) {
                    val into = byId[column]
                    if (into != null && column in waiting) {
                        // The column waits (new to the screen) and hides as if shown: its earlier start shows neither, for that long.
                        // r66 review: the session shows such a column at once (selectionRepairs), so this is against the rule now.
                        // (A start that has left or cannot be done needs no column: then it waits as any new one.)
                        val waitingFor = starts.mapNotNull { byId[it] }.filter { live(it) }
                        if (waitingFor.isNotEmpty()) add("earlierStart", true, "${label(into)} folds ${waitingFor.size} earlier start(s) still to leave but waits ${SELECTION_APPEAR_MILLIS / 1000} s as a journey new to the screen: neither shows meanwhile")
                        continue
                    }
                    if (column !in shownIds || into == null) {
                        add("earlierStart", true, "${starts.size} earlier starts folded into a column that is not shown")
                        continue
                    }
                    val name = v.starts[column].orEmpty()
                    val toLeave = starts.mapNotNull { byId[it] }.filter { now == null || !it.departure.isBefore(now) }
                    if (name.isEmpty() && toLeave.isNotEmpty()) add("earlierStart", true, "${label(into)} folds the earlier start ${label(toLeave.first())} without naming it (no hint)")
                    if (name.isNotEmpty() && name !in starts) add("earlierStart", true, "${label(into)} names an earlier start it did not fold")
                }
            }

            // 7. "sonst" (rule 3): only at Knapp and Sprint, never before the column's own arrival.
            for ((id, tailText) in v.tails) {
                val tail = tailText?.takeIf { it.isNotEmpty() }?.let { OffsetDateTime.parse(it) } ?: continue
                val journey = byId[id] ?: continue
                if (level.ordinal < TransferComfort.Risky.ordinal && tighterShown == null) add("sonst", true, "a \"sonst\" time at ${level.name} under ${label(journey)}")
                if (tail.isBefore(journey.arrival)) add("sonst", true, "the \"sonst\" time ${hm(tail)} of ${label(journey)} is before its own arrival")
            }
        }
        val phone = View(
            shownIds, decisions, filled, entries.mapValues { it.value.optString("tail").takeIf { tail -> tail.isNotEmpty() } },
            entries.mapValues { it.value.optString("earlierStart").takeIf { start -> start.isNotEmpty() } },
            TransferComfort.entries.firstOrNull { it.name == result.optString("nextLevel") }, result.optInt("nextCount"), tighterShown, onlyMissed,
        )
        val judged = replay?.takeIf { onReplay && detail == SELECTION_CAPTURE_FULL }
        if (judged == null) {
            rules(phone) { kind, violation, text -> add(kind, violation, text) }
        } else {
            val (selection, again) = judged
            val build = View(
                selection.shown.orEmpty().map { it.id },
                // A column held on the phone is held in the replay too (the same holds): "held:" as there.
                // rv131 review: so is a hole fill of the phone that is on screen (hold) where the replay needs no fill
                // there any more (Dresden: a journey misread as cancelled now closes the hole): the hold keeps it, by design.
                again.mapValues { (id, decision) ->
                    when {
                        decision == "shown" && decisions[id]?.startsWith("held:") == true -> decisions.getValue(id)
                        decision == "shown" && id in filled && id !in selection.filled && id in args.hold -> "held:onScreen"
                        else -> decision
                    }
                },
                selection.filled, selection.tails.mapValues { it.value.toString() }, selection.earlierStarts.mapValues { it.value.id },
                selection.nextLevel, selection.nextCount, selection.tighterShown?.name, selection.onlyMissed,
            )
            val found = ArrayList<Triple<String, Boolean, String>>()
            rules(build) { kind, violation, text -> found += Triple(kind, violation, text) }
            for ((kind, violation, text) in found) add(kind, violation, text)
            val seen = found.mapTo(HashSet()) { it.first + "\u0000" + it.third }
            rules(phone) { kind, violation, text ->
                if (violation && (kind + "\u0000" + text) !in seen) add(kind, false, "$text [on the phone only: this build's replay does not show it]")
            }
        }

        // The level bar as the walkthrough read it: the phone's screen against the phone's capture.
        run {
            val nextLevel = phone.nextLevel
            val nextCount = phone.nextCount
            // The level bar as the walkthrough read it ("Normal= | Risky=+3 | …"). r68: from the state of each
            // segment: the blue "+N" is drawn without semantics, so "levelTexts" (names only) never held it.
            // A folder of an older walkthrough has no "levelOffers": the bar is not judged there.
            capture.noted["levelOffers"]?.takeIf { it.isNotEmpty() }?.let { texts ->
                val offers = texts.split(" | ").mapNotNull { part ->
                    val name = part.substringBefore('=')
                    Regex("\\+(\\d+)").find(part.substringAfter('='))?.groupValues?.get(1)?.toInt()?.let { name to it }
                }
                val expected = if (nextLevel != null && nextCount > 0) listOf(nextLevel.name to nextCount) else emptyList()
                if (offers != expected) {
                    val grew = barOfLongerList(capture, journeys.size, offers, next)
                    val said = "the level bar said " + offers.joinToString { "${it.first} +${it.second}" }.ifEmpty { "no +N" } + ", the capture " + expected.joinToString { "${it.first} +${it.second}" }.ifEmpty { "no +N" }
                    if (grew != null) add("plus", false, "$said ($grew)") else add("plus", true, "$said (read right after the capture: a refresh in between can explain it)")
                }
            }

        }
        return out
    }

    /** The order in which selectionPass decides (arrival minute, level, changes, arrival, later departure first). */
    private val passOrder: Comparator<OutrunFacts> = compareBy<OutrunFacts>(
        { Math.floorDiv(it.arrives, 60L) },
        { it.level },
        { it.changeCount },
        { it.arrives },
        { -it.leaves },
    )

    /**
     * [o] beats [j] in every way: leaves no earlier, gets there no later (a minute either way is
     * the same time), no more changes, no tighter level, no more than a minute more on foot, and
     * is better in one of them. No rule of the app may leave such a pair side by side.
     */
    /**
     * rv131 (New York, 11.12.: every column "Fällt aus"): a pair abroad whose columns are all
     * cancelled is a violation, as that is a misread answer far more likely than a network at a
     * standstill. Null where a column goes or the capture cannot be read.
     */
    internal fun allCancelledAbroad(capture: SelectionCaptureFile): SelectionFinding? {
        val journeys = try {
            selectionCaptureOf(capture.text)?.first
        } catch (e: Exception) {
            null
        } ?: return null
        val byId = journeys.associateBy { it.id }
        val shown = try {
            capture.root.getJSONObject("result").getJSONArray("shown").let { array -> (0 until array.length()).mapNotNull { byId[array.getString(it)] } }
        } catch (e: Exception) {
            return null
        }
        if (shown.isEmpty() || shown.any { !it.cancelled }) return null
        return SelectionFinding(capture.file, "cancelled", true, "every column of a pair abroad is cancelled (${shown.size}): " + shown.joinToString(", ") { label(it) })
    }

    /**
     * rv86: why a level bar that says another "+N" than [capture] was of a longer journey list, or null.
     * The walkthrough reads the bar right after the capture; while a search still pages in journeys the
     * bar may show the selection of the list one page further (9 Dec, 03two Risky: bar +6, capture +5,
     * the next capture +7 with 4 journeys more). A list that grew between capture and read is known from
     * "journeysAtRead" (rv86 walkthrough) or, in an older folder, from [next]: another journey list whose
     * "+N" at the bar's level equals or passes what the bar said.
     */
    internal fun barOfLongerList(capture: SelectionCaptureFile, journeys: Int, offers: List<Pair<String, Int>>, next: SelectionCaptureFile?): String? {
        capture.noted["journeysAtRead"]?.toIntOrNull()?.let { atRead ->
            return if (atRead != journeys) "the journey list grew from $journeys to $atRead between capture and read" else null
        }
        val bar = offers.singleOrNull() ?: return null
        next ?: return null
        val (nextJourneys, _) = selectionCaptureOf(next.text) ?: return null
        val (theseJourneys, _) = selectionCaptureOf(capture.text) ?: return null
        if (nextJourneys.map { it.id }.toSet() == theseJourneys.map { it.id }.toSet()) return null
        val result = try { next.root.getJSONObject("result") } catch (e: Exception) { return null }
        if (result.optString("nextLevel") != bar.first || result.optInt("nextCount") < bar.second) return null
        return "the journey list changed by the next capture ${next.file} (${theseJourneys.size} -> ${nextJourneys.size} journeys, +${result.optInt("nextCount")} there)"
    }

    internal fun beatsInEveryWay(o: OutrunFacts, j: OutrunFacts): Boolean {
        if (!o.rival || o.bike != j.bike) return false
        val leaves = o.leaves - j.leaves
        val arrives = j.arrives - o.arrives
        if (leaves < 0 || arrives < 0 || o.changeCount > j.changeCount || o.level > j.level || o.walkSeconds > j.walkSeconds + 60) return false
        return leaves >= 120 || arrives >= 120 || o.changeCount < j.changeCount
    }

    /** The captures of one level held, in order: columns that come back, swap places, and the span of the chart. */
    fun checkSeries(series: List<SelectionCaptureFile>, onReplay: Boolean = true): List<SelectionFinding> {
        if (!onReplay) return checkSeriesOf(series, false)
        // rv127: judged on what this build's replay of each capture shows (with the phone's inputs:
        // its holds and memory); a flicker or swap only the phone had is a note.
        val build = checkSeriesOf(series, true)
        val seen = build.mapTo(HashSet()) { it.file + "\u0000" + it.kind + "\u0000" + it.text }
        val phoneOnly = checkSeriesOf(series, false).filter { it.violation && (it.file + "\u0000" + it.kind + "\u0000" + it.text) !in seen }
            .map { SelectionFinding(it.file, it.kind, false, it.text + " [on the phone only: this build's replay does not show it]") }
        return build + phoneOnly
    }

    private fun checkSeriesOf(series: List<SelectionCaptureFile>, replayed: Boolean): List<SelectionFinding> {
        val out = ArrayList<SelectionFinding>()
        // [inputs]: the journeys (their ids hold their times) and the departures boards; where they are the same
        // in two captures, nothing but the clock and the session's memory can have changed the columns.
        class Seen(val file: String, val keys: List<String>, val byKey: Map<String, Journey>, val now: OffsetDateTime?, val span: Long?, val room: Boolean, val inputs: Pair<Set<String>, String>)
        val seen = series.mapNotNull { capture ->
            val (journeys, args) = selectionCaptureOf(capture.text) ?: return@mapNotNull null
            val byId = journeys.associateBy { it.id }
            val root = capture.root
            val again = if (replayed && root.optInt("detail") == SELECTION_CAPTURE_FULL) {
                ChangeRatings.clear()
                ChangeCapMemory.clear()
                sessionReplay(capture.text)?.first
            } else {
                null
            }
            val shown = again?.shown?.mapNotNull { byId[it.id] }
                ?: root.getJSONObject("result").getJSONArray("shown").let { array -> (0 until array.length()).mapNotNull { byId[array.getString(it)] } }
            val list = root.getJSONArray("journeys")
            val room = again?.earlierStarts?.isNotEmpty() ?: (0 until list.length()).any { list.getJSONObject(it).optString("earlierStart").isNotEmpty() }
            val ends = shown.map { it.arrival.toEpochSecond() }
            // rv87: from where the axis starts (see ChartSpan.kt, as for a search from now) to the last arrival.
            val span = if (shown.isEmpty()) null else {
                // In minutes from the first departure (epoch minutes do not fit a Float exactly).
                val first = shown.minOf { it.departure.toEpochSecond() }
                val now = args.now?.let { (it.toEpochSecond() - first) / 60f } ?: 0f
                val start = chartWindowStart(0f, now, chartStartJoinsNow(0f, now, timed = false))
                (((ends.maxOrNull() ?: first) - first) / 60f - start).toLong()
            }
            val inputs = journeys.mapTo(HashSet()) { journey -> journey.id + journey.legs.joinToString("") { "|" + it.departure.toEpochSecond() + ">" + it.arrival.toEpochSecond() + (if (it.cancelled) "x" else "") } } to (root.optJSONObject("boards")?.toString() ?: "") + (root.optJSONObject("pages")?.toString() ?: "")
            Seen(capture.file, shown.map { journeyStableKey(it) }, shown.associateBy { journeyStableKey(it) }, args.now, span, room, inputs)
        }
        // A column shown, then gone, then shown again: once per column, at the first capture without it.
        for (key in seen.flatMap { it.keys }.distinct()) {
            val first = seen.indexOfFirst { key in it.keys }
            val gone = (first + 1 until seen.size).firstOrNull { key !in seen[it].keys } ?: continue
            val back = (gone + 1 until seen.size).firstOrNull { key in seen[it].keys } ?: continue
            // Without any change of the journeys or boards from the first to the last of the three, it is the
            // selection's own unrest (a violation); with live times or boards changing a note (the session
            // damps that, see SelectionSession, but may let it through).
            val same = (first until back).all { seen[it].inputs == seen[it + 1].inputs }
            val journey = seen[back].byKey.getValue(key)
            out += SelectionFinding(seen[gone].file, "flicker", same, "${label(journey)} was shown in ${seen[first].file}, gone here, back in ${seen[back].file}" + if (same) " (the journeys and boards did not change)" else " (live times or boards changed meanwhile)")
        }
        for ((a, b) in seen.zipWithNext()) {
            val common = a.keys.filter { it in b.keys }
            val inB = common.sortedBy { b.keys.indexOf(it) }
            if (common != inB) {
                val moved = common.filter { key -> a.byKey.getValue(key).departure == b.byKey.getValue(key).departure && a.byKey.getValue(key).arrival == b.byKey.getValue(key).arrival }
                val steady = common.filter { it in moved } == inB.filter { it in moved }
                out += SelectionFinding(b.file, "order", !steady, "the columns changed places against ${a.file}" + if (steady) " (only columns whose times changed)" else " although their times stayed")
            }
            val gone = a.keys.filter { it !in b.keys }.map { a.byKey.getValue(it) }.filter { b.now == null || !it.departure.isBefore(b.now) }
            if (gone.isNotEmpty()) out += SelectionFinding(b.file, "went", false, "gone before leaving: " + gone.joinToString(", ") { label(it) })
            if (a.span != null && b.span != null && (kotlin.math.abs(a.span - b.span) >= 10 || a.room != b.room)) {
                out += SelectionFinding(b.file, "height", false, "the chart spans ${b.span} min (was ${a.span})" + if (a.room != b.room) ", the room of the earlier-start hint " + (if (b.room) "came" else "went") else "")
            }
        }
        return out
    }

    /** rv86: each capture of a level held to the one after it (by pair, level and number). */
    internal fun nextInSeries(captures: List<SelectionCaptureFile>): Map<String, SelectionCaptureFile> =
        captures.filter { it.kind == "held" }.groupBy { it.pair to it.level }.values.flatMap { group ->
            group.sortedBy { it.n.toIntOrNull() ?: 0 }.zipWithNext().map { (a, b) -> a.file to b }
        }.toMap()

    /** rv115: how the run picked its pairs, from the walkthrough's report.json in [dir]. */
    fun runInfo(dir: File): SelectionRunInfo {
        val file = File(dir, "report.json").takeIf { it.isFile } ?: return SelectionRunInfo()
        val root = try { JSONObject(file.readText()) } catch (e: Exception) { return SelectionRunInfo() }
        fun list(key: String): List<String> = root.optJSONArray(key)?.let { array -> (0 until array.length()).map { array.optString(it) } }.orEmpty()
        return SelectionRunInfo(
            root.optString("mode").takeIf { it.isNotEmpty() },
            root.optString("runDate").takeIf { it.isNotEmpty() },
            list("pairs"),
            list("poolPick"),
            list("worldPairs").toSet(),
        )
    }

    /** The report of [dir] as Markdown (one line per pair and level, then every finding; rv115: the pool's pairs apart). */
    fun report(dir: File, captures: List<SelectionCaptureFile> = read(dir), info: SelectionRunInfo = runInfo(dir), onReplay: Boolean = true): String {
        val findings = LinkedHashMap<String, MutableList<SelectionFinding>>()
        val nextOf = nextInSeries(captures)
        for (capture in captures) {
            val world = capture.pair in info.worldPairs
            findings.getOrPut(capture.file) { ArrayList() } += try {
                checkCapture(capture, nextOf[capture.file], world, onReplay)
            } catch (e: Exception) {
                // rv115: one capture the analysis cannot read no longer ends the whole report.
                listOf(SelectionFinding(capture.file, "unreadable", true, "the analysis could not read the capture: $e"))
            }
        }
        val groups = captures.groupBy { (it.pair) to (it.level?.name ?: "?") }
        for ((_, group) in groups) {
            val held = group.filter { it.kind == "held" }.sortedBy { it.n.toIntOrNull() ?: 0 }
            if (held.size > 1) {
                val series = try { checkSeries(held, onReplay) } catch (e: Exception) { listOf(SelectionFinding(held.first().file, "unreadable", held.first().pair !in info.worldPairs, "the series could not be read: $e")) }
                for (finding in series) findings.getOrPut(finding.file) { ArrayList() } += finding
            }
        }
        val text = StringBuilder("# Selection check\n\n")
        text.append("- folder: ").append(dir.path).append('\n')
        text.append("- judged: ").append(if (onReplay) "on this build's replay of each capture (a replay that differs from the phone is a note)" else "on the phone's captures (a replay that differs is a violation)").append('\n')
        text.append("- captures: ").append(captures.size).append(", pairs: ").append(captures.map { it.pair }.distinct().size).append('\n')
        val violations = findings.values.sumOf { list -> list.count { it.violation } }
        text.append("- violations: ").append(violations).append(", notes: ").append(findings.values.sumOf { list -> list.count { !it.violation } }).append('\n')
        val byFile = captures.associateBy { it.file }
        fun inPool(file: String) = byFile[file]?.pair?.let(::isPoolPair) == true
        val poolFindings = findings.filterKeys(::inPool).values.flatten()
        if (info.mode != null || info.poolPick.isNotEmpty() || poolFindings.isNotEmpty() || captures.any { isPoolPair(it.pair) }) {
            text.append("- run: ").append(info.mode ?: "?").append(info.runDate?.let { ", $it" } ?: "")
                .append(", pool pick: ").append(info.poolPick.joinToString(", ").ifEmpty { "none" }).append('\n')
            text.append("- fixed pairs: violations ").append(findings.filterKeys { !inPool(it) }.values.sumOf { list -> list.count { it.violation } })
                .append(", notes ").append(findings.filterKeys { !inPool(it) }.values.sumOf { list -> list.count { !it.violation } })
                .append("; pool pairs: violations ").append(poolFindings.count { it.violation }).append(", notes ").append(poolFindings.count { !it.violation }).append('\n')
        }
        if (info.worldPairs.isNotEmpty()) text.append("- pairs abroad (Transitous only; times below in Berlin time): ").append(info.worldPairs.sorted().joinToString(", ")).append('\n')
        text.append('\n')
        val sorted = groups.entries.sortedWith(compareBy({ it.key.first }, { TransferComfort.entries.indexOfFirst { level -> level.name == it.key.second } }))
        val (fixedRows, poolRows) = sorted.partition { !isPoolPair(it.key.first) }
        for ((pool, rows) in listOf(false to fixedRows, true to poolRows)) {
            if (rows.isEmpty()) continue
            if (pool) text.append("\n### Pool pairs\n\n")
            text.append("| pair | level | captures | columns | violations | notes | screenshots |\n|---|---|---|---|---|---|---|\n")
            for ((key, group) in rows) {
                val columns = group.mapNotNull { capture -> try { capture.root.getJSONObject("result").getJSONArray("shown").length() } catch (e: Exception) { null } }
                val all = group.flatMap { findings[it.file].orEmpty() }
                val kinds = { list: List<SelectionFinding> -> list.groupingBy { it.kind }.eachCount().entries.joinToString(", ") { "${it.key} ${it.value}" } }
                text.append("| ").append(key.first).append(" | ").append(key.second).append(" | ").append(group.joinToString(" ") { it.n })
                    .append(" | ").append(if (columns.isEmpty()) "-" else "${columns.minOrNull()}-${columns.maxOrNull()}")
                    .append(" | ").append(all.count { it.violation }.let { if (it == 0) "0" else "**$it** (" + kinds(all.filter { f -> f.violation }) + ")" })
                    .append(" | ").append(all.count { !it.violation }.let { if (it == 0) "0" else "$it (" + kinds(all.filter { f -> !f.violation }) + ")" })
                    .append(" | ").append(group.mapNotNull { it.screenshot }.joinToString(" ")).append(" |\n")
            }
        }
        for (pool in listOf(false, true)) for (violation in listOf(true, false)) {
            val list = findings.entries.filter { inPool(it.key) == pool }.flatMap { (file, list) -> list.filter { it.violation == violation }.map { file to it } }
            if (list.isEmpty()) continue
            text.append("\n## ").append(if (pool) "Pool pairs: " else "").append(if (violation) (if (pool) "violations" else "Violations") else (if (pool) "notes" else "Notes")).append("\n\n")
            for ((file, finding) in list) {
                val capture = byFile[file]
                val picture = capture?.screenshot ?: captures.firstOrNull { it.pair == capture?.pair && it.level == capture?.level && it.screenshot != null }?.screenshot
                text.append("- `").append(file).append("` ").append(finding.kind).append(": ").append(finding.text)
                if (picture != null) text.append(" (screenshot ").append(picture).append(')')
                text.append('\n')
            }
        }
        return text.toString()
    }

    /**
     * [capture] made anew by this code from its inputs (the fixtures' test): the same journeys,
     * level, memory and boards, the selection of now. What the walkthrough read off the screen
     * stays out (it was of the selection then).
     */
    fun recaptured(capture: SelectionCaptureFile): SelectionCaptureFile {
        val (journeys, args) = selectionCaptureOf(capture.text) ?: return capture
        ChangeRatings.clear()
        ChangeCapMemory.clear()
        val request = capture.root.optJSONObject("request")
        val text = selectionCaptureJson(journeys, args, request?.optString("from"), request?.optString("to"), capture.root.optString("label"))
        return SelectionCaptureFile(capture.file, text, capture.noted - "levelTexts")
    }

    /** All violations of [captures] (the fixtures' test). */
    fun violations(captures: List<SelectionCaptureFile>, onReplay: Boolean = true): List<SelectionFinding> =
        nextInSeries(captures).let { nextOf -> captures.flatMap { checkCapture(it, nextOf[it.file], onReplay = onReplay) } }.filter { it.violation } +
            captures.groupBy { it.pair to it.level }.values.flatMap { group -> checkSeries(group.filter { it.kind == "held" }.sortedBy { it.n.toIntOrNull() ?: 0 }, onReplay) }.filter { it.violation }
}

/**
 * rv127: this build's replay of the capture [text] (see selectionCaptureReplay) as the session shows
 * it: a column the hole guard shows, or one an earlier start is folded into, waits no time as one
 * new to the screen (selectionRepairs, as SelectionSession runs the selection again without them).
 * The phone captured after that step; where the logic changed since, the replay needs it too.
 */
internal fun sessionReplay(text: String): Pair<JourneySelection, Map<String, String>>? {
    val first = selectionCaptureReplay(text) ?: return null
    val (journeys, args) = selectionCaptureOf(text) ?: return first
    val atOnce = selectionRepairs(first.first, journeys, args.now)
    if (atOnce.isEmpty()) return first
    val root = JSONObject(selectionCaptureUnzipped(text))
    root.put("exclude", org.json.JSONArray(args.exclude.filter { it !in atOnce }.sorted()))
    return selectionCaptureReplay(root.toString()) ?: first
}

/**
 * rv86: where the analysis of [dir] goes: [asked], or "sc-report.md" in the folder. Never the
 * walkthrough's own report.md there (9 Dec: the call with report.md as its second argument
 * overwrote it): null, the caller refuses.
 */
fun selectionReportTarget(dir: File, asked: String?): File? {
    val target = asked?.let { File(it) } ?: File(dir, "sc-report.md")
    val own = File(dir, "report.md")
    val same = target.absoluteFile.normalize() == own.absoluteFile.normalize() ||
        (target.exists() && own.exists() && target.canonicalFile == own.canonicalFile)
    return if (same) null else target
}

/**
 * The analysis on the command line: <folder> [report file, default <folder>/sc-report.md]; "-" for
 * the screen. rv127: "--phone" judges the phone's captures (for captures of this very build: a
 * replay that differs is then a violation); by default the rules judge this build's replay.
 */
fun main(argv: Array<String>) {
    val onReplay = "--phone" !in argv
    val args = argv.filter { it != "--phone" }
    val dir = File(args.firstOrNull() ?: ".")
    val asked = args.getOrNull(1)
    if (asked == "-") {
        println(SelectionCheck.report(dir, onReplay = onReplay))
        return
    }
    val target = selectionReportTarget(dir, asked)
    if (target == null) {
        System.err.println("refused: ${File(dir, "report.md")} is the walkthrough's report; the analysis goes to ${File(dir, "sc-report.md")} (or name another file)")
        kotlin.system.exitProcess(2)
    }
    target.writeText(SelectionCheck.report(dir, onReplay = onReplay))
    println("selection check of $dir -> $target")
}
