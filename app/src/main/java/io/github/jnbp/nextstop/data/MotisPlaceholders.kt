package io.github.jnbp.nextstop.data

/**
 * rv162: values a feed writes where it has nothing ("?", "-", "unknown"). Transitous gave a night
 * train Berlin to Munich (12.12.) "?" as route, trip, shown and long name and as its operator id,
 * with mode OTHER: read as names, these left a bare "?" on its badge, and no fallback ever ran.
 * At the reading of MOTIS answers such a value counts as no value at all.
 */
internal fun isPlaceholderText(value: String?): Boolean {
    val text = value?.trim() ?: return true
    if (text.isEmpty()) return true
    return text.lowercase() in PLACEHOLDERS
}

private val PLACEHOLDERS = setOf("?", "??", "???", "-", "--", "–", "—", "unknown", "n/a", "na", "null", "none")

/** Modes of rail, as MOTIS names them for a leg or among the modes a stop serves. */
private val RAIL_MODES = setOf(
    "HIGHSPEED_RAIL", "LONG_DISTANCE", "NIGHT_RAIL", "REGIONAL_RAIL", "REGIONAL_FAST_RAIL", "RAIL",
)

// Names of stations of the railway in the languages of the feeds.
private val RAIL_NAME = Regex(
    "(?i)(\\bhbf\\b|hauptbahnhof|\\bbahnhof\\b|\\bbf\\.?\\b|\\bbhf\\b|\\bstation\\b|\\bgare\\b|\\bstazione\\b|\\bstacja\\b|\\bnádraží\\b|\\bcentraal\\b)",
)

/**
 * rv162: the mode a leg of mode OTHER most likely has, where that is safe to say: a ride between
 * two stations of the railway (both ends serve rail by MOTIS's own list of modes, or both are named
 * as stations) is a train: a long-distance one from two hours on, else a regional one. Null where
 * nothing says rail; the ride then keeps no product and its badge says "Fahrt".
 */
internal fun inferredOtherMode(
    fromModes: Collection<String>,
    toModes: Collection<String>,
    fromName: String?,
    toName: String?,
    durationSeconds: Long,
): String? {
    val railByModes = fromModes.any { it in RAIL_MODES } && toModes.any { it in RAIL_MODES }
    val railByNames = fromName != null && toName != null && RAIL_NAME.containsMatchIn(fromName) && RAIL_NAME.containsMatchIn(toName)
    if (!railByModes && !railByNames) return null
    return if (durationSeconds >= LONG_RIDE_SECONDS) "LONG_DISTANCE" else "REGIONAL_RAIL"
}

private const val LONG_RIDE_SECONDS = 2L * 60 * 60
