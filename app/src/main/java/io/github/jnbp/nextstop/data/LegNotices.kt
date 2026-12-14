package io.github.jnbp.nextstop.data

/*
 * rv160: the notices of a journey where they belong. A notice that a ride carries is told at
 * that ride (its text once, at the first ride that carries it; any later ride that carries it
 * too gets a flag that leads there), and the top of the journey keeps one calm summary row.
 * Notices without a ride (a station, the walkthrough's drill, lifts) stay at the top, where the
 * summary row unfolds them in place. Which notices are shown at all (acknowledged ones, lifts
 * without step-free travel) is decided before, see NoticeKinds; this file only places them.
 */

/** How a notice is named: a real disruption of the service ("Störung") or a notice ("Hinweis"). */
enum class NoticeLabel { Disruption, Info }

// Words of a disruption of the service, beyond those of noticeKind's list (which keeps "Störung"
// out because a lift has one too): here a lift is ruled out first, so these may count.
private val DISRUPTION_WORDS = listOf(
    "störung", "stoerung", "bauarbeit", "baumaßnahme", "baumassnahme", "sperrung", "gesperrt", "polizei", "feuerwehr",
    "notarzt", "disruption", "engineering work", "closure", "closed", "police",
)

/**
 * [NoticeLabel] of [warning]: a lift or step-free notice is always a "Hinweis"; one that names a
 * disruption of the service (delays, cancellations, replacement buses, an operation of the
 * police, works that close a line) a "Störung"; anything else a "Hinweis".
 */
fun noticeLabel(warning: Warning): NoticeLabel {
    // What the source itself says comes first (see Warning.sourceLabel, alertEffectLabel).
    warning.sourceLabel?.let { return it }
    if (noticeKind(warning) == NoticeKind.Accessibility) return NoticeLabel.Info
    if (noticeNamesDisruption(warning.summary, warning.text)) return NoticeLabel.Disruption
    val words = (warning.summary + " " + warning.text).lowercase()
    return if (DISRUPTION_WORDS.any { it in words }) NoticeLabel.Disruption else NoticeLabel.Info
}

// GTFS-RT Alert.Effect: those that change the service itself are a disruption; NO_EFFECT,
// ADDITIONAL_SERVICE and ACCESSIBILITY_ISSUE a notice; OTHER_EFFECT and UNKNOWN_EFFECT say nothing.
private val DISRUPTION_EFFECTS = setOf("NO_SERVICE", "REDUCED_SERVICE", "SIGNIFICANT_DELAYS", "DETOUR", "MODIFIED_SERVICE", "STOP_MOVED")
private val INFO_EFFECTS = setOf("NO_EFFECT", "ADDITIONAL_SERVICE", "ACCESSIBILITY_ISSUE")
private val EFFECT_NAMES = mapOf(
    1 to "NO_SERVICE", 2 to "REDUCED_SERVICE", 3 to "SIGNIFICANT_DELAYS", 4 to "DETOUR", 5 to "ADDITIONAL_SERVICE",
    6 to "MODIFIED_SERVICE", 7 to "OTHER_EFFECT", 8 to "UNKNOWN_EFFECT", 9 to "STOP_MOVED", 10 to "NO_EFFECT", 11 to "ACCESSIBILITY_ISSUE",
)

/**
 * rv160: the [NoticeLabel] a GTFS-RT alert gives itself: by its effect (MOTIS sends its name,
 * gtfs.de its number, see [gtfsEffectLabel]); where the effect says nothing, by
 * the severity MOTIS sends ("SEVERE" a disruption, "INFO" a notice); null where neither says.
 */
fun alertEffectLabel(effect: String?, severity: String? = null): NoticeLabel? {
    val name = effect?.trim()?.uppercase()
    return when {
        name in DISRUPTION_EFFECTS -> NoticeLabel.Disruption
        name in INFO_EFFECTS -> NoticeLabel.Info
        else -> when (severity?.trim()?.uppercase()) {
            "SEVERE" -> NoticeLabel.Disruption
            "INFO" -> NoticeLabel.Info
            else -> null
        }
    }
}

/** rv160: [alertEffectLabel] for the number of a GTFS-RT effect (gtfs.de ServiceAlerts). */
fun gtfsEffectLabel(effect: Int?): NoticeLabel? = alertEffectLabel(effect?.let { EFFECT_NAMES[it] })

/** The label of a group of notices: all disruptions, all notices, or mixed ([NoticeGroupLabel.Mixed] reads as "n Hinweise"). */
enum class NoticeGroupLabel { Disruptions, Infos, Mixed }

/** The group label of [warnings] (see [NoticeGroupLabel]); [NoticeGroupLabel.Infos] for none. */
fun noticeGroupLabel(warnings: List<Warning>): NoticeGroupLabel {
    val labels = warnings.map(::noticeLabel).toSet()
    return when {
        labels == setOf(NoticeLabel.Disruption) -> NoticeGroupLabel.Disruptions
        NoticeLabel.Disruption in labels -> NoticeGroupLabel.Mixed
        else -> NoticeGroupLabel.Infos
    }
}

/** What a notice is about in one word, for the summary row; most telling first (what happens before why). */
enum class NoticeKeyword { Replacement, Cancellations, Detour, Closure, Delays, Construction, Emergency, Strike, Lift }

private val KEYWORD_WORDS: List<Pair<NoticeKeyword, List<String>>> = listOf(
    NoticeKeyword.Replacement to listOf("ersatzverkehr", "schienenersatz", "sev ", "replacement"),
    NoticeKeyword.Cancellations to listOf("ausfall", "ausfäll", "fällt aus", "fallen aus", "entfällt", "entfallen", "cancel"),
    NoticeKeyword.Detour to listOf("umleitung", "umgeleitet", "detour", "divert"),
    NoticeKeyword.Closure to listOf("sperrung", "gesperrt", "unterbroch", "unterbrechung", "closed", "closure", "interrupt", "suspend"),
    NoticeKeyword.Delays to listOf("verspätung", "verspaetung", "verzögerung", "delay"),
    NoticeKeyword.Construction to listOf("bauarbeit", "baumaßnahme", "baumassnahme", "construction", "engineering work"),
    NoticeKeyword.Emergency to listOf("polizei", "feuerwehr", "notarzt", "rettungs", "einsatz", "police", "emergency"),
    NoticeKeyword.Strike to listOf("streik", "strike"),
    NoticeKeyword.Lift to listOf("aufzug", "aufzüg", "fahrstuhl", "rolltreppe", "fahrtreppe", "elevator", "escalator"),
)

// Words that say nothing on their own at the head of a notice.
private val GENERIC_HEADS = setOf(
    "störung", "stoerung", "hinweis", "hinweise", "information", "info", "achtung", "wichtig", "aktuell", "meldung",
    "disruption", "notice", "notices", "important", "please", "bitte",
)

/** One short keyword of [warning] or, where none is known, the first words of its summary (or text): [Keyword.Known] or [Keyword.Words]. */
sealed class Keyword {
    data class Known(val keyword: NoticeKeyword) : Keyword()
    data class Words(val words: String) : Keyword()
}

/** The [Keyword] of [warning] for the summary row; at most [maxChars] characters when it is its own words. */
fun noticeKeyword(warning: Warning, maxChars: Int = 28): Keyword {
    val words = (warning.summary + " " + warning.text).lowercase() + " "
    KEYWORD_WORDS.firstOrNull { (_, parts) -> parts.any { it in words } }?.let { return Keyword.Known(it.first) }
    val source = warning.summary.ifBlank { warning.text }
    val tokens = source.split(Regex("\\s+")).map { it.trim(' ', '.', ':', ',', ';', '!', '-', '–') }.filter { it.isNotEmpty() }
    val meaningful = tokens.dropWhile { it.lowercase() in GENERIC_HEADS }.ifEmpty { tokens }
    var out = ""
    for (token in meaningful.take(3)) {
        val next = if (out.isEmpty()) token else "$out $token"
        if (next.length > maxChars) break
        out = next
    }
    if (out.isEmpty()) out = meaningful.firstOrNull()?.take(maxChars).orEmpty()
    return Keyword.Words(out)
}

/**
 * Where the notices of a journey are told:
 * - [home]: by leg index, the notices whose text stands at that ride (each notice at one ride only);
 * - [flags]: by leg index, the leg whose text a flag there opens (a ride's own index where it is home);
 * - [general]: the notices of no ride, told at the top;
 * - [order]: every notice in the order the summary names them (rides first, by leg, then the general ones).
 */
data class LegNoticePlan(
    val home: Map<Int, List<Warning>>,
    val flags: Map<Int, Int>,
    val general: List<Warning>,
) {
    /** The notices at rides, in the order of the rides. */
    val atRides: List<Warning> get() = home.keys.sorted().flatMap { home.getValue(it) }

    /** Every notice: those at rides first, then the general ones. */
    val all: List<Warning> get() = atRides + general

    /** The leg the summary row leads to (the first ride with a notice); null where none is at a ride. */
    val firstHome: Int? get() = home.keys.minOrNull()

    /** The label of the flag at [legIndex]: by the notices it opens; null where it has none. */
    fun flagLabel(legIndex: Int): NoticeLabel? {
        val target = flags[legIndex] ?: return null
        val notices = home[target].orEmpty()
        return if (notices.any { noticeLabel(it) == NoticeLabel.Disruption }) NoticeLabel.Disruption else NoticeLabel.Info
    }

    companion object {
        val Empty = LegNoticePlan(emptyMap(), emptyMap(), emptyList())
    }
}

// The same notice on two rides (MOTIS gives a station's notice to the ride that arrives and the one that leaves).
private fun sameNotice(warning: Warning): Triple<String, String, String?> = Triple(warning.summary, warning.text, warning.original)

/**
 * Places [notices] (those to show, see alertingWarnings) at the rides of [legs] that carry them.
 * A notice about lifts and step-free access, or one no ride carries, is general. A walk never
 * carries a flag: its notice is a station's, told at the top.
 */
fun planLegNotices(legs: List<Leg>, notices: List<Warning>): LegNoticePlan {
    if (notices.isEmpty()) return LegNoticePlan.Empty
    val home = linkedMapOf<Int, MutableList<Warning>>()
    val flags = linkedMapOf<Int, Int>()
    val general = mutableListOf<Warning>()
    val rideKeys = legs.map { leg -> if (leg.walking) emptySet() else leg.warnings.map(::sameNotice).toSet() }
    notices.distinctBy(::sameNotice).forEach { notice ->
        val key = sameNotice(notice)
        val carriers = rideKeys.indices.filter { key in rideKeys[it] }
        if (carriers.isEmpty() || noticeKind(notice) == NoticeKind.Accessibility) {
            general += notice
            return@forEach
        }
        val first = carriers.first()
        home.getOrPut(first) { mutableListOf() } += notice
        flags[first] = first
        carriers.drop(1).forEach { other -> if (other !in flags) flags[other] = first }
    }
    return LegNoticePlan(home.toSortedMap(), flags.toSortedMap(), general)
}
