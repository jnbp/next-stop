package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.PlatformKind
import io.github.jnbp.nextstop.data.plainStopName
import io.github.jnbp.nextstop.data.railReplacement
import io.github.jnbp.nextstop.data.rapidLineName
import io.github.jnbp.nextstop.data.shownPlatform
import io.github.jnbp.nextstop.data.shownPositionLabel
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The words of [journeyPlainText], as format templates of the string resources ("%1$s ab
 * %2$s"), so the text can be built and tested without Android.
 */
data class JourneyTextWords(
    /** "%1$s → %2$s": from and to. */
    val title: String,
    /** Pattern of [DateTimeFormatter] for the day: "EEEE, dd.MM.". */
    val datePattern: String,
    /** "%1$s bis %2$s": departure and arrival. */
    val timeRange: String,
    val minutes: String,
    val hours: String,
    val hoursMinutes: String,
    val noChange: String,
    val oneChange: String,
    val changes: String,
    /** "Richtung %1$s". */
    val direction: String,
    /** "%1$s ab %2$s": time and stop. */
    val departs: String,
    /** "%1$s an %2$s": time and stop. */
    val arrives: String,
    val platform: String,
    val bay: String,
    /** "Bahnsteig %1$s, Gleis %2$s": where a railway names both. */
    val platformTrack: String = "%1\$s/%2\$s",
    val position: String,
    val walkToStop: String,
    val walkToLine: String,
    val walkToEnd: String,
    val cycleToStop: String,
    val cycleToLine: String,
    val cycleToEnd: String,
    /** "Sitzen bleiben, weiter als %1$s". */
    val staySeated: String,
    val cancelled: String,
    val railReplacement: String,
    /** "Ersatzverkehr statt %1$s". */
    val railReplacementFor: String,
)

private val TEXT_CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private const val TEXT_BULLET = "▸ "
private const val TEXT_INDENT = "   "

// As on screen: the local time of the stop (the offset the time carries, see data/StopTimeZones.kt).
private fun OffsetDateTime.textClock(): String = format(TEXT_CLOCK)

private fun String.fill(locale: Locale, vararg args: Any): String = String.format(locale, this, *args)

/** A time span as people say it: "23 Min.", from an hour on "1 Std. 5 Min." or "2 Std.". */
internal fun journeyTextDuration(minutes: Long, words: JourneyTextWords, locale: Locale): String {
    val whole = minutes.coerceAtLeast(0)
    val hours = whole / 60
    val rest = whole % 60
    return when {
        hours == 0L -> words.minutes.fill(locale, rest)
        rest == 0L -> words.hours.fill(locale, hours)
        else -> words.hoursMinutes.fill(locale, hours, rest)
    }
}

/** The changes of [journey] for the traveller: a ride that goes on in the same vehicle (stayOnBoard) is no change. */
internal fun journeyTextChanges(journey: Journey): Int {
    val rides = journey.rides
    return (rides.size - 1 - rides.drop(1).count { it.stayOnBoard }).coerceAtLeast(0)
}

/** A live time with its delay behind it: "14:05 (+2)"; the time alone where it is on time or early. */
private fun timeWithDelay(time: OffsetDateTime, delay: Long): String =
    if (delay > 0) "${time.textClock()} (+$delay)" else time.textClock()

/** Where a ride is boarded: the "Pos." of a bus or tram stop the app knows, else the platform ("Gleis 1", "Steig 3"); null where none is known. */
private fun boardingPlace(leg: Leg, words: JourneyTextWords, locale: Locale): String? {
    shownPositionLabel(leg.boardingSpot?.label)?.let { return words.position.fill(locale, it) }
    val shown = shownPlatform(leg.departurePlatform, leg.product) ?: return null
    return when (shown.kind) {
        PlatformKind.Track -> words.platform.fill(locale, shown.name)
        PlatformKind.Bay -> words.bay.fill(locale, shown.name)
        PlatformKind.PlatformTrack -> words.platformTrack.fill(locale, shown.name, shown.track.orEmpty())
        PlatformKind.Text -> shown.name
    }
}

private fun lineOf(leg: Leg): String = leg.line ?: leg.product

/** The first row of a ride: "▸ U5 Richtung Hönow", with "fällt aus" or "Ersatzverkehr statt S1" where it is so. */
private fun rideHead(leg: Leg, seated: Boolean, words: JourneyTextWords, locale: Locale): String {
    val head = if (seated) {
        words.staySeated.fill(locale, lineOf(leg))
    } else {
        listOfNotNull(lineOf(leg), leg.direction?.let { words.direction.fill(locale, it.plainStopName()) }).joinToString(" ")
    }
    val marks = listOfNotNull(
        words.cancelled.takeIf { leg.cancelled },
        leg.railReplacement?.let { replacement ->
            replacement.replaced?.let { words.railReplacementFor.fill(locale, it) } ?: words.railReplacement
        },
    )
    return TEXT_BULLET + (listOf(head) + marks).joinToString(" · ")
}

/** The blocks of one ride: its line, where it starts and where it ends; a vehicle that changes its line on the way (throughRuns) gets one more block per change. */
private fun rideBlocks(leg: Leg, seated: Boolean, words: JourneyTextWords, locale: Locale): List<String> {
    val start = listOfNotNull(leg.from.plainStopName(), boardingPlace(leg, words, locale)).joinToString(", ")
    val rows = mutableListOf(rideHead(leg, seated, words, locale), TEXT_INDENT + words.departs.fill(locale, timeWithDelay(leg.departure, leg.departureDelayMinutes), start))
    val blocks = mutableListOf<String>()
    for (run in leg.throughRuns.filter { it.lineChanges }) {
        blocks += rows.joinToString("\n")
        rows.clear()
        rows += TEXT_BULLET + words.staySeated.fill(locale, rapidLineName(run.line, leg.product) ?: run.line.orEmpty())
        rows += TEXT_INDENT + words.departs.fill(locale, run.departure.textClock(), run.atName.plainStopName())
    }
    rows += TEXT_INDENT + words.arrives.fill(locale, timeWithDelay(leg.arrival, leg.arrivalDelayMinutes), leg.to.plainStopName())
    blocks += rows.joinToString("\n")
    return blocks
}

/**
 * [journey] as a plain text to send, in blocks with a blank line between them:
 *
 * ```
 * Hauptbahnhof → Ostkreuz
 * Freitag, 20.11. · 14:03 bis 14:26
 * 23 Min. · 1 Umstieg
 *
 * ▸ U5 Richtung Hönow
 *    14:03 ab Hauptbahnhof, Gleis 1
 *    14:11 an Alexanderplatz
 *
 * ▸ 4 Min. zu Fuß zur S5
 * ...
 * ```
 *
 * Times are the live ones, a delay behind them ("14:05 (+2)"). Walks in a row count as one;
 * a walk of no whole minute is left out. A ride that goes on in the same vehicle reads
 * "Sitzen bleiben, weiter als S5".
 */
fun journeyPlainText(journey: Journey, fromName: String, toName: String, words: JourneyTextWords, locale: Locale): String {
    val day = journey.departure.format(DateTimeFormatter.ofPattern(words.datePattern, locale))
    val changes = journeyTextChanges(journey)
    val head = listOf(
        words.title.fill(locale, fromName.plainStopName(), toName.plainStopName()),
        day + " · " + words.timeRange.fill(locale, journey.departure.textClock(), journey.arrival.textClock()),
        journeyTextDuration(journey.durationMinutes, words, locale) + " · " + when (changes) {
            0 -> words.noChange
            1 -> words.oneChange
            else -> words.changes.fill(locale, changes)
        },
    ).joinToString("\n")
    val blocks = mutableListOf(head)
    var walk = 0L
    var cycling = false
    var lastRide: Leg? = null
    for (leg in journey.legs) {
        if (leg.walking) {
            walk += Duration.between(leg.departure, leg.arrival).toMinutes().coerceAtLeast(0)
            cycling = cycling || leg.cycling
            continue
        }
        val seated = lastRide != null && leg.stayOnBoard
        if (walk > 0 && !seated) {
            val span = journeyTextDuration(walk, words, locale)
            blocks += TEXT_BULLET + if (lastRide == null) {
                (if (cycling) words.cycleToStop else words.walkToStop).fill(locale, span, leg.from.plainStopName())
            } else {
                (if (cycling) words.cycleToLine else words.walkToLine).fill(locale, span, lineOf(leg))
            }
        }
        walk = 0L
        cycling = false
        blocks += rideBlocks(leg, seated, words, locale)
        lastRide = leg
    }
    if (walk > 0) {
        blocks += TEXT_BULLET + (if (cycling) words.cycleToEnd else words.walkToEnd).fill(locale, journeyTextDuration(walk, words, locale))
    }
    return blocks.joinToString("\n\n")
}
