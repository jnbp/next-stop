package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** r45fb: remarks of railways abroad in the app's language, on the device only. */
class ForeignRemarksTest {
    private val note: (String) -> String = { code -> "Hinweis der Bahn (auf ${languageName(code, "de")})" }

    @Test
    fun theHungarianDelayOfAPartnerRailwayIsTranslated() {
        val shown = shownRemark("EuroNight 40457: Társvasúttól átvett késés", "de", note)
        assertEquals("EuroNight 40457: Verspätung von einer Partnerbahn übernommen", shown.text)
        assertEquals("EuroNight 40457: Társvasúttól átvett késés", shown.original)
        assertEquals("hu", shown.language)
        assertEquals("Delay taken over from a partner railway", shownRemark("Társvasúttól átvett késés", "en", note).text)
    }

    @Test
    fun standardPhrasesOfTheNeighbours() {
        assertEquals(RemarkPhrase.DelayPreviousJourney to "cs", remarkPhraseOf("Zpoždění předchozího spoje"))
        assertEquals(RemarkPhrase.ReplacementBus to "pl", remarkPhraseOf("Zastępcza komunikacja autobusowa"))
        assertEquals(RemarkPhrase.PlatformChange to "sk", remarkPhraseOf("Zmena koľaje"))
        assertEquals(RemarkPhrase.TechnicalFault to "hu", remarkPhraseOf("Műszaki hiba."))
        assertEquals(RemarkPhrase.Cancelled to "cs", remarkPhraseOf("Vlak nejede"))
        assertEquals(RemarkPhrase.StaffShortage to "pl", remarkPhraseOf("Brak personelu"))
        assertEquals(RemarkPhrase.Weather to "hu", remarkPhraseOf("Kedvezőtlen időjárás"))
        assertEquals(RemarkPhrase.Construction to "cs", remarkPhraseOf("Stavební práce"))
        assertEquals(RemarkPhrase.DelayFromAbroad to "sk", remarkPhraseOf("Meškanie prevzaté zo zahraničia"))
    }

    @Test
    fun germanAndEnglishPhrasesGoAcrossToTheOtherLanguage() {
        assertEquals("Delay from a previous journey", shownRemark("Verspätung aus vorheriger Fahrt", "en", note).text)
        assertNull(shownRemark("Verspätung aus vorheriger Fahrt", "en", note).language)
        assertEquals("Verspätung aus vorheriger Fahrt", shownRemark("Delay due to previous journey", "de", note).text)
        // In its own language it stays exactly as it came.
        val same = shownRemark("Verspätung aus vorheriger Fahrt", "de", note)
        assertEquals("Verspätung aus vorheriger Fahrt", same.text)
        assertNull(same.original)
    }

    @Test
    fun anUnknownForeignTextIsANoteWithItsOriginalKept() {
        val text = "A vonat Budapest-Keleti állomásig közlekedik, utasaink átszállhatnak."
        val shown = shownRemark(text, "de", note)
        assertEquals("Hinweis der Bahn (auf Ungarisch)", shown.text)
        assertEquals(text, shown.original)
        assertEquals("hu", shown.language)
        assertEquals("cs", remarkLanguage("Vlak je odkloněn přes stanici Kolín, cestující přestoupí."))
        assertEquals("pl", remarkLanguage("Pociąg skrócony do stacji Wrocław, podróżni proszeni o przesiadkę."))
    }

    @Test
    fun germanEnglishAndNamesStayAsTheyCame() {
        val german = "Ersatzverkehr mit Bussen zwischen Kostrzyn und Szczecin Główny"
        assertEquals("de", remarkLanguage(german))
        assertNull(shownRemark(german, "de", note).original)
        assertEquals(german, shownRemark(german, "en", note).text)
        assertEquals("en", remarkLanguage("The train will not stop at this station today."))
        assertNull(remarkLanguage("Dresden-Neustadt"))
        assertNull(remarkLanguage("RJX 361"))
        assertNull(shownRemark("Wrocław Główny", "de", note).original)
        assertEquals("", shownRemark("", "de", note).text)
    }

    @Test
    fun aWarningKeepsItsOriginalAndOneNoteForBothParts() {
        val foreign = Warning(summary = "Zmiana rozkładu jazdy", text = "Pociąg kursuje w zmienionym rozkładzie jazdy przez prace na torach.")
        val shown = inAppLanguage(foreign, "de", note)
        assertEquals("Hinweis der Bahn (auf Polnisch)", shown.summary)
        assertEquals("", shown.text)
        assertEquals("Zmiana rozkładu jazdy\nPociąg kursuje w zmienionym rozkładzie jazdy przez prace na torach.", shown.original)
        assertEquals("pl", shown.originalLanguage)
        // Once is enough: a second pass changes nothing.
        assertSame(shown, inAppLanguage(shown, "de", note))
        val german = Warning(summary = "Bauarbeiten", text = "Zwischen A und B fahren Busse.")
        assertSame(german, inAppLanguage(german, "de", note))
        assertEquals("Construction work", inAppLanguage(german, "en", note).summary)
    }

    @Test
    fun twoForeignNoticesStayTwoDisruptions() {
        val a = inAppLanguage(Warning(summary = "Vlak je odkloněn přes stanici Kolín, cestující přestoupí.", text = ""), "de", note)
        val b = inAppLanguage(Warning(summary = "Vlak je zpožděn kvůli poruše na trati, cestující vyčkají.", text = ""), "de", note)
        assertEquals(a.summary, b.summary)
        assertTrue(disruptionId(a) != disruptionId(b))
    }

    @Test
    fun languageNamesInTheAppsLanguage() {
        assertEquals("Ungarisch", languageName("hu", "de"))
        assertEquals("Hungarian", languageName("hu", "en"))
        assertEquals("Tschechisch", languageName("cs", "de"))
    }

    @Test
    fun shortGermanAndEnglishNoticesAreNeverTakenForForeign() {
        // Review r45fb: "es" read as Hungarian, "do"/"z" as Czech, "nie" as Slovak.
        for (text in listOf(
            "Es kommt zu Verspätungen",
            "Mo-Do 22 Uhr Bauarbeiten",
            "Zugausfall z.B. abends",
            "Nie wieder",
            "There will be delays",
            "Mon-Thu from 10 pm engineering works",
            "Trains cancelled e.g. in the evening",
            "Never again",
        )) {
            val found = remarkLanguage(text)
            assertTrue("$text: $found", found == null || found == "de" || found == "en")
            assertNull(text, shownRemark(text, "de", note).language)
        }
        assertEquals("de", remarkLanguage("Es kommt zu Verspätungen"))
    }

    @Test
    fun aStopThatIsSkippedIsNotACancelledRide() {
        assertEquals(RemarkPhrase.StopCancelled to "de", remarkPhraseOf("Halt fällt aus"))
        assertEquals("Stop cancelled", shownRemark("Halt fällt aus", "en", note).text)
        assertEquals("Halt fällt aus", shownRemark("Halt fällt aus", "de", note).text)
        assertEquals("Fällt aus", shownRemark("Cancelled", "de", note).text)
    }

    @Test
    fun aPolishAccidentIsSaidInTheLanguageOfTheApp() {
        val text = "Wypadek powodujący przerwę w ruchu pociągów"
        assertEquals("pl", remarkLanguage(text))
        val shown = inAppLanguage(Warning(text, ""), "de", note)
        assertEquals("Unfall, Verkehr unterbrochen", shown.summary)
        assertEquals(text, shown.original)
        assertEquals("pl", shown.originalLanguage)
        assertEquals("Accident, service interrupted", inAppLanguage(Warning(text, ""), "en", note).summary)
    }

    @Test
    fun theCodesOfAFeedSayWhatAForeignNoticeIsAbout() {
        assertEquals("Unfall, Verkehr unterbrochen", alertKindLine("ACCIDENT", "NO_SERVICE", "de"))
        assertEquals("Technical problem", alertKindLine("TECHNICAL_PROBLEM", "UNKNOWN_EFFECT", "en"))
        assertEquals("Umleitung", alertKindLine(null, "detour", "de"))
        assertNull(alertKindLine("UNKNOWN_CAUSE", "OTHER_EFFECT", "de"))
        assertNull(alertKindLine(null, null, "de"))
        val text = "A vonat Budapest-Keleti állomásig közlekedik, utasaink átszállhatnak."
        val shown = inAppLanguage(Warning(text, "Utasaink a vonat késése miatt átszállhatnak, az állomáson."), "de", note, "Bauarbeiten, Umleitung")
        assertEquals("Bauarbeiten, Umleitung", shown.summary)
        assertEquals("", shown.text)
        assertTrue(shown.original!!.startsWith(text))
        // A German notice keeps its own words, whatever its codes.
        val german = Warning("Bauarbeiten zwischen Kostrzyn und Berlin", "")
        assertSame(german, inAppLanguage(german, "de", note, "Umleitung"))
    }
}
