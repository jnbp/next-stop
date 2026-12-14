package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private val docs = listOf(
        // 0
        SettingDoc(listOf("Dunkles Design", "Dark theme"), listOf("Hell, dunkel oder wie das System.", "Light, dark or as the system."), "nacht night farbe"),
        // 1
        SettingDoc(listOf("Akkusparmodus", "Battery saver"), listOf("Spart Strom unterwegs.", "Saves power on the way."), "energie"),
        // 2
        SettingDoc(listOf("Kartenstil", "Map style"), listOf("Hell, bunt oder dunkel.", "Light, colourful or dark."), "karte map"),
        // 3
        SettingDoc(listOf("Störungen prüfen", "Check disruptions"), listOf("Meldet Ausfälle.", "Tells about cancellations."), "benachrichtigung push"),
        // 4
        SettingDoc(listOf("Puffer für Relaxed", "Buffer for Relaxed"), listOf("Zeit beim Umstieg.", "Time at a change."), "umsteigezeit transfer"),
        // 5
        SettingDoc(listOf("Straße der Haltestelle", "Street of the stop"), listOf("Größe der Schrift", "Size of the type"), "dunkelheit"),
    )
    private val searcher = SettingsSearcher(docs)
    private fun find(query: String) = searcher.search(query).map { it.index }

    @Test
    fun anEmptyQueryFindsNothing() {
        assertEquals(emptyList<Int>(), find(""))
        assertEquals(emptyList<Int>(), find("  - "))
    }

    @Test
    fun caseAndAccentsDoNotMatter() {
        assertEquals(listOf(3), find("STÖRUNG"))
        assertEquals(listOf(3), find("storung"))
        assertEquals(listOf(3), find("stoerung"))
        assertEquals(listOf(3), find("ausfalle"))
        assertEquals(listOf(5), find("strasse"))
        assertEquals(listOf(5), find("Straße"))
        assertEquals(listOf(5), find("groesse"))
    }

    @Test
    fun bothLanguagesAreSearchedWhateverTheAppShows() {
        assertEquals(listOf(1), find("akku"))
        assertEquals(listOf(1), find("battery"))
        assertEquals(listOf(4), find("puffer"))
        assertEquals(listOf(4), find("buffer"))
    }

    @Test
    fun aTitleComesBeforeAKeywordBeforeAText() {
        // "dunk…": in the title of 0, a keyword of 5, only in the text of 2.
        assertEquals(listOf(0, 5, 2), find("dunk"))
        val hits = searcher.search("dunk")
        assertEquals(listOf(SettingMatch.Title, SettingMatch.Keyword, SettingMatch.Text), hits.map { it.field })
        // "dark": the title of 0, the text of 2.
        assertEquals(listOf(0, 2), find("dark"))
    }

    @Test
    fun aKeywordBeatsAMentionInPassing() {
        // As on the page: "dunkel" is said by the text of the widget colours and the map style,
        // but meant is the choice of light or dark, whose title says neither.
        val page = SettingsSearcher(
            listOf(
                SettingDoc(listOf("Widget-Farben", "Widget colours"), listOf("Hell, dunkel oder wie die App.")),
                SettingDoc(listOf("Darstellung", "Light or dark"), listOf("Wie die App aussieht."), "dunkel dark nachtmodus"),
                SettingDoc(listOf("Kartenstil", "Map style"), listOf("Hell, bunt oder dunkel.")),
            ),
        )
        assertEquals(listOf(1, 0, 2), page.search("dunkel").map { it.index })
        assertEquals(listOf(1), page.search("nachtmodus").map { it.index })
    }

    @Test
    fun aWordWithAnEndingMoreIsFound() {
        val rows = SettingsSearcher(
            listOf(
                SettingDoc(listOf("Ziel der Kachel"), emptyList(), "tile"),
                SettingDoc(listOf("Benachrichtigung"), emptyList()),
                SettingDoc(listOf("Uhr"), emptyList()),
                SettingDoc(listOf("Benachrichtigungen"), emptyList()),
            ),
        )
        assertEquals(listOf(0), rows.search("kacheln").map { it.index })
        assertEquals(listOf(0), rows.search("tiles").map { it.index })
        // The row that says the whole word comes before the one found with an ending.
        assertEquals(listOf(3, 1), rows.search("benachrichtigungen").map { it.index })
        // Short words of a row and longer endings are not stretched.
        assertEquals(emptyList<Int>(), rows.search("uhren").map { it.index })
        assertEquals(emptyList<Int>(), rows.search("kachelung").map { it.index })
    }

    @Test
    fun keywordsFindWhatNeitherLineSays() {
        assertEquals(listOf(0), find("nacht"))
        assertEquals(listOf(3), find("push"))
        assertEquals(listOf(4), find("umsteigezeit"))
        assertEquals(SettingMatch.Keyword, searcher.search("transfer").single().field)
    }

    @Test
    fun everyWordMustBeFoundAndTheWeakestCounts() {
        assertEquals(listOf(2), find("map style"))
        assertEquals(SettingMatch.Title, searcher.search("map style").single().field)
        // "karte": the title says "Kartenstil", found there as a beginning, so the keyword is not needed.
        assertEquals(SettingMatch.Title, searcher.search("karte").single().field)
        // One word in the title, one in the text: counted as a find in the text.
        assertEquals(SettingMatch.Text, searcher.search("akku strom").single().field)
        assertEquals(emptyList<Int>(), find("akku karte"))
    }

    @Test
    fun wordBeginningsComeBeforeFindsInsideAWord() {
        val two = SettingsSearcher(
            listOf(
                SettingDoc(listOf("Abfahrtstafel"), emptyList()),
                SettingDoc(listOf("Tafel der Abfahrten"), emptyList()),
                SettingDoc(listOf("Tafeln"), emptyList()),
            ),
        )
        // The whole word, then the beginning of a word, then inside a word.
        assertEquals(listOf(1, 2, 0), two.search("tafel").map { it.index })
        // Substrings are found at all.
        assertEquals(listOf(1), find("spar"))
    }

    @Test
    fun equalHitsKeepTheOrderOfThePage() {
        val same = SettingsSearcher(List(4) { SettingDoc(listOf("Karte $it"), emptyList()) })
        assertEquals(listOf(0, 1, 2, 3), same.search("karte").map { it.index })
    }

    @Test
    fun theFoundBeginningsAreMarked() {
        assertEquals(listOf("Dunk" to true, "les Design" to false), markMatches("Dunkles Design", "dunk"))
        assertEquals(listOf("Hell, " to false, "dunk" to true, "el oder " to false, "Dunk" to true, "elrot" to false), markMatches("Hell, dunkel oder Dunkelrot", "DUNK"))
        assertEquals(listOf("Stör" to true, "ungen" to false), markMatches("Störungen", "stor"))
        // Nothing found, an empty query, or a text whose folding changes its length: left whole.
        assertEquals(listOf("Karte" to false), markMatches("Karte", "x"))
        assertEquals(listOf("Karte" to false), markMatches("Karte", ""))
        assertEquals(listOf("Straße" to false), markMatches("Straße", "str"))
        assertTrue(markMatches("", "a").all { !it.second })
    }
}
