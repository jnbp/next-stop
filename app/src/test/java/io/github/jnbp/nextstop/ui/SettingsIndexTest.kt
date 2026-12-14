package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The index of the settings search (ui/SettingsIndex.kt) against the rows of the settings, both
 * read as text: the rows are Compose calls without a registry, so this is what keeps the index
 * from falling behind them. A new row of the settings fails here until it has an entry.
 */
class SettingsIndexTest {
    private val main: File = listOf("src/main", "app/src/main").map(::File).first { it.isDirectory }
    private val sources: Map<String, String> = File(main, "java").walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .associate { it.name to it.readText() }
    private val index: String = sources.getValue("SettingsIndex.kt")

    private fun strings(folder: String): Set<String> = File(main, "res/$folder").listFiles().orEmpty()
        .filter { it.name.startsWith("strings") }
        .flatMap { Regex("<string name=\"(\\w+)\"").findAll(it.readText()).map { m -> m.groupValues[1] } }
        .toSet()

    /** A row of the index: where it lives, its title and what it shows under. */
    private class Entry(val place: String, val title: String, val text: String?, val keywords: String, val under: String?)

    private val entries: List<Entry> = run {
        var place = ""
        val row = Regex("""^\s*row\(R\.string\.(\w+), (?:R\.string\.(\w+)|0), "([^"]*)"(?:, under = R\.string\.(\w+))?""")
        index.lines().mapNotNull { line ->
            Regex("""^\s*place\(SettingPlace\.(\w+)""").find(line)?.let { place = it.groupValues[1] }
            row.find(line)?.let { Entry(place, it.groupValues[1], it.groupValues[2].ifEmpty { null }, it.groupValues[3], it.groupValues[4].ifEmpty { null }) }
        }
    }

    // The titles of the categories: each is an entry of its own (the header is found and jumped to).
    private val categoryTitles: Set<String> =
        Regex("""^\s+[A-Z_]+\(SettingsCategoryId\.\w+, R\.string\.(\w+)\)""", RegexOption.MULTILINE).findAll(index).map { it.groupValues[1] }.toSet()

    /** A top-level function of a source file: its name, its parameters and its body. */
    private class Fun(val file: String, val name: String, val head: String, val body: String)

    private val functions: List<Fun> = sources.flatMap { (file, text) ->
        val starts = Regex("""^(?:(?:internal|private|public) )?fun (?:Modifier\.)?(\w+)\(""", RegexOption.MULTILINE).findAll(text).toList()
        starts.mapIndexed { i, start ->
            val end = if (i + 1 < starts.size) starts[i + 1].range.first else text.length
            val whole = text.substring(start.range.first, end)
            val open = whole.indexOf(") {").takeIf { it >= 0 } ?: whole.indexOf(") =").takeIf { it >= 0 } ?: whole.length
            Fun(file, start.groupValues[1], whole.substring(0, open), whole.substring(open))
        }
    }

    /** The arguments of the call whose opening bracket is just before [from] in [text], split at the top level. */
    private fun arguments(text: String, from: Int): List<String> {
        val parts = ArrayList<String>()
        var depth = 0
        var start = from
        var at = from
        var quoted = false
        while (at < text.length) {
            val c = text[at]
            if (c == '"' && text[at - 1] != '\\') quoted = !quoted
            if (!quoted) {
                when (c) {
                    '(', '{', '[' -> depth++
                    ')', '}', ']' -> {
                        if (depth == 0) {
                            parts += text.substring(start, at)
                            return parts.map { it.trim() }.filter { it.isNotEmpty() }
                        }
                        depth--
                    }
                    ',' -> if (depth == 0) {
                        parts += text.substring(start, at)
                        start = at + 1
                    }
                }
            }
            at++
        }
        return parts
    }

    // The rows that take their title as a parameter and anchor themselves with it (SwitchRow, SettingsRow, …).
    private val wrappers: Map<String, Fun> = functions
        .filter { Regex("""\btitle: String\b""").containsMatchIn(it.head) && ".settingAnchor(title" in it.body }
        .associateBy { it.name }

    /** A row on a page: the function it is called in and what its title is. */
    private class Site(val file: String, val inside: String, val wrapper: String, val title: String)

    private val sites: List<Site> = functions.flatMap { function ->
        wrappers.values.flatMap { wrapper ->
            Regex("""(?<![\w.])${wrapper.name}\(""").findAll(function.body).map { call ->
                val arguments = arguments(function.body, call.range.last + 1)
                val parameters = arguments(wrapper.head, wrapper.head.indexOf('(') + 1).map { it.substringBefore(':').trim() }
                val named = arguments.firstOrNull { it.startsWith("title =") }?.removePrefix("title =")?.trim()
                val title = named ?: arguments.getOrNull(parameters.indexOf("title"))?.takeIf { " = " !in it.substringBefore('(') } ?: ""
                Site(function.file, function.name, wrapper.name, title)
            }.toList()
        }
    }

    private val literal = Regex("""^stringResource\(R\.string\.(\w+)\)$""")

    // Rows that anchor themselves with a title written in place (custom rows).
    private val ownAnchors: List<String> = sources.filterKeys { it != "SettingsSearch.kt" }.values
        .flatMap { Regex("""\.settingAnchor\(stringResource\(R\.string\.(\w+)\)""").findAll(it).map { m -> m.groupValues[1] } }

    // Rows that are deliberately not in the index, each with its reason.
    private val notIndexed = mapOf(
        "wake_alarm_exact_title" to "a prompt that shows only while a permission is missing",
        "wake_alarm_screen_title" to "a prompt that shows only while a permission is missing",
        "license_full_text" to "a row of the licence sheet: information, no setting",
        "license_store_permission" to "a row of the licence sheet: information, no setting",
        "r5perf_jank_map" to "a read-out of the jank meter, no setting",
        "r6perf_jank_transitions" to "a read-out of the jank meter, no setting",
        "rv156_row_test_title" to "a row of the debug builds only, to compare forms of Plan B's list; never searched for",
    )

    // Functions whose rows get their titles from data; what the index does about them.
    private val titlesFromData = mapOf(
        "DataSourceGroup" to "the backends: the entries source_vbb, source_bvg, source_pte and source_transitous",
        "AlightReminderGroup" to "the notification channels: one entry per AppChannel",
        "OverlaySourceRow" to "the realtime sources: one entry per OverlaySource",
        "LibrariesSheet" to "the licence texts: information, no settings",
        "NoticeRows" to "the libraries: information, no settings",
        "DeveloperOptions" to "the read-outs of the jank meter per screen: no settings",
    )

    @Test
    fun theIndexIsRead() {
        assertTrue("rows read from the index: ${entries.size}", entries.size >= 120)
        assertEquals(10, categoryTitles.size)
        assertTrue(wrappers.keys.containsAll(listOf("SwitchRow", "SettingsRow", "SettingsCategory", "DevActionRow", "RealtimeRow")))
        assertTrue("rows found in the sources: ${sites.size}", sites.size >= 110)
        // Every line that adds a row was understood (none written in a way the test cannot read).
        assertEquals(Regex("""^\s*row\(""", RegexOption.MULTILINE).findAll(index).count() - 1, entries.size)
    }

    @Test
    fun everyStringOfTheIndexExistsInBothLanguages() {
        val named = Regex("""R\.string\.(\w+)""").findAll(index).map { it.groupValues[1] }.toSet()
        val english = strings("values")
        val german = strings("values-de")
        assertEquals(emptyList<String>(), named.filter { it !in english }.sorted())
        assertEquals(emptyList<String>(), named.filter { it !in german }.sorted())
    }

    @Test
    fun everyEntryHasKeywordsAndIsThereOncePerPlace() {
        assertEquals(emptyList<String>(), entries.filter { it.keywords.isBlank() }.map { it.title })
        val doubles = entries.groupBy { it.place to it.title }.filterValues { it.size > 1 }.keys
        assertEquals(emptySet<Pair<String, String>>(), doubles)
        // Keywords are compared folded: written in lower case here.
        assertEquals(emptyList<String>(), entries.filter { it.keywords != it.keywords.lowercase() }.map { it.title })
    }

    @Test
    fun aRowShownUnderAnotherNamesARowOfTheSamePlace() {
        val wrong = entries.filter { entry -> entry.under != null && entries.none { it.place == entry.place && it.title == entry.under } }
        assertEquals(emptyList<String>(), wrong.map { it.title })
    }

    @Test
    fun everyRowOfTheSettingsHasAnEntry() {
        val indexed = entries.map { it.title }.toSet() + categoryTitles
        val rows = sites.mapNotNull { literal.find(it.title)?.groupValues?.get(1) } + ownAnchors
        val missing = rows.toSet().filter { it !in indexed && it !in notIndexed }.sorted()
        assertEquals("rows of the settings without an entry in SettingsIndex.kt", emptyList<String>(), missing)
        // The exceptions are still rows: a stale one would hide a new row of the same name.
        assertEquals(emptyList<String>(), notIndexed.keys.filter { it !in rows }.sorted())
    }

    @Test
    fun rowsWithTitlesFromDataAreKnown() {
        // A title that is no string resource in place: passed on by a row that got it itself, or from data.
        val unknown = sites.filter { literal.find(it.title) == null }
            .filter { !(it.title == "title" && it.inside in wrappers) && it.inside !in titlesFromData }
            .map { "${it.file}: ${it.inside} calls ${it.wrapper}(title = ${it.title})" }
        assertEquals("rows whose title the index test cannot read", emptyList<String>(), unknown)
        assertEquals(emptyList<String>(), titlesFromData.keys.filter { name -> sites.none { it.inside == name } }.sorted())
    }

    @Test
    fun everyEntryStillHasItsRow() {
        val anchored = (sites.mapNotNull { literal.find(it.title)?.groupValues?.get(1) } + ownAnchors).toSet()
        // The titles the pages take from data (see titlesFromData) are named by the index alone.
        val fromData = setOf("source_vbb", "source_bvg", "source_pte", "source_transitous")
        val gone = entries.map { it.title }.filter { it !in anchored && it !in fromData }.sorted()
        assertEquals("entries of SettingsIndex.kt whose row is gone", emptyList<String>(), gone)
        assertEquals(emptyList<String>(), categoryTitles.filter { it !in anchored }.sorted())
        // The backends still get their titles where the index says.
        fromData.forEach { name -> assertTrue(name, sources.getValue("SourceHint.kt").contains("R.string.$name")) }
    }

    /** The index of the bracket that closes the one opened just before [from] in [text]. */
    private fun closing(text: String, from: Int): Int {
        var depth = 0
        var at = from
        var quoted = false
        while (at < text.length) {
            val c = text[at]
            if (c == '"' && text[at - 1] != '\\') quoted = !quoted
            if (!quoted) {
                when (c) {
                    '(', '{', '[' -> depth++
                    ')', '}', ']' -> if (depth == 0) return at else depth--
                }
            }
            at++
        }
        return text.length
    }

    private val functionsByName: Map<String, List<Fun>> = functions.groupBy { it.name }
    private val titleInPlace = Regex("""(?:title = |\.settingAnchor\()stringResource\(R\.string\.(\w+)\)""")

    /** The row titles written in [text] and in every function it calls, followed through the sources. */
    private fun titlesUnder(text: String, seen: MutableSet<String> = HashSet()): Set<String> {
        val found = titleInPlace.findAll(text).map { it.groupValues[1] }.toMutableSet()
        Regex("""(?<![\w.])([A-Z]\w*)\(""").findAll(text).map { it.groupValues[1] }.forEach { name ->
            if (seen.add(name)) functionsByName[name].orEmpty().forEach { found += titlesUnder(it.body, seen) }
        }
        return found
    }

    @Test
    fun everyRowIsWhereItsEntrySaysItIs() {
        // The content of each category on the page, by the id the index calls its place.
        val page = functions.single { it.name == "SettingsScreen" }.body
        val inPlace = HashMap<String, Set<String>>()
        Regex("""(?<![\w.])SettingsCategory\(""").findAll(page).forEach { call ->
            val end = closing(page, call.range.last + 1)
            val id = Regex("""id = SettingsCategoryId\.(\w+)""").find(page.substring(call.range.last, end))?.groupValues?.get(1) ?: return@forEach
            val open = page.indexOf('{', end)
            inPlace[id] = titlesUnder(page.substring(open + 1, closing(page, open + 1)), hashSetOf("SettingsScreen"))
        }
        assertEquals(10, inPlace.size)
        inPlace["ADVANCED"] = titlesUnder(functions.single { it.name == "AdvancedSettingsPage" }.body, hashSetOf("SettingsScreen"))
        // Most rows are found where their entry says (not a test that finds nothing to compare).
        val located = entries.count { it.place in inPlace && it.title in inPlace.getValue(it.place) }
        assertTrue("rows found in their place: $located", located >= 110)
        val misplaced = entries.filter { it.place in inPlace }
            .filter { entry -> entry.title !in inPlace.getValue(entry.place) && inPlace.values.any { entry.title in it } }
            .map { "${it.title} is listed under ${it.place}" }
        assertEquals("rows whose entry names another place than the page shows them in", emptyList<String>(), misplaced)
    }

    @Test
    fun everyRowCanBeJumpedTo() {
        // Whatever shows a title and an explaining line (SettingText) is a row: it carries an anchor.
        val exempt = mapOf("CrashRow" to "exists only after a crash; found through the developer options around it")
        val bare = functions
            .filter { Regex("""(?<![\w.])SettingText\(""").containsMatchIn(it.body) && it.name != "SettingText" }
            .filter { ".settingAnchor(" !in it.body && it.name !in exempt }
            .map { "${it.file}: ${it.name}" }
        assertEquals("rows without Modifier.settingAnchor", emptyList<String>(), bare)
        assertEquals(emptyList<String>(), exempt.keys.filter { name -> functions.none { it.name == name } })
    }
}
