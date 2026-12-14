package io.github.jnbp.nextstop.data

/**
 * What a disruption notice ([Warning]) is about, for whether it raises the warning sign:
 *
 * - [Accessibility]: lifts, escalators and step-free access ("Aufzug außer Betrieb"). It
 *   matters to those who travel step-free (the accessibility setting is not "none"); for the
 *   others it stays in the detail of a journey, quietly, without the sign and without a count.
 * - [Disruption]: everything else, detours, cancellations, closures, replacement buses; it
 *   always raises the sign, as every notice did before.
 */
enum class NoticeKind { Disruption, Accessibility }

// The codes HAFAS gives remarks about step-free access and its equipment (BVG "bf", DB "EA",
// "EH", "RO", "RG", "OA"), lower case.
private val ACCESSIBILITY_CODES = setOf("bf", "ea", "eh", "ro", "rg", "oa")

// Parts of words that name lifts, escalators or step-free access, in German and English; parts,
// so compounds count too ("Bahnsteigaufzug", "Aufzugsstörung", "elevators").
private val ACCESSIBILITY_PARTS = listOf(
    "aufzug", "aufzüg", "fahrstuhl", "fahrstühl", "rolltreppe", "fahrtreppe", "barrierefrei", "stufenfrei",
    "elevator", "escalator", "step-free", "step free", "wheelchair access",
)

// Whole words for a lift ("Lift", "lifts"), which as a part would match other words.
private val LIFT_WORD = Regex("\\blifts?\\b", RegexOption.IGNORE_CASE)

// Parts of words of a real disruption of the service. A notice that has one of them always
// raises the sign, even where it also names a lift ("Ersatzverkehr ... Aufzug nutzen").
// "Gesperrt", "Störung", "Ausfall" and "außer Betrieb" are not among them: a lift has those too.
private val DISRUPTION_PARTS = listOf(
    "ersatzverkehr", "schienenersatz", "sev ", "umleitung", "umgeleitet", "zugausfall", "fahrtausfall", "fahrten aus", "fällt aus", "fallen aus",
    "entfällt", "entfallen", "verkehrt nicht", "kein halt", "ohne halt", "hält nicht", "halten nicht",
    "pendelverkehr", "streckensperrung", "bahnhof gesperrt", "station gesperrt", "haltestelle gesperrt",
    "verlegt", "verspätung", "unterbrochen", "unterbrechung", "streik", "einsatz",
    "replacement", "detour", "diverted", "diversion", "cancel", "does not stop", "do not stop", "not stopping",
    "no service", "not running", "suspended", "interrupted", "delay", "relocated", "strike", "station closed",
    "stop closed", "line closed",
)

/** rv160: true when [summary] or [text] names a disruption of the service (see noticeLabel). */
internal fun noticeNamesDisruption(summary: String, text: String): Boolean {
    val words = (summary + " " + text).lowercase() + " "
    return DISRUPTION_PARTS.any { it in words }
}

/** The [NoticeKind] of [warning], by the code of its remark and by the words of its text. */
fun noticeKind(warning: Warning): NoticeKind = noticeKindOf(warning.summary, warning.text, warning.code)

/** rv149: the [NoticeKind] of a notice of the disruption watch and the overview, by its words (it has no remark code). */
fun disruptionKind(item: Disruption): NoticeKind = noticeKindOf(item.summary, item.text, null)

private fun noticeKindOf(summary: String, text: String, remarkCode: String?): NoticeKind {
    val words = (summary + " " + text).lowercase() + " "
    if (DISRUPTION_PARTS.any { it in words }) return NoticeKind.Disruption
    val code = remarkCode?.trim()?.lowercase()
    if (code != null && code in ACCESSIBILITY_CODES) return NoticeKind.Accessibility
    if (ACCESSIBILITY_PARTS.any { it in words } || LIFT_WORD.containsMatchIn(words)) return NoticeKind.Accessibility
    return NoticeKind.Disruption
}

/**
 * True when [warning] raises the warning sign for a traveller who travels step-free ([stepFree]) or not.
 * rv120: never a notice the traveller has acknowledged ([acknowledged], see NoticeAcks): it folds
 * into the quiet line of hidden notices instead.
 */
fun warningAlerts(warning: Warning, stepFree: Boolean, acknowledged: (Warning) -> Boolean = NoticeAcks::isAcknowledged): Boolean =
    (stepFree || noticeKind(warning) != NoticeKind.Accessibility) && !acknowledged(warning)

/** The notices of [warnings] that raise the warning sign (see [warningAlerts]); the others are [quietWarnings] and [acknowledgedWarnings]. */
fun alertingWarnings(warnings: List<Warning>, stepFree: Boolean, acknowledged: (Warning) -> Boolean = NoticeAcks::isAcknowledged): List<Warning> =
    warnings.filter { warningAlerts(it, stepFree, acknowledged) }

/** The notices of [warnings] shown only quietly in the detail of a journey: about lifts and the like, without step-free travel (not those acknowledged). */
fun quietWarnings(
    warnings: List<Warning>,
    stepFree: Boolean,
    acknowledged: (Warning) -> Boolean = NoticeAcks::isAcknowledged,
    shown: Boolean = accessNoticesShown(stepFree, barrierNoticesWanted),
): List<Warning> =
    if (!shown) emptyList() else warnings.filter { !acknowledged(it) && !(stepFree || noticeKind(it) != NoticeKind.Accessibility) }

/** rv120: the notices of [warnings] the traveller has acknowledged (see NoticeAcks): the line "1 ausgeblendete Meldung". */
fun acknowledgedWarnings(warnings: List<Warning>, acknowledged: (Warning) -> Boolean = NoticeAcks::isAcknowledged): List<Warning> =
    warnings.filter(acknowledged)

/**
 * rv149: whether notices about lifts and step-free access are shown at all: always for step-free
 * travel ([stepFree]), else as the traveller chose ([wanted], "Hinweise zu Aufzügen und
 * Barrieren", off by default). Shown without step-free travel they stay quiet (see quietWarnings).
 */
fun accessNoticesShown(stepFree: Boolean, wanted: Boolean): Boolean = stepFree || wanted

/** rv149: [items] without the notices about lifts and step-free access when those are not [shown] (cards, maps, the overview). */
fun visibleDisruptions(items: List<Disruption>, shown: Boolean = accessNoticesShown(stepFreeWalks, barrierNoticesWanted)): List<Disruption> =
    if (shown) items else items.filter { disruptionKind(it) != NoticeKind.Accessibility }

/**
 * rv149: the notices of [items] worth a notification: about lifts and step-free access only for
 * step-free travel ([stepFree]); for everyone else a broken lift is no news to be woken for.
 */
fun pushedDisruptions(items: List<Disruption>, stepFree: Boolean = stepFreeWalks): List<Disruption> =
    if (stepFree) items else items.filter { disruptionKind(it) != NoticeKind.Accessibility }
