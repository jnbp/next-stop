package io.github.jnbp.nextstop.data

import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/*
 * A small reader of GTFS Realtime (protocol buffers) for the realtime overlays (see
 * RealtimeOverlay): only the few fields the app uses - the feed's timestamp, trip updates
 * (trip, its stop time updates with delay or time, cancellations) and service alerts (texts,
 * periods, the stops, routes and trips they name). Written by hand instead of a protobuf
 * library: about 200 lines against a dependency of several hundred kB.
 *
 * The feed is read as a stream, one entity at a time, so a large feed (all of Germany) never
 * sits in memory as a whole: [RtWant] says what is kept, everything else is skipped unread.
 * Each entity is read into one buffer that is used again for the next, and its fields are read
 * in place (views of it, see PbMessage), never copied: the VBB feed (about 8 MB, read every
 * 45 s) made over 30 MB of garbage a download before, enough for the GC to stall the main
 * thread on an emulator (an ANR).
 * Field numbers as in gtfs-realtime.proto (https://gtfs.org/realtime/proto/).
 */

/** One stop of a trip update: by [stopId] and/or [stopSequence], with delays (seconds) or absolute times (epoch seconds). */
data class RtStopTime(
    val stopSequence: Int? = null,
    val stopId: String? = null,
    val arrivalDelay: Int? = null,
    val arrivalTime: Long? = null,
    val departureDelay: Int? = null,
    val departureTime: Long? = null,
    /** SKIPPED: the vehicle does not stop here. */
    val skipped: Boolean = false,
    /** NO_DATA: nothing known for this stop (it does not carry a delay on either). */
    val noData: Boolean = false,
)

/** A trip update: the trip ([tripId], [startDate] as YYYYMMDD), cancelled or added, its stops, as of [timestamp] (epoch seconds). */
data class RtTripUpdate(
    val tripId: String?,
    val routeId: String? = null,
    val startDate: String? = null,
    val startTime: String? = null,
    val cancelled: Boolean = false,
    val added: Boolean = false,
    val timestamp: Long? = null,
    val delay: Int? = null,
    val stops: List<RtStopTime> = emptyList(),
)

/** What an alert names: an agency, a route, a trip or a stop (any of them may be missing). */
data class RtInformed(
    val agencyId: String? = null,
    val routeId: String? = null,
    val routeType: Int? = null,
    val tripId: String? = null,
    val stopId: String? = null,
)

/** A service alert: its texts (German where given), when it holds (epoch seconds) and what it names. */
data class RtAlert(
    val id: String,
    val header: String?,
    val description: String?,
    val url: String? = null,
    val periods: List<Pair<Long?, Long?>> = emptyList(),
    val informed: List<RtInformed> = emptyList(),
    val cause: Int? = null,
    val effect: Int? = null,
)

/** A feed as read: its [timestamp] (epoch seconds), the trip updates and alerts kept, and how many entities it had. */
data class RtFeed(val timestamp: Long?, val trips: List<RtTripUpdate>, val alerts: List<RtAlert>, val entities: Int = 0)

/**
 * What to keep of a feed: trip updates whose trip id [keepTrip] accepts (their stops are not
 * even decoded for the others), and alerts when [alerts] is true.
 */
data class RtWant(val keepTrip: (String) -> Boolean = { true }, val alerts: Boolean = true)

/** Reads the GTFS-RT feed [bytes] (see [readGtfsRt]). */
fun decodeGtfsRt(bytes: ByteArray, want: RtWant = RtWant()): RtFeed = readGtfsRt(bytes.inputStream(), want)

// An entity larger than this is no trip update or alert of a sane feed: skipped.
private const val MAX_ENTITY_BYTES = 2 * 1024 * 1024

/**
 * Reads a GTFS-RT FeedMessage from [input], entity by entity (see [RtWant]). Throws
 * [IOException] where the stream ends inside a field or is no protocol buffer.
 */
fun readGtfsRt(input: InputStream, want: RtWant = RtWant()): RtFeed {
    val stream = PbStream(input)
    var timestamp: Long? = null
    val trips = ArrayList<RtTripUpdate>()
    val alerts = ArrayList<RtAlert>()
    var entities = 0
    while (true) {
        val tag = stream.tagOrEnd() ?: break
        val field = tag ushr 3
        val type = tag and 7
        if (type != 2 || (field != 1 && field != 2)) {
            stream.skip(type)
            continue
        }
        val length = stream.varint().toInt()
        if (length < 0) throw IOException("bad length")
        if (field == 2) entities++
        if (length > MAX_ENTITY_BYTES) {
            stream.skipBytes(length.toLong())
            continue
        }
        val message = stream.message(length)
        if (field == 1) {
            timestamp = message.firstVarint(3)
        } else {
            readEntity(message, want, trips, alerts)
        }
    }
    return RtFeed(timestamp, trips, alerts, entities)
}

private fun readEntity(entity: PbMessage, want: RtWant, trips: MutableList<RtTripUpdate>, alerts: MutableList<RtAlert>) {
    var id = ""
    var deleted = false
    var tripMessage: PbMessage? = null
    var alertMessage: PbMessage? = null
    entity.forEach { field, _, value, bytes ->
        when (field) {
            // The id only where alerts are kept: it names nothing else.
            1 -> if (want.alerts) id = bytes?.utf8() ?: id
            2 -> deleted = value != 0L
            3 -> tripMessage = bytes
            5 -> alertMessage = bytes
        }
    }
    if (deleted) return
    tripMessage?.let { tripUpdateOf(it, want)?.let(trips::add) }
    if (want.alerts) alertMessage?.let { alerts.add(alertOf(id, it)) }
}

private class TripKey(val tripId: String?, val routeId: String?, val startDate: String?, val startTime: String?, val relationship: Int)

private fun tripDescriptorOf(message: PbMessage): TripKey {
    var tripId: String? = null
    var routeId: String? = null
    var startDate: String? = null
    var startTime: String? = null
    var relationship = 0
    message.forEach { field, _, value, bytes ->
        when (field) {
            1 -> tripId = bytes?.utf8()
            2 -> startTime = bytes?.utf8()
            3 -> startDate = bytes?.utf8()
            4 -> relationship = value.toInt()
            5 -> routeId = bytes?.utf8()
        }
    }
    return TripKey(tripId, routeId, startDate, startTime, relationship)
}

private fun tripUpdateOf(message: PbMessage, want: RtWant): RtTripUpdate? {
    // The trip first: the stops of an unwanted trip are not decoded.
    // Only its id is read before the trip is known to be wanted (most of a feed is not).
    val descriptor = message.firstBytes(1) ?: return null
    val tripId = descriptor.firstBytes(1)?.utf8() ?: return null
    if (!want.keepTrip(tripId)) return null
    val trip = tripDescriptorOf(descriptor)
    var timestamp: Long? = null
    var delay: Int? = null
    val stops = ArrayList<RtStopTime>()
    message.forEach { field, _, value, bytes ->
        when (field) {
            2 -> bytes?.let { stops.add(stopTimeOf(it)) }
            4 -> timestamp = value
            5 -> delay = value.toInt()
        }
    }
    return RtTripUpdate(
        tripId = trip.tripId,
        routeId = trip.routeId,
        startDate = trip.startDate,
        startTime = trip.startTime,
        // CANCELED = 3, DELETED = 7; ADDED = 1.
        cancelled = trip.relationship == 3 || trip.relationship == 7,
        added = trip.relationship == 1,
        timestamp = timestamp,
        delay = delay,
        stops = stops,
    )
}

private fun stopTimeOf(message: PbMessage): RtStopTime {
    var sequence: Int? = null
    var stopId: String? = null
    var arrival: Pair<Int?, Long?>? = null
    var departure: Pair<Int?, Long?>? = null
    var relationship = 0
    message.forEach { field, _, value, bytes ->
        when (field) {
            1 -> sequence = value.toInt()
            2 -> arrival = bytes?.let { eventOf(it) }
            3 -> departure = bytes?.let { eventOf(it) }
            4 -> stopId = bytes?.utf8()
            5 -> relationship = value.toInt()
        }
    }
    return RtStopTime(
        stopSequence = sequence,
        stopId = stopId,
        arrivalDelay = arrival?.first,
        arrivalTime = arrival?.second,
        departureDelay = departure?.first,
        departureTime = departure?.second,
        skipped = relationship == 1,
        noData = relationship == 2,
    )
}

// A StopTimeEvent: delay (int32) and time (int64).
private fun eventOf(message: PbMessage): Pair<Int?, Long?> {
    var delay: Int? = null
    var time: Long? = null
    message.forEach { field, _, value, _ ->
        when (field) {
            1 -> delay = value.toInt()
            2 -> time = value
        }
    }
    return delay to time
}

private fun alertOf(id: String, message: PbMessage): RtAlert {
    val periods = ArrayList<Pair<Long?, Long?>>()
    val informed = ArrayList<RtInformed>()
    var cause: Int? = null
    var effect: Int? = null
    var url: String? = null
    var header: String? = null
    var description: String? = null
    message.forEach { field, _, value, bytes ->
        when (field) {
            1 -> bytes?.let { range ->
                val r = range
                periods.add(r.firstVarint(1) to r.firstVarint(2))
            }
            5 -> bytes?.let { informed.add(informedOf(it)) }
            6 -> cause = value.toInt()
            7 -> effect = value.toInt()
            8 -> url = bytes?.let { translated(it) }
            10 -> header = bytes?.let { translated(it) }
            11 -> description = bytes?.let { translated(it) }
        }
    }
    return RtAlert(id, header, description, url, periods, informed, cause, effect)
}

private fun informedOf(message: PbMessage): RtInformed {
    var agency: String? = null
    var route: String? = null
    var routeType: Int? = null
    var trip: String? = null
    var stop: String? = null
    message.forEach { field, _, value, bytes ->
        when (field) {
            1 -> agency = bytes?.utf8()
            2 -> route = bytes?.utf8()
            3 -> routeType = value.toInt()
            4 -> bytes?.let { trip = tripDescriptorOf(it).tripId }
            5 -> stop = bytes?.utf8()
        }
    }
    return RtInformed(agency, route, routeType, trip, stop)
}

/** The German text of a TranslatedString, else the one without a language, else the English one, else the first. */
private fun translated(message: PbMessage): String? {
    val texts = ArrayList<Pair<String?, String>>()
    message.forEach { field, _, _, bytes ->
        if (field == 1 && bytes != null) {
            val t = bytes
            val text = t.firstBytes(1)?.utf8() ?: return@forEach
            texts.add(t.firstBytes(2)?.utf8()?.lowercase() to text)
        }
    }
    return (texts.firstOrNull { it.first?.startsWith("de") == true } ?: texts.firstOrNull { it.first.isNullOrEmpty() } ?: texts.firstOrNull { it.first?.startsWith("en") == true } ?: texts.firstOrNull())
        ?.second?.trim()?.ifEmpty { null }
}


/**
 * One protocol-buffer message in memory: the bytes [start] until [end] of [data], read in place.
 * Its fields in order, each as (number, wire type, varint/fixed value, the message or text of a
 * length-delimited field as a view of the same bytes). A view is only valid while [data] holds
 * this entity (see PbStream.message): what is kept is made into values (texts, numbers) at once.
 */
private class PbMessage(private val data: ByteArray, private val start: Int = 0, private val end: Int = data.size) {
    fun utf8(): String = String(data, start, end - start, Charsets.UTF_8)

    // The varint at [at]: its value and the position after it (packed: value, then position in the array).
    private fun varintAt(at: Int, out: LongArray, what: String) {
        var i = at
        var shift = 0
        var value = 0L
        while (true) {
            if (i >= end) throw IOException("truncated $what")
            val b = data[i++].toInt()
            value = value or ((b and 0x7f).toLong() shl shift)
            if (b and 0x80 == 0) break
            shift += 7
            if (shift > 63) throw IOException("bad varint")
        }
        out[0] = value
        out[1] = i.toLong()
    }

    /** Goes through the fields; stops early where [action] returns false. */
    private inline fun scan(action: (field: Int, type: Int, value: Long, from: Int, to: Int) -> Boolean) {
        val read = LongArray(2)
        var at = start
        while (at < end) {
            varintAt(at, read, "tag")
            val tag = read[0]
            at = read[1].toInt()
            val field = (tag ushr 3).toInt()
            val type = (tag and 7).toInt()
            var value = 0L
            var from = at
            when (type) {
                0 -> {
                    varintAt(at, read, "varint")
                    value = read[0]
                    at = read[1].toInt()
                }
                1 -> {
                    if (at + 8 > end) throw IOException("truncated fixed64")
                    for (i in 0 until 8) value = value or ((data[at + i].toLong() and 0xff) shl (8 * i))
                    at += 8
                }
                2 -> {
                    varintAt(at, read, "length")
                    val length = read[0]
                    from = read[1].toInt()
                    if (length < 0 || from + length > end) throw IOException("truncated bytes")
                    at = from + length.toInt()
                }
                5 -> {
                    if (at + 4 > end) throw IOException("truncated fixed32")
                    for (i in 0 until 4) value = value or ((data[at + i].toLong() and 0xff) shl (8 * i))
                    at += 4
                }
                else -> throw IOException("unsupported wire type")
            }
            if (!action(field, type, value, from, at)) return
        }
    }

    fun forEach(action: (field: Int, type: Int, value: Long, bytes: PbMessage?) -> Unit) {
        scan { field, type, value, from, to ->
            action(field, type, value, if (type == 2) PbMessage(data, from, to) else null)
            true
        }
    }

    fun firstVarint(number: Int): Long? {
        var found: Long? = null
        scan { field, type, value, _, _ ->
            if (field == number && type == 0) found = value
            found == null
        }
        return found
    }

    fun firstBytes(number: Int): PbMessage? {
        var found: PbMessage? = null
        scan { field, type, _, from, to ->
            if (field == number && type == 2) found = PbMessage(data, from, to)
            found == null
        }
        return found
    }
}

/** The top level of a feed, read from a stream. */
private class PbStream(private val input: InputStream) {
    /** The next tag, or null at the end of the stream. */
    fun tagOrEnd(): Int? {
        val first = input.read()
        if (first < 0) return null
        return varintFrom(first).toInt()
    }

    fun varint(): Long {
        val first = input.read()
        if (first < 0) throw EOFException()
        return varintFrom(first)
    }

    private fun varintFrom(first: Int): Long {
        var b = first
        var value = 0L
        var shift = 0
        while (true) {
            value = value or ((b and 0x7f).toLong() shl shift)
            if (b and 0x80 == 0) return value
            shift += 7
            if (shift > 63) throw IOException("bad varint")
            b = input.read()
            if (b < 0) throw EOFException()
        }
    }

    // One buffer for every entity, grown to the largest (MAX_ENTITY_BYTES at most).
    private var buffer = ByteArray(16 * 1024)

    /** The next [length] bytes as a message, read into the buffer: valid until the next call. */
    fun message(length: Int): PbMessage {
        if (buffer.size < length) buffer = ByteArray(maxOf(length, buffer.size * 2))
        val out = buffer
        var read = 0
        while (read < length) {
            val n = input.read(out, read, length - read)
            if (n < 0) throw EOFException()
            read += n
        }
        return PbMessage(out, 0, length)
    }

    fun skipBytes(length: Long) {
        var left = length
        while (left > 0) {
            val n = input.skip(left)
            if (n <= 0) {
                if (input.read() < 0) throw EOFException()
                left--
            } else {
                left -= n
            }
        }
    }

    fun skip(type: Int) {
        when (type) {
            0 -> varint()
            1 -> skipBytes(8)
            2 -> skipBytes(varint())
            5 -> skipBytes(4)
            else -> throw IOException("unsupported wire type")
        }
    }
}
