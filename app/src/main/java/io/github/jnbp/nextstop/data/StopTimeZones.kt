package io.github.jnbp.nextstop.data

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/*
 * Times of stops are shown in the local time of the stop, as the signs at the stop do: a train
 * that leaves London at 9:00 leaves at "09:00", whatever the phone's clock says. A time
 * therefore carries the offset of its stop (OffsetDateTime), and the clock texts print it as it
 * is (see OffsetDateTime.clock in ui/Components.kt). Where that is not the phone's time, a short
 * hint says so ([zoneHint]). The sources of Berlin send their times with Berlin's offset;
 * Transitous sends UTC and the time zone of each place ("tz"), read by [stopLocalTime].
 */

/**
 * The time [text] (ISO-8601 with an offset, MOTIS sends UTC) at the stop: in the stop's zone
 * [zoneName] ("Europe/London") where the provider names one that this device knows; else as
 * written where the text has an offset of its own, and in [fallback] (the device's zone) where
 * it is plain UTC. Null where [text] is no time.
 */
fun stopLocalTime(text: String, zoneName: String?, fallback: ZoneId): OffsetDateTime? {
    val parsed = try {
        OffsetDateTime.parse(text)
    } catch (e: Exception) {
        return null
    }
    val zone = zoneOrNull(zoneName)
    // A text that carries an offset of its own and comes without a zone was written with its
    // stop's offset before (the app's own handles of a journey keep times that way): kept as it is.
    if (zone == null && parsed.offset != ZoneOffset.UTC) return parsed
    return parsed.atZoneSameInstant(zone ?: fallback).toOffsetDateTime()
}

/** The zone called [name], or null where it is none this device knows. */
fun zoneOrNull(name: String?): ZoneId? {
    if (name.isNullOrBlank()) return null
    return try {
        ZoneId.of(name)
    } catch (e: Exception) {
        null
    }
}

/**
 * How far the local time of [time] (the stop's) is from the time of [device] at that moment,
 * in minutes: +60 where the stop's clocks are an hour ahead of the phone's, 0 where they agree.
 */
fun zoneDifferenceMinutes(time: OffsetDateTime, device: ZoneId): Int {
    val deviceOffset: ZoneOffset = device.rules.getOffset(time.toInstant())
    return (time.offset.totalSeconds - deviceOffset.totalSeconds) / 60
}

/**
 * The offset of [time] as people write it: "UTC+1", "UTC−3:30", "UTC" (with a real minus sign).
 */
fun utcOffsetLabel(time: OffsetDateTime): String {
    val seconds = time.offset.totalSeconds
    if (seconds == 0) return "UTC"
    val minutes = Math.abs(seconds) / 60
    val sign = if (seconds < 0) "−" else "+"
    return "UTC" + sign + (minutes / 60) + (if (minutes % 60 != 0) ":%02d".format(minutes % 60) else "")
}

/**
 * The offsets (labels of [utcOffsetLabel]) of the [times] of a journey that are not the
 * phone's time, each once, in the order they come; empty where all of them are. The hint
 * "Zeiten in Ortszeit (UTC)" is shown only where this is not empty.
 */
fun foreignOffsets(times: List<OffsetDateTime>, device: ZoneId): List<String> =
    times.filter { zoneDifferenceMinutes(it, device) != 0 }.map { utcOffsetLabel(it) }.distinct()

/** The stop times of [journey] that are shown: the ends of every leg. */
fun journeyClockTimes(journey: Journey): List<OffsetDateTime> =
    journey.legs.flatMap { listOf(it.departure, it.arrival) }

private val LOCAL_CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** [time] as the clock at its stop shows it ("09:00"): in the offset it carries. */
fun localClock(time: OffsetDateTime): String = time.format(LOCAL_CLOCK)

/** [millis] since the epoch as a time in [zone] (for times kept as numbers, which have lost their stop's offset). */
fun timeInZone(millis: Long, zone: ZoneId): OffsetDateTime = OffsetDateTime.ofInstant(Instant.ofEpochMilli(millis), zone)

/*
 * The time zone of the place a search starts at, for the time picker: "09:00" there means
 * 09:00 on the clocks of the origin, not of Berlin or of the phone.
 */

/** A day and a clock time on the clocks of [zone] as a moment (with the offset of that zone on that day). */
fun zonedPick(date: java.time.LocalDate, hour: Int, minute: Int, zone: ZoneId): OffsetDateTime =
    java.time.ZonedDateTime.of(date, java.time.LocalTime.of(hour, minute), zone).toOffsetDateTime()

/**
 * A zone with rules (summer time) for a time of which only the offset is known: the phone's
 * zone where its clocks show the same at that moment, else the Central, Western or Eastern
 * European zone that does, else one learned from Transitous's places, else the bare offset.
 */
fun zoneForOffset(time: OffsetDateTime, device: ZoneId): ZoneId {
    val instant = time.toInstant()
    // rv106: then the zones learned from the places of Transitous (New York's, Tokyo's), so a
    // board abroad keeps its summer time too; the bare offset only where none is known.
    val candidates = listOf(device, ZoneId.of("Europe/Berlin"), ZoneId.of("Europe/London"), ZoneId.of("Europe/Helsinki")) +
        StopZones.learnedZones()
    return candidates.firstOrNull { it.rules.getOffset(instant) == time.offset } ?: time.offset
}

/**
 * What the app has learned about the time zones of places, in this process only: MOTIS names
 * the zone of every place it sends ([learn]); Germany and what lies in its box are on Berlin's
 * clocks. [searchOrigin] and the zone of the last departures are noted by RoutingSource, so the
 * time picker can ask for the zone of what is being searched ([journeyZone], [departuresZone]).
 */
object StopZones {
    // Cells of half a degree (about 55 by 35 km) to the zone name learned there.
    private const val CELL = 0.5
    private val cells = java.util.concurrent.ConcurrentHashMap<Long, String>()
    private val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")

    // Germany's box (tools/regions.py "germany"); what else lies in it keeps the same clocks.
    private fun inGermanBox(latitude: Double, longitude: Double): Boolean = latitude in 47.27..55.06 && longitude in 5.86..15.05

    /** Where the journey search last started (the origin's position); null before the first search. */
    @Volatile
    var searchOrigin: Pair<Double, Double>? = null

    @Volatile
    private var lastDepartures: OffsetDateTime? = null

    private fun cell(latitude: Double, longitude: Double): Long =
        regionCoverCell(Math.floor(latitude / CELL).toLong(), Math.floor(longitude / CELL).toLong())

    /** A provider named [zoneName] for a place; names this device does not know are left out. */
    fun learn(latitude: Double, longitude: Double, zoneName: String?) {
        if (zoneOrNull(zoneName) != null) cells[cell(latitude, longitude)] = zoneName!!
    }

    /** The zone at a place: learned for its cell or one beside it, else Berlin's inside Germany's box, else null. */
    fun zoneAt(latitude: Double, longitude: Double): ZoneId? {
        cells[cell(latitude, longitude)]?.let { return zoneOrNull(it) }
        if (inGermanBox(latitude, longitude)) return BERLIN
        for (dy in doubleArrayOf(-CELL, 0.0, CELL)) {
            for (dx in doubleArrayOf(-CELL, 0.0, CELL)) {
                cells[cell(latitude + dy, longitude + dx)]?.let { return zoneOrNull(it) }
            }
        }
        return null
    }

    /** A time of the departures just loaded (its offset is the stop's). */
    fun noteDepartures(time: OffsetDateTime?) {
        if (time != null) lastDepartures = time
    }

    /** The zone a picked time of the journey search is meant in: the origin's where known, else [device]. */
    fun journeyZone(device: ZoneId): ZoneId = searchOrigin?.let { zoneAt(it.first, it.second) } ?: device

    /** The zone a picked time of the departures is meant in: that of the stop last loaded where known, else [device]. */
    fun departuresZone(device: ZoneId): ZoneId = lastDepartures?.let { zoneForOffset(it, device) } ?: device

    /** The zones learned so far, each once (see zoneForOffset). */
    fun learnedZones(): List<ZoneId> = cells.values.distinct().mapNotNull { zoneOrNull(it) }

    /** Forgets everything (tests). */
    fun reset() {
        cells.clear()
        searchOrigin = null
        lastDepartures = null
    }
}
