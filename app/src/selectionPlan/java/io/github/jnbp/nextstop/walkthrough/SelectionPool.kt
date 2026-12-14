package io.github.jnbp.nextstop.walkthrough

import io.github.jnbp.nextstop.data.TransferComfort
import java.time.LocalDate

/*
 * rv115: the pairs of the selection check and how a run picks them (docs/ui-walkthrough.md,
 * "Selection check", "Which pairs"). Shared by the walkthrough (androidTest), which searches them,
 * and the unit tests, which check the picking: this folder is a source folder of both
 * (app/build.gradle.kts). Nothing here touches Android.
 *
 * The eleven fixed pairs (SELECTION_PAIRS in SelectionCheckPlan.kt) run every time, unchanged, so
 * runs stay comparable. Beside them a pool of further pairs: a run takes three of them, picked by
 * the date of the run, so that successive days go through the whole pool ("wide" takes all).
 */

/**
 * A search of the selection check: [id] names its files ("sel-<id>-<level>-<n>.nsgz"), [what] the
 * case it stands for; each end typed as the walkthrough types it (the query, and the word a
 * result has to hold). Well-known stations far apart from each other, chosen for the kind of
 * journey they give, not for anyone's way. [world]: outside the networks with station data in the
 * app (only Transitous answers): the analysis judges what needs station data there as a note.
 */
internal class SelectionPair(
    val id: String,
    val what: String,
    val fromQuery: String,
    val fromWord: String,
    val toQuery: String,
    val toWord: String,
    val world: Boolean = false,
)

/**
 * rv115: the pool. Ids "p" + number + a word; never a "-" (the analysis splits file names at it).
 * Each end typed as the search lists it, so the stop row with exactly that name is taken (or,
 * failing that, the row holding every longer word of the query): stops of Berlin as the VBB names
 * them without "Bhf" and "(Berlin)", stops of Brandenburg as "Town, Stop", and far places with
 * their town typed in front ("Paris Gare de Lyon", not "Gare de Lyon"): the search lists places
 * near the region first and keeps a far one where the text names its town (rv114). La Défense lies
 * outside Paris (no "Paris" in its places): typed alone, a name no place of the region holds.
 *
 * In three groups of eight (Berlin; Brandenburg and long distance; far trains and the world): the
 * picking (selectionPoolPick) takes one pair of each group a day.
 */
internal val SELECTION_POOL = listOf(
    // Berlin, other districts and kinds of ride.
    SelectionPair("p01spandau", "Spandau to Reinickendorf (bus or U-Bahn across the north-west)", "S Spandau", "Spandau", "U Alt-Tegel", "Alt-Tegel"),
    SelectionPair("p02frohnau", "the north edge to the Ring (S-Bahn, a line every 20 minutes out there)", "S Frohnau", "Frohnau", "S+U Gesundbrunnen", "Gesundbrunnen"),
    SelectionPair("p03marzahn", "Marzahn to Wuhletal (tram and bus against the S-Bahn)", "S Marzahn", "Marzahn", "S+U Wuhletal", "Wuhletal"),
    SelectionPair("p04u5", "the U5 end to end, staying seated (Hönow to the main station)", "U Hönow", "Hönow", "S+U Berlin Hauptbahnhof", "Berlin Hauptbahnhof"),
    SelectionPair("p05u8", "the U8 end to end, staying seated (Wittenau to Hermannstraße)", "S+U Wittenau", "Wittenau", "S+U Hermannstr.", "Hermannstr"),
    SelectionPair("p06tram", "Köpenick by tram (Friedrichshagen to Adlershof)", "S Friedrichshagen", "Friedrichshagen", "S Adlershof", "Adlershof"),
    SelectionPair("p07wannsee", "the south-west edge (bus or S-Bahn and U-Bahn)", "S Wannsee", "Wannsee", "U Krumme Lanke", "Krumme Lanke"),
    SelectionPair("p08s7", "the S7 end to end, staying seated (Ahrensfelde to Potsdam)", "S Ahrensfelde", "Ahrensfelde", "S Potsdam Hauptbahnhof", "Potsdam"),
    // Brandenburg's regional trains, the airport, long distance from Berlin.
    SelectionPair("p09stadtbahn", "the Stadtbahn: S-Bahn against regional trains on the same tracks", "S Ostbahnhof", "Ostbahnhof", "S+U Zoologischer Garten", "Zoologischer Garten"),
    SelectionPair("p10cottbus", "a regional or long-distance train to Cottbus", "S+U Berlin Hauptbahnhof", "Berlin Hauptbahnhof", "Cottbus, Hauptbahnhof", "Cottbus"),
    SelectionPair("p11ffo", "the RE1 to Frankfurt (Oder)", "S Ostkreuz", "Ostkreuz", "Frankfurt (Oder), Bahnhof", "Frankfurt (Oder)"),
    SelectionPair("p12brb", "Potsdam to Brandenburg an der Havel (regional train)", "S Potsdam Hauptbahnhof", "Potsdam", "Brandenburg Hauptbahnhof", "Brandenburg"),
    SelectionPair("p13ber", "the airport BER to Spandau (airport train or S-Bahn, a change)", "Flughafen BER", "Flughafen BER", "S Spandau", "Spandau"),
    SelectionPair("p14luebben", "a regional train every hour (Königs Wusterhausen to Lübben)", "S Königs Wusterhausen", "Königs Wusterhausen", "Lübben, Bahnhof", "Lübben"),
    SelectionPair("p15leipzig", "an ICE to Leipzig", "S+U Berlin Hauptbahnhof", "Berlin Hauptbahnhof", "Leipzig Hbf", "Leipzig"),
    SelectionPair("p16hamburg", "an ICE or IC from Spandau to Hamburg", "S Spandau", "Spandau", "Hamburg Hbf", "Hamburg"),
    // Trains abroad whose kind is looked up (EC, RJ, EIC), and the world through Transitous alone.
    SelectionPair("p17dresden", "an EC or IC to Dresden", "S+U Gesundbrunnen", "Gesundbrunnen", "Dresden Hbf", "Dresden"),
    SelectionPair("p18prague", "an EC or RJ to Prague", "S+U Berlin Hauptbahnhof", "Berlin Hauptbahnhof", "Praha hl.n.", "Praha"),
    SelectionPair("p19warsaw", "an EC or EIC to Warsaw", "S Ostbahnhof", "Ostbahnhof", "Warszawa Centralna", "Warszawa"),
    SelectionPair("p20paris", "Paris: RER across the city (Transitous)", "Paris Gare de Lyon", "Gare de Lyon", "La Défense", "Défense", world = true),
    SelectionPair("p21wien", "Vienna: S-Bahn or U-Bahn across the city (Transitous)", "Wien Westbahnhof", "Westbahnhof", "Wien Praterstern", "Praterstern", world = true),
    SelectionPair("p22zurich", "Zurich: main station to the airport (Transitous)", "Zürich HB", "Zürich HB", "Zürich Flughafen", "Flughafen", world = true),
    SelectionPair("p23tokyo", "Tokyo: Tokyo station to Shinjuku (Transitous)", "Tokyo Station", "Tokyo", "Shinjuku Station", "Shinjuku", world = true),
    SelectionPair("p24nyc", "New York: Penn Station to Grand Central (Transitous)", "New York Penn Station", "Penn Station", "New York Grand Central", "Grand Central", world = true),
)

/** How many pairs of the pool a run of the day takes beside the fixed ones. */
internal const val SELECTION_POOL_PER_DAY = 3

/**
 * The pairs of the pool (indices) that a run on [date] takes: [count] of [size], one from each
 * of [count] equal parts of the pool (with 24 and 3: i, i + 8, i + 16), the part's place moving
 * on by one a day. So every pair comes once in size / count days (eight), and a day mixes the
 * groups of the pool. By the day since 1970, not the day of the year: no jump at New Year.
 */
internal fun selectionPoolPick(date: LocalDate, size: Int = SELECTION_POOL.size, count: Int = SELECTION_POOL_PER_DAY): List<Int> {
    if (size <= 0 || count <= 0) return emptyList()
    val take = minOf(count, size)
    val stride = (size + take - 1) / take
    val day = Math.floorMod(date.toEpochDay(), stride.toLong()).toInt()
    return (0 until take).map { day + it * stride }.filter { it < size }
}

/**
 * The level the [index]-th pair of the pool holds for 100 s: always the same for a pair (its runs
 * stay comparable), and the pairs one day picks hold different levels: the group's place in
 * the pool plus the group, so 0, 8 and 16 hold the 1st, 2nd and 3rd level, 1, 9, 17 the 2nd, 3rd
 * and 4th. Over the pool each level is held as often (six times with 24 pairs).
 */
internal fun poolHeldLevel(index: Int, size: Int = SELECTION_POOL.size, count: Int = SELECTION_POOL_PER_DAY): TransferComfort {
    val take = minOf(count, size).coerceAtLeast(1)
    val stride = ((size + take - 1) / take).coerceAtLeast(1)
    val levels = TransferComfort.entries
    return levels[(index % stride + index / stride) % levels.size]
}

/** What the run was asked for: -Pnextstop.selection (selectionChoice). */
internal sealed class SelectionChoice {
    /** The fixed pairs and three of the pool by the date (the default). */
    object Day : SelectionChoice()

    /** The fixed pairs only, as before the pool. */
    object Fixed : SelectionChoice()

    /** The fixed pairs and the whole pool (before a release). */
    object Wide : SelectionChoice()

    /** The pairs named, fixed or of the pool, in the order of the plan. */
    class Pairs(val ids: List<String>) : SelectionChoice()
}

/**
 * -Pnextstop.selection (the argument nextstopSelection): nothing, "day" or "default" (the day's
 * run), "fixed", "wide", or "pairs:<id>,<id>". [legacyPairs]: the older
 * -Pnextstop.selection.pairs, the same as "pairs:". Null for a value it does not know, or for
 * both properties naming pairs in two ways.
 */
internal fun selectionChoice(value: String?, legacyPairs: String? = null): SelectionChoice? {
    fun ids(text: String) = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val legacy = legacyPairs?.let(::ids).orEmpty()
    val v = value?.trim().orEmpty()
    val asked: SelectionChoice = when {
        v.isEmpty() || v.equals("day", true) || v.equals("default", true) -> SelectionChoice.Day
        v.equals("fixed", true) -> SelectionChoice.Fixed
        v.equals("wide", true) -> SelectionChoice.Wide
        v.startsWith("pairs:", true) -> ids(v.substring("pairs:".length)).takeIf { it.isNotEmpty() }?.let { SelectionChoice.Pairs(it) } ?: return null
        else -> return null
    }
    if (legacy.isEmpty()) return asked
    return if (asked === SelectionChoice.Day) SelectionChoice.Pairs(legacy) else null
}

/** A run's pairs: in order, each with the level it holds; [poolPick] the ids of the pool among them. */
internal class SelectionRun(val mode: String, val pairs: List<SelectionPair>, val held: Map<String, TransferComfort>, val poolPick: List<String>, val unknown: List<String>)

/**
 * The pairs a run of [choice] on [date] searches: the fixed ones ([fixed], each holding
 * heldLevel of its place there, as always) first, then those of the [pool] (poolHeldLevel).
 * [unknown]: ids named that are no pair.
 */
internal fun selectionRun(
    choice: SelectionChoice,
    date: LocalDate,
    fixed: List<SelectionPair>,
    pool: List<SelectionPair> = SELECTION_POOL,
    fixedHeld: (Int) -> TransferComfort,
): SelectionRun {
    val poolIndices: List<Int>
    val fixedOnes: List<SelectionPair>
    var unknown = emptyList<String>()
    val mode: String
    when (choice) {
        SelectionChoice.Day -> { mode = "day"; fixedOnes = fixed; poolIndices = selectionPoolPick(date, pool.size) }
        SelectionChoice.Fixed -> { mode = "fixed"; fixedOnes = fixed; poolIndices = emptyList() }
        SelectionChoice.Wide -> { mode = "wide"; fixedOnes = fixed; poolIndices = pool.indices.toList() }
        is SelectionChoice.Pairs -> {
            mode = "pairs"
            fixedOnes = fixed.filter { it.id in choice.ids }
            poolIndices = pool.indices.filter { pool[it].id in choice.ids }
            unknown = choice.ids.filter { id -> fixed.none { it.id == id } && pool.none { it.id == id } }
        }
    }
    val held = LinkedHashMap<String, TransferComfort>()
    fixedOnes.forEach { held[it.id] = fixedHeld(fixed.indexOf(it)) }
    poolIndices.forEach { held[pool[it].id] = poolHeldLevel(it, pool.size) }
    val picked = poolIndices.map { pool[it] }
    return SelectionRun(mode, fixedOnes + picked, held, picked.map { it.id }, unknown)
}

/**
 * The time limit of a run of [pairs] pairs (ms): the 30 min the eleven fixed pairs always had
 * (100 with every level held), and 165 s (460) for each pair beyond them. A pair took 145 to
 * 155 s in the run of 11 Dec (search 20 s, levels 114 s, an hour later 10 s); a far search may
 * take longer. At most [hard] less 5 min (the test's own timeout).
 */
internal fun selectionLimitMillis(pairs: Int, full: Boolean, hard: Long): Long {
    val perPair = if (full) 460_000L else 165_000L
    val base = if (full) 100 * 60_000L else 30 * 60_000L
    return minOf(base + maxOf(0, pairs - 11) * perPair, hard - 5 * 60_000L)
}
