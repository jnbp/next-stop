package io.github.jnbp.nextstop.data

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Loads train formations from the unofficial source (see TrainFormations), only when asked:
 * a ride shown on screen with the setting on. Cached per train, day and station: a formation
 * for [FOUND_MILLIS], a miss for [MISSED_MILLIS]; the EVA number of a station found by name for
 * the life of the process. Any failure is a miss and shows nothing. No personal data is sent:
 * the train, its departure and the station only.
 */
object TrainFormationSource {
    /** The tag of the log of every gate of the strip (see TrainFormations.gate): `adb logcat -s Wagenreihung`. */
    const val LOG_TAG = "Wagenreihung"

    private class Entry(val at: Long, val formation: TrainFormation?)

    private val cache = HashMap<String, Entry>()
    private val evas = HashMap<String, String?>()
    private val lock = Mutex()

    /** A formation known for [request] and still fresh, without asking; null else. */
    fun cached(request: FormationRequest, now: Long = System.currentTimeMillis()): TrainFormation? =
        synchronized(cache) { cache[request.key]?.takeIf { now - it.at < FOUND_MILLIS }?.formation }

    /** The formation of [request]: from the cache, else from the source; null where there is none or anything fails. */
    suspend fun load(request: FormationRequest): TrainFormation? {
        // rv116: a train of the simulated trip: its formation from the simulation, never asked.
        SimulatedSource.answers?.let { sim -> sim.formation(request)?.let { return it } }
        return loadAsked(request)
    }

    private suspend fun loadAsked(request: FormationRequest): TrainFormation? = lock.withLock {
        val now = System.currentTimeMillis()
        synchronized(cache) {
            cache[request.key]?.let { entry ->
                val fresh = if (entry.formation != null) FOUND_MILLIS else MISSED_MILLIS
                if (now - entry.at < fresh) return@withLock entry.formation
            }
        }
        val found = withContext(Dispatchers.IO) {
            try {
                val eva = request.eva ?: evaOf(request)
                if (eva == null) {
                    DiagLog.i(LOG_TAG) { "${request.category} ${request.number}: no station found at bahn.de" }
                    null
                } else {
                    val formation = TrainFormations.parse(httpGet(TrainFormations.sequenceUrl(request, eva), "sequence"))
                    DiagLog.i(LOG_TAG) {
                        "${request.category} ${request.number}: " +
                            (formation?.let { "parsed ${it.cars.size} cars, ${it.sectors.size} sectors" } ?: "answer without a formation")
                    }
                    formation
                }
            } catch (e: Exception) {
                DiagLog.w(LOG_TAG) { "${request.category} ${request.number}: failed (${describe(e)})" }
                null
            }
        }
        synchronized(cache) {
            if (cache.size > 64) cache.clear()
            cache[request.key] = Entry(now, found)
        }
        found
    }

    private fun evaOf(request: FormationRequest): String? {
        val key = request.stationName + '\u0001' + request.latitude + '\u0001' + request.longitude
        synchronized(evas) { if (evas.containsKey(key)) return evas[key] }
        var eva = TrainFormations.evaFromPlaces(httpGet(TrainFormations.stationSearchUrl(request.stationName), "station search"), request)
        DiagLog.i(LOG_TAG) { "${request.category} ${request.number}: station by name ${if (eva != null) "found" else "not found"}" }
        val lat = request.latitude
        val lon = request.longitude
        // The name of the stop's provider may differ from the DB's: the stations near the stop then.
        if (eva == null && lat != null && lon != null) {
            eva = TrainFormations.evaFromPlaces(httpGet(TrainFormations.nearbyUrl(lat, lon), "nearby search"), request)
            DiagLog.i(LOG_TAG) { "${request.category} ${request.number}: station nearby ${if (eva != null) "found" else "not found"}" }
        }
        synchronized(evas) {
            if (evas.size > 256) evas.clear()
            evas[key] = eva
        }
        return eva
    }

    private fun httpGet(url: String, what: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Accept", "application/json")
            connection.askPacked()
            connection.setRequestProperty("User-Agent", AppUserAgent.value)
            val code = connection.responseCode
            DiagLog.i(LOG_TAG) { "$what: HTTP $code" }
            if (code !in 200..299) throw HttpStatusException(code)
            return connection.countedInput(NetKind.Other).bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun describe(e: Exception): String =
        if (e is HttpStatusException) "HTTP ${e.code}" else e.javaClass.simpleName

    private const val FOUND_MILLIS = 10 * 60_000L
    private const val MISSED_MILLIS = 30 * 60_000L
}
