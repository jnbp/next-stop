package io.github.jnbp.nextstop.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The ways of the change walks through the stations for the small maps of changes (see
 * TransferPaths.kt): the complex of a change is read from the paths file of its pack when its
 * map first asks, off the main thread, and the last few are kept. Nothing is read before a
 * small map of a change or a boarding hint asks; the change walks that find the complex are
 * read off the main thread too where nothing read them before.
 */
object StationPaths {
    private const val MAX_KEPT = 8

    // A complex read, or null where its file or the complex is not there (not asked again).
    private class Holder(val station: TransferPathStation?)

    private val kept = object : LinkedHashMap<String, Holder>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Holder>?): Boolean = size > MAX_KEPT
    }
    private val loading = HashSet<String>()
    private val changes = MutableStateFlow(0)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Grows whenever a complex was read: the small maps that asked look again. */
    val version: StateFlow<Int> get() = changes

    /**
     * The way through the station of the change from [arriving] to [next] (step-free where
     * [stepFree] and known), with the platform numbers of the rides at its ends; null where it
     * is not known, or not read yet (then it is read, and [version] grows).
     */
    fun wayFor(arriving: Leg, next: Leg, stepFree: Boolean = stepFreeWalks): StationWalkWay? =
        // Without the spike of a way out from a platform and straight back (see withoutEndSpikes).
        rawWayFor(arriving, next, stepFree)?.let { withoutEndSpikes(it) }

    /**
     * [wayFor] as the paths file has it, with a spike at an end kept: where the way first leaves
     * the platform it starts on (the foot of the stairs or the escalator) is what a boarding hint
     * between platforms side by side needs (see platformLeavePoint); the spike's cut for the map
     * moves that point to the pin of the platform.
     */
    fun rawWayFor(arriving: Leg, next: Leg, stepFree: Boolean = stepFreeWalks): StationWalkWay? {
        // The change walks not read yet (no journeys rated, e.g. a trip opened from its
        // notification): read them off the main thread first, then [version] grows.
        if (OsmStations.walksPending()) {
            readWalks()
            return null
        }
        val places = OsmStations.changeWayPlaces(arriving, next, stepFree) ?: return null
        val key = places.region + "|" + places.id + "|" + places.name
        val holder = synchronized(kept) { kept[key] }
        if (holder == null) {
            read(key, places)
            return null
        }
        val way = holder.station?.way(places.from, places.to, stepFree) ?: return null
        return withRideTracks(way, arriving.arrivalPlatform, next.departurePlatform)
    }

    /**
     * True while a complex or the change walks are being read (r43wway2): a way asked for may
     * still come, with [version] growing. For the plan the watch asks for its details.
     */
    fun pending(): Boolean = walksReading || synchronized(kept) { loading.isNotEmpty() }

    @Volatile private var walksReading = false

    // The data whose change walks were asked to be read (once each, also where that failed).
    private var walksAskedFor: Any? = null

    private fun readWalks() {
        val now = OsmStations.ratingData ?: return
        synchronized(kept) {
            if (walksAskedFor === now) return
            walksAskedFor = now
        }
        walksReading = true
        scope.launch {
            try {
                OsmStations.warmWalksHere()
            } finally {
                walksReading = false
            }
            if (!OsmStations.walksPending()) changes.update { it + 1 }
        }
    }

    private fun read(key: String, places: ChangeWayPlaces) {
        synchronized(kept) { if (!loading.add(key)) return }
        scope.launch {
            val station = try {
                OsmStations.readStationPaths(places.region, places.id, places.name)
            } catch (e: OutOfMemoryError) {
                null
            }
            synchronized(kept) {
                kept[key] = Holder(station)
                loading.remove(key)
            }
            // Reads may end at once on several threads: none of their counts is lost.
            changes.update { it + 1 }
        }
    }
}
