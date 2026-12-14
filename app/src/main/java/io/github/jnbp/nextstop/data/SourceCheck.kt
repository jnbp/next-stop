package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/*
 * The "Datenquellen-Prüfung" of the developer options: for the departures of a stop, the delay
 * Transitous gives and the one each realtime overlay gives, round after round while the check
 * is open, and a rolling summary per region that can be copied: how many departures were
 * compared, how often the sources differed by two minutes or more, and the lag - when a new
 * value first appeared at a source minus when the same value appeared at Transitous (negative:
 * the source was earlier). Pure logic; the rounds are run by the check's window.
 */

/** What one source said of one departure in one round: its delay in seconds, null where it had none. */
data class CheckValue(val source: String, val delaySeconds: Int?)

/** One departure in one round: its [key] (trip handle), what is shown of it and the [values] of the sources. */
data class CheckRow(
    val key: String,
    val line: String,
    val direction: String,
    val planned: OffsetDateTime?,
    val region: String,
    val values: List<CheckValue>,
)

/** The summary of one source in one region. */
data class CheckSummary(
    val region: String,
    val source: String,
    val compared: Int,
    val mismatches: Int,
    val lagCount: Int,
    val medianLagSeconds: Long?,
    val earlier: Int,
    val later: Int,
)

/** Two delays this far apart (or more) count as a mismatch. */
const val CHECK_MISMATCH_SECONDS = 120

class SourceCheck {
    // When each value (rounded to the minute) of a source first appeared for a departure.
    private val firstSeen = HashMap<String, Long>()
    // When each departure was first looked at: values seen then are where the check began, no news.
    private val rowStart = HashMap<String, Long>()
    private val lagsCounted = HashSet<String>()
    private val lags = HashMap<Pair<String, String>, MutableList<Long>>()
    private val compared = HashMap<Pair<String, String>, Int>()
    private val mismatches = HashMap<Pair<String, String>, Int>()
    private var latest: List<CheckRow> = emptyList()

    var rounds = 0
        private set

    private fun minuteOf(seconds: Int): Long = Math.floorDiv(seconds.toLong() + 30, 60L)

    /** Takes in one round of [rows] seen at [nowMillis]. */
    @Synchronized
    fun record(rows: List<CheckRow>, nowMillis: Long) {
        rounds++
        latest = rows
        for (row in rows) {
            val start = rowStart.getOrPut(row.key) { nowMillis }
            for (value in row.values) {
                val delay = value.delaySeconds ?: continue
                firstSeen.putIfAbsent("${row.key}|${value.source}|${minuteOf(delay)}", nowMillis)
            }
            val ours = row.values.firstOrNull { it.source == TRANSITOUS_LIVE }?.delaySeconds
            for (value in row.values) {
                if (value.source == TRANSITOUS_LIVE) continue
                val theirs = value.delaySeconds ?: continue
                val group = row.region to value.source
                if (ours != null) {
                    compared[group] = (compared[group] ?: 0) + 1
                    if (kotlin.math.abs(theirs - ours) >= CHECK_MISMATCH_SECONDS) mismatches[group] = (mismatches[group] ?: 0) + 1
                }
                // The lag of a value both have shown, once, where at least one showed it after the start.
                val minute = minuteOf(theirs)
                val atSource = firstSeen["${row.key}|${value.source}|$minute"] ?: continue
                val atProvider = firstSeen["${row.key}|$TRANSITOUS_LIVE|$minute"] ?: continue
                if (maxOf(atSource, atProvider) <= start) continue
                if (!lagsCounted.add("${row.key}|${value.source}|$minute")) continue
                lags.getOrPut(group) { ArrayList() }.add(atSource - atProvider)
            }
        }
        // Keep the memory of a long check small.
        if (firstSeen.size > 20_000) {
            firstSeen.clear()
            rowStart.clear()
            lagsCounted.clear()
        }
    }

    /** The summary per region and source, regions and sources in name order. */
    @Synchronized
    fun summary(): List<CheckSummary> {
        val groups = (compared.keys + lags.keys).toSortedSet(compareBy<Pair<String, String>>({ it.first }, { it.second }))
        return groups.map { group ->
            val found = lags[group].orEmpty().sorted()
            CheckSummary(
                region = group.first,
                source = group.second,
                compared = compared[group] ?: 0,
                mismatches = mismatches[group] ?: 0,
                lagCount = found.size,
                medianLagSeconds = if (found.isEmpty()) null else median(found) / 1000,
                earlier = found.count { it < 0 },
                later = found.count { it > 0 },
            )
        }
    }

    /** The rows of the last round. */
    @Synchronized
    fun latestRows(): List<CheckRow> = latest

    /**
     * The check as text to copy: [head], each departure of the last round with the delay of
     * every source and the difference to Transitous, the summary, then [status] (the sources' downloads).
     */
    fun text(head: String, nameOf: (String) -> String, status: List<String>): String {
        val out = StringBuilder()
        out.append(head).append('\n')
        out.append("Runden: ").append(rounds).append('\n')
        for (row in latestRows()) {
            val time = row.planned?.format(CLOCK) ?: "--:--"
            val ours = row.values.firstOrNull { it.source == TRANSITOUS_LIVE }?.delaySeconds
            val parts = row.values.joinToString(" · ") { value ->
                val shown = nameOf(value.source) + " " + delayText(value.delaySeconds)
                val diff = if (value.source != TRANSITOUS_LIVE && ours != null && value.delaySeconds != null) {
                    " (Δ " + signed((value.delaySeconds - ours).toLong()) + " s)"
                } else {
                    ""
                }
                shown + diff
            }
            out.append(time).append(' ').append(row.line).append(" → ").append(row.direction).append(" [").append(row.region).append("]: ").append(parts).append('\n')
        }
        out.append("Zusammenfassung:\n")
        for (line in summary()) {
            out.append(line.region).append(" · ").append(nameOf(line.source)).append(": ")
                .append(line.compared).append(" Vergleiche, ")
                .append(line.mismatches).append(" Abweichungen ≥ ").append(CHECK_MISMATCH_SECONDS / 60).append(" min, ")
                .append("Lag Median ").append(line.medianLagSeconds?.let { signed(it) + " s" } ?: "–")
                .append(" (n=").append(line.lagCount).append(", früher ").append(line.earlier).append(", später ").append(line.later).append(")\n")
        }
        if (status.isNotEmpty()) {
            out.append("Quellen:\n")
            status.forEach { out.append(it).append('\n') }
        }
        return out.toString().trimEnd()
    }

    companion object {
        private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        fun median(sorted: List<Long>): Long =
            if (sorted.size % 2 == 1) sorted[sorted.size / 2] else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2

        fun signed(value: Long): String = if (value > 0) "+$value" else value.toString()

        fun delayText(seconds: Int?): String = when {
            seconds == null -> "–"
            else -> signed(Math.floorDiv(seconds.toLong() + 30, 60L)) + " min"
        }
    }
}

/**
 * One round of the source check at [stops] (at most three): the board of Transitous at each
 * (by [transitous] directly, so its own live times are compared), and for each departure what
 * every realtime overlay in use knows of it (asked for where due, so later rounds see their
 * answers). Departures of other providers are left out.
 */
suspend fun sourceCheckRound(transitous: TransitSource, stops: List<Stop>, now: Long = System.currentTimeMillis()): List<CheckRow> {
    val prefix = DataSource.Transitous.prefix
    val rows = ArrayList<CheckRow>()
    for (stop in stops.take(3)) {
        val departures = try {
            transitous.departures(stop.id.removePrefix(prefix), 25, PRODUCT_KEYS.toSet(), null)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            DiagLog.w("sourcecheck") { "board failed: ${e.javaClass.simpleName}" }
            continue
        }
        val station = stop.position
        val lookups = intArrayOf(2)
        for (departure in departures) {
            val raw = departure.tripId ?: continue
            val tripId = if (raw.startsWith(prefix)) raw else prefix + raw
            val at = station ?: departure.at ?: departure.stop?.position
            val planned = departure.plannedTime ?: departure.time
            val board = OverlayStop(overlayStopKey(departure.stop?.id ?: stop.id), departure.stop?.name ?: stop.name, at, null, planned)
            val values = ArrayList<CheckValue>(3)
            values.add(CheckValue(TRANSITOUS_LIVE, departure.delaySeconds))
            for (source in overlaySourcesFor(tripId, at, RealtimeOverlays::enabled)) {
                val live = RealtimeOverlays.liveOf(source, tripId, departure.line, departure.direction, listOf(board), ask = true, lookups = lookups, now = now)
                val applied = live?.let { departure.withRunLive(it.live, origin = source.key) }
                values.add(CheckValue(source.key, applied?.takeIf { it !== departure }?.delaySeconds))
            }
            rows.add(CheckRow(tripId, departure.line, departure.direction, planned, at?.let { overlayRegion(it.first, it.second) } ?: "DE", values))
        }
    }
    return rows
}
