package io.github.jnbp.nextstop.walkthrough

import io.github.jnbp.nextstop.data.TransferComfort
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.zip.GZIPOutputStream

/*
 * r66: what part 2 of the walkthrough, the selection check, searches and how it keeps what it
 * captured (docs/ui-walkthrough.md, "Selection check"). The steps are in UiWalkthroughTest
 * (selectionCheck), which drives the app; the analysis runs afterwards on a computer
 * (SelectionCheck in the unit tests).
 */

/*
 * The eleven fixed pairs: every run searches them, unchanged (ids, order, levels held), so runs
 * stay comparable. rv115: SelectionPair, the pool of further pairs and how a run picks among them
 * are in SelectionPool.kt (app/src/selectionPlan, shared with the unit tests).
 */
internal val SELECTION_PAIRS = listOf(
    SelectionPair("01direct", "a direct ride (S-Bahn across the city)", "S Erkner", "Erkner", "S Westkreuz", "Westkreuz"),
    SelectionPair("02su", "one change between S-Bahn and U-Bahn", "S Grünau", "Grünau", "U Hermannplatz", "Hermannplatz"),
    SelectionPair("03two", "two changes", "U Rudow", "Rudow", "S Pankow-Heinersdorf", "Heinersdorf"),
    SelectionPair("04bustram", "bus and tram", "Rathaus Köpenick", "Rathaus Köpenick", "S Hohenschönhausen", "Hohenschönhausen"),
    SelectionPair("05lowfreq", "a line every 20 minutes (tram to the city's edge)", "S Köpenick", "Köpenick", "Alt-Schmöckwitz", "Schmöckwitz"),
    SelectionPair("06longdist", "a regional or long-distance train and the S-Bahn", "S Bernau", "Bernau", "Frankfurt (Oder)", "Frankfurt (Oder)"),
    // rv72: a long-distance train with a change at its far end (a delay there breaks the change: the chart repairs it).
    // rv78: the search lists the station as "S+U Berlin Hauptbahnhof" (the run of 9 Dec found no "Berlin Hbf"):
    // typed as listed, like the other pairs, so the stop row with exactly that name is taken.
    SelectionPair("11dresden", "a long-distance train with a change at the far end (Berlin Hbf to central Dresden)", "S+U Berlin Hauptbahnhof", "Berlin Hauptbahnhof", "Dresden Postplatz", "Postplatz"),
    SelectionPair("07walk", "one stop, with a walk as the alternative", "S+U Alexanderplatz", "Alexanderplatz", "S Hackescher Markt", "Hackescher Markt"),
    SelectionPair("08ostkreuz", "a change at Ostkreuz", "S Rummelsburg", "Rummelsburg", "S+U Frankfurter Allee", "Frankfurter Allee"),
    SelectionPair("09suburb", "Potsdam to Spandau", "S Potsdam Hauptbahnhof", "Potsdam", "S+U Rathaus Spandau", "Rathaus Spandau"),
    SelectionPair("10sev", "a branch line often served by replacement buses (S47)", "S Spindlersfeld", "Spindlersfeld", "S Schöneweide", "Schöneweide"),
)

/**
 * rv72: the search an hour later waits this long for its answer (a selection of journeys an hour
 * later) and at most [SELECTION_LATER_CHART_MILLIS] for its chart. No answer at all is a stalled
 * network (the provider or the connection): the step is skipped and says so, it is no failure of
 * the app, and the run goes on 35 s sooner (the live check of 8 Dec waited 60 s for it).
 */
internal const val SELECTION_LATER_ANSWER_MILLIS = 25_000L
internal const val SELECTION_LATER_CHART_MILLIS = 60_000L

/** What the wait for the search an hour later sees after [elapsed] ms: its [answered] selection and whether its chart is [ready]. */
internal enum class LaterWait { Ready, Wait, Network, NoChart }

internal fun laterWait(elapsed: Long, answered: Boolean, ready: Boolean): LaterWait = when {
    ready -> LaterWait.Ready
    !answered && elapsed >= SELECTION_LATER_ANSWER_MILLIS -> LaterWait.Network
    elapsed >= SELECTION_LATER_CHART_MILLIS -> LaterWait.NoChart
    else -> LaterWait.Wait
}

/**
 * Captures per level held: six. rv138: no longer 20 s apart over 100 s (the connections loaded
 * fresh times every 30 s, so captures repeated the same data), but by the refresh rounds, which
 * the check runs at their shortest pace ([SELECTION_REFRESH_MILLIS], debug builds): the first
 * capture at once, then right after each of [SELECTION_HELD_ROUNDS] rounds and one between two
 * rounds (see heldCaptureAfterRound). As many rounds as the 100 s had, in about 50 s.
 */
internal const val SELECTION_CAPTURES = 6
internal const val SELECTION_HELD_ROUNDS = 3

/** The pace of the refresh rounds the check asks for (JourneyRefreshPace.walkthrough), and the app's own. */
internal const val SELECTION_REFRESH_MILLIS = 15_000L
internal const val SELECTION_APP_REFRESH_MILLIS = 30_000L

/** How long a held level waits for the next round: the app's own pace and a round of eight journeys (a release build ignores the faster pace). */
internal const val SELECTION_ROUND_WAIT_MILLIS = 45_000L

/** After a round: the selection is captured once it has rested this long (at most [SELECTION_SETTLE_MOST_MILLIS]). */
internal const val SELECTION_SETTLE_QUIET_MILLIS = 1_000L
internal const val SELECTION_SETTLE_MOST_MILLIS = 4_000L

/** The capture between two rounds comes this long after the one before (rounds are about 15 s apart). */
internal const val SELECTION_BETWEEN_ROUNDS_MILLIS = 6_000L

/** Where no round ends (no refresh runs): the rest of the captures this far apart. */
internal const val SELECTION_UNPACED_EVERY_MILLIS = 10_000L

/** The search an hour later: captured once its selection rested this long with the boards of rule 3 in, at most as long as the fixed pause before (6 s). */
internal const val SELECTION_LATER_QUIET_MILLIS = 1_500L
internal const val SELECTION_LATER_SETTLE_MILLIS = 6_000L

/** True where the [n]-th capture of a level held waits for a refresh round (2, 4, 6); the others (3, 5) come between two rounds. */
internal fun heldCaptureAfterRound(n: Int): Boolean = n > 1 && n % 2 == 0

/** The level as it stands in the file names: "relaxed" … "veryrisky". */
internal fun levelFileName(level: TransferComfort): String = level.name.lowercase()

/** The name of a capture file without its ending: "sel-01direct-normal-3", "sel-01direct-normal-later". */
internal fun captureName(pair: SelectionPair, level: TransferComfort, n: String): String = "sel-" + pair.id + "-" + levelFileName(level) + "-" + n

/**
 * The level held for a while for [pair] (the [index]-th): the levels in turn, so ten pairs hold
 * every level two or three times; the others get one capture each. Pairs of the pool: poolHeldLevel.
 */
internal fun heldLevel(index: Int): TransferComfort = TransferComfort.entries[index % TransferComfort.entries.size]

/** [json] as a capture file holds it: gzip, Base64, with the prefix of a zipped capture ("NSGZ1:", see SelectionCapture.kt). */
internal fun zippedCapture(json: String): String {
    val bytes = ByteArrayOutputStream()
    GZIPOutputStream(bytes).use { it.write(json.toByteArray(Charsets.UTF_8)) }
    return "NSGZ1:" + Base64.getEncoder().encodeToString(bytes.toByteArray())
}

/**
 * manifest.tsv of the selection check: one line per capture, what the screen showed beside it
 * (the analysis compares the "+N" of the level bar with the capture and names the screenshots).
 */
internal class SelectionManifest(private val file: File) {
    init {
        file.writeText(COLUMNS.joinToString("\t") + "\n")
    }

    fun add(values: Map<String, Any?>) {
        val line = COLUMNS.joinToString("\t") { key -> values[key]?.toString().orEmpty().replace('\t', ' ').replace('\n', ' ') }
        file.appendText(line + "\n")
    }

    companion object {
        val COLUMNS = listOf(
            "file", "pair", "what", "level", "n", "kind", "at", "secondsSinceLevel", "columns", "levelTexts", "levelOffers", "earlierStartHints", "screenshot", "from", "to", "note",
            "journeysAtRead", "barReads", "refreshRounds",
        )
    }
}
