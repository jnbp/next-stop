package io.github.jnbp.nextstop.data

import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.util.TreeMap
import java.util.zip.GZIPInputStream

/*
 * How much the app downloads, by kind of request and day: kept on the phone only (a small file
 * that no backup takes), shown in the developer options and in the bug report. It exists because
 * a long train ride once cost 2 GB of mobile data and nothing told which request it was: whole
 * realtime feeds, read again every minute for a ride that was long over. The bytes are those on
 * the line (packed, see [countedInput]), without the headers. What the counters do not see (the
 * library of the timetable servers) shows in the total the system counts for the app.
 */

/** The kinds of downloads told apart; [key] is stored and must stay as it is. */
enum class NetKind(val key: String, val label: String) {
    Map("map", "Map tiles"),
    Vehicles("vehicles", "Vehicles on the map"),
    LiveFeed("feed", "Whole realtime feeds"),
    Trip("trip", "Rides (live times, ways)"),
    Search("search", "Connection searches"),
    Board("board", "Departure boards"),
    Hafas("hafas", "BVG/VBB servers"),
    Walk("walk", "Ways on foot"),
    Region("region", "Region data"),
    Other("other", "Other"),
}

/** Bytes and requests, in all and over a metered (mobile) network. */
data class NetSum(val bytes: Long = 0, val requests: Long = 0, val meteredBytes: Long = 0) {
    operator fun plus(other: NetSum) = NetSum(bytes + other.bytes, requests + other.requests, meteredBytes + other.meteredBytes)
}

/** The sums by day ("2026-12-28") and kind, for at most [keepDays] days. Pure logic; every call is safe from any thread. */
class NetTally(private val keepDays: Int = 14) {
    // Days in order, the oldest first; the kinds by their key, and SYSTEM for what the system counted.
    private val days = TreeMap<String, HashMap<String, NetSum>>()

    /** Adds [sum] to [key] (a [NetKind.key] or [SYSTEM]) on [day]. */
    fun add(day: String, key: String, sum: NetSum) = synchronized(this) {
        val kinds = days.getOrPut(day) { HashMap() }
        kinds[key] = (kinds[key] ?: NetSum()) + sum
        while (days.size > keepDays) days.remove(days.firstKey())
    }

    fun sum(day: String, key: String): NetSum = synchronized(this) { days[day]?.get(key) ?: NetSum() }

    /** The days kept, the newest first. */
    fun days(): List<String> = synchronized(this) { days.keys.reversed() }

    /** As stored: one line per day and kind. */
    fun write(): String = synchronized(this) {
        days.entries.joinToString("") { (day, kinds) ->
            kinds.entries.joinToString("") { (key, sum) -> "$day $key ${sum.bytes} ${sum.requests} ${sum.meteredBytes}\n" }
        }
    }

    /** Takes in what [write] made; a line that cannot be read is left out. */
    fun read(text: String) {
        for (line in text.lineSequence()) {
            val parts = line.split(' ')
            if (parts.size != 5) continue
            add(parts[0], parts[1], NetSum(parts[2].toLongOrNull() ?: continue, parts[3].toLongOrNull() ?: continue, parts[4].toLongOrNull() ?: continue))
        }
    }

    /** The kinds of [day] with the most bytes first, as lines "Map tiles: 3.1 MB (2.0 mobile), 41 requests". */
    fun lines(day: String): List<String> {
        val system = sum(day, SYSTEM)
        val kinds = NetKind.entries.map { it to sum(day, it.key) }.filter { it.second.requests > 0 || it.second.bytes > 0 }.sortedByDescending { it.second.bytes }
        return kinds.map { (kind, sum) -> "${kind.label}: ${mb(sum.bytes)} (${mb(sum.meteredBytes)} mobile), ${sum.requests} requests" } +
            if (system.bytes > 0) listOf("All traffic of the app (system): ${mb(system.bytes)}") else emptyList()
    }

    private fun mb(bytes: Long): String = "%.1f MB".format(java.util.Locale.ROOT, bytes / 1_000_000.0)

    companion object {
        /** The key of what the system counted for the app, everything included. */
        const val SYSTEM = "system"
    }
}

/** The counter of the app (see the comment at the top of this file). */
object NetCount {
    val tally = NetTally()

    /** True on a metered network (mobile data); set by the app, asked at most every [METERED_KEEP_MILLIS]. */
    @Volatile
    var metered: () -> Boolean = { false }

    /** The bytes the system counted for the app since the phone started, negative where unknown; set by the app. */
    @Volatile
    var systemBytes: () -> Long = { -1L }

    @Volatile
    private var file: File? = null

    @Volatile
    private var meteredAt = 0L

    @Volatile
    private var meteredNow = false

    @Volatile
    private var savedAt = 0L

    private var systemSeen = -1L

    // The network is asked for at most this often: map tiles come many at a time.
    private const val METERED_KEEP_MILLIS = 5_000L

    // The counters are written at most this often; what a killed process loses is less than this.
    private const val SAVE_MILLIS = 20_000L

    /** Reads what [file] holds and keeps the counters there from now on; off the main thread. */
    fun install(file: File) {
        synchronized(this) {
            if (this.file != null) return
            try {
                if (file.isFile) tally.read(file.readText())
            } catch (e: java.io.IOException) {
                DiagLog.w("NetCount") { "not read: ${e.javaClass.simpleName}" }
            }
            systemSeen = systemBytes()
            this.file = file
        }
    }

    fun today(): String = java.time.LocalDate.now().toString()

    /** Whether the network is metered now, a few seconds old at most. */
    fun meteredNow(now: Long = System.currentTimeMillis()): Boolean {
        if (now - meteredAt !in 0 until METERED_KEEP_MILLIS) {
            meteredNow = metered()
            meteredAt = now
        }
        return meteredNow
    }

    /** Counts [bytes] of one request of [kind], and writes the counters now and then. */
    fun add(kind: NetKind, bytes: Long, requests: Long = 1) {
        tally.add(today(), kind.key, NetSum(bytes, requests, if (meteredNow()) bytes else 0))
        val now = System.currentTimeMillis()
        if (now - savedAt !in 0 until SAVE_MILLIS) save(now)
    }

    /** Writes the counters, with what the system counted meanwhile. */
    fun save(now: Long = System.currentTimeMillis()) = synchronized(this) {
        val target = file ?: return
        savedAt = now
        val system = systemBytes()
        if (system >= 0) {
            // Less than before: the phone was started again.
            val since = if (systemSeen in 0..system) system - systemSeen else 0L
            systemSeen = system
            if (since > 0) tally.add(today(), NetTally.SYSTEM, NetSum(bytes = since))
        }
        try {
            target.writeText(tally.write())
        } catch (e: java.io.IOException) {
            DiagLog.w("NetCount") { "not written: ${e.javaClass.simpleName}" }
        }
    }
}

/** Counts what is read of [input]; [done] gets the number once, when the stream is closed. */
internal class ByteCountStream(input: InputStream, private val done: (Long) -> Unit) : FilterInputStream(input) {
    var count = 0L
        private set
    private var told = false

    override fun read(): Int = super.read().also { if (it >= 0) count++ }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        super.read(buffer, offset, length).also { if (it > 0) count += it }

    override fun close() {
        try {
            super.close()
        } finally {
            if (!told) {
                told = true
                done(count)
            }
        }
    }
}

/**
 * Asks for a packed answer by hand instead of leaving it to the system, which unpacks it unseen:
 * so the bytes on the line can be counted (see [countedInput], which unpacks). Before the request is sent.
 */
fun HttpURLConnection.askPacked() = setRequestProperty("Accept-Encoding", "gzip")

/** The answer's body, unpacked where the server packed it, with its bytes on the line counted as [kind]. */
fun HttpURLConnection.countedInput(kind: NetKind): InputStream {
    return unpacked(ByteCountStream(inputStream) { NetCount.add(kind, it) })
}

/** The error answer's body, unpacked like [countedInput]; null without one. */
fun HttpURLConnection.unpackedError(): InputStream? = errorStream?.let { unpacked(it) }

private fun HttpURLConnection.unpacked(raw: InputStream): InputStream {
    if (!"gzip".equals(contentEncoding, ignoreCase = true)) return raw
    return try {
        GZIPInputStream(raw, 1 shl 14)
    } catch (e: java.io.IOException) {
        raw.close()
        throw e
    }
}
