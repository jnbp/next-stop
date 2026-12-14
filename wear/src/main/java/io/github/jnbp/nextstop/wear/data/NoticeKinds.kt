package io.github.jnbp.nextstop.wear.data

/*
 * rv196: notices about lifts, escalators and step-free access on the watch, as on the phone
 * (app: data/NoticeKinds.kt, the same words): they show only where the phone says so
 * (WatchSettingKeys.PHONE_LIFT_NOTICES, its step-free travel); a broken lift is no news to most.
 * The watch has no remark codes of its notices, so only the words count (as the phone does for
 * the notices of its disruption watch). Plain Kotlin, tested on the JVM (NoticeKindsTest).
 */

// Parts of words that name lifts, escalators or step-free access, in German and English; parts,
// so compounds count too ("Bahnsteigaufzug", "Aufzugsstörung", "elevators").
private val ACCESSIBILITY_PARTS = listOf(
    "aufzug", "aufzüg", "fahrstuhl", "fahrstühl", "rolltreppe", "fahrtreppe", "barrierefrei", "stufenfrei",
    "elevator", "escalator", "step-free", "step free", "wheelchair access",
)

// Whole words for a lift ("Lift", "lifts"), which as a part would match other words.
private val LIFT_WORD = Regex("\\blifts?\\b", RegexOption.IGNORE_CASE)

// Parts of words of a real disruption of the service: a notice with one of them always shows,
// even where it also names a lift ("Ersatzverkehr ... Aufzug nutzen").
private val DISRUPTION_PARTS = listOf(
    "ersatzverkehr", "schienenersatz", "sev ", "umleitung", "umgeleitet", "zugausfall", "fahrtausfall", "fahrten aus", "fällt aus", "fallen aus",
    "entfällt", "entfallen", "verkehrt nicht", "kein halt", "ohne halt", "hält nicht", "halten nicht",
    "pendelverkehr", "streckensperrung", "bahnhof gesperrt", "station gesperrt", "haltestelle gesperrt",
    "verlegt", "verspätung", "unterbrochen", "unterbrechung", "streik", "einsatz",
    "replacement", "detour", "diverted", "diversion", "cancel", "does not stop", "do not stop", "not stopping",
    "no service", "not running", "suspended", "interrupted", "delay", "relocated", "strike", "station closed",
    "stop closed", "line closed",
)

/** True when a notice of [title] and [body] is about lifts and step-free access, not a disruption of the service. */
fun isAccessibilityNotice(title: String, body: String): Boolean {
    val words = ("$title $body").lowercase() + " "
    if (DISRUPTION_PARTS.any { it in words }) return false
    return ACCESSIBILITY_PARTS.any { it in words } || LIFT_WORD.containsMatchIn(words)
}

/** True when [notice] shows on the watch: always, except one about lifts while [liftNotices] is off. */
fun noticeShown(notice: RunNotice, liftNotices: Boolean): Boolean =
    liftNotices || !isAccessibilityNotice(notice.title, notice.body)

/** Whether the phone's choice in [settings] shows notices about lifts ([forced] wins, the store pictures); off by default. */
fun liftNoticesShown(settings: Map<String, SyncedSetting>, forced: Boolean? = null): Boolean =
    forced ?: settingFlag(settings, WatchSettingKeys.PHONE_LIFT_NOTICES, default = false)
