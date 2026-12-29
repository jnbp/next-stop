package io.github.jnbp.nextstop.ui

import android.graphics.PointF
import android.os.SystemClock
import io.github.jnbp.nextstop.data.TransitSource
import io.github.jnbp.nextstop.data.Vehicle
import io.github.jnbp.nextstop.data.distinctVehicles
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

/*
 * Which live vehicles the map asks for, by how far it is zoomed out, and which of those it
 * already knows it keeps. Close up every vehicle of the screen; for a district the trains
 * of the screen and, in a second request, everything else, so trams and buses stay as dots
 * where they were seen close up; for the whole city the trains of a wider box. Vehicles
 * seen a moment ago that a narrower request leaves out stay a while (KNOWN_KEEP_MILLIS), so
 * zooming out does not make them vanish. Far out (a state, the country) nothing is asked
 * for and the last vehicles stay as they are, so zooming back in finds them still there.
 */

// Close up the map asks for vehicles in at most this many degrees of latitude ...
private const val CLOSE_VEHICLE_SPAN = 0.2

// ... and further out in at most this many, around the middle of the view (about 65 km).
private const val WIDE_VEHICLE_SPAN = 0.6

// Longitude spans this much more than latitude at Berlin's latitude, for a box about square.
private const val LONGITUDE_STRETCH = 1.6

// No more vehicles than this are asked for per request (see the limit of the radar).
private const val VEHICLES_PER_REQUEST = 150

// No more dots than this are drawn further out: trains first, then trams, then buses.
private const val MAX_DOT_VEHICLES = 300

// A vehicle a request leaves out (a narrower choice of products) stays this long after it was last seen.
private const val KNOWN_KEEP_MILLIS = 60_000L

// The products of the trains: shown as dots first.
private val TRAIN_PRODUCTS = setOf("suburban", "subway", "regional", "express")

/** The view the map last got its vehicles for, and when it asked. */
internal class VehicleLoads {
    private var tier: MapTier? = null
    private var view: VehicleView? = null
    private var at = 0L

    /** Notes that the vehicles of [view] at [tier], asked for at [at], have come: only an answer counts, not a request given up. */
    fun note(tier: MapTier, view: VehicleView?, at: Long) {
        this.tier = tier
        this.view = view
        this.at = at
    }

    /** [vehicleWaitMillis] for the view [now] at [tier]. */
    fun wait(tier: MapTier, now: VehicleView?, metered: Boolean, nowMillis: Long): Long {
        val loaded = view?.takeIf { this.tier == tier }
        val steps = if (loaded == null || now == null) null else vehicleSteps(loaded, now)
        return vehicleWaitMillis(steps, nowMillis - at, metered)
    }
}

/** The view of [map] as it is now; null while it has none. */
internal fun vehicleViewOf(map: MapLibreMap): VehicleView? {
    if (!MapAlive.alive(map) || map.width <= 0f) return null
    val target = map.cameraPosition.target ?: return null
    val corners = viewCorners(map)
    return VehicleView(
        target.latitude,
        target.longitude,
        (corners.maxOf { it.latitude } - corners.minOf { it.latitude }).coerceAtLeast(1e-6),
        (corners.maxOf { it.longitude } - corners.minOf { it.longitude }).coerceAtLeast(1e-6),
    )
}

/** The places at the four corners of the view of [map]. */
private fun viewCorners(map: MapLibreMap): List<LatLng> = listOf(
    map.projection.fromScreenLocation(PointF(0f, 0f)),
    map.projection.fromScreenLocation(PointF(map.width, 0f)),
    map.projection.fromScreenLocation(PointF(0f, map.height)),
    map.projection.fromScreenLocation(PointF(map.width, map.height)),
)

/** When each vehicle the map shows was last seen in an answer, by trip id (see loadMapVehicles). */
internal class SeenVehicles {
    val at = HashMap<String, Long>()

    /** What the map last loaded (see [VehicleLoads.wait]). */
    val loads = VehicleLoads()
}

/**
 * The vehicles for the view of [map] at [tier], from [source]; [before] are those shown now.
 * Null where nothing is asked for (zoomed out beyond the dots): the caller keeps [before].
 */
internal suspend fun loadMapVehicles(
    source: TransitSource,
    map: MapLibreMap,
    tier: MapTier,
    before: List<Vehicle>,
    seen: SeenVehicles,
): List<Vehicle>? {
    if (!MapAlive.alive(map)) return null
    val camera = map.cameraPosition
    if (camera.zoom < VEHICLE_DOT_MIN_ZOOM) return null
    // The box around all four corners, so a rotated or tilted map (the 3D map: wider at the
    // top) still gives the whole view.
    val corners = viewCorners(map)
    var north = corners.maxOf { it.latitude }
    var south = corners.minOf { it.latitude }
    var east = corners.maxOf { it.longitude }
    var west = corners.minOf { it.longitude }
    // A box larger than the span (zoomed out, or a tilted map reaching towards the horizon) is
    // cut to the span around the middle of the view instead of loading nothing.
    val span = if (tier == MapTier.Neighbourhood) CLOSE_VEHICLE_SPAN else WIDE_VEHICLE_SPAN
    if (north - south > span) {
        val middle = camera.target
        if (middle != null) {
            val half = span / 2
            north = middle.latitude + half
            south = middle.latitude - half
            east = minOf(east, middle.longitude + half * LONGITUDE_STRETCH)
            west = maxOf(west, middle.longitude - half * LONGITUDE_STRETCH)
        }
    }
    val shownBefore = before.mapTo(HashSet()) { it.tripId }
    // Close up: everything. For a district: the trains first (unfiltered, the limit fills
    // up with buses and trams of the large box first), then the rest. For the city: trains.
    val answer = when (tier) {
        MapTier.Neighbourhood -> source.vehicles(north, west, south, east, VEHICLES_PER_REQUEST, null)
        MapTier.District -> source.vehicles(north, west, south, east, VEHICLES_PER_REQUEST, TRAIN_PRODUCTS) +
            source.vehicles(north, west, south, east, VEHICLES_PER_REQUEST, null)
        MapTier.City -> source.vehicles(north, west, south, east, VEHICLES_PER_REQUEST, TRAIN_PRODUCTS)
    }
    // The radar reports some runs twice under two trip ids (the ring lines above all): each
    // vehicle once, the one shown so far where there is a choice.
    val fresh = distinctVehicles(answer.distinctBy { it.tripId }, shownBefore)
    val now = SystemClock.uptimeMillis()
    val merged = keepKnownVehicles(fresh, before, seen, now, north, south, east, west, keepOthers = tier != MapTier.Neighbourhood)
    return thinnedVehicles(merged, if (tier == MapTier.Neighbourhood) Int.MAX_VALUE else MAX_DOT_VEHICLES)
}

/**
 * [fresh] and, where [keepOthers], those of [before] not in it that were seen within
 * KNOWN_KEEP_MILLIS and still stand inside the box: a narrower request (trains only) does not
 * take away the trams and buses seen a moment ago. [seen] is brought up to date.
 */
internal fun keepKnownVehicles(
    fresh: List<Vehicle>,
    before: List<Vehicle>,
    seen: SeenVehicles,
    now: Long,
    north: Double,
    south: Double,
    east: Double,
    west: Double,
    keepOthers: Boolean,
): List<Vehicle> {
    for (vehicle in fresh) seen.at[vehicle.tripId] = now
    val result = ArrayList<Vehicle>(fresh.size + if (keepOthers) before.size else 0)
    result.addAll(fresh)
    if (keepOthers) {
        val freshIds = fresh.mapTo(HashSet()) { it.tripId }
        for (vehicle in before) {
            if (vehicle.tripId in freshIds) continue
            val seenAt = seen.at[vehicle.tripId] ?: continue
            if (now - seenAt > KNOWN_KEEP_MILLIS) continue
            val (latitude, longitude) = vehicle.path.lastOrNull() ?: continue
            if (latitude < south || latitude > north || longitude < west || longitude > east) continue
            result.add(vehicle)
        }
    }
    val kept = result.mapTo(HashSet()) { it.tripId }
    seen.at.keys.retainAll(kept)
    return result
}

/**
 * The vehicles to show for the view of [map] at [tier] at once, from those [shown] and those
 * kept in memory (see vehiclesForView, #74), at most as many as a refresh would give; and the
 * uptime the newest kept one added was loaded at, null when none was added. Null where the map
 * has no size yet.
 */
internal fun vehiclesAtOnce(map: MapLibreMap, tier: MapTier, shown: List<Vehicle>, seen: SeenVehicles): Pair<List<Vehicle>, Long?>? {
    if (!MapAlive.alive(map) || map.width <= 0f || map.height <= 0f) return null
    val corners = viewCorners(map)
    val north = corners.maxOf { it.latitude }
    val south = corners.minOf { it.latitude }
    val east = corners.maxOf { it.longitude }
    val west = corners.minOf { it.longitude }
    // A margin around the screen: what is just beyond its edge glides in while the answer comes.
    val marginLatitude = (north - south) * VIEW_MARGIN
    val marginLongitude = (east - west) * VIEW_MARGIN
    val cached = keptMapVehiclesWithin(north + marginLatitude, south - marginLatitude, east + marginLongitude, west - marginLongitude)
    val result = vehiclesForView(
        shown, cached, seen.at,
        north + marginLatitude, south - marginLatitude, east + marginLongitude, west - marginLongitude,
    )
    if (result === shown) return shown to null
    val shownIds = shown.mapTo(HashSet()) { it.tripId }
    val newest = cached.filter { (vehicle, _) -> vehicle.tripId !in shownIds }.maxOfOrNull { it.second }
    return thinnedVehicles(result, if (tier == MapTier.Neighbourhood) Int.MAX_VALUE else MAX_DOT_VEHICLES) to newest
}

// How far beyond the screen, as a share of its size, vehicles are kept and taken from memory.
private const val VIEW_MARGIN = 0.25

/** At most [cap] of [vehicles]: trains first, then trams, then buses; the order within each kind kept. */
internal fun thinnedVehicles(vehicles: List<Vehicle>, cap: Int): List<Vehicle> {
    if (vehicles.size <= cap) return vehicles
    return vehicles.sortedBy { vehicleRank(it.product) }.take(cap)
}
