package io.github.jnbp.nextstop.data

/*
 * What the app can honestly offer at a place: it depends on the source that answers there (BVG
 * and VBB in Berlin and Brandenburg, Transitous everywhere else) and on the station pack that
 * covers it (bundled, downloaded or none). The page "Regionen" shows it per region, and the
 * sheet "How transfers are rated" says in one line when the levels of a change rest on rules of
 * thumb because no measured walks are there (see docs/regions.md). No Android: tested on the JVM.
 */

/** How far something is there: for all of a region, for a part of it (it depends on the operator or the station), or not. */
enum class Support { Yes, Partly, No }

/** Which parts of a station pack are there for a place. */
data class PackContents(
    /** Stations with platforms, entrances, lifts and stop positions ("osm-<region>.json"). */
    val stations: Boolean,
    /** Change walks measured over the walking network ("transfer-walks-<region>.json"). */
    val walks: Boolean,
    /** Boarding positions for short changes ("osm-change-positions-<region>.ndjson"). */
    val boarding: Boolean,
) {
    companion object {
        val NONE = PackContents(stations = false, walks = false, boarding = false)

        /** The parts among the installed [files] of a pack of [regionId]. */
        fun of(regionId: String, files: Collection<String>): PackContents = PackContents(
            stations = "osm-$regionId.json" in files,
            walks = "transfer-walks-$regionId.json" in files,
            boarding = "osm-change-positions-$regionId.ndjson" in files,
        )
    }

    /** What two packs at one place offer together (near a border). */
    operator fun plus(other: PackContents) =
        PackContents(stations || other.stations, walks || other.walks, boarding || other.boarding)
}

data class RegionCapabilities(
    /** Journeys and departures by the timetable. */
    val timetable: Support,
    /** Live times. [Support.Partly]: where the operator publishes them; each journey says whether it has any. */
    val realtime: Support,
    /** Disruption notices. */
    val alerts: Support,
    /** Entrances, lifts, platforms and measured change walks of stations. */
    val stationPaths: Support,
    /** Where to board for a short change. */
    val boardingHints: Support,
    /** Fare zone notes (today only the zones A, B and C of Berlin). */
    val tariffNotes: Support,
) {
    /** True where the level of a change is a rule of thumb, not a measured walk. */
    val ratingByRuleOfThumb: Boolean get() = stationPaths != Support.Yes
}

/**
 * What [backend] (the source that answers at the place; null where none does) and the pack
 * parts there ([pack]) offer. [vbbArea]: the place lies in Berlin or Brandenburg.
 */
fun regionCapabilities(backend: Backend?, pack: PackContents, vbbArea: Boolean): RegionCapabilities {
    val own = backend != null && backend.family == DataSource.Bvg
    return RegionCapabilities(
        timetable = if (backend == null) Support.No else Support.Yes,
        realtime = when {
            backend == null -> Support.No
            own -> Support.Yes
            else -> Support.Partly
        },
        alerts = when {
            backend == null -> Support.No
            own -> Support.Yes
            else -> Support.Partly
        },
        stationPaths = when {
            pack.walks -> Support.Yes
            pack.stations -> Support.Partly
            else -> Support.No
        },
        boardingHints = if (pack.boarding) Support.Yes else Support.No,
        tariffNotes = if (vbbArea) Support.Yes else Support.No,
    )
}

/**
 * Whether any ride of [journeys] carries live times (the provider's, HAFAS's or an overlay's;
 * the app's own estimate is none). A cancelled ride counts: that it does not run is live news,
 * and HAFAS sends it without a delay. Where none does, what is on screen is the timetable,
 * however fresh the answer: the freshness chip then says "Fahrplan", not "Live".
 */
fun journeysCarryRealtime(journeys: List<Journey>): Boolean =
    journeys.any { journey -> journey.legs.any { !it.walking && (it.realtime || it.cancelled) } }

/**
 * Whether the followed [journey] shows live times where it matters at [now]: on the ride at hand
 * (the one on board, else the next one), not on any ride of it. A fresh answer that knows only the
 * timetable of that train is no "Live", even where the S-Bahn before it is live. A time kept from
 * an earlier answer ([recent] false) is none either. After the last ride as [journeysCarryRealtime].
 */
fun rideAtHandLive(journey: Journey, now: java.time.OffsetDateTime, recent: (Leg) -> Boolean = ::liveIsRecent): Boolean {
    val ride = journey.legs.firstOrNull { !it.walking && it.arrival.isAfter(now) } ?: return journeysCarryRealtime(listOf(journey))
    return ride.cancelled || (ride.realtime && recent(ride))
}

/** False for a ride whose stand-in live times (see KnownTrains) are older than the live answers kept (see RideKindFixes.live). */
internal fun liveIsRecent(ride: Leg, nowMillis: Long = System.currentTimeMillis()): Boolean {
    val tripId = ride.tripId ?: return true
    if (ride.liveSource != null || RideKindFixes.live(tripId, nowMillis) != null) return true
    return KnownTrains.of(ride, nowMillis)?.let { !it.old || !it.explains(ride) } ?: (!ride.hafasLive && !KnownTrains.outlived(ride, nowMillis))
}

/**
 * Whether the live times shown of [ride] are ones from a while ago: it has not left at [now], and
 * nothing newer came since (see [liveIsRecent]). They are still the best known, but no news: shown
 * as "~14:40" in grey instead of red or green (see shownTime).
 */
fun liveIsOld(ride: Leg?, now: java.time.OffsetDateTime = java.time.OffsetDateTime.now(), recent: (Leg) -> Boolean = ::liveIsRecent): Boolean =
    ride != null && !ride.walking && ride.realtime && !ride.cancelled && ride.departure.isAfter(now) && !recent(ride)

/**
 * rv131: whether a board carries live data: a row with a live time (a delay, also "+0") or
 * cancelled; null for an empty board, which tells nothing (see LiveFreshness.markBoard).
 */
fun boardCarriesRealtime(departures: List<Departure>): Boolean? =
    if (departures.isEmpty()) null else departures.any { it.delaySeconds != null || it.cancelled }

/** The live times of one journey: of all its rides, of some, or of none. */
fun journeyRealtime(journey: Journey): Support {
    val rides = journey.legs.filter { !it.walking }
    val live = rides.count { it.realtime }
    return when {
        rides.isEmpty() || live == 0 -> Support.No
        live == rides.size -> Support.Yes
        else -> Support.Partly
    }
}
