package io.github.jnbp.nextstop.data

import java.text.Normalizer
import java.util.Locale

/*
 * r45fb: notices of railways abroad come in their own language ("Társvasúttól átvett késés",
 * Hungarian for a delay taken over from a partner railway). The app shows them in its own
 * language, on the device only (no translation service): the standard phrases of the
 * railways through a table, every other text that is neither German nor English as "Hinweis
 * der Bahn (auf Ungarisch)" with the original kept for the details.
 */

/** The standard remarks of railways the table knows, each with its German and English words. */
enum class RemarkPhrase(val de: String, val en: String) {
    DelayFromPartner("Verspätung von einer Partnerbahn übernommen", "Delay taken over from a partner railway"),
    DelayFromAbroad("Verspätung aus dem Ausland", "Delay from abroad"),
    DelayPreviousJourney("Verspätung aus vorheriger Fahrt", "Delay from a previous journey"),
    DelayFollowingTrain("Verspätung durch vorausfahrenden Zug", "Delay due to a train ahead"),
    PlatformChange("Gleiswechsel", "Platform change"),
    ReplacementBus("Ersatzverkehr mit Bussen", "Rail replacement bus"),
    Cancelled("Fällt aus", "Cancelled"),
    PartlyCancelled("Fällt teilweise aus", "Partly cancelled"),
    StopCancelled("Halt fällt aus", "Stop cancelled"),
    TechnicalFault("Technische Störung", "Technical fault"),
    VehicleFault("Störung am Fahrzeug", "Vehicle fault"),
    StaffShortage("Personalmangel", "Staff shortage"),
    Weather("Witterungsbedingte Beeinträchtigung", "Disruption due to weather"),
    Construction("Bauarbeiten", "Construction work"),
    TrackClosure("Streckensperrung", "Line closed"),
    PoliceOperation("Polizeieinsatz", "Police operation"),
    EmergencyOperation("Notarzteinsatz", "Medical emergency"),
    Accident("Unfall", "Accident"),
    AccidentInterruption("Unfall, Verkehr unterbrochen", "Accident, service interrupted"),
    Interruption("Verkehr unterbrochen", "Service interrupted"),
    LateConnection("Warten auf Anschlussreisende", "Waiting for connecting passengers"),
    ;

    /** The words of this phrase in the app's language [language] ("de" or "en"). */
    fun inLanguage(language: String): String = if (language == "de") de else en
}

// The phrases as the railways write them, by language (ISO 639-1); matched in their plain
// form (see plainPhrase): lower case, without accents, signs and extra blanks.
private val PHRASES: Map<String, Map<String, RemarkPhrase>> = mapOf(
    "hu" to mapOf(
        "tarsvasuttol atvett keses" to RemarkPhrase.DelayFromPartner,
        "kulfoldrol atvett keses" to RemarkPhrase.DelayFromAbroad,
        "kulfoldi vasuttol atvett keses" to RemarkPhrase.DelayFromAbroad,
        "elozo vonat kesese miatt" to RemarkPhrase.DelayPreviousJourney,
        "korabbi menet kesese" to RemarkPhrase.DelayPreviousJourney,
        "elozo menet kesese" to RemarkPhrase.DelayPreviousJourney,
        "elotte halado vonat kesese" to RemarkPhrase.DelayFollowingTrain,
        "vaganyvaltozas" to RemarkPhrase.PlatformChange,
        "vagany valtozas" to RemarkPhrase.PlatformChange,
        "potlobusz" to RemarkPhrase.ReplacementBus,
        "vonatpotlo autobusz" to RemarkPhrase.ReplacementBus,
        "vonatpotlo busz" to RemarkPhrase.ReplacementBus,
        "a vonat nem kozlekedik" to RemarkPhrase.Cancelled,
        "nem kozlekedik" to RemarkPhrase.Cancelled,
        "torolve" to RemarkPhrase.Cancelled,
        "reszben torolve" to RemarkPhrase.PartlyCancelled,
        "muszaki hiba" to RemarkPhrase.TechnicalFault,
        "jarmuhiba" to RemarkPhrase.VehicleFault,
        "mozdonyhiba" to RemarkPhrase.VehicleFault,
        "szemelyzethiany" to RemarkPhrase.StaffShortage,
        "szemelyzet hiany" to RemarkPhrase.StaffShortage,
        "idojaras" to RemarkPhrase.Weather,
        "kedvezotlen idojaras" to RemarkPhrase.Weather,
        "kedvezotlen idojarasi viszonyok" to RemarkPhrase.Weather,
        "palyafelujitas" to RemarkPhrase.Construction,
        "epitesi munkak" to RemarkPhrase.Construction,
        "palyaepites" to RemarkPhrase.Construction,
        "vaganyzar" to RemarkPhrase.TrackClosure,
        "rendori intezkedes" to RemarkPhrase.PoliceOperation,
        "csatlakozasra var" to RemarkPhrase.LateConnection,
    ),
    "cs" to mapOf(
        "zpozdeni prevzato od jineho dopravce" to RemarkPhrase.DelayFromPartner,
        "zpozdeni prevzate od jineho dopravce" to RemarkPhrase.DelayFromPartner,
        "zpozdeni prevzato ze zahranici" to RemarkPhrase.DelayFromAbroad,
        "zpozdeni prevzate ze zahranici" to RemarkPhrase.DelayFromAbroad,
        "zpozdeni prevzato od zahranicniho dopravce" to RemarkPhrase.DelayFromAbroad,
        "zpozdeni predchoziho spoje" to RemarkPhrase.DelayPreviousJourney,
        "zpozdeni z predchozi jizdy" to RemarkPhrase.DelayPreviousJourney,
        "zmena koleje" to RemarkPhrase.PlatformChange,
        "zmena nastupiste" to RemarkPhrase.PlatformChange,
        "nahradni autobusova doprava" to RemarkPhrase.ReplacementBus,
        "nahradni doprava autobusy" to RemarkPhrase.ReplacementBus,
        "vlak nejede" to RemarkPhrase.Cancelled,
        "spoj nejede" to RemarkPhrase.Cancelled,
        "zruseno" to RemarkPhrase.Cancelled,
        "spoj zrusen" to RemarkPhrase.Cancelled,
        "technicka zavada" to RemarkPhrase.TechnicalFault,
        "zavada na vozidle" to RemarkPhrase.VehicleFault,
        "nedostatek personalu" to RemarkPhrase.StaffShortage,
        "nepriznive pocasi" to RemarkPhrase.Weather,
        "povetrnostni podminky" to RemarkPhrase.Weather,
        "stavebni prace" to RemarkPhrase.Construction,
        "vyluka" to RemarkPhrase.TrackClosure,
        "zasah policie" to RemarkPhrase.PoliceOperation,
        "cekani na pripoj" to RemarkPhrase.LateConnection,
    ),
    "sk" to mapOf(
        "meskanie prevzate od ineho dopravcu" to RemarkPhrase.DelayFromPartner,
        "meskanie prevzate zo zahranicia" to RemarkPhrase.DelayFromAbroad,
        "meskanie z predchadzajucej jazdy" to RemarkPhrase.DelayPreviousJourney,
        "meskanie predchadzajuceho spoja" to RemarkPhrase.DelayPreviousJourney,
        "zmena kolaje" to RemarkPhrase.PlatformChange,
        "zmena nastupista" to RemarkPhrase.PlatformChange,
        "nahradna autobusova doprava" to RemarkPhrase.ReplacementBus,
        "vlak nejde" to RemarkPhrase.Cancelled,
        "spoj nepremava" to RemarkPhrase.Cancelled,
        "zruseny" to RemarkPhrase.Cancelled,
        "technicka porucha" to RemarkPhrase.TechnicalFault,
        "porucha vozidla" to RemarkPhrase.VehicleFault,
        "nedostatok personalu" to RemarkPhrase.StaffShortage,
        "nepriaznive pocasie" to RemarkPhrase.Weather,
        "stavebne prace" to RemarkPhrase.Construction,
        "zasah policie" to RemarkPhrase.PoliceOperation,
    ),
    "pl" to mapOf(
        "opoznienie przejete od innego przewoznika" to RemarkPhrase.DelayFromPartner,
        "opoznienie przejete od przewoznika zagranicznego" to RemarkPhrase.DelayFromAbroad,
        "opoznienie z zagranicy" to RemarkPhrase.DelayFromAbroad,
        "opoznienie z poprzedniego kursu" to RemarkPhrase.DelayPreviousJourney,
        "opoznienie poprzedniego pociagu" to RemarkPhrase.DelayPreviousJourney,
        "zmiana peronu" to RemarkPhrase.PlatformChange,
        "zmiana toru" to RemarkPhrase.PlatformChange,
        "zastepcza komunikacja autobusowa" to RemarkPhrase.ReplacementBus,
        "komunikacja zastepcza" to RemarkPhrase.ReplacementBus,
        "pociag odwolany" to RemarkPhrase.Cancelled,
        "odwolany" to RemarkPhrase.Cancelled,
        "usterka techniczna" to RemarkPhrase.TechnicalFault,
        "awaria techniczna" to RemarkPhrase.TechnicalFault,
        "awaria taboru" to RemarkPhrase.VehicleFault,
        "brak personelu" to RemarkPhrase.StaffShortage,
        "brak druzyny" to RemarkPhrase.StaffShortage,
        "warunki atmosferyczne" to RemarkPhrase.Weather,
        "prace budowlane" to RemarkPhrase.Construction,
        "prace torowe" to RemarkPhrase.Construction,
        "roboty torowe" to RemarkPhrase.Construction,
        "zamkniecie toru" to RemarkPhrase.TrackClosure,
        "interwencja policji" to RemarkPhrase.PoliceOperation,
        "wypadek" to RemarkPhrase.Accident,
        "wypadek kolejowy" to RemarkPhrase.Accident,
        "wypadek powodujacy przerwe w ruchu pociagow" to RemarkPhrase.AccidentInterruption,
        "wypadek powodujacy przerwe w ruchu" to RemarkPhrase.AccidentInterruption,
        "przerwa w ruchu pociagow" to RemarkPhrase.Interruption,
        "przerwa w ruchu" to RemarkPhrase.Interruption,
    ),
    // German (as DB, the Austrian and Swiss railways write them) and English: translated across
    // only where the app shows the other language; text of either is never hidden.
    "de" to mapOf(
        "verspatung aus vorheriger fahrt" to RemarkPhrase.DelayPreviousJourney,
        "verspatung aus dem ausland" to RemarkPhrase.DelayFromAbroad,
        "verspatung eines vorausfahrenden zuges" to RemarkPhrase.DelayFollowingTrain,
        "verspatung durch vorausfahrenden zug" to RemarkPhrase.DelayFollowingTrain,
        "gleiswechsel" to RemarkPhrase.PlatformChange,
        "ersatzverkehr mit bussen" to RemarkPhrase.ReplacementBus,
        "schienenersatzverkehr" to RemarkPhrase.ReplacementBus,
        "fallt aus" to RemarkPhrase.Cancelled,
        "halt fallt aus" to RemarkPhrase.StopCancelled,
        "technische storung" to RemarkPhrase.TechnicalFault,
        "reparatur am zug" to RemarkPhrase.VehicleFault,
        "storung am zug" to RemarkPhrase.VehicleFault,
        "kurzfristiger personalausfall" to RemarkPhrase.StaffShortage,
        "personalmangel" to RemarkPhrase.StaffShortage,
        "unwetter" to RemarkPhrase.Weather,
        "witterungsbedingte beeintrachtigung" to RemarkPhrase.Weather,
        "bauarbeiten" to RemarkPhrase.Construction,
        "streckensperrung" to RemarkPhrase.TrackClosure,
        "polizeieinsatz" to RemarkPhrase.PoliceOperation,
        "notarzteinsatz am gleis" to RemarkPhrase.EmergencyOperation,
        "warten auf anschlussreisende" to RemarkPhrase.LateConnection,
        "warten auf verspatete reisende" to RemarkPhrase.LateConnection,
    ),
    "en" to mapOf(
        "delay from a previous journey" to RemarkPhrase.DelayPreviousJourney,
        "delay due to previous journey" to RemarkPhrase.DelayPreviousJourney,
        "delay from abroad" to RemarkPhrase.DelayFromAbroad,
        "platform change" to RemarkPhrase.PlatformChange,
        "change of platform" to RemarkPhrase.PlatformChange,
        "rail replacement bus" to RemarkPhrase.ReplacementBus,
        "replacement bus service" to RemarkPhrase.ReplacementBus,
        "cancelled" to RemarkPhrase.Cancelled,
        "canceled" to RemarkPhrase.Cancelled,
        "stop cancelled" to RemarkPhrase.StopCancelled,
        "stop canceled" to RemarkPhrase.StopCancelled,
        "technical fault" to RemarkPhrase.TechnicalFault,
        "technical problem" to RemarkPhrase.TechnicalFault,
        "staff shortage" to RemarkPhrase.StaffShortage,
        "severe weather" to RemarkPhrase.Weather,
        "construction work" to RemarkPhrase.Construction,
        "engineering works" to RemarkPhrase.Construction,
        "police operation" to RemarkPhrase.PoliceOperation,
    ),
)

/**
 * [text] in its plain form for the table and the language check: lower case, letters without
 * their accents ("késés" is "keses", "ł" is "l"), every run of other signs one blank.
 */
fun plainPhrase(text: String): String {
    val lower = text.lowercase(Locale.ROOT).replace('ł', 'l').replace('ß', 's').replace("ss", "s")
    val stripped = Normalizer.normalize(lower, Normalizer.Form.NFD).replace(COMBINING, "")
    return stripped.replace(NON_WORD, " ").trim()
}

private val COMBINING = Regex("\\p{Mn}+")
private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")

/** The phrase of the table [text] is, with the language it is written in; null where the table has none. */
fun remarkPhraseOf(text: String): Pair<RemarkPhrase, String>? {
    val plain = plainPhrase(text)
    if (plain.isEmpty()) return null
    return PLAIN_PHRASES[plain]
}

// The table by the plain form of each phrase, made once: the first language that has it wins.
private val PLAIN_PHRASES: Map<String, Pair<RemarkPhrase, String>> by lazy {
    val table = LinkedHashMap<String, Pair<RemarkPhrase, String>>()
    for ((language, phrases) in PHRASES) {
        for ((words, phrase) in phrases) table.putIfAbsent(plainPhrase(words), phrase to language)
    }
    table
}

// The letters only some languages have (before their accents are taken off), and words
// typical of a language in its plain form: a light check, not a classifier.
private val LETTERS: Map<String, String> = mapOf(
    "hu" to "őű",
    "cs" to "ěřůťďň",
    "sk" to "ľĺŕô",
    "pl" to "ąęłńśźż",
    "da" to "æø",
    "sv" to "å",
    "fr" to "çœèêëîâû",
    "it" to "ì",
    "ro" to "ăâîșțşţ",
    "de" to "äß",
)

private val WORDS: Map<String, Set<String>> = mapOf(
    "de" to setOf(
        "der", "die", "das", "und", "nicht", "zug", "zuge", "fahrt", "verspatung", "gleis", "halt", "bitte", "wegen",
        "zwischen", "ab", "bis", "von", "nach", "mit", "ersatzverkehr", "fallt", "aus", "storung", "heute", "ist", "im", "am",
        "bahnhof", "hinweis", "umleitung", "baustelle", "linie", "fahrzeug", "kein", "keine",
        "es", "zu", "uhr", "verspatungen", "wird", "werden", "kommt", "nie",
    ),
    "en" to setOf(
        "the", "and", "train", "delay", "delayed", "platform", "service", "please", "is", "not", "between", "from", "to",
        "due", "with", "cancelled", "canceled", "replacement", "bus", "line", "station", "today", "until", "this", "will",
    ),
    "hu" to setOf(
        "keses", "vonat", "vonatot", "atvett", "miatt", "vagany", "vaganyrol", "potlobusz", "kozlekedik", "nem", "es", "az",
        "allomas", "allomason", "tarsvasuttol", "kulfoldrol", "menet", "jarat", "perc", "percet", "utasok",
    ),
    "cs" to setOf(
        "zpozdeni", "vlak", "spoj", "nahradni", "doprava", "koleje", "nastupiste", "neni", "jede", "nejede", "stanice", "z",
        "do", "od", "prevzato", "vyluka", "jizdy", "minut", "cestujici",
    ),
    "sk" to setOf(
        "meskanie", "vlak", "spoj", "nahradna", "doprava", "kolaje", "nastupista", "nie", "ide", "nejde", "stanica", "zo",
        "prevzate", "jazdy", "minut", "cestujuci",
    ),
    "pl" to setOf(
        "opoznienie", "pociag", "pociagu", "peron", "peronu", "toru", "komunikacja", "zastepcza", "odwolany", "przez", "dla",
        "stacja", "minut", "podrozni", "przewoznika", "jest", "nie",
        "pociagi", "pociagow", "ruchu", "przerwa", "przerwe", "wypadek", "awaria", "awarii", "utrudnienia", "opoznienia",
        "odcinku", "miedzy", "powodu", "stacji", "podroznych",
    ),
    "fr" to setOf("retard", "train", "voie", "le", "la", "les", "du", "de", "en", "supprime", "travaux", "gare", "est"),
    "it" to setOf("ritardo", "treno", "binario", "il", "la", "del", "della", "soppresso", "lavori", "stazione", "per"),
    "nl" to setOf("vertraging", "trein", "spoor", "het", "een", "de", "van", "rijdt", "niet", "werkzaamheden", "station"),
    "da" to setOf("forsinkelse", "tog", "toget", "spor", "aflyst", "og", "er", "ikke", "station"),
    "sv" to setOf("forsening", "tag", "taget", "spar", "installt", "och", "ar", "inte", "station"),
    "ro" to setOf("intarziere", "tren", "trenul", "linia", "anulat", "si", "din", "statia"),
)

/**
 * The language [text] is written in by a light check, as an ISO 639-1 code: "de" or "en" where
 * it reads as German or English; another code only where that language is clearly ahead (its
 * letters and words, more than German or English have); null where nothing tells (names and
 * numbers only, a word or two of nothing typical). A German notice that names a station abroad
 * ("bis Szczecin Główny") stays German.
 */
fun remarkLanguage(text: String): String? {
    val lower = text.lowercase(Locale.ROOT)
    val words = plainPhrase(text).split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return null
    val scores = HashMap<String, Int>()
    for ((language, letters) in LETTERS) {
        val found = letters.count { it in lower }
        if (found > 0) scores[language] = (scores[language] ?: 0) + found
    }
    for ((language, typical) in WORDS) {
        // Words of one or two letters ("es", "do", "z") are German or English as often: they count only for those.
        val found = words.count { it in typical && (it.length > 2 || language == "de" || language == "en") }
        if (found > 0) scores[language] = (scores[language] ?: 0) + 2 * found
    }
    if (scores.isEmpty()) return null
    val home = maxOf(scores["de"] ?: 0, scores["en"] ?: 0)
    val best = scores.filterKeys { it != "de" && it != "en" }.maxByOrNull { it.value }
    // Conservative: when in doubt, the text counts as German or English and is shown as it came.
    if (best != null && best.value >= FOREIGN_MIN_SCORE && best.value >= home + FOREIGN_LEAD) return best.key
    if (home == 0) return null
    return if ((scores["de"] ?: 0) >= (scores["en"] ?: 0)) "de" else "en"
}

// How much of a language a text must show before it counts as written in it.
private const val FOREIGN_MIN_SCORE = 4

// How far a foreign language must be ahead of German and English.
private const val FOREIGN_LEAD = 2

/**
 * How a remark of the provider shows in the app's language: [text] to show, [original] the
 * words as they came where [text] is not them, [language] the language of the original
 * (ISO 639-1) where it was another than the app's.
 */
data class ShownRemark(val text: String, val original: String? = null, val language: String? = null)

// A name in front of the remark, "EuroNight 40457: …", "RJX 361: …": short and with a number, kept as it is.
private val REMARK_PREFIX = Regex("""^([^:]{1,40}\d[^:]{0,10}):\s+(.+)$""")

/**
 * [text], a remark of a provider, in the app's language [language] ("de" or "en"): a standard
 * phrase of the table in its words (a name in front kept: "EuroNight 40457: Verspätung von
 * einer Partnerbahn übernommen"); a text in another language than German or English as the
 * note [foreignNote] gives for its language ("Hinweis der Bahn (auf Ungarisch)"), the original
 * kept; German, English and what tells no language as they came. [writtenIn] is the language
 * found for the whole notice where it is known (a short headline alone tells less).
 */
fun shownRemark(text: String, language: String, foreignNote: (String) -> String, writtenIn: String? = null): ShownRemark {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return ShownRemark(text)
    val match = REMARK_PREFIX.matchEntire(trimmed)
    val prefix = match?.groupValues?.get(1)?.trim()
    val body = match?.groupValues?.get(2)?.trim() ?: trimmed
    fun withPrefix(words: String) = if (prefix == null) words else "$prefix: $words"
    remarkPhraseOf(body)?.let { (phrase, from) ->
        if (from == language) return ShownRemark(text)
        return ShownRemark(withPrefix(phrase.inLanguage(language)), original = trimmed, language = from.takeIf { it != "de" && it != "en" })
    }
    val found = writtenIn ?: remarkLanguage(body) ?: return ShownRemark(text)
    if (found == "de" || found == "en") return ShownRemark(text)
    return ShownRemark(withPrefix(foreignNote(found)), original = trimmed, language = found)
}

/**
 * [warning] with its summary and text in the app's language [language] (see [shownRemark]); the
 * words as they came in [Warning.original] where anything changed, the language of a foreign
 * one in [Warning.originalLanguage]. Unchanged where both were already fine. [kind] is what the
 * feed's codes say about the notice (see alertKindLine): it stands for a foreign text no phrase of
 * the table knows, in place of the bare note that it is foreign.
 */
fun inAppLanguage(warning: Warning, language: String, foreignNote: (String) -> String, kind: String? = null): Warning {
    if (warning.original != null) return warning
    // The language of the whole notice: its headline alone may be a few words of nothing typical.
    val whole = remarkLanguage(warning.summary + "\n" + warning.text)
    val note: (String) -> String = { kind ?: foreignNote(it) }
    val summary = shownRemark(warning.summary, language, note, whole)
    val text = shownRemark(warning.text, language, note, whole)
    if (summary.original == null && text.original == null) return warning
    val original = listOf(warning.summary, warning.text).map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
    // A text that only said the summary again in the same foreign words goes with it.
    val shownText = if (text.original != null && text.text == summary.text) "" else text.text
    return warning.copy(
        summary = summary.text,
        text = shownText,
        original = original,
        originalLanguage = summary.language ?: text.language,
    )
}

// GTFS-RT Alert.Cause and Alert.Effect in a few words, German and English; the codes that say
// nothing (UNKNOWN_CAUSE, OTHER_EFFECT, NO_EFFECT, …) are left out.
private val CAUSE_WORDS = mapOf(
    "TECHNICAL_PROBLEM" to ("technische Störung" to "technical problem"),
    "STRIKE" to ("Streik" to "strike"),
    "DEMONSTRATION" to ("Demonstration" to "demonstration"),
    "ACCIDENT" to ("Unfall" to "accident"),
    "HOLIDAY" to ("Feiertag" to "holiday"),
    "WEATHER" to ("Wetter" to "weather"),
    "MAINTENANCE" to ("Wartungsarbeiten" to "maintenance"),
    "CONSTRUCTION" to ("Bauarbeiten" to "construction work"),
    "POLICE_ACTIVITY" to ("Polizeieinsatz" to "police operation"),
    "MEDICAL_EMERGENCY" to ("Notarzteinsatz" to "medical emergency"),
)
private val EFFECT_WORDS = mapOf(
    "NO_SERVICE" to ("Verkehr unterbrochen" to "service interrupted"),
    "REDUCED_SERVICE" to ("weniger Fahrten" to "reduced service"),
    "SIGNIFICANT_DELAYS" to ("große Verspätungen" to "significant delays"),
    "DETOUR" to ("Umleitung" to "detour"),
    "ADDITIONAL_SERVICE" to ("zusätzliche Fahrten" to "additional service"),
    "MODIFIED_SERVICE" to ("geänderter Fahrplan" to "modified service"),
    "STOP_MOVED" to ("Halt verlegt" to "stop moved"),
    "ACCESSIBILITY_ISSUE" to ("eingeschränkt barrierefrei" to "limited step-free access"),
)

/**
 * What an alert is about by its codes alone ([cause] and [effect], the names of GTFS-RT as MOTIS
 * sends them): "Unfall, Verkehr unterbrochen", in [language] ("de" or "en"). For a notice whose
 * words are neither German nor English; null where the codes say nothing.
 */
fun alertKindLine(cause: String?, effect: String?, language: String): String? {
    val words = listOfNotNull(CAUSE_WORDS[cause?.trim()?.uppercase()], EFFECT_WORDS[effect?.trim()?.uppercase()])
        .map { (de, en) -> if (language == "de") de else en }
    if (words.isEmpty()) return null
    return words.joinToString(", ").replaceFirstChar { it.uppercase() }
}

/** The name of the language [code] (ISO 639-1) in the language [inLanguage]: "hu" in German is "Ungarisch". */
fun languageName(code: String, inLanguage: String): String {
    val name = Locale(code).getDisplayLanguage(Locale(inLanguage))
    return if (name.isNullOrBlank() || name == code) code else name.replaceFirstChar { it.titlecase(Locale(inLanguage)) }
}
