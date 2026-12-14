package io.github.jnbp.nextstop.data

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/*
 * What the disruption watch has told the user already, per watched way or place, so the same
 * disruption is reported once. A notice used to be known by the hash of its whole text
 * ([Disruption.id]), kept for three days: a text that names a day or a time ("bis 3.12., 4 Uhr",
 * "Stand 06:15"), a copy cut short by another source, or another id of the provider the next
 * day made it a new notice, reported again. Here a notice is known by what it says without its
 * dates and times ([noticeTextKey]), by its headline and lines, or by the provider's own id,
 * and is reported again only when it says something new, or comes back after it was gone for
 * a day. Free of Android; the watch (ui/DisruptionWatch.kt) stores it as JSON.
 */

/** A disruption not seen for this long (ms) is forgotten: back then, it is news again. */
const val MEMORY_KEEP_MILLIS = 14L * 24 * 60 * 60 * 1000

/** A disruption that was gone for this long (ms) and comes back is reported again. */
const val MEMORY_GONE_MILLIS = 24L * 60 * 60 * 1000

/** At most this many disruptions are remembered per way or place, the ones seen last. */
const val MEMORY_PER_SCOPE = 120

/** And for at most this many ways and places, those looked at last. */
const val MEMORY_SCOPES = 60

/**
 * One disruption as it was told: [textKey] and [titleKey] of what it said ([noticeTextKey]),
 * the [lines] its text is about, how grave it was ([severity], see [noticeSeverity]), the ids
 * the provider gave it so far, when it was first and last seen and, while it is gone, since
 * when ([missingSince]; null while it is there).
 */
data class RememberedNotice(
    val textKey: String,
    val titleKey: String,
    val lines: Set<String>,
    val severity: Int,
    val providerIds: Set<String>,
    val firstSeen: Long,
    val lastSeen: Long,
    val missingSince: Long? = null,
)

private val WEEKDAY_BEFORE_DATE = Regex("""\b(mo|di|mi|do|fr|sa|so|mon|tue|wed|thu|fri|sat|sun)\.?,?\s*(?=\d)""")
private const val MONTHS = "januar|februar|märz|maerz|april|mai|juni|juli|august|september|oktober|november|dezember|" +
    "january|february|march|may|june|july|october|december|jan|feb|mär|mar|apr|jun|jul|aug|sep|sept|okt|oct|nov|dez|dec"
private val DATE_WITH_MONTH = Regex("""\b\d{1,2}\.?\s?($MONTHS)\b\.?(\s?\d{4})?""")
private val MONTH_WITH_DAY = Regex("""\b($MONTHS)\.?\s\d{1,2}(st|nd|rd|th)?\b(,?\s?\d{4})?""")
private val ISO_DATE = Regex("""\b\d{4}-\d{2}-\d{2}(t\d{2}:\d{2}(:\d{2})?)?""")
private val DOTTED_DATE = Regex("""\b\d{1,2}\.\s?\d{1,2}\.(\s?\d{4}|\s?\d{2}\b)?""")
private val CLOCK_TIME = Regex("""\b\d{1,2}[:.]\d{2}(:\d{2})?\s?(uhr|h\b|am\b|pm\b)?""")
private val HOUR = Regex("""\b\d{1,2}\s?(uhr|am\b|pm\b)""")
private val DAY_WORDS = Regex(
    """\b(montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonnabend|sonntag|monday|tuesday|wednesday|thursday|friday|saturday|sunday|""" +
        """heute|morgen|gestern|übermorgen|today|tomorrow|yesterday|stand|aktualisiert|updated|ca|circa|etwa|voraussichtlich)\b""",
)

/**
 * What a notice says, without what moves from day to day: its dates, times and days of the
 * week, words such as "heute" and "Stand", case, punctuation and placeholders. Two fetches of
 * one disruption give the same key although its validity ("bis 3.12., 4 Uhr") moved on; line
 * numbers and stop names stay in. Empty for a text without words.
 */
fun noticeTextKey(text: String): String {
    var plain = withoutPlaceholders(text).lowercase(Locale.ROOT)
    plain = WEEKDAY_BEFORE_DATE.replace(plain, " ")
    plain = ISO_DATE.replace(plain, " ")
    plain = DATE_WITH_MONTH.replace(plain, " ")
    plain = MONTH_WITH_DAY.replace(plain, " ")
    plain = DOTTED_DATE.replace(plain, " ")
    plain = CLOCK_TIME.replace(plain, " ")
    plain = HOUR.replace(plain, " ")
    plain = DAY_WORDS.replace(plain, " ")
    return normalNotice(plain)
}

private val GRAVE_WORDS = listOf(
    "kein zugverkehr", "kein verkehr", "kein betrieb", "eingestellt", "unterbrochen", "unterbrechung", "gesperrt", "sperrung",
    "fällt aus", "fallen aus", "ausfall", "entfällt", "entfallen", "no service", "suspended", "cancelled", "canceled", "closed",
)
private val MILD_WORDS = listOf(
    "verspätung", "unregelmäßig", "umleitung", "umgeleitet", "ersatzverkehr", "eingeschränkt", "einschränkung", "verzögerung",
    "delay", "diversion", "diverted", "replacement", "reduced",
)

/** How grave a notice reads: 2 where nothing runs (no service, closed, cancelled), 1 for delays and diversions, else 0. */
fun noticeSeverity(summary: String, text: String): Int {
    val words = (summary + " " + text).lowercase(Locale.ROOT)
    return when {
        GRAVE_WORDS.any { it in words } -> 2
        MILD_WORDS.any { it in words } -> 1
        else -> 0
    }
}

/** The lines a notice is about as its text names them, as keys ("u6", "m45"); empty where it names none. */
private fun aboutKeys(item: Disruption): Set<String> = item.about.mapTo(HashSet()) { it.line.filter { c -> !c.isWhitespace() }.lowercase(Locale.ROOT) }

/** [item] as it is remembered when seen at [now]. */
fun rememberedOf(item: Disruption, now: Long): RememberedNotice = RememberedNotice(
    textKey = noticeTextKey(item.summary + " " + item.text),
    titleKey = noticeTextKey(item.summary),
    lines = aboutKeys(item),
    severity = noticeSeverity(item.summary, item.text),
    providerIds = item.providerIds,
    firstSeen = now,
    lastSeen = now,
)

/**
 * True when [fresh] (a notice as just seen) is the disruption [known] stands for: the same
 * words but for dates and times; or an id of the provider in common; or the same headline
 * about lines in common (the text below it rewritten).
 */
internal fun sameDisruption(known: RememberedNotice, fresh: RememberedNotice): Boolean {
    if (fresh.textKey.isNotEmpty() && fresh.textKey == known.textKey) return true
    if (fresh.providerIds.any { it in known.providerIds }) return true
    return fresh.titleKey.isNotEmpty() && fresh.titleKey == known.titleKey && fresh.lines.any { it in known.lines }
}

/**
 * True when [fresh] says something [known] did not: it is about a line more, reads graver, or
 * has other words (after [noticeTextKey]: other dates and times alone are nothing new).
 */
internal fun changedMaterially(known: RememberedNotice, fresh: RememberedNotice): Boolean =
    fresh.textKey != known.textKey || fresh.severity > known.severity || !known.lines.containsAll(fresh.lines)

/** What a look at a way or place gave: the notices to [report], and what is [remembered] from now on. */
data class MemoryStep(val report: List<Disruption>, val remembered: List<RememberedNotice>)

/**
 * A look at one watched way or place at [now]: [current] are its notices, [known] what was
 * remembered of it. Reported are the notices that are no known disruption ([sameDisruption]),
 * those that say something new ([changedMaterially]), and those back after having been gone
 * for [MEMORY_GONE_MILLIS] (gone since the first look that did not find them). Everything
 * seen is remembered as it is now; what is not there is marked gone, and forgotten
 * [MEMORY_KEEP_MILLIS] after it was last seen; at most [MEMORY_PER_SCOPE], the latest seen.
 */
fun rememberNotices(known: List<RememberedNotice>, current: List<Disruption>, now: Long): MemoryStep {
    val left = known.toMutableList()
    val kept = ArrayList<RememberedNotice>()
    val report = ArrayList<Disruption>()
    for (item in current) {
        val fresh = rememberedOf(item, now)
        // The very same words first, so two notices of one headline find each its own.
        val at = left.indexOfFirst { it.textKey == fresh.textKey && fresh.textKey.isNotEmpty() }.takeIf { it >= 0 }
            ?: left.indexOfFirst { sameDisruption(it, fresh) }.takeIf { it >= 0 }
        if (at == null) {
            // Twice in one look (two copies the merge left apart): told once.
            if (kept.none { it.firstSeen == now && sameDisruption(it, fresh) && !changedMaterially(it, fresh) }) report.add(item)
            kept.add(fresh)
            continue
        }
        val before = left.removeAt(at)
        val back = before.missingSince != null && now - before.missingSince >= MEMORY_GONE_MILLIS
        if (back || changedMaterially(before, fresh)) report.add(item)
        kept.add(
            fresh.copy(
                lines = before.lines + fresh.lines,
                severity = maxOf(before.severity, fresh.severity).takeIf { !back } ?: fresh.severity,
                providerIds = (before.providerIds + fresh.providerIds).let { ids -> if (ids.size > MAX_PROVIDER_IDS) fresh.providerIds else ids },
                firstSeen = if (back) now else before.firstSeen,
            ),
        )
    }
    // Not there this time: gone since now, unless it was gone already.
    for (gone in left) {
        if (now - gone.lastSeen < MEMORY_KEEP_MILLIS) kept.add(if (gone.missingSince == null) gone.copy(missingSince = now) else gone)
    }
    return MemoryStep(report, kept.sortedByDescending { it.lastSeen }.take(MEMORY_PER_SCOPE))
}

private const val MAX_PROVIDER_IDS = 24

/**
 * The whole memory ([scopes]: a way or place to what is remembered of it) at [now] without
 * what is out of date ([MEMORY_KEEP_MILLIS]) and bounded to [MEMORY_SCOPES], the ones seen last.
 */
fun trimmedMemory(scopes: Map<String, List<RememberedNotice>>, now: Long): Map<String, List<RememberedNotice>> =
    scopes.mapValues { (_, list) -> list.filter { now - it.lastSeen < MEMORY_KEEP_MILLIS } }
        .filterValues { it.isNotEmpty() }
        .entries.sortedByDescending { entry -> entry.value.maxOf { it.lastSeen } }
        .take(MEMORY_SCOPES)
        .associate { it.key to it.value }

/** The memory as JSON, to be stored. */
fun memoryJson(scopes: Map<String, List<RememberedNotice>>): String {
    val root = JSONObject()
    for ((scope, list) in scopes) {
        val array = JSONArray()
        for (item in list) {
            val entry = JSONObject()
                .put("t", item.textKey)
                .put("h", item.titleKey)
                .put("l", JSONArray(item.lines.sorted()))
                .put("s", item.severity)
                .put("p", JSONArray(item.providerIds.sorted()))
                .put("f", item.firstSeen)
                .put("n", item.lastSeen)
            if (item.missingSince != null) entry.put("m", item.missingSince)
            array.put(entry)
        }
        root.put(scope, array)
    }
    return root.toString()
}

/** The memory stored as [text]; empty for none or one that cannot be read. */
fun memoryOf(text: String?): Map<String, List<RememberedNotice>> {
    if (text.isNullOrEmpty()) return emptyMap()
    return try {
        val root = JSONObject(text)
        val out = LinkedHashMap<String, List<RememberedNotice>>()
        for (scope in root.keys()) {
            val array = root.optJSONArray(scope) ?: continue
            out[scope] = (0 until array.length()).mapNotNull { index ->
                val entry = array.optJSONObject(index) ?: return@mapNotNull null
                fun strings(key: String): Set<String> =
                    entry.optJSONArray(key)?.let { list -> (0 until list.length()).mapTo(LinkedHashSet()) { list.optString(it) } }.orEmpty()
                RememberedNotice(
                    textKey = entry.optString("t"),
                    titleKey = entry.optString("h"),
                    lines = strings("l"),
                    severity = entry.optInt("s"),
                    providerIds = strings("p"),
                    firstSeen = entry.optLong("f"),
                    lastSeen = entry.optLong("n"),
                    missingSince = if (entry.has("m")) entry.optLong("m") else null,
                )
            }
        }
        out
    } catch (e: Exception) {
        emptyMap()
    }
}
