package io.github.jnbp.nextstop.data

import java.net.URLDecoder
import java.time.LocalDate
import java.time.LocalTime

/** Where a trip shared by another app came from: a text, a calendar entry (.ics) or a ticket (PDF). */
enum class TripImportKind { Text, Calendar, Pdf }

/**
 * What could be read from a trip that another app shared (DB Navigator, ÖBB, SBB, Google Maps,
 * a calendar entry, a ticket PDF): its two ends as their names, the day and the times as the
 * text gives them (local time of the trip), the stations where it changes, the trains and lines
 * it names ("ICE 1001", "RE 1", "S 5") and its links. Each part is null or empty where the
 * share does not name it. Nothing of it leaves the device; it only seeds a normal search.
 */
data class ImportedTrip(
    val from: String?,
    val to: String?,
    val date: LocalDate? = null,
    val departure: LocalTime? = null,
    val arrival: LocalTime? = null,
    /** Days after [date] (or after the day of [departure]) the trip arrives: 1 for a night train. */
    val arrivalDays: Int = 0,
    val changes: List<String> = emptyList(),
    val lines: List<String> = emptyList(),
    val links: List<String> = emptyList(),
    val kind: TripImportKind = TripImportKind.Text,
) {
    /** Both ends are known and differ: enough for a search. */
    val complete: Boolean get() = !from.isNullOrBlank() && !to.isNullOrBlank() && !from.trim().equals(to.trim(), ignoreCase = true)

    /** Looks like a trip rather than a place: both ends and at least a time, a day or a train. */
    val looksLikeTrip: Boolean get() = complete && (departure != null || arrival != null || date != null || lines.isNotEmpty())

    /** Nothing at all was recognised. */
    val empty: Boolean get() = from == null && to == null && date == null && departure == null && arrival == null && lines.isEmpty()
}

/** The most of a shared text that is read for a trip (a ticket's first pages; its terms come after). */
const val MAX_IMPORT_TEXT = 40_000

// ---- Words and patterns ----

private val URL = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

// A time as 08:15, 8:15, 08.15 (the dotted form only where a station or a keyword stands beside it), 8h15 (French), with "Uhr", "h" or am/pm.
private val TIME = Regex("""(?<![\d:.,\p{L}])([01]?\d|2[0-3])([:.h])([0-5]\d)(?![\d,])(?:\s*(Uhr|h\b|[aApP]\.?\s?[mM]\.?(?![\p{L}])))?""")

// "ab", "an", "dep", "arr" and their long forms, as a word of their own.
private val KIND_WORD = Regex(
    """(?<![\p{L}])(ab|an|abf|ank|abfahrt|ankunft|dep|arr|departure|arrival|departs|arrives|depart|arrive|départ|depart|arrivée|arrivee|arr|partenza|part|arrivo|salida|llegada|vertrek|aankomst|vertr|aank|odjazd|przyjazd|odj|przyj|odjezd|příjezd|prijezd|afgang|ankomst|avgång|avgang|indulás|indulas|érkezés|erkezes)(?![\p{L}])\.?:?""",
    RegexOption.IGNORE_CASE,
)

// The platform after a station: "Gl. 8", "Gleis 8 D-G", "Bstg. 2", "Steig A", "Platform 4", "Track 12", "Voie 3".
private val PLATFORM = Regex(
    """[,(]?\s*(?<![\p{L}])(Gl|Gleis|Bstg|Bahnsteig|Steig|Kante|Pl|Platform|Plattform|Track|Voie|Quai|Binario|Bin|Bft|Spoor|Perron|Peron|Nástupiště|Nastupiste|Nást|Kolej|Kol|Spor|Spår|Vágány|Vagany|Vág|Vía|Andén)\.?\s*:?\s*([0-9]{1,3}[a-zA-Z]?(?:\s?[A-G](?:-[A-G])?)?|[A-Z])(?![\p{L}\d])\)?""",
    RegexOption.IGNORE_CASE,
)

// Train and line names: a category and a number ("ICE 1001", "RE1", "S 5", "U2", "Bus 100", "Bus M41", "Tram 12").
private val TRAIN = Regex(
    """(?<![\p{L}\d])(ICE|ICD|ICL|IC|ECE|EC|EIC|EIP|EN|NJ|RJX|RJ|TGV|OUIGO|TER|FLX|IRE|IR|REX|REG|RE|RB|RV|MEX|ALX|ERB|CJX|WB|EST|THA|FR|FA|FB|AVE|AVLO|ALVIA|MD|SPR|TLK|Ex|Os|Sp|Rx|S|U|R|STR|Tram|TRAM|Bus|BUS)\s?([A-Z]?\d{1,5}[a-z]?)(?![\p{L}\d:.])""",
)

// A delay or a day after: "+5", "+1 Tag", "(+1)".
private val PLUS = Regex("""\(?\+\s?\d{1,3}\)?(\s*(Tag|Tage|day|days|d))?""", RegexOption.IGNORE_CASE)

private val WEEKDAY = Regex(
    """(?<![\p{L}])(Montag|Dienstag|Mittwoch|Donnerstag|Freitag|Samstag|Sonntag|Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday|Mo|Di|Mi|Do|Fr|Sa|So|Mon|Tue|Tues|Wed|Thu|Thur|Thurs|Fri|Sat|Sun|(?i:lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche|lunedì|martedì|mercoledì|giovedì|venerdì|sabato|domenica|lunes|martes|miércoles|jueves|viernes|sábado|domingo|maandag|dinsdag|woensdag|donderdag|vrijdag|zaterdag|zondag|poniedziałek|wtorek|środa|czwartek|piątek|sobota|niedziela|pondělí|úterý|středa|čtvrtek|pátek|neděle|mandag|tirsdag|onsdag|torsdag|fredag|lørdag|søndag|måndag|tisdag|lördag|söndag|hétfő|kedd|szerda|csütörtök|péntek|szombat|vasárnap))(\.|,|(?=\s+\d))""",
)

// Lines that are no stop of the trip.
private val SKIP_LINE = Regex(
    """(?<![\p{L}])(dauer|duration|fahrzeit|reisezeit|travel time|umstiegszeit|umstieg|umsteigen|transfer time|change time|preis|price|fußweg|fussweg|walk|gesamt|total|reservierung|reservation|wagen|coach|sitzplatz|seat|auftragsnummer|order number|buchungsnummer|ticket|durée|durata|duración|reistijd|czas podróży|doba jízdy|rejsetid|restid|menetidő|correspondance|cambio|transbordo|overstap|przesiadka|přestup|skift|byte|átszállás|prix|prezzo|precio|prijs|cena|pris|voiture|carrozza|coche|rijtuig|wagon|vůz|vogn|vagn|kocsi|posto|asiento|zitplaats|miejsce|místo|plads|billet|biglietto|billete|bilet|jízdenka|biljett|jegy|\p{L}*preis|gebucht|booked|gültig\p{L}*|valid|validity|\p{L}*tarif\p{L}*|tariff\p{L}*|fare zones?|tarifa|tariffa|geldig|platnost|platny|ważny)(?![\p{L}])""",
    RegexOption.IGNORE_CASE,
)

// rv133import: two days as a range ("15.01.27–16.01.27", "14.01.2027 bis 18.01.2027"): a ticket's validity, no stop.
private val DAY_RANGE = Regex("""(?<![\d.])\d{1,2}\.\s?\d{1,2}\.(?:\s?\d{4}|\d{2})?\s*(?:[-–—]|bis|to|until|au|al|tot|do|til|till)\s*\d{1,2}\.\s?\d{1,2}\.""", RegexOption.IGNORE_CASE)

// rv133review: a line that begins the way back of a ticket for both ways ("Rückfahrt am 18.01.2027").
private val RETURN_WORD = Regex(
    """(?<![\p{L}])(rückfahrt|rueckfahrt|return journey|return trip|return|inbound journey|retour|ritorno|vuelta|regreso|terugreis|terugrit|powrót|powrot|podróż powrotna|zpáteční|zpět|hjemrejse|returrejse|återresa|returresa|visszaút)(?![\p{L}])""",
    RegexOption.IGNORE_CASE,
)

/** rv133review: where the way back of a ticket begins: the index of its first call, the trains read before it, its day. */
private class ImportJourneyStart(var call: Int, val train: Int, val day: LocalDate?)

// Words before a route in a header: "Meine Reise:", "Hinfahrt:", "Your trip:".
private val HEADER_PREFIX = Regex(
    """^(meine reise|reise|ihre reise|deine reise|hinfahrt|rückfahrt|rueckfahrt|verbindung|fahrt|my trip|your trip|trip|journey|outward journey|outward|return journey|return|connection|route|reiseplan|itinerary|zug|train|bahn|voyage|trajet|aller|retour|viaggio|andata|ritorno|viaje|ida|vuelta|reis|heenreis|terugreis|podróż|cesta|rejse|resa|utazás)\s*(am|on|vom|le|il|el|op)?\s*:?\s*""",
    RegexOption.IGNORE_CASE,
)

private val EDGE_KIND = Regex(
    """(?i)^(ab|an|dep|arr|abfahrt|ankunft|departure|arrival)\b\.?:?\s*|\s*\b(ab|an|dep|arr|abfahrt|ankunft|departure|arrival)\.?:?$""",
)

private val STATION_WORDS = setOf(
    "hinfahrt", "rückfahrt", "rueckfahrt", "outward", "return", "journey", "reise", "meine reise", "verbindung", "connection",
    "trip", "my trip", "your trip", "abfahrt", "ankunft", "departure", "arrival", "gleis", "platform", "zug", "train", "uhr",
    "heute", "morgen", "today", "tomorrow", "von", "nach", "from", "to", "via", "über", "ab", "an", "dep", "arr", "route",
    "départ", "arrivée", "partenza", "arrivo", "salida", "llegada", "vertrek", "aankomst", "odjazd", "przyjazd", "odjezd",
    "příjezd", "afgang", "ankomst", "avgång", "indulás", "érkezés", "voie", "binario", "spoor", "peron", "spor", "spår",
    "vágány", "aujourd'hui", "demain", "oggi", "domani", "hoy", "mañana", "vandaag", "dzisiaj", "jutro", "dnes", "zítra",
    "i dag", "i morgen", "idag", "imorgon", "holnap", "voyage", "viaggio", "viaje", "reis", "podróż", "rejse", "resa",
)

private val WEEKDAYS_ONLY = Regex("""(?i)(mo|di|mi|do|fr|sa|so|mon|tue|wed|thu|fri|sat|sun|lu|ma|me|je|ve|sa|di)(\.?\s*[-–,/&+]\s*(mo|di|mi|do|fr|sa|so|mon|tue|wed|thu|fri|sat|sun|lu|ma|me|je|ve|sa|di)\.?)*""")

private val ARROW = Regex("""\s*(→|⟶|➔|➜|->|=>|»)\s*""")
private val DASH_ROUTE = Regex("""\s+[-–—]\s+""")
// "von A nach B" and its kin: de A à B, da A a B, de A a B, van A naar B, z A do B, fra A til B, från A till B.
private val FROM_TO = Regex("""(?i)^(?:von|from|ab|de|da|van|z|ze|fra|från)\s+(.+?)\s+(?:nach|to|bis|à|a|naar|do|til|till)\s+(.+)$""")

// ---- Dates ----

private val MONTHS: Map<String, Int> = buildMap {
    val names = listOf(
        // German, English, French, Italian, Spanish, Dutch, Polish (both cases), Czech (both cases), Danish, Swedish, Hungarian.
        listOf("januar", "jan", "jänner", "jän", "january", "janvier", "janv", "gennaio", "genn", "gen", "enero", "ene", "januari", "stycznia", "styczeń", "ledna", "leden", "január"),
        listOf("februar", "feb", "february", "feber", "février", "fevrier", "févr", "fevr", "febbraio", "febrero", "februari", "lutego", "luty", "února", "únor", "február", "febr"),
        listOf("märz", "mär", "maerz", "mrz", "march", "mar", "mars", "marzo", "maart", "marca", "marzec", "března", "březen", "marts", "március", "márc"),
        listOf("april", "apr", "avril", "avr", "aprile", "abril", "abr", "kwietnia", "kwiecień", "dubna", "duben", "április", "ápr"),
        listOf("mai", "may", "maggio", "mayo", "mei", "maja", "maj", "května", "květen", "május", "máj"),
        listOf("juni", "jun", "june", "juin", "giugno", "giu", "junio", "czerwca", "czerwiec", "června", "červen", "június", "jún"),
        listOf("juli", "jul", "july", "juillet", "juil", "luglio", "lug", "julio", "lipca", "lipiec", "července", "červenec", "július", "júl"),
        listOf("august", "aug", "août", "aout", "agosto", "augustus", "sierpnia", "sierpień", "srpna", "srpen", "augusti", "augusztus"),
        listOf("september", "sept", "sep", "septembre", "settembre", "sett", "septiembre", "setiembre", "września", "wrzesień", "září", "szeptember", "szept"),
        listOf("oktober", "okt", "october", "oct", "octobre", "ottobre", "ott", "octubre", "października", "październik", "října", "říjen", "október"),
        listOf("november", "nov", "novembre", "noviembre", "listopada", "listopad", "listopadu", "november"),
        listOf("dezember", "dez", "december", "dec", "décembre", "decembre", "déc", "dicembre", "dic", "diciembre", "grudnia", "grudzień", "prosince", "prosinec", "december"),
    )
    names.forEachIndexed { index, words -> words.forEach { put(it, index + 1) } }
}
private val MONTH_WORDS = MONTHS.keys.sortedByDescending { it.length }.joinToString("|")
// 16.12.2026 and, as in Czech and Polish, "16. 12. 2026".
private val DATE_DOTTED = Regex("""(?<![\d.])(\d{1,2})\.\s?(\d{1,2})\.(\s?\d{4}|\d{2})?(?![\d])""")
// Hungarian: 2026.12.16. or "2026. 12. 16."
private val DATE_YMD_DOTTED = Regex("""(?<![\d.])(\d{4})\.\s?(\d{1,2})\.\s?(\d{1,2})\.?(?![\d])""")
private val DATE_ISO = Regex("""(?<!\d)(\d{4})-(\d{2})-(\d{2})(?!\d)""")
private val DATE_SLASH = Regex("""(?<![\d/])(\d{1,2})/(\d{1,2})/(\d{4}|\d{2})(?![\d/])""")
private val DATE_DAY_MONTH = Regex("""(?i)(?<![\p{L}\d])(\d{1,2})\.?\s+($MONTH_WORDS)\.?(?:\s+(\d{4}))?(?![\p{L}])""")
private val DATE_MONTH_DAY = Regex("""(?i)(?<![\p{L}])($MONTH_WORDS)\.?\s+(\d{1,2})(?:st|nd|rd|th)?(?:,?\s+(\d{4}))?(?![\p{L}\d])""")
// "today" and "tomorrow" in the languages of the tickets (Hungarian "ma" is too short a word to be safe).
private val DATE_RELATIVE = Regex(
    """(?i)(?<![\p{L}])(heute|today|morgen|tomorrow|übermorgen|aujourd'hui|aujourd’hui|demain|oggi|domani|hoy|mañana|vandaag|dzisiaj|dziś|jutro|dnes|zítra|i dag|i morgen|idag|imorgon|i morgon|holnap)(?![\p{L}])""",
)

/**
 * The first day [text] names: 16.12.2026, 16.12.26, 16.12., 2026-12-16, 16/12/2026,
 * "16. Dezember 2026", "Mi., 16. Dez.", "Wed, 16 Dec 2026", "December 16, 2026", "heute",
 * "morgen". A day without a year is the next one from [today] on (a day just past, up to a
 * week ago, stays in this year). Null where it names none.
 */
fun findTripDate(text: String, today: LocalDate): LocalDate? {
    data class Hit(val at: Int, val date: LocalDate?)
    val hits = mutableListOf<Hit>()
    DATE_ISO.findAll(text).forEach { m ->
        hits += Hit(m.range.first, importDateOf(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()))
    }
    DATE_YMD_DOTTED.findAll(text).forEach { m ->
        hits += Hit(m.range.first, importDateOf(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()))
    }
    DATE_DOTTED.findAll(text).forEach { m ->
        val year = m.groupValues[3].trim().takeIf { it.isNotEmpty() }?.let { importFullYear(it) }
        hits += Hit(m.range.first, importWithYear(m.groupValues[1].toInt(), m.groupValues[2].toInt(), year, today))
    }
    DATE_SLASH.findAll(text).forEach { m ->
        val a = m.groupValues[1].toInt()
        val b = m.groupValues[2].toInt()
        val year = importFullYear(m.groupValues[3])
        // Day first unless that cannot be (12/16/2026 is December 16th).
        val (day, month) = if (b > 12 && a <= 12) b to a else a to b
        hits += Hit(m.range.first, importDateOf(year, month, day))
    }
    DATE_DAY_MONTH.findAll(text).forEach { m ->
        val month = MONTHS[m.groupValues[2].lowercase()] ?: return@forEach
        hits += Hit(m.range.first, importWithYear(m.groupValues[1].toInt(), month, m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt(), today))
    }
    DATE_MONTH_DAY.findAll(text).forEach { m ->
        val month = MONTHS[m.groupValues[1].lowercase()] ?: return@forEach
        hits += Hit(m.range.first, importWithYear(m.groupValues[2].toInt(), month, m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt(), today))
    }
    DATE_RELATIVE.findAll(text).forEach { m ->
        val days = when (m.groupValues[1].lowercase()) {
            "heute", "today", "aujourd'hui", "aujourd’hui", "oggi", "hoy", "vandaag", "dzisiaj", "dziś", "dnes", "i dag", "idag" -> 0L
            "übermorgen" -> 2L
            else -> 1L
        }
        hits += Hit(m.range.first, today.plusDays(days))
    }
    return hits.filter { it.date != null }.minByOrNull { it.at }?.date
}

private fun importFullYear(text: String): Int = text.toInt().let { if (text.length == 2) 2000 + it else it }

private fun importDateOf(year: Int, month: Int, day: Int): LocalDate? =
    if (month !in 1..12 || day !in 1..31 || year !in 2000..2100) null else try {
        LocalDate.of(year, month, day)
    } catch (e: java.time.DateTimeException) {
        null
    }

private fun importWithYear(day: Int, month: Int, year: Int?, today: LocalDate): LocalDate? {
    if (year != null) return importDateOf(year, month, day)
    val thisYear = importDateOf(today.year, month, day) ?: importDateOf(today.year + 1, month, day) ?: return null
    return if (thisYear.isBefore(today.minusDays(7))) importDateOf(today.year + 1, month, day) else thisYear
}

// ---- Times ----

private data class ImportTimeHit(val time: LocalTime, val range: IntRange, val dotted: Boolean)

private fun importTimesIn(text: String): List<ImportTimeHit> = TIME.findAll(text).mapNotNull { m ->
    var hour = m.groupValues[1].toInt()
    val minute = m.groupValues[3].toInt()
    val suffix = m.groupValues[4].lowercase().replace(".", "").replace(" ", "")
    if (suffix.startsWith("p") && hour in 1..11) hour += 12
    if (suffix.startsWith("a") && hour == 12) hour = 0
    ImportTimeHit(LocalTime.of(hour, minute), m.range, m.groupValues[2] == ".")
}.toList()

// ---- Trains ----

/** The trains and lines [text] names, as "ICE 1001", "RE 1", "S 5", "Bus M41", in their order. */
fun findTrains(text: String): List<String> = TRAIN.findAll(text).map { m ->
    val category = when (val c = m.groupValues[1]) {
        "TRAM" -> "Tram"
        "BUS" -> "Bus"
        else -> c
    }
    "$category ${m.groupValues[2]}"
}.distinct().toList()

/** A train or line name in one comparable form: "ICE1001", "S5", "BUSM41". */
fun importTrainKey(name: String): String = name.uppercase().filter { it.isLetterOrDigit() }

// ---- Links ----

/** What a link of a booking or a map names: the two ends and the time where it carries them. */
private data class ImportLinkFacts(val from: String?, val to: String?, val date: LocalDate?, val time: LocalTime?)

private val FROM_KEYS = setOf("so", "s", "von", "from", "origin", "saddr", "start", "startname", "fromname")
private val TO_KEYS = setOf("zo", "z", "nach", "to", "destination", "daddr", "ziel", "zielname", "toname")
private val DATE_KEYS = setOf("hd", "date", "datum", "dt", "day")
private val TIME_KEYS = setOf("time", "zeit", "ht", "uhrzeit")

private fun importDecode(text: String): String = try {
    URLDecoder.decode(text, "UTF-8")
} catch (e: IllegalArgumentException) {
    text
}

private fun importLinkFacts(link: String, today: LocalDate): ImportLinkFacts? {
    val query = link.substringAfter('?', "").substringBefore('#') + "&" + link.substringAfter('#', "")
    val params = query.split('&', ';').mapNotNull { part ->
        val eq = part.indexOf('=')
        if (eq <= 0) null else part.substring(0, eq).lowercase() to importDecode(part.substring(eq + 1)).trim()
    }.filter { it.second.isNotEmpty() }
    var from = params.firstOrNull { it.first in FROM_KEYS }?.second
    var to = params.firstOrNull { it.first in TO_KEYS }?.second
    // Google Maps: /maps/dir/<from>/<to>/ (a point "@52.5,13.4,12z" and "data=" are no place).
    val path = link.substringBefore('?').substringBefore('#')
    val dir = path.indexOf("/maps/dir/")
    if (dir >= 0 && (from == null || to == null)) {
        val parts = path.substring(dir + "/maps/dir/".length).split('/')
            .map { importDecode(it).trim() }
            .filter { it.isNotEmpty() && !it.startsWith("@") && !it.startsWith("data=") && !it.startsWith("am=") }
        if (parts.size >= 2) {
            from = from ?: parts.first()
            to = to ?: parts[1]
        }
    }
    val dateText = params.firstOrNull { it.first in DATE_KEYS }?.second
    val date = dateText?.let { findTripDate(it, today) ?: importCompactDate(it) }
    val time = (params.firstOrNull { it.first in TIME_KEYS }?.second ?: dateText?.substringAfter('T', ""))
        ?.let { importTimesIn(it).firstOrNull()?.time }
    if (from == null && to == null && date == null) return null
    // A place written as coordinates or an id only is no name to search for.
    fun named(text: String?): String? = text?.takeIf { t -> t.count { it.isLetter() } >= 2 && !t.startsWith("A=") }
    return ImportLinkFacts(named(from), named(to), date, time)
}

// 20261216 or 16122026 in a link.
private fun importCompactDate(text: String): LocalDate? {
    val digits = text.filter { it.isDigit() }
    if (digits.length != 8) return null
    return importDateOf(digits.substring(0, 4).toInt(), digits.substring(4, 6).toInt(), digits.substring(6, 8).toInt())
        ?: importDateOf(digits.substring(4, 8).toInt(), digits.substring(2, 4).toInt(), digits.substring(0, 2).toInt())
}

// ---- Stations ----

/** [raw] as the name of a station: without its platform, trains, delays, days and loose punctuation; null where nothing of a name is left. */
internal fun stationName(raw: String): String? {
    var s = raw
    s = PLATFORM.replace(s, " ")
    s = TRAIN.replace(s, " ")
    s = PLUS.replace(s, " ")
    s = WEEKDAY.replace(s, " ")
    s = s.replace(Regex("""\(\s*\)"""), " ")
    s = s.replace(Regex("""\s+"""), " ").trim()
    // "ab"/"an" left at an end ("ab Berlin Hbf"); one inside a name ("Neustadt an der Weinstraße") stays.
    s = EDGE_KIND.replace(s, "")
    s = s.replace(Regex("""\s+"""), " ").trim()
    s = s.trim(',', ';', ':', '-', '–', '—', '|', '·', '•', '(', ')', ' ', '.', '/')
    // An opening bracket left without its closing one (or the reverse) is cut off.
    if (s.count { it == '(' } != s.count { it == ')' }) s = s.replace("(", " ").replace(")", " ").replace(Regex("""\s+"""), " ").trim()
    if (s.count { it.isLetter() } < 2) return null
    if (s.lowercase() in STATION_WORDS) return null
    // Days of the week alone ("Mo-Fr", "Sa, So"): opening hours, no stop.
    if (WEEKDAYS_ONLY.matches(s)) return null
    if (s.length > 80) return null
    return s
}

// ---- The text ----

private enum class ImportCallKind { Departure, Arrival, Unknown }

private data class ImportCall(val station: String, val time: LocalTime, val kind: ImportCallKind)

private fun importKindOf(word: String): ImportCallKind = when (word.lowercase().trimEnd('.', ':')) {
    "ab", "abf", "abfahrt", "dep", "departure", "departs", "depart", "départ", "partenza", "part", "salida", "vertrek", "vertr",
    "odjazd", "odj", "odjezd", "afgang", "avgång", "avgang", "indulás", "indulas" -> ImportCallKind.Departure
    else -> ImportCallKind.Arrival
}

private fun importNormalise(text: String): String = text
    .replace(' ', ' ').replace(' ', ' ').replace(' ', ' ')
    .replace("\r\n", "\n").replace('\r', '\n')
    .replace('\t', ' ')

/**
 * Reads a trip from a text another app shared: the "Reise teilen" text of DB Navigator (German
 * or English: "ab 08:15 Berlin Hbf", "an 12:20 München Hbf", "ICE 1001", a bahn.de link), the
 * texts of ÖBB and SBB ("Wien Hbf (ab 08:30) → Salzburg Hbf (an 11:00)"), Google Maps
 * directions ("8:15 AM Berlin Hbf", a /maps/dir/ link) and any text of that kind: lines of a
 * time and a station, with or without "ab"/"an", a header "A → B", "von A nach B" or "A – B".
 * [today] gives the year of a day without one and the meaning of "heute"/"morgen". Never asks
 * anything of a server: a link that names only an id (as bahn.de's vbid) adds nothing.
 */
fun parseTripText(text: String, today: LocalDate, kind: TripImportKind = TripImportKind.Text): ImportedTrip {
    // A trip is told in its first pages: a longer text (terms, a book) is cut, so reading it stays quick.
    val clean = importNormalise(text.take(MAX_IMPORT_TEXT))
    val links = URL.findAll(clean).map { it.value.trimEnd('.', ',', ')', '>', '"', '\'') }.distinct().toList()
    val withoutLinks = URL.replace(clean, " ")
    val calls = mutableListOf<ImportCall>()
    var header: Pair<String, String>? = null
    val hintTimes = mutableListOf<Pair<LocalTime, ImportCallKind>>()
    var range: Pair<LocalTime, LocalTime>? = null
    val trains = mutableListOf<String>()
    val callDays = HashMap<Int, LocalDate>()
    val journeys = mutableListOf<ImportJourneyStart>()

    for (rawLine in withoutLinks.lines()) {
        val line = rawLine.replace(Regex("""\s+"""), " ").trim()
        if (line.isEmpty()) continue
        // rv133review: a line that names the way back and holds no stop: the calls after it are another journey.
        val journey = if (RETURN_WORD.containsMatchIn(line)) ImportJourneyStart(calls.size, trains.size, findTripDate(line, today)).also { journeys += it } else null
        trains += findTrains(line)
        if (DAY_RANGE.containsMatchIn(line)) continue
        val skip = SKIP_LINE.find(line)
        if (skip != null && (KIND_WORD.find(line)?.range?.first ?: Int.MAX_VALUE) > skip.range.first) continue
        // "ab 08:15 Berlin Hbf, Wagen 7": what follows such a word is no part of the stop.
        val kept = if (skip != null) line.substring(0, skip.range.first).trim() else line
        val segments = kept.split(ARROW).map { it.trim() }.filter { it.isNotEmpty() }
        val before = calls.size
        for (segment in segments) importCallsOf(segment, calls, hintTimes)?.let { range = range ?: it }
        if (calls.size == before && header == null) header = importHeaderOf(kept, segments)
        // rv133import: the day a stop of a timetable names on its own line ("Köln Hbf 15.01. ab 06:43").
        if (calls.size > before) findTripDate(kept, today)?.let { day -> for (i in before until calls.size) callDays[i] = day }
        if (calls.size > before && journey != null) journeys -= journey
    }

    val links2 = links.mapNotNull { importLinkFacts(it, today) }
    val linkFrom = links2.firstNotNullOfOrNull { it.from }
    val linkTo = links2.firstNotNullOfOrNull { it.to }

    // rv133import: where the trip is told with "ab" and "an" (a ticket's timetable), a time without
    // such a word is something else (a validity, a booking time): only the marked calls count.
    // rv133review: only where the marked calls are a trip of their own (the first leaves, the last
    // arrives); "Köln Hbf 06:43 / Hannover an … / Hannover ab … / Hamburg 11:02" keeps its ends.
    val marked = calls.indices.filter { calls[it].kind != ImportCallKind.Unknown }
    if (marked.size >= 2 && calls[marked.first()].kind == ImportCallKind.Departure && calls[marked.last()].kind == ImportCallKind.Arrival && marked.size < calls.size) {
        val days = marked.mapNotNull { i -> callDays[i]?.let { marked.indexOf(i) to it } }.toMap()
        journeys.forEach { j -> j.call = marked.count { it < j.call } }
        val keep = marked.map { calls[it] }
        calls.clear()
        calls += keep
        callDays.clear()
        callDays.putAll(days)
    }

    // rv133review: a ticket for both ways tells two journeys; the first that is not past is the trip
    // (the way back once the way there is past), else the first.
    val starts = journeys.filter { it.call in 1 until calls.size }.distinctBy { it.call }
    var journeyDay: LocalDate? = null
    if (starts.isNotEmpty()) {
        val bounds = listOf(0) + starts.map { it.call } + calls.size
        val dayOf = { k: Int -> (bounds[k] until bounds[k + 1]).firstNotNullOfOrNull { callDays[it] } ?: starts.getOrNull(k - 1)?.day }
        val pick = bounds.indices.take(bounds.size - 1).firstOrNull { k -> dayOf(k)?.isBefore(today) != true } ?: 0
        journeyDay = if (pick > 0) dayOf(pick) else null
        val from = bounds[pick]
        val until = bounds[pick + 1]
        val trainFrom = if (pick == 0) 0 else starts[pick - 1].train
        val trainUntil = starts.getOrNull(pick)?.train ?: trains.size
        val keepTrains = trains.subList(trainFrom, maxOf(trainFrom, trainUntil)).toList()
        trains.clear()
        trains += keepTrains
        val keep = calls.subList(from, until).toList()
        val days = (from until until).mapNotNull { i -> callDays[i]?.let { (i - from) to it } }.toMap()
        calls.clear()
        calls += keep
        callDays.clear()
        callDays.putAll(days)
    }

    // The kinds of calls without "ab"/"an": the first leaves, then each arrives and leaves in turn.
    val kinds = calls.mapIndexed { i, call ->
        if (call.kind != ImportCallKind.Unknown) call.kind
        else if (i == 0) ImportCallKind.Departure
        else if (i == calls.lastIndex) ImportCallKind.Arrival
        else {
            val previous = calls[i - 1]
            if (previous.station.equals(call.station, ignoreCase = true)) ImportCallKind.Departure
            else if (i % 2 == 1) ImportCallKind.Arrival else ImportCallKind.Departure
        }
    }
    val typed = calls.mapIndexed { i, call -> call.copy(kind = kinds[i]) }

    // Days passed: a time earlier than the one before (by more than an hour) is on the next day.
    var days = 0
    var last: LocalTime? = null
    typed.forEach { call ->
        val before = last
        if (before != null && call.time.isBefore(before.minusHours(1))) days++
        last = call.time
    }

    val from = typed.firstOrNull { it.kind == ImportCallKind.Departure }?.station ?: typed.firstOrNull()?.station
        ?: header?.first ?: linkFrom
    val to = typed.lastOrNull { it.kind == ImportCallKind.Arrival }?.station?.takeIf { typed.size >= 2 }
        ?: header?.second ?: linkTo
    val departure = typed.firstOrNull { it.kind == ImportCallKind.Departure }?.time
        ?: range?.first
        ?: hintTimes.firstOrNull { it.second == ImportCallKind.Departure }?.first
        ?: links2.firstNotNullOfOrNull { it.time }
        ?: hintTimes.firstOrNull { it.second == ImportCallKind.Unknown }?.first
    val arrival = typed.lastOrNull { it.kind == ImportCallKind.Arrival }?.time?.takeIf { typed.size >= 2 }
        ?: range?.second
        ?: hintTimes.firstOrNull { it.second == ImportCallKind.Arrival }?.first
    if (typed.size < 2 && departure != null && arrival != null && arrival.isBefore(departure)) days = 1

    // The stations of the changes: those called at between the ends, once each.
    val changes = typed.drop(1).dropLast(1).map { it.station }
        .filter { !it.equals(from, ignoreCase = true) && !it.equals(to, ignoreCase = true) }
        .distinctBy { it.lowercase() }

    // The day of the first departure where its line names one (a ticket can name the first day it is valid before), else the first day named.
    val fromCall = typed.indexOfFirst { it.kind == ImportCallKind.Departure }.takeIf { it >= 0 } ?: 0
    val date = callDays[fromCall] ?: journeyDay ?: findTripDate(withoutLinks, today) ?: links2.firstNotNullOfOrNull { it.date }
    return ImportedTrip(
        from = from,
        to = to,
        date = date,
        departure = departure,
        arrival = arrival,
        arrivalDays = days,
        changes = changes,
        lines = trains.distinctBy { importTrainKey(it) },
        links = links,
        kind = kind,
    )
}

/**
 * The calls of one [segment] of a line (a line split at its arrows) go into [calls]; a time
 * without a station into [hints]. Returns the two times of a bare range ("08:15 – 12:20").
 */
private fun importCallsOf(segment: String, calls: MutableList<ImportCall>, hints: MutableList<Pair<LocalTime, ImportCallKind>>): Pair<LocalTime, LocalTime>? {
    // Dates first, so "16.12." is never read as a time.
    val noDates = DATE_DOTTED.replace(DATE_ISO.replace(DATE_SLASH.replace(DATE_YMD_DOTTED.replace(segment, " "), " "), " "), " ")
    val times = importTimesIn(noDates)
    if (times.isEmpty()) return null
    // The word "ab"/"an" of each time stands right beside it ("ab 08:15", "08:15 an", "(ab 08:30)").
    val words = KIND_WORD.findAll(noDates).toList()
    val wordOf = times.map { hit ->
        words.filter { w -> importGap(w.range, hit.range) <= 3 }.minByOrNull { w -> importGap(w.range, hit.range) }
    }
    val cut = (times.map { it.range } + wordOf.filterNotNull().map { it.range }).sortedByDescending { it.first }
    var rest = noDates
    cut.distinct().forEach { r -> if (r.last < rest.length) rest = rest.removeRange(r) }
    rest = DATE_DAY_MONTH.replace(rest, " ")
    rest = DATE_MONTH_DAY.replace(rest, " ")
    rest = DATE_RELATIVE.replace(rest, " ")
    // "von A nach B um 09:05": a header with its time, no stop.
    val headerLike = FROM_TO.find(importHeaderSide(rest).trim())?.let { m -> stationName(m.groupValues[1]) != null && stationName(m.groupValues[2]) != null } == true
    val station = if (headerLike) null else importRowStation(segment, times.size) ?: stationName(rest)
    if (station == null) {
        val usable = times.indices.filter { !times[it].dotted || wordOf[it] != null }
        if (usable.size >= 2 && wordOf.all { it == null }) {
            val between = noDates.substring(times[usable[0]].range.last + 1, times[usable[1]].range.first).trim()
            if (between.isEmpty() || between in setOf("-", "–", "—", "bis", "to", "→")) return times[usable[0]].time to times[usable[1]].time
        }
        usable.firstOrNull()?.let { i -> hints += times[i].time to (wordOf[i]?.let { importKindOf(it.groupValues[1]) } ?: ImportCallKind.Unknown) }
        return null
    }
    if (times.size >= 2) {
        // "Erfurt Hbf an 10:02 ab 10:10": arrives, then leaves again.
        times.take(2).forEachIndexed { i, hit ->
            val k = wordOf[i]?.let { importKindOf(it.groupValues[1]) } ?: if (i == 0) ImportCallKind.Arrival else ImportCallKind.Departure
            calls += ImportCall(station, hit.time, k)
        }
        return null
    }
    calls += ImportCall(station, times[0].time, wordOf[0]?.let { importKindOf(it.groupValues[1]) } ?: ImportCallKind.Unknown)
    return null
}

/**
 * rv133import: the stop of a timetable row ("Köln Hbf 15.01. ab 06:43 5 ICE 2201 1 Sitzplatz"):
 * the name before its day and time, where the columns after the time (platform, train, notes)
 * begin with a number or a train, or nothing follows. Null where the row is not of that kind.
 */
private fun importRowStation(segment: String, timeCount: Int): String? {
    // The days blanked with as many spaces, so places in [segment] stay where they are.
    fun blank(r: Regex, t: String) = r.replace(t) { " ".repeat(it.value.length) }
    val aligned = blank(DATE_DOTTED, blank(DATE_ISO, blank(DATE_SLASH, blank(DATE_YMD_DOTTED, segment))))
    val times = importTimesIn(aligned)
    if (times.isEmpty() || times.size != timeCount) return null
    val words = KIND_WORD.findAll(aligned).toList()
    val firstWord = words.filter { importGap(it.range, times.first().range) <= 3 && it.range.first < times.first().range.first }.minByOrNull { importGap(it.range, times.first().range) }
    val start = minOf(times.first().range.first, firstWord?.range?.first ?: Int.MAX_VALUE)
    val lastWord = words.filter { importGap(it.range, times.last().range) <= 3 && it.range.first > times.last().range.last }.maxByOrNull { it.range.last }
    val end = maxOf(times.last().range.last, lastWord?.range?.last ?: -1) + 1
    val lead = aligned.substring(0, start)
    if (lead.isBlank()) return null
    val trail = aligned.substring(end).trim()
    val columns = trail.isEmpty() || trail.first().isDigit() || TRAIN.find(trail)?.range?.first == 0
    // Also a row whose day stood between the name and the time ("Köln Hbf 15.01. ab 06:43 WiFi").
    val dayBetween = lead.trimEnd().length < segment.substring(0, start).trimEnd().length
    if (!columns && !dayBetween) return null
    // "Hinfahrt am 15.01. ab 06:43 Köln Hbf": a header word before, the stop after (not "Bahnhof …").
    val head = lead.trim()
    val word = HEADER_PREFIX.find(head)?.groups?.get(1)?.range
    if (word != null && head.getOrNull(word.last + 1)?.isLetter() != true) return null
    return stationName(lead)
}

private fun importGap(a: IntRange, b: IntRange): Int = when {
    a.last < b.first -> b.first - a.last - 1
    b.last < a.first -> a.first - b.last - 1
    else -> 0
}

/** The two ends a header names: "A → B", "von A nach B", "from A to B", "A – B". */
private fun importHeaderOf(line: String, segments: List<String>): Pair<String, String>? {
    if (segments.size >= 2) {
        val a = stationName(importHeaderSide(segments.first()))
        val b = stationName(importHeaderSide(segments.last()))
        if (a != null && b != null) return a to b
    }
    val stripped = importHeaderSide(line)
    FROM_TO.find(stripped.trim())?.let { m ->
        val a = stationName(m.groupValues[1].substringBefore(','))
        val b = stationName(m.groupValues[2].substringBefore(','))
        if (a != null && b != null) return a to b
    }
    val dashed = stripped.split(DASH_ROUTE)
    if (dashed.size == 2) {
        val a = stationName(dashed[0])
        val b = stationName(dashed[1])
        if (a != null && b != null && dashed.none { side -> side.any { it.isDigit() } && TRAIN.find(side) == null }) return a to b
    }
    return null
}

private fun importHeaderSide(text: String): String {
    var s = HEADER_PREFIX.replace(text.trim(), "")
    s = DATE_YMD_DOTTED.replace(s, " ")
    s = DATE_DOTTED.replace(s, " ")
    s = DATE_ISO.replace(s, " ")
    s = DATE_DAY_MONTH.replace(s, " ")
    s = DATE_MONTH_DAY.replace(s, " ")
    s = TIME.replace(s, " ")
    s = DATE_RELATIVE.replace(s, " ")
    s = s.replace(Regex("""(?i)\s+(um|at|am|on)\s*$"""), " ")
    return s
}
