package io.github.jnbp.nextstop.data

import java.io.InputStream

/**
 * The tiles of one pack of a state (osm-<state>.json), so the pack is parsed only once per
 * process: the first [read] goes through the whole file as bytes (no JSON objects, no strings
 * but the coordinates), notes where each station, stop position and stop area lies in the
 * file and in which tile ([tileOf] of its place: a station's and a stop position's "lat" and
 * "lon", a stop area's first position), and hands back a small pack of only the things in the
 * tiles asked for. A later [read] of other tiles copies only their things out of the file by
 * the offsets noted, with no scan and no parse of the rest. What the scan cannot place (no or
 * odd coordinates) comes with every read; the caller's own filter by tile decides, as before.
 *
 * The pack handed back is a JSON object with the sections of the file in its order
 * ("stations", "stops", "stopAreas", and "lineColors" as it is in the file when [read] is
 * asked for the colours); other keys of the file are left out. Not thread-safe: the caller
 * holds its lock.
 */
class PackTiles(private val tileOf: (Double, Double) -> Long) {
    private var count = 0
    private var starts = IntArray(1024)
    private var ends = IntArray(1024)
    private var tiles = LongArray(1024)
    private var sections = ByteArray(1024)
    private var colorsStart = -1
    private var colorsEnd = -1
    private val order = ArrayList<Int>(4)

    /** True once the file was scanned. */
    var indexed: Boolean = false
        private set

    /** The tiles that have things in the file (after the first [read]); for tests and logs. */
    fun tilesWithThings(): Set<Long> = (0 until count).map { tiles[it] }.filter { it != UNPLACED }.toSet()

    /** The things noted in the index; for tests and logs. */
    val things: Int get() = count

    /**
     * The things of the file at [input] in [wanted], as a pack; with [colors] also its line
     * colours. Null when the file is not the one indexed (an element is not where the index
     * says): the index is then dropped and the next [read], with the file opened anew, scans
     * it again. [input] is read only as far as needed and not closed.
     */
    fun read(input: InputStream, wanted: Set<Long>, colors: Boolean): ByteArray? {
        val out = Array(SECTION_NAMES.size) { Bytes(256) }
        val tiles = Wanted(wanted)
        val ok = if (indexed) extract(Source(input), tiles, colors, out) else scan(Source(input), tiles, colors, out)
        if (!ok) {
            clear()
            return null
        }
        return assemble(out, colors)
    }

    private fun clear() {
        count = 0
        colorsStart = -1
        colorsEnd = -1
        order.clear()
        indexed = false
    }

    private fun assemble(out: Array<Bytes>, colors: Boolean): ByteArray {
        val doc = Bytes(out.sumOf { it.size } + 64)
        doc.add('{'.code)
        var firstKey = true
        for (section in order) {
            if (section == COLORS && (!colors || out[COLORS].size == 0)) continue
            if (!firstKey) doc.add(','.code)
            firstKey = false
            doc.add('"'.code)
            doc.addAll(SECTION_NAMES[section])
            doc.add('"'.code)
            doc.add(':'.code)
            if (section == COLORS) {
                doc.addAll(out[COLORS])
            } else {
                doc.add('['.code)
                doc.addAll(out[section])
                doc.add(']'.code)
            }
        }
        doc.add('}'.code)
        return doc.toByteArray()
    }

    private fun note(section: Int, start: Int, end: Int, tile: Long) {
        if (count == starts.size) {
            val size = maxOf(1024, count * 2)
            starts = starts.copyOf(size)
            ends = ends.copyOf(size)
            tiles = tiles.copyOf(size)
            sections = sections.copyOf(size)
        }
        starts[count] = start
        ends[count] = end
        tiles[count] = tile
        sections[count] = section.toByte()
        count++
    }

    // The first read: the whole file, noting every thing, keeping those wanted.
    private fun scan(src: Source, wanted: Wanted, colors: Boolean, out: Array<Bytes>): Boolean = try {
        src.skipSpace()
        if (src.take() != '{'.code) throw Odd()
        while (true) {
            src.skipSpace()
            val c = src.take()
            if (c == '}'.code) break
            if (c == ','.code) continue
            if (c != '"'.code) throw Odd()
            val section = src.keyIndex(SECTION_NAMES)
            src.skipSpace()
            if (src.take() != ':'.code) throw Odd()
            src.skipSpace()
            when (section) {
                STATIONS, STOPS, AREAS -> {
                    if (section !in order) order += section
                    scanSection(src, section, wanted, out[section])
                }
                COLORS -> {
                    if (COLORS !in order) order += COLORS
                    colorsStart = src.offset
                    if (colors) src.capture = out[COLORS].also { it.size = 0 }
                    src.skipValue()
                    src.capture = null
                    colorsEnd = src.offset
                }
                else -> src.skipValue()
            }
        }
        // The index as small as it is: it stays for the process.
        starts = starts.copyOf(count)
        ends = ends.copyOf(count)
        tiles = tiles.copyOf(count)
        sections = sections.copyOf(count)
        indexed = true
        true
    } catch (e: Odd) {
        false
    }

    private fun scanSection(src: Source, section: Int, wanted: Wanted, out: Bytes) {
        if (src.peek() != '['.code) {
            src.skipValue()
            return
        }
        src.take()
        val element = Bytes(1024)
        while (true) {
            src.skipSpace()
            val c = src.peek()
            if (c == ']'.code) {
                src.take()
                return
            }
            if (c == ','.code) {
                src.take()
                continue
            }
            if (c == 'n'.code) {
                src.skipValue()
                continue
            }
            val start = src.offset
            element.size = 0
            src.capture = element
            val tile = scanThing(src, section)
            src.capture = null
            note(section, start, src.offset, tile)
            if (tile == UNPLACED || tile in wanted) {
                if (out.size > 0) out.add(','.code)
                out.addAll(element)
            }
        }
    }

    // One station, stop position or stop area: its tile, or UNPLACED.
    private fun scanThing(src: Source, section: Int): Long {
        if (src.peek() != '{'.code) {
            src.skipValue()
            return UNPLACED
        }
        src.take()
        var latitude = Double.NaN
        var longitude = Double.NaN
        var placed = false
        while (true) {
            src.skipSpace()
            val c = src.take()
            if (c == '}'.code) break
            if (c == ','.code) continue
            if (c != '"'.code) throw Odd()
            val key = src.keyIndex(THING_KEYS)
            src.skipSpace()
            if (src.take() != ':'.code) throw Odd()
            src.skipSpace()
            when {
                section != AREAS && key == KEY_LAT -> latitude = src.numberOrNaN()
                section != AREAS && key == KEY_LON -> longitude = src.numberOrNaN()
                section == AREAS && key == KEY_P && !placed -> {
                    placed = true
                    if (src.firstPosition()) {
                        latitude = src.latitude
                        longitude = src.longitude
                    }
                }
                else -> src.skipValue()
            }
        }
        if (latitude.isNaN() || longitude.isNaN()) return UNPLACED
        return tileOf(latitude, longitude)
    }

    // A later read: only the things wanted (and those unplaced), by the offsets noted.
    private fun extract(src: Source, wanted: Wanted, colors: Boolean, out: Array<Bytes>): Boolean = try {
        var i = 0
        var colorsDone = !colors || colorsStart < 0
        while (i < count || !colorsDone) {
            // The colours lie between the things in the file: copied where their turn comes.
            if (!colorsDone && (i >= count || colorsStart < starts[i])) {
                src.copy(colorsStart, colorsEnd, out[COLORS])
                colorsDone = true
                continue
            }
            if (tiles[i] == UNPLACED || tiles[i] in wanted) {
                val target = out[sections[i].toInt()]
                if (target.size > 0) target.add(','.code)
                val from = target.size
                src.copy(starts[i], ends[i], target)
                if (target[from] != '{'.code || target[target.size - 1] != '}'.code) throw Odd()
            }
            i++
        }
        true
    } catch (e: Odd) {
        false
    }

    private class Odd : Exception()

    // The tiles asked for, looked up without boxing.
    private class Wanted(tiles: Set<Long>) {
        private val sorted = tiles.toLongArray().also { it.sort() }
        operator fun contains(tile: Long): Boolean = java.util.Arrays.binarySearch(sorted, tile) >= 0
    }

    // A growable byte array, reused.
    private class Bytes(capacity: Int) {
        var data = ByteArray(capacity)
        var size = 0
        operator fun get(i: Int): Int = data[i].toInt() and 0xFF
        fun add(b: Int) {
            if (size == data.size) data = data.copyOf(maxOf(16, size * 2))
            data[size++] = b.toByte()
        }
        fun addAll(bytes: ByteArray) {
            ensure(size + bytes.size)
            System.arraycopy(bytes, 0, data, size, bytes.size)
            size += bytes.size
        }
        fun addAll(other: Bytes) {
            ensure(size + other.size)
            System.arraycopy(other.data, 0, data, size, other.size)
            size += other.size
        }
        fun ensure(n: Int) {
            if (n > data.size) data = data.copyOf(maxOf(n, data.size * 2))
        }
        fun toByteArray(): ByteArray = data.copyOf(size)
    }

    // The file as bytes, with the offset of the next one; what is taken goes to [capture].
    private class Source(private val input: InputStream) {
        private val buffer = ByteArray(1 shl 14)
        private var pos = 0
        private var limit = 0
        private var base = 0
        var capture: Bytes? = null
        private val number = ByteArray(32)

        val offset: Int get() = base + pos

        private fun fill(): Boolean {
            if (pos < limit) return true
            base += limit
            pos = 0
            limit = 0
            while (limit == 0) {
                val n = input.read(buffer, 0, buffer.size)
                if (n < 0) return false
                limit = n
            }
            return true
        }

        fun peek(): Int = if (fill()) buffer[pos].toInt() and 0xFF else throw Odd()

        fun take(): Int {
            val b = peek()
            pos++
            capture?.add(b)
            return b
        }

        fun skipSpace() {
            while (true) {
                val c = peek()
                if (c == ' '.code || c == '\n'.code || c == '\r'.code || c == '\t'.code) take() else return
            }
        }

        // The rest of a key whose opening quote is taken: its index in [names], else -1.
        fun keyIndex(names: Array<ByteArray>): Int {
            // Bit k: [names][k] still matches what was read so far (no array per key).
            var alive = (1 shl names.size) - 1
            var length = 0
            while (true) {
                val c = take()
                if (c == '"'.code) break
                if (c == '\\'.code) {
                    take()
                    alive = 0
                }
                if (alive != 0) {
                    for (k in names.indices) {
                        if (alive and (1 shl k) != 0 && (length >= names[k].size || names[k][length].toInt() != c)) alive = alive and (1 shl k).inv()
                    }
                }
                length++
            }
            for (k in names.indices) if (alive and (1 shl k) != 0 && names[k].size == length) return k
            return -1
        }

        // A number at the source, else NaN (anything else is skipped).
        fun numberOrNaN(): Double {
            val c = peek()
            if (c != '-'.code && (c < '0'.code || c > '9'.code)) {
                skipValue()
                return Double.NaN
            }
            var n = 0
            while (true) {
                val d = peek()
                if (d == ','.code || d == '}'.code || d == ']'.code || d == ' '.code || d == '\n'.code || d == '\r'.code || d == '\t'.code) break
                take()
                if (n < number.size) number[n] = d.toByte()
                n++
            }
            if (n > number.size) return Double.NaN
            val quick = plainDecimal(number, n)
            if (!quick.isNaN()) return quick
            return try {
                java.lang.Double.parseDouble(String(number, 0, n, Charsets.ISO_8859_1))
            } catch (e: NumberFormatException) {
                Double.NaN
            }
        }

        // The first position of a stop area's "p" ([latitude, longitude, ...]), in [latitude] and
        // [longitude]; false where it is not one.
        var latitude = Double.NaN
        var longitude = Double.NaN

        fun firstPosition(): Boolean {
            if (peek() != '['.code) {
                skipValue()
                return false
            }
            take()
            var result = false
            var seen = false
            while (true) {
                skipSpace()
                val c = peek()
                if (c == ']'.code) {
                    take()
                    return result
                }
                if (c == ','.code) {
                    take()
                    continue
                }
                if (c == 'n'.code || seen) {
                    skipValue()
                    continue
                }
                seen = true
                if (c != '['.code) {
                    skipValue()
                    continue
                }
                take()
                skipSpace()
                val la = numberOrNaN()
                skipSpace()
                var lo = Double.NaN
                if (peek() == ','.code) {
                    take()
                    skipSpace()
                    lo = numberOrNaN()
                }
                // The rest of the position.
                while (true) {
                    skipSpace()
                    val d = peek()
                    if (d == ']'.code) {
                        take()
                        break
                    }
                    if (d == ','.code) take() else skipValue()
                }
                if (!la.isNaN() && !lo.isNaN()) {
                    latitude = la
                    longitude = lo
                    result = true
                }
            }
        }

        fun skipValue() {
            skipSpace()
            when (peek()) {
                '{'.code, '['.code -> {
                    var depth = 0
                    while (true) {
                        val c = take()
                        when (c) {
                            '{'.code, '['.code -> depth++
                            '}'.code, ']'.code -> if (--depth == 0) return
                            '"'.code -> skipStringRest()
                        }
                    }
                }
                '"'.code -> {
                    take()
                    skipStringRest()
                }
                else -> while (true) {
                    val c = peek()
                    if (c == ','.code || c == '}'.code || c == ']'.code || c == ' '.code || c == '\n'.code || c == '\r'.code || c == '\t'.code) return
                    take()
                }
            }
        }

        private fun skipStringRest() {
            while (true) {
                val c = take()
                if (c == '"'.code) return
                if (c == '\\'.code) take()
            }
        }

        // Copies the bytes [from, to) of the file to [out]; the source must not be past [from].
        fun copy(from: Int, to: Int, out: Bytes) {
            if (from < offset) throw Odd()
            while (offset < from) {
                if (!fill()) throw Odd()
                pos += minOf(limit - pos, from - offset)
            }
            out.ensure(out.size + (to - from))
            while (offset < to) {
                if (!fill()) throw Odd()
                val n = minOf(limit - pos, to - offset)
                System.arraycopy(buffer, pos, out.data, out.size, n)
                out.size += n
                pos += n
            }
        }
    }

    private companion object {
        const val STATIONS = 0
        const val STOPS = 1
        const val AREAS = 2
        const val COLORS = 3
        val SECTION_NAMES = arrayOf("stations", "stops", "stopAreas", "lineColors").map { it.toByteArray(Charsets.ISO_8859_1) }.toTypedArray()

        const val KEY_LAT = 0
        const val KEY_LON = 1
        const val KEY_P = 2
        val THING_KEYS = arrayOf("lat", "lon", "p").map { it.toByteArray(Charsets.ISO_8859_1) }.toTypedArray()

        // The tile of a thing the scan cannot place.
        const val UNPLACED = Long.MIN_VALUE
    }
}

// A plain decimal ("-52.314348") as Double.parseDouble reads it, without a string:
// exact digits over an exact power of ten round once, so the same double comes out.
// NaN for anything else (an exponent, too many digits), which the caller parses.
internal fun plainDecimal(bytes: ByteArray, n: Int): Double {
    var i = 0
    val negative = n > 0 && bytes[0] == '-'.code.toByte()
    if (negative) i++
    var mantissa = 0L
    var digits = 0
    var fraction = 0
    var dot = false
    var any = false
    while (i < n) {
        val b = bytes[i++].toInt()
        if (b == '.'.code && !dot) {
            dot = true
            continue
        }
        if (b < '0'.code || b > '9'.code) return Double.NaN
        any = true
        mantissa = mantissa * 10 + (b - '0'.code)
        if (mantissa != 0L) digits++
        if (dot) fraction++
        if (digits > 15 || fraction > 22) return Double.NaN
    }
    if (!any) return Double.NaN
    val value = mantissa.toDouble() / DECIMAL_POWERS[fraction]
    return if (negative) -value else value
}

// Exact powers of ten for [plainDecimal].
private val DECIMAL_POWERS = DoubleArray(23).also { powers ->
    powers[0] = 1.0
    for (k in 1 until powers.size) powers[k] = powers[k - 1] * 10.0
}

/** Whether the pack of a state was read from another file than the one there now ([recorded] null: not read yet). */
internal fun packReplaced(recorded: String?, now: String): Boolean = recorded != null && recorded != now

/** Forgets the tiles of [region] in [tried] (state to tile), so they are read again. */
internal fun forgetRegionTiles(tried: MutableSet<Pair<String, Long>>, region: String) {
    tried.removeAll { it.first == region }
}
