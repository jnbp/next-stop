package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.text.Normalizer
import kotlin.math.abs

/** How well the connection found stands for the imported trip. */
enum class ImportMatch {
    /** Every train the share names is in it. */
    SameTrains,

    /** Some of the trains the share names are in it. */
    SomeTrains,

    /** The share names no train (or none of them is in it): the connection closest in time with the same changes. */
    Closest,
}

/** The connection picked for an imported trip and how well it matches. */
data class ImportPick(val journey: Journey, val match: ImportMatch)

/**
 * When the imported trip leaves, in [zone]: its day (today where it names none) at its
 * departure; null without a departure time.
 */
fun importDeparture(trip: ImportedTrip, today: LocalDate, zone: ZoneId): OffsetDateTime? {
    val time = trip.departure ?: return null
    return ZonedDateTime.of(trip.date ?: today, time, zone).toOffsetDateTime()
}

/** When the imported trip arrives, in [zone]; null without an arrival time. */
fun importArrival(trip: ImportedTrip, today: LocalDate, zone: ZoneId): OffsetDateTime? {
    val time = trip.arrival ?: return null
    return ZonedDateTime.of((trip.date ?: today).plusDays(trip.arrivalDays.toLong()), time, zone).toOffsetDateTime()
}

/**
 * The time to search from for an imported trip: a little before its departure, so the very
 * train is among the first results; without a time, now on its day where that is today or
 * the day is unknown, else 06:00 on its day.
 */
fun importSearchTime(trip: ImportedTrip, now: OffsetDateTime, zone: ZoneId): OffsetDateTime {
    val today = now.atZoneSameInstant(zone).toLocalDate()
    importDeparture(trip, today, zone)?.let { return it.minusMinutes(IMPORT_SEARCH_LEAD_MINUTES) }
    val day = trip.date ?: return now
    if (!day.isAfter(today)) return now
    return ZonedDateTime.of(day, LocalTime.of(6, 0), zone).toOffsetDateTime()
}

private const val IMPORT_SEARCH_LEAD_MINUTES = 3L

/** Whether [name] (as "ICE 1001", "RE 1") is the line of the ride [leg]: by its name, or by its category and train number. */
fun rideMatches(name: String, leg: Leg): Boolean {
    val wanted = importTrainKey(name)
    if (wanted.isEmpty() || leg.walking) return false
    val keys = listOfNotNull(leg.line, leg.timetableLine).map { importTrainKey(it) } + leg.throughRuns.mapNotNull { it.line?.let(::importTrainKey) }
    if (keys.any { it == wanted }) return true
    // "ICE 1001" for a ride named "ICE" with the train number 1001, or "ICE 1001" for "ICE 1001 (Sprinter)".
    val category = wanted.takeWhile { it.isLetter() }
    val number = wanted.drop(category.length)
    if (number.isEmpty()) return false
    val trainNo = leg.trainNumber?.filter { it.isLetterOrDigit() }?.uppercase()
    if (trainNo == number && keys.any { it.startsWith(category) }) return true
    // A long train number stands for itself even where the category is written another way (ICE/ICE-Sprinter).
    return number.length >= 3 && number.all { it.isDigit() } && (trainNo == number || keys.any { k -> k.endsWith(number) && k.dropLast(number.length).all { it.isLetter() } })
}

/**
 * The score of [journey] for the imported [trip] (higher is better): every named train in it
 * counts most, then the departure close to the one shared (and the arrival), then the same
 * number of changes; a cancelled connection falls back.
 */
fun importScore(trip: ImportedTrip, journey: Journey, departure: OffsetDateTime?, arrival: OffsetDateTime?): Int {
    val rides = journey.rides
    var score = 0
    val hits = trip.lines.count { name -> rides.any { rideMatches(name, it) } }
    score += hits * 1_000
    if (trip.lines.isNotEmpty() && hits == trip.lines.size) score += 500
    val leaves = rides.firstOrNull()?.let { it.plannedDeparture ?: it.departure } ?: journey.departure
    val arrives = rides.lastOrNull()?.let { it.plannedArrival ?: it.arrival } ?: journey.arrival
    if (departure != null) score -= (abs(Duration.between(departure, leaves).toMinutes()) * 10).coerceAtMost(5_000).toInt()
    if (arrival != null) score -= (abs(Duration.between(arrival, arrives).toMinutes()) * 5).coerceAtMost(2_500).toInt()
    val wantedChanges = when {
        trip.changes.isNotEmpty() -> trip.changes.size
        trip.lines.size >= 2 -> trip.lines.size - 1
        else -> null
    }
    if (wantedChanges != null) score -= abs(journey.transfers - wantedChanges) * 150
    if (journey.cancelled) score -= 3_000
    return score
}

/** The connection among [journeys] that is the imported [trip] best (see [importScore]); null for none. */
fun bestImportMatch(trip: ImportedTrip, journeys: List<Journey>, departure: OffsetDateTime?, arrival: OffsetDateTime?): ImportPick? {
    val best = journeys.maxByOrNull { importScore(trip, it, departure, arrival) } ?: return null
    val hits = trip.lines.count { name -> best.rides.any { rideMatches(name, it) } }
    val match = when {
        trip.lines.isNotEmpty() && hits == trip.lines.size -> ImportMatch.SameTrains
        hits > 0 -> ImportMatch.SomeTrains
        else -> ImportMatch.Closest
    }
    return ImportPick(best, match)
}

/**
 * How alike the name of a station a share gives ([wanted]) and the name of a stop found are,
 * from 0 to 100: the same name 100, then the share of their words in common ("Hbf" and
 * "Hauptbahnhof" are one word, as are umlauts and their spelling out).
 */
fun stationNameScore(wanted: String, found: String): Int {
    val a = nameWords(wanted)
    val b = nameWords(found)
    if (a.isEmpty() || b.isEmpty()) return 0
    if (a == b) return 100
    val common = a.intersect(b.toSet()).size
    val union = (a + b).toSet().size
    var score = common * 90 / union
    // The first word (the town) in common counts extra.
    if (a.first() == b.first()) score += 10
    return score.coerceAtMost(99)
}

private fun nameWords(name: String): List<String> {
    val lower = name.lowercase()
        .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
    val plain = Normalizer.normalize(lower, Normalizer.Form.NFD).replace(Regex("""\p{M}+"""), "")
    return plain.split(Regex("""[^a-z0-9]+""")).filter { it.isNotEmpty() }.map { word ->
        when (word) {
            "hauptbahnhof", "hbf" -> "hbf"
            "bahnhof", "bf", "bhf" -> "bf"
            "station", "stn" -> "bf"
            "sankt", "st" -> "st"
            else -> word
        }
    }.filter { it !in NAME_FILLERS }
}

private val NAME_FILLERS = setOf("de", "der", "am", "im", "an", "a", "d", "s", "u")

/**
 * Whether a connection leaving at [departure] and there at [arrival] is to be started live now
 * rather than planned: from half an hour before it leaves until it arrives.
 */
fun importLiveNow(departure: OffsetDateTime, arrival: OffsetDateTime, now: OffsetDateTime): Boolean =
    !now.isBefore(departure.minusMinutes(LIVE_OFFER_MINUTES)) && now.isBefore(arrival)

private const val LIVE_OFFER_MINUTES = 30L
