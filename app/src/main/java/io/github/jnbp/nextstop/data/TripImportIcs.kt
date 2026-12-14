package io.github.jnbp.nextstop.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** One event of a calendar file: its texts and its start and end in the zone of the trip. */
internal data class IcsEvent(
    val summary: String,
    val location: String,
    val description: String,
    val url: String?,
    val start: LocalDateTime?,
    val end: LocalDateTime?,
)

/**
 * The events of an iCalendar text (.ics, as DB Navigator, bahn.de, ÖBB and SBB send a trip "to
 * the calendar"): folded lines joined, escapes undone, DTSTART/DTEND with TZID, in UTC ("Z"),
 * floating or a whole day; times in UTC or another zone are given in [zone].
 */
internal fun icsEvents(text: String, zone: ZoneId): List<IcsEvent> {
    // Unfold: a line that starts with a space or a tab goes on the line before.
    val unfolded = text.replace("\r\n", "\n").replace('\r', '\n').replace(Regex("""\n[ \t]"""), "")
    val events = mutableListOf<IcsEvent>()
    var props: MutableMap<String, Pair<Map<String, String>, String>>? = null
    for (line in unfolded.lines()) {
        val upper = line.trim().uppercase()
        if (upper == "BEGIN:VEVENT") {
            props = mutableMapOf()
            continue
        }
        if (upper == "END:VEVENT") {
            props?.let { p -> events += eventOf(p, zone) }
            props = null
            continue
        }
        val current = props ?: continue
        val colon = valueColon(line)
        if (colon <= 0) continue
        val head = line.substring(0, colon)
        val value = line.substring(colon + 1)
        val parts = head.split(';')
        val name = parts.first().trim().uppercase()
        val params = parts.drop(1).mapNotNull { p ->
            val eq = p.indexOf('=')
            if (eq <= 0) null else p.substring(0, eq).trim().uppercase() to p.substring(eq + 1).trim().trim('"')
        }.toMap()
        // The first of a repeated property counts (DESCRIPTION of another language comes later).
        if (name !in current) current[name] = params to value
    }
    return events.sortedBy { it.start ?: LocalDateTime.MAX }
}

// The colon that ends the name and the parameters: not one inside a quoted parameter.
private fun valueColon(line: String): Int {
    var quoted = false
    line.forEachIndexed { i, c ->
        if (c == '"') quoted = !quoted
        if (c == ':' && !quoted) return i
    }
    return -1
}

private fun unescape(text: String): String = buildString {
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c == '\\' && i + 1 < text.length) {
            when (val n = text[i + 1]) {
                'n', 'N' -> append('\n')
                else -> append(n)
            }
            i += 2
        } else {
            append(c)
            i++
        }
    }
}

private fun eventOf(props: Map<String, Pair<Map<String, String>, String>>, zone: ZoneId): IcsEvent {
    fun text(name: String) = props[name]?.second?.let { unescape(it) }.orEmpty()
    return IcsEvent(
        summary = text("SUMMARY"),
        location = text("LOCATION"),
        description = text("DESCRIPTION"),
        url = props["URL"]?.second?.trim()?.takeIf { it.startsWith("http", ignoreCase = true) },
        start = props["DTSTART"]?.let { icsTime(it.first, it.second, zone) },
        end = props["DTEND"]?.let { icsTime(it.first, it.second, zone) },
    )
}

/** A DATE-TIME (or DATE) of iCalendar in [zone]; null where it cannot be read. */
internal fun icsTime(params: Map<String, String>, value: String, zone: ZoneId): LocalDateTime? {
    val v = value.trim()
    val digits = Regex("""^(\d{4})(\d{2})(\d{2})(?:T(\d{2})(\d{2})(\d{2})?)?(Z)?$""").find(v) ?: return null
    val g = digits.groupValues
    return try {
        val date = LocalDate.of(g[1].toInt(), g[2].toInt(), g[3].toInt())
        if (g[4].isEmpty()) return date.atStartOfDay()
        val local = LocalDateTime.of(date, LocalTime.of(g[4].toInt(), g[5].toInt(), g[6].ifEmpty { "0" }.toInt()))
        val source = when {
            g[7] == "Z" -> ZoneOffset.UTC
            params["TZID"] != null -> try {
                ZoneId.of(params["TZID"])
            } catch (e: java.time.DateTimeException) {
                zone
            }
            else -> zone
        }
        ZonedDateTime.of(local, source).withZoneSameInstant(zone).toLocalDateTime()
    } catch (e: java.time.DateTimeException) {
        null
    }
}

/**
 * Reads a trip from a calendar file: one event for the whole trip, or one per ride (then the
 * first leaves and the last arrives). An event's ends come from its own text (summary and
 * description, read as a shared text), else from its location (where it starts); its times
 * from DTSTART/DTEND where the text gives none. Null where the file has no event.
 */
fun parseTripIcs(text: String, today: LocalDate, zone: ZoneId): ImportedTrip? {
    val events = icsEvents(text, zone)
    if (events.isEmpty()) return null
    val parts = events.map { event ->
        val read = parseTripText(event.summary + "\n" + event.description + "\n" + (event.url ?: ""), today, TripImportKind.Calendar)
        val from = read.from ?: stationName(event.location.substringBefore(','))
        read.copy(
            from = from,
            date = event.start?.toLocalDate() ?: read.date,
            departure = event.start?.toLocalTime()?.takeIf { event.start.toLocalTime() != LocalTime.MIDNIGHT || event.end != null } ?: read.departure,
            arrival = event.end?.toLocalTime() ?: read.arrival,
            arrivalDays = if (event.start != null && event.end != null) {
                (event.end.toLocalDate().toEpochDay() - event.start.toLocalDate().toEpochDay()).toInt()
            } else {
                read.arrivalDays
            },
        )
    }
    val first = parts.first()
    val last = parts.last()
    val days = if (events.first().start != null && events.last().end != null) {
        (events.last().end!!.toLocalDate().toEpochDay() - events.first().start!!.toLocalDate().toEpochDay()).toInt()
    } else {
        last.arrivalDays
    }
    val changes = if (parts.size > 1) {
        parts.dropLast(1).mapNotNull { it.to } + parts.drop(1).mapNotNull { it.from }
    } else {
        first.changes
    }
    val from = first.from
    val to = last.to
    return ImportedTrip(
        from = from,
        to = to,
        date = first.date,
        departure = first.departure,
        arrival = last.arrival,
        arrivalDays = days.coerceAtLeast(0),
        changes = changes.filter { !it.equals(from, ignoreCase = true) && !it.equals(to, ignoreCase = true) }.distinctBy { it.lowercase() },
        lines = parts.flatMap { it.lines }.distinctBy { importTrainKey(it) },
        links = parts.flatMap { it.links }.distinct(),
        kind = TripImportKind.Calendar,
    )
}
