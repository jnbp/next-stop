package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime

/*
 * rv162: a long-distance ride the timetable names in no way (Transitous, a night train Berlin
 * to Munich on 12.12.: "?" in every field, see isPlaceholderText) is looked up at HAFAS like a
 * train known by its number alone (see RideKindCheck): at the board of the station it leaves,
 * at its planned departure. Without a number to match by, the run must leave within
 * UNNAMED_MATCH_MINUTES and head where the ride heads; where several do, nothing is guessed.
 */

/** Two runs leaving this far apart as planned may be one ride without a name. */
internal const val UNNAMED_MATCH_MINUTES = 2L

/** The name shown in the journey's id for a ride that had no name before HAFAS gave it one. */
internal const val UNNAMED_TIMETABLE_LINE = "?"

/** True when [leg] is a long-distance ride without any name, to be looked up at HAFAS. */
fun wantsUnnamedLookup(leg: Leg): Boolean =
    !leg.walking && leg.tripId != null && leg.line == null && leg.timetableLine == null && leg.product == "express"

/**
 * The run among [theirs] (a HAFAS board) that is the unnamed ride leaving at [planned] towards
 * [direction]: planned within [UNNAMED_MATCH_MINUTES], heading the same way. Null where none,
 * or where more than one does (no guess), or where the ride has no direction to match by.
 */
fun matchingUnnamedRun(planned: OffsetDateTime?, direction: String?, theirs: List<Departure>): Departure? {
    val at = planned?.toEpochSecond() ?: return null
    val heading = placeWords(direction ?: return null).ifEmpty { return null }
    val near = theirs.filter { run ->
        val time = (run.plannedTime ?: run.time)?.toEpochSecond() ?: return@filter false
        !run.additional && run.line.isNotBlank() && !isPlaceholderText(run.line) &&
            kotlin.math.abs(time - at) <= UNNAMED_MATCH_MINUTES * 60
    }
    val same = near.filter { run -> sameHeading(heading, placeWords(run.direction)) }
    return same.singleOrNull()
}

/** The fix for an unnamed ride that is [run] at HAFAS: its name, product and colours. */
fun unnamedFixOf(run: Departure): RideKindFix =
    RideKindFix(run.line.trim(), run.product.ifEmpty { "express" }, run.providerColor, run.providerTextColor)

// Words of a place's name that tell it from others: "München Hbf" and "München Hauptbahnhof" alike.
private fun placeWords(name: String): Set<String> =
    name.lowercase()
        .replace(Regex("\\(.*?\\)"), " ")
        .split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.length >= 3 && it !in STATION_WORDS }
        .toSet()

private fun sameHeading(ours: Set<String>, theirs: Set<String>): Boolean =
    theirs.isNotEmpty() && (theirs.any { it in ours } || ours.any { it in theirs })

private val STATION_WORDS = setOf("hbf", "hauptbahnhof", "bahnhof", "bhf", "station", "gare", "stazione", "centrale")
