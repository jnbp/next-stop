package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

/*
 * Realtime overlays (0.3, "always the most current data"): Transitous (MOTIS) stays the
 * backbone for routing, trips and shapes; on top of it, per region, further realtime sources
 * that need no access key are asked for the rides someone looks at, and the freshest plausible
 * live time of each ride wins (see [pickFreshest]). The sources:
 * - open GTFS-RT feeds that share their trip ids with a timetable of Transitous (VBB, VBN):
 *   matched by trip id, authoritative for cancellations of their own trips;
 * - the open SIRI-ET feed of the KVV: matched by line, stop and planned time;
 * - the public timetable servers (EFA) of transit associations, through public-transport-
 *   enabler, without credentials: a board at the stop, matched by line and planned time
 *   (as #271/#274 match HAFAS boards), never authoritative for cancellations;
 * - disruption texts of gtfs.de (ServiceAlerts), matched by the stops they name.
 * Deutsche Bahn's APIs are not used, nor any source that needs a key taken out of an app.
 * Pure logic here; fetching, caching and the rate limits are in RealtimeOverlays.
 */

/** How an overlay source is read and matched. */
enum class OverlayKind {
    /** GTFS-RT trip updates, matched by trip id. */
    TripFeed,

    /** GTFS-RT service alerts only. */
    AlertFeed,

    /** SIRI-ET, matched by line, stop and planned time. */
    Siri,

    /** An EFA board through public-transport-enabler, matched by line and planned time. */
    Efa,
}

// A rough box: south, north, west, east.
private fun box(south: Double, north: Double, west: Double, east: Double): (Double, Double) -> Boolean =
    { lat, lon -> lat in south..north && lon in west..east }

/**
 * A realtime source on top of Transitous. [key] is stored in the settings and must stay as it
 * is. [shortName] stands in the line "Echtzeit: …", [title] in the settings; [holder],
 * [licence] and [licenceUrl] are its attribution. [tags] are the feeds of Transitous whose trip
 * ids it shares (see [transitousTrip]); [area] where it is asked. [minIntervalMillis]: a feed is
 * downloaded at most this often (VBB allows 7 requests a minute), an EFA board kept this long.
 * [open]: an open feed under an open licence; the others are public timetable servers without
 * a licence for third parties (unofficial, may be blocked).
 */
enum class OverlaySource(
    val key: String,
    val title: String,
    val shortName: String,
    val kind: OverlayKind,
    val url: String,
    val holder: String,
    val licence: String,
    val licenceUrl: String?,
    val tags: Set<String>,
    val area: (Double, Double) -> Boolean,
    val minIntervalMillis: Long,
    val open: Boolean,
) {
    VbbRt(
        "vbb-rt", "VBB GTFS-RT", "VBB", OverlayKind.TripFeed, "https://production.gtfsrt.vbb.de/data",
        "VBB Verkehrsverbund Berlin-Brandenburg GmbH", "CC BY 4.0", CC_BY_4, setOf("de-VBB"),
        box(51.3, 53.6, 11.2, 14.8), 45_000L, true,
    ),
    VbnRt(
        "vbn-rt", "VBN GTFS-RT", "VBN", OverlayKind.TripFeed, "http://gtfsr.vbn.de/gtfsr_connect.bin",
        "Verkehrsverbund Bremen/Niedersachsen (VBN), connect", "CC BY-SA 4.0", CC_BY_SA_4, setOf("de-VBN"),
        box(51.3, 54.0, 6.6, 11.7), 60_000L, true,
    ),
    KvvSiri(
        "kvv-siri", "KVV SIRI-ET", "KVV", OverlayKind.Siri, "https://cdn.k118.de/siri-et/bw-kvv/latest.xml",
        "Karlsruher Verkehrsverbund (KVV), über Mobilithek", "CC BY 4.0", CC_BY_4, emptySet(),
        box(48.7, 49.3, 8.1, 8.9), 60_000L, true,
    ),
    GtfsDeAlerts(
        "gtfsde-alerts", "gtfs.de Störungsmeldungen", "gtfs.de", OverlayKind.AlertFeed, "https://realtime.gtfs.de/realtime-free.pb",
        "gtfs.de (Beta, ohne Gewähr)", "CC BY-SA 4.0", CC_BY_SA_4, emptySet(),
        box(47.2, 55.1, 5.8, 15.1), 15 * 60_000L, true,
    ),
    // EFA servers, the more local one first where areas overlap (see overlaySourcesFor).
    EfaKvv("efa-kvv", "KVV (EFA)", "KVV", OverlayKind.Efa, "https://www.kvv.de", "Karlsruher Verkehrsverbund", EFA_LICENCE, null, emptySet(), box(48.7, 49.3, 8.1, 8.9), 60_000L, false),
    EfaVvs("efa-vvs", "VVS (EFA)", "VVS", OverlayKind.Efa, "https://www.vvs.de", "Verkehrs- und Tarifverbund Stuttgart", EFA_LICENCE, null, emptySet(), box(48.5, 49.1, 8.8, 9.7), 60_000L, false),
    EfaDing("efa-ding", "DING (EFA)", "DING", OverlayKind.Efa, "https://www.ding.eu", "Donau-Iller-Nahverkehrsverbund", EFA_LICENCE, null, emptySet(), box(48.1, 48.6, 9.6, 10.3), 60_000L, false),
    EfaVrn("efa-vrn", "VRN (EFA)", "VRN", OverlayKind.Efa, "https://www.vrn.de", "Verkehrsverbund Rhein-Neckar", EFA_LICENCE, null, emptySet(), box(49.0, 49.9, 7.8, 9.5), 60_000L, false),
    EfaNvbw("efa-nvbw", "NVBW / bwegt (EFA)", "bwegt", OverlayKind.Efa, "https://www.bwegt.de", "Nahverkehrsgesellschaft Baden-Württemberg", EFA_LICENCE, null, emptySet(), box(47.5, 49.8, 7.5, 10.5), 60_000L, false),
    EfaVgn("efa-vgn", "VGN (EFA)", "VGN", OverlayKind.Efa, "https://www.vgn.de", "Verkehrsverbund Großraum Nürnberg", EFA_LICENCE, null, emptySet(), box(49.0, 50.0, 10.5, 11.9), 60_000L, false),
    EfaMvv("efa-mvv", "MVV (EFA)", "MVV", OverlayKind.Efa, "https://www.mvv-muenchen.de", "Münchner Verkehrs- und Tarifverbund", EFA_LICENCE, null, emptySet(), box(47.75, 48.45, 11.0, 12.15), 60_000L, false),
    EfaVvm("efa-vvm", "VVM (EFA)", "VVM", OverlayKind.Efa, "https://www.vvm-info.de", "Verkehrsverbund Mittelschwaben", EFA_LICENCE, null, emptySet(), box(48.0, 48.6, 10.0, 10.7), 60_000L, false),
    EfaBayern("efa-bayern", "Bayern (EFA)", "Bayern", OverlayKind.Efa, "https://www.bayern-fahrplan.de", "Bayerische Eisenbahngesellschaft (DEFAS)", EFA_LICENCE, null, emptySet(), box(47.25, 50.6, 8.95, 13.85), 60_000L, false),
    EfaVrr("efa-vrr", "VRR (EFA)", "VRR", OverlayKind.Efa, "https://www.vrr.de", "Verkehrsverbund Rhein-Ruhr", EFA_LICENCE, null, emptySet(), box(51.0, 51.75, 6.4, 7.75), 60_000L, false),
    EfaVvo("efa-vvo", "VVO (EFA)", "VVO", OverlayKind.Efa, "https://www.vvo-online.de", "Verkehrsverbund Oberelbe", EFA_LICENCE, null, emptySet(), box(50.7, 51.45, 13.3, 14.55), 60_000L, false),
    EfaGvh("efa-gvh", "GVH (EFA)", "GVH", OverlayKind.Efa, "https://www.gvh.de", "Großraum-Verkehr Hannover", EFA_LICENCE, null, emptySet(), box(52.2, 52.6, 9.45, 10.05), 60_000L, false),
    EfaBsvag("efa-bsvag", "BSVG (EFA)", "BSVG", OverlayKind.Efa, "https://www.braunschweiger-verkehrs-gmbh.de", "Braunschweiger Verkehrs-GmbH", EFA_LICENCE, null, emptySet(), box(52.15, 52.4, 10.35, 10.7), 60_000L, false),
    EfaVmv("efa-vmv", "VMV (EFA)", "VMV", OverlayKind.Efa, "https://www.fahrplanauskunft-mv.de", "Verkehrsgesellschaft Mecklenburg-Vorpommern", EFA_LICENCE, null, emptySet(), box(53.0, 54.7, 10.55, 14.45), 60_000L, false),
    ;

    /**
     * True for a feed of all Germany (gtfs.de: its alerts come only with every trip update of
     * the country, tens of MB): downloaded only over Wi-Fi (see RealtimeOverlays.unmetered), and off until switched on (see defaultOn).
     */
    val large: Boolean
        get() = this == GtfsDeAlerts

    /** The page about the source, linked in the settings and the data sources: the feed's own page; the website for an EFA server. */
    val pageUrl: String
        get() = when (this) {
            VbbRt -> "https://production.gtfsrt.vbb.de"
            VbnRt -> "https://www.vbn.de/service/entwicklerinfos/open-data-und-open-service"
            KvvSiri -> "https://mobilithek.info/offers/832218391386144768"
            GtfsDeAlerts -> "https://gtfs.de/de/realtime/"
            else -> url
        }

    companion object {
        fun byKey(key: String?): OverlaySource? = entries.firstOrNull { it.key == key }
    }
}

private const val CC_BY_4 = "https://creativecommons.org/licenses/by/4.0/"
private const val CC_BY_SA_4 = "https://creativecommons.org/licenses/by-sa/4.0/"
// The EFA servers come without an open licence: shown as such.
private const val EFA_LICENCE = "Fahrplanauskunft, inoffiziell über public-transport-enabler"

/** The source of live times that are the provider's own (Transitous). */
const val TRANSITOUS_LIVE = "transitous"

/** The source of live times found at HAFAS for a ride of Transitous without its own (#274). */
const val HAFAS_LIVE = "hafas"

/** A trip handle of Transitous taken apart: service [date], [time], feed [tag] ("de-VBB") and the feed's own trip [id]. */
data class TransitousTrip(val date: String, val time: String, val tag: String, val id: String)

private val TRANSITOUS_TRIP = Regex("^([0-9]{8})_([0-9]{1,2}:[0-9]{2})_([^_]+)_(.+)$")

/** [tripId] (a handle of Transitous, with or without its prefix) taken apart; null for any other handle. */
fun transitousTrip(tripId: String?): TransitousTrip? {
    val plain = tripId?.removePrefix(DataSource.Transitous.prefix) ?: return null
    val match = TRANSITOUS_TRIP.matchEntire(plain) ?: return null
    return TransitousTrip(match.groupValues[1], match.groupValues[2], match.groupValues[3], match.groupValues[4])
}

// A feed tag in front of a stop id of Transitous: "de-DELFI_".
private val STOP_TAG = Regex("^[a-z]{2}-[A-Za-z0-9-]+_")

/**
 * A stop id in one form to compare ids of Transitous and of a feed: without the prefix and
 * the feed tag, and a German stop id (DHID, "de:11000:900100001::2") cut to its station
 * ("de:11000:900100001"). Null for none.
 */
fun overlayStopKey(id: String?): String? {
    var plain = id?.removePrefix(DataSource.Transitous.prefix)?.trim() ?: return null
    plain = plain.replace(STOP_TAG, "")
    if (plain.isEmpty()) return null
    if (plain.startsWith("de:")) {
        val parts = plain.split(':')
        if (parts.size >= 3) return parts.take(3).joinToString(":")
    }
    return plain
}

/**
 * The overlays that may know [tripId] (a ride or departure of Transitous) boarded at [place]:
 * the trip feeds of its timetable, the SIRI feeds of the region and the most local EFA server
 * there, each only where [enabled]. Empty for rides of other providers (BVG stays as it is).
 */
fun overlaySourcesFor(tripId: String?, place: Pair<Double, Double>?, enabled: (OverlaySource) -> Boolean): List<OverlaySource> {
    if (tripId == null || DataSource.Transitous.prefix.isEmpty() || !tripId.startsWith(DataSource.Transitous.prefix)) return emptyList()
    val tag = transitousTrip(tripId)?.tag
    val found = ArrayList<OverlaySource>(3)
    if (tag != null) OverlaySource.entries.filterTo(found) { it.kind == OverlayKind.TripFeed && tag in it.tags && enabled(it) }
    if (place != null) {
        OverlaySource.entries.filterTo(found) { it.kind == OverlayKind.Siri && it.area(place.first, place.second) && enabled(it) }
        OverlaySource.entries.firstOrNull { it.kind == OverlayKind.Efa && it.area(place.first, place.second) && enabled(it) }?.let(found::add)
    }
    return found
}

/** The region of a place for the summary of the source check: the short name of its most local overlay; "DE" elsewhere. */
fun overlayRegion(latitude: Double, longitude: Double): String =
    OverlaySource.entries.firstOrNull { it.kind != OverlayKind.AlertFeed && it.area(latitude, longitude) }?.shortName ?: "DE"

/** A stop of a ride or board as the overlays compare it: its [key] (see [overlayStopKey]), name, place and planned times. */
data class OverlayStop(
    val key: String?,
    val name: String,
    val place: Pair<Double, Double>?,
    val plannedArrival: OffsetDateTime?,
    val plannedDeparture: OffsetDateTime?,
)

/** The stops of [leg] in order: where it is boarded, its stops on the way, where it is left. */
fun overlayStopsOf(leg: Leg): List<OverlayStop> {
    val first = OverlayStop(overlayStopKey(leg.fromPlace?.id), leg.from, leg.fromPlace?.position, null, leg.plannedDeparture ?: leg.departure)
    val last = OverlayStop(overlayStopKey(leg.toPlace?.id), leg.to, leg.toPlace?.position, leg.plannedArrival ?: leg.arrival, null)
    val middle = leg.stopovers.map { stop ->
        OverlayStop(
            overlayStopKey(stop.place?.id), stop.name, stop.place?.position,
            stop.plannedArrival ?: if (leg.realtime) null else stop.arrival,
            stop.plannedDeparture ?: if (leg.realtime) null else stop.departure,
        )
    }
    return listOf(first) + middle + last
}

private fun plusSeconds(time: OffsetDateTime?, seconds: Int?): OffsetDateTime? =
    if (time == null || seconds == null) null else time.plusSeconds(seconds.toLong())

private fun epochTime(seconds: Long?, like: OffsetDateTime?): OffsetDateTime? =
    if (seconds == null || like == null) null else OffsetDateTime.ofInstant(Instant.ofEpochSecond(seconds), like.offset)

// The planned time of a stop time update that gives absolute time and delay: time - delay.
private fun plannedEpoch(time: Long?, delay: Int?): Long? = if (time == null || delay == null) null else time - delay

/**
 * What the trip update [update] says live for [stops] (a ride's or a board's, in order), as a
 * [RunLive] for RideLive: each stop by its id (station), else by the planned time the update
 * implies. A delay goes on to the later stops without an update of their own, as GTFS-RT
 * means it, until a stop without data. A cancelled trip cancels every stop. Null where it says
 * nothing about them.
 */
fun tripUpdateRunLive(update: RtTripUpdate, stops: List<OverlayStop>, atMillis: Long): RunLive? {
    if (update.cancelled) {
        val all = stops.map { LiveStop(it.place, it.name, it.plannedArrival, it.plannedArrival, it.plannedDeparture, it.plannedDeparture, cancelled = true) }
        return RunLive(all, wholeRun = true, atMillis = atMillis)
    }
    val updates = update.stops
    var nextUpdate = 0
    var carryArrival: Int? = null
    var carryDeparture: Int? = update.delay
    var matchedAny = false
    val live = ArrayList<LiveStop>(stops.size)
    for (stop in stops) {
        var found = -1
        for (i in nextUpdate until updates.size) {
            val candidate = updates[i]
            val byId = stop.key != null && overlayStopKey(candidate.stopId) == stop.key
            val byTime = !byId && (
                plannedEpoch(candidate.departureTime, candidate.departureDelay)?.let { at -> stop.plannedDeparture?.let { kotlin.math.abs(it.toEpochSecond() - at) <= 60 } } == true ||
                    plannedEpoch(candidate.arrivalTime, candidate.arrivalDelay)?.let { at -> stop.plannedArrival?.let { kotlin.math.abs(it.toEpochSecond() - at) <= 60 } } == true
                )
            if (byId || byTime) {
                found = i
                break
            }
        }
        if (found >= 0) {
            nextUpdate = found + 1
            val u = updates[found]
            if (u.noData) {
                carryArrival = null
                carryDeparture = null
                continue
            }
            matchedAny = true
            val arrivalDelay = u.arrivalDelay ?: u.arrivalTime?.let { t -> stop.plannedArrival?.let { (t - it.toEpochSecond()).toInt() } }
                ?: u.departureDelay ?: carryDeparture
            val departureDelay = u.departureDelay ?: u.departureTime?.let { t -> stop.plannedDeparture?.let { (t - it.toEpochSecond()).toInt() } }
                ?: arrivalDelay
            carryArrival = arrivalDelay
            carryDeparture = departureDelay
            live.add(
                LiveStop(
                    stop.place, stop.name,
                    stop.plannedArrival, epochTime(u.arrivalTime, stop.plannedArrival) ?: plusSeconds(stop.plannedArrival, arrivalDelay),
                    stop.plannedDeparture, epochTime(u.departureTime, stop.plannedDeparture) ?: plusSeconds(stop.plannedDeparture, departureDelay),
                    cancelled = u.skipped,
                ),
            )
            continue
        }
        val carried = carryDeparture ?: carryArrival ?: continue
        live.add(
            LiveStop(
                stop.place, stop.name,
                stop.plannedArrival, plusSeconds(stop.plannedArrival, carried),
                stop.plannedDeparture, plusSeconds(stop.plannedDeparture, carried),
            ),
        )
    }
    if (live.isEmpty() || (!matchedAny && update.delay == null)) return null
    return RunLive(live, wholeRun = true, atMillis = atMillis)
}

private val LINE_PRODUCT_WORDS = Regex("^(BUS|TRAM|STR|STB|U-BAHN|S-BAHN)\\s*", RegexOption.IGNORE_CASE)

/** A line name in one form to compare lines of two sources: upper case, no product word, no spaces ("Bus 21" as "21", "S 1" as "S1"). */
fun overlayLineKey(line: String?): String? {
    val plain = line?.trim()?.replace(LINE_PRODUCT_WORDS, "") ?: return null
    return plain.filter { it.isLetterOrDigit() }.uppercase().ifEmpty { null }
}

private fun sameName(one: String?, other: String?): Boolean {
    val a = stationNameKey(one ?: return false)
    val b = stationNameKey(other ?: return false)
    return a.isNotEmpty() && b.isNotEmpty() && (a.contains(b) || b.contains(a))
}

/**
 * The journey of a SIRI feed that is the ride of [line] boarded at [board]: the same line,
 * calling at a stop of the same name within KIND_MATCH_MINUTES of the planned time; the
 * nearest in time where several are. Null where none is.
 */
fun matchingSiriJourney(line: String?, board: OverlayStop, journeys: List<SiriJourney>): SiriJourney? {
    val key = overlayLineKey(line) ?: return null
    val planned = (board.plannedDeparture ?: board.plannedArrival)?.toEpochSecond() ?: return null
    var best: SiriJourney? = null
    var bestGap = Long.MAX_VALUE
    for (journey in journeys) {
        if (overlayLineKey(journey.line) != key) continue
        for (call in journey.calls) {
            val aimed = (call.aimedDeparture ?: call.aimedArrival)?.toEpochSecond() ?: continue
            val gap = kotlin.math.abs(aimed - planned)
            if (gap <= KIND_MATCH_MINUTES * 60 && gap < bestGap && sameName(call.stopName, board.name)) {
                best = journey
                bestGap = gap
            }
        }
    }
    return best
}

/**
 * The run among [theirs] (a board of another source at the same stop) that is the run of
 * [line] towards [direction] leaving at [planned]: the same line, planned within
 * KIND_MATCH_MINUTES; where several are, the one towards the same direction, then the nearest
 * in time. Null where none is (also for an extra run, which has no plan to compare).
 */
fun matchingBoardDeparture(line: String?, direction: String?, planned: OffsetDateTime?, theirs: List<Departure>): Departure? {
    val key = overlayLineKey(line) ?: return null
    val at = planned?.toEpochSecond() ?: return null
    return theirs.asSequence()
        .filter { !it.additional && overlayLineKey(it.line) == key }
        .mapNotNull { run -> (run.plannedTime ?: run.time)?.toEpochSecond()?.let { run to kotlin.math.abs(it - at) } }
        .filter { it.second <= KIND_MATCH_MINUTES * 60 }
        .sortedWith(compareBy({ if (sameName(it.first.direction, direction)) 0 else 1 }, { it.second }))
        .firstOrNull()?.first
}

/**
 * A live value of one ride as one source has it: the delay where it is boarded, whether it is
 * cancelled, and when the source had it ([sourceMillis]: the feed's or trip's timestamp, else
 * when it was fetched). [authoritative]: the source may cancel the ride (its own trips).
 */
data class RtValue(
    val source: String,
    val delaySeconds: Int?,
    val cancelled: Boolean,
    val sourceMillis: Long,
    val authoritative: Boolean,
)

/** Live values older than this are no longer used. */
const val OVERLAY_MAX_AGE_MILLIS = 15L * 60 * 1000

/** Delays outside these bounds are taken for errors. */
const val OVERLAY_MIN_DELAY_SECONDS = -15 * 60
const val OVERLAY_MAX_DELAY_SECONDS = 8 * 60 * 60

/** A delay may shrink by this much at once, plus half the time that passed (a run makes up time, but not faster). */
const val OVERLAY_JUMP_TOLERANCE_SECONDS = 180

/**
 * True when [value] can be shown: it says something, its delay is within sane bounds, it is
 * recent ([nowMillis]), it cancels only where its source is [RtValue.authoritative], it is no
 * older replay of the same source than [previous] (the value shown before) and its delay does
 * not shrink more than a run can make up since then.
 */
fun plausibleLive(value: RtValue, previous: RtValue?, nowMillis: Long): Boolean {
    if (value.delaySeconds == null && !value.cancelled) return false
    if (value.delaySeconds != null && value.delaySeconds !in OVERLAY_MIN_DELAY_SECONDS..OVERLAY_MAX_DELAY_SECONDS) return false
    if (value.cancelled && !value.authoritative) return false
    if (nowMillis - value.sourceMillis > OVERLAY_MAX_AGE_MILLIS) return false
    if (previous != null) {
        if (previous.source == value.source && value.sourceMillis < previous.sourceMillis) return false
        val before = previous.delaySeconds
        val now = value.delaySeconds
        if (before != null && now != null) {
            val elapsed = ((value.sourceMillis - previous.sourceMillis).coerceAtLeast(0) / 1000).toInt()
            if (before - now > OVERLAY_JUMP_TOLERANCE_SECONDS + elapsed / 2) return false
        }
    }
    return true
}

/**
 * The value to show of one ride: the newest of [overlays] that passes [plausibleLive], where it
 * is newer than [base] (the provider's own, or what is shown, also a newer answer of the same
 * overlay) or [base] has none; else [base]. On the same time the authoritative one wins, and
 * the base before any overlay.
 */
fun pickFreshest(base: RtValue, overlays: List<RtValue>, previous: RtValue?, nowMillis: Long): RtValue {
    val best = overlays.asSequence()
        .filter { plausibleLive(it, previous, nowMillis) }
        .maxWithOrNull(compareBy<RtValue>({ it.sourceMillis }, { if (it.authoritative) 1 else 0 }))
        ?: return base
    val baseHasNone = base.delaySeconds == null && !base.cancelled
    return if (baseHasNone || best.sourceMillis > base.sourceMillis) best else base
}

/** What one overlay knows live of a ride: [live] from [source] as of [sourceMillis]; [authoritative] as in [RtValue]. */
data class OverlayLive(val source: OverlaySource, val live: RunLive, val sourceMillis: Long, val authoritative: Boolean)

// Non-authoritative sources never cancel (see plausibleLive): their cancellations are left out before applying.
private fun OverlayLive.applicable(): RunLive =
    if (authoritative || live.stops.none { it.cancelled }) live else live.copy(stops = live.stops.map { it.copy(cancelled = false) })

private fun boardDelay(leg: Leg): Int? =
    if (!leg.realtime) null else leg.plannedDeparture?.let { Duration.between(it, leg.departure).seconds.toInt() }

/** Where the live times of [leg] come from now: an overlay, HAFAS or the provider. */
fun liveSourceOf(leg: Leg): String = leg.liveSource ?: if (leg.hafasLive) HAFAS_LIVE else TRANSITOUS_LIVE

/**
 * [this] ride with the live times of the freshest plausible source (see [pickFreshest]): its own
 * as of [baseMillis] (an overlay shown before as of [previous]) against each of [candidates].
 * One source for the whole ride, so a row never mixes two. Returns the ride and the value shown.
 */
fun Leg.withFreshest(candidates: List<OverlayLive>, baseMillis: Long, previous: RtValue?, nowMillis: Long): Pair<Leg, RtValue> {
    val current = liveSourceOf(this)
    val base = RtValue(
        source = current,
        delaySeconds = boardDelay(this),
        cancelled = cancelled,
        // An overlay shown before counts as of when its source had it; the provider's own as of [baseMillis].
        sourceMillis = if (previous != null && previous.source == current && liveSource != null) previous.sourceMillis else baseMillis,
        authoritative = true,
    )
    if (walking || candidates.isEmpty()) return this to base
    val applied = HashMap<String, Leg>()
    val values = candidates.mapNotNull { candidate ->
        val leg = withRunLive(candidate.applicable(), origin = candidate.source.key)
        if (leg === this) return@mapNotNull null
        applied[candidate.source.key] = leg
        RtValue(candidate.source.key, boardDelay(leg), leg.cancelled, candidate.sourceMillis, candidate.authoritative)
    }
    val winner = pickFreshest(base, values, previous, nowMillis)
    return (applied[winner.source] ?: this) to winner
}

/** Where the live time of [departure] comes from now: an overlay or the provider. */
fun liveSourceOf(departure: Departure): String = departure.liveSource ?: TRANSITOUS_LIVE

/** [this] departure with the live time of the freshest plausible source (see [Leg.withFreshest]). */
fun Departure.withFreshest(candidates: List<OverlayLive>, baseMillis: Long, previous: RtValue?, nowMillis: Long): Pair<Departure, RtValue> {
    val current = liveSourceOf(this)
    val base = RtValue(
        source = current,
        delaySeconds = delaySeconds,
        cancelled = cancelled,
        sourceMillis = if (previous != null && previous.source == current && liveSource != null) previous.sourceMillis else baseMillis,
        authoritative = true,
    )
    if (candidates.isEmpty()) return this to base
    val applied = HashMap<String, Departure>()
    val values = candidates.mapNotNull { candidate ->
        val departure = withRunLive(candidate.applicable(), origin = candidate.source.key)
        if (departure === this) return@mapNotNull null
        applied[candidate.source.key] = departure
        RtValue(candidate.source.key, departure.delaySeconds, departure.cancelled, candidate.sourceMillis, candidate.authoritative)
    }
    val winner = pickFreshest(base, values, previous, nowMillis)
    return (applied[winner.source] ?: this) to winner
}

/**
 * The alerts of [alerts] (gtfs.de ServiceAlerts) that hold at [nowSeconds] and name one of the
 * stations [stopKeys] (see [overlayStopKey]), as notices of the app. Alerts without a stop are
 * left out: their routes and trips use ids of another timetable than Transitous'.
 */
fun overlayWarnings(alerts: List<RtAlert>, stopKeys: Set<String>, nowSeconds: Long, source: OverlaySource = OverlaySource.GtfsDeAlerts): List<Warning> {
    if (stopKeys.isEmpty()) return emptyList()
    return alerts.mapNotNull { alert ->
        val summary = alert.header ?: alert.description ?: return@mapNotNull null
        val active = alert.periods.isEmpty() || alert.periods.any { (start, end) -> (start == null || start <= nowSeconds) && (end == null || end == 0L || nowSeconds <= end) }
        if (!active) return@mapNotNull null
        if (alert.informed.none { overlayStopKey(it.stopId)?.let { key -> key in stopKeys } == true }) return@mapNotNull null
        val period = alert.periods.firstOrNull()
        Warning(
            summary = summary,
            text = if (alert.header != null) alert.description.orEmpty() else "",
            id = "${source.key}:${alert.id}",
            validFrom = period?.first?.takeIf { it > 0 }?.let { epochTime(it, OffsetDateTime.now()) },
            validUntil = period?.second?.takeIf { it > 0 }?.let { epochTime(it, OffsetDateTime.now()) },
            // rv160: the alert's own type (GTFS-RT effect), see gtfsEffectLabel.
            sourceLabel = gtfsEffectLabel(alert.effect),
        )
    }
}

private fun noticeKey(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }.take(60)

/**
 * [extra] (notices of an overlay) without those [existing] already has: the same id, the same
 * headline, or the same start of the text (the same notice from another feed).
 */
fun newWarnings(existing: List<Warning>, extra: List<Warning>): List<Warning> {
    if (extra.isEmpty()) return extra
    val ids = existing.mapNotNullTo(HashSet()) { it.id }
    val keys = HashSet<String>()
    existing.forEach { warning ->
        noticeKey(warning.summary).takeIf { it.length >= 8 }?.let(keys::add)
        noticeKey(warning.text).takeIf { it.length >= 20 }?.let(keys::add)
    }
    return extra.filter { warning ->
        val summary = noticeKey(warning.summary)
        val text = noticeKey(warning.text)
        val duplicate = warning.id in ids || summary in keys || (text.length >= 20 && text in keys)
        if (!duplicate) {
            if (summary.length >= 8) keys.add(summary)
            if (text.length >= 20) keys.add(text)
        }
        !duplicate
    }
}

// Texts of on-demand transport (call ahead, register): a hint of the timetable, no disruption.
private val ON_DEMAND_WORDS = Regex("anruf|rufbus|ruftaxi|anmeld|voranmeld", RegexOption.IGNORE_CASE)

/**
 * The notice of a ride of an EFA server or another provider of public-transport-enabler: the
 * library's message of a trip leg or departure, "header\ntext" lines as the EFA sends them, as
 * a [Warning] (first line the headline, the rest its text) with an id of [sourceKey] and the
 * text, the same on every ride that carries it. Null for none, and for the hint to call ahead
 * of on-demand transport, which is no disruption.
 */
fun efaNotice(message: String?, sourceKey: String): Warning? {
    val lines = message?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
    if (lines.isEmpty() || ON_DEMAND_WORDS.containsMatchIn(lines.joinToString(" "))) return null
    val text = lines.drop(1).joinToString("\n")
    return Warning(summary = lines.first(), text = text, id = "$sourceKey:${Integer.toHexString(lines.joinToString("\n").lowercase().hashCode())}")
}

/**
 * The notices an EFA server has for the ride of [line] leaving at [planned]: those of the ride
 * among [journeys] (its answer for the same stops) of that line planned within
 * KIND_MATCH_MINUTES, the nearest in time. Empty where none matches; null where [planned] is unknown.
 */
fun efaRideNotices(journeys: List<Journey>, line: String?, planned: OffsetDateTime?): List<Warning>? {
    val key = overlayLineKey(line) ?: return null
    val at = planned?.toEpochSecond() ?: return null
    return journeys.asSequence()
        .flatMap { it.legs.asSequence() }
        .filter { !it.walking && overlayLineKey(it.line) == key }
        .mapNotNull { leg -> (leg.plannedDeparture ?: leg.departure).toEpochSecond().let { leg to kotlin.math.abs(it - at) } }
        .filter { it.second <= KIND_MATCH_MINUTES * 60 }
        .minByOrNull { it.second }
        ?.first?.warnings
        .orEmpty()
}
