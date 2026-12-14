package io.github.jnbp.nextstop.data

/*
 * What the provider tells about a ride besides its times: how full it is expected to be
 * (HAFAS "loadFactor") and the hints among its remarks that the app shows as small icons,
 * bicycles allowed and step-free access.
 */

/** How full a ride is expected to be, from nearly empty to very full. */
enum class Occupancy(
    /** How many of the three segments of the gauge are filled. */
    val segments: Int,
) {
    Low(1), Medium(2), High(3), Full(3);

    companion object {
        /**
         * The load factor of hafas-client ("low-to-medium", "high", "very-high",
         * "exceptionally-high"), and the plain words some providers use; null where unknown.
         */
        fun fromLoadFactor(value: String?): Occupancy? = when (value?.trim()?.lowercase()) {
            null, "" -> null
            "low", "low-to-medium", "few-seats", "many_seats_available", "empty" -> Low
            "medium", "high", "few_seats_available" -> Medium
            "very-high", "standing_room_only", "crushed_standing_room_only" -> High
            "exceptionally-high", "full" -> Full
            else -> null
        }
    }
}

/** A hint about a ride the app shows as an icon. */
enum class RideFeature { BikeCarriage, StepFree }

// The codes of HAFAS remarks for bicycles allowed ("FB" limited, "FK" with ticket, "FR" with
// reservation, "FS" free) and for step-free access ("bf", "RG", "EA", "EH", "OA"), lower case.
private val BIKE_CODES = setOf("fb", "fk", "fr", "fs", "fa")
private val STEP_FREE_CODES = setOf("bf", "rg", "ea", "eh", "oa")

// Words of such hints where a provider sends no code, in German and English.
private val BIKE_WORDS = listOf("fahrradmitnahme", "bicycle conveyance", "bicycles allowed", "bikes allowed", "bicycle carriage")
private val STEP_FREE_WORDS = listOf("barrierefrei", "stufenfrei", "rollstuhl", "step-free", "step free", "wheelchair")

// Words that say the opposite: no bicycles, no step-free access.
private val NEGATIONS = listOf("nicht ", "keine ", "kein ", "not ", "no ", "ausgeschlossen")

/**
 * The features among the hints of a ride, each given as its remark [code] and [text] (either
 * may be null). A hint that says the opposite ("Fahrradmitnahme nicht möglich") counts not.
 */
fun rideFeatures(hints: List<Pair<String?, String?>>): Set<RideFeature> {
    if (hints.isEmpty()) return emptySet()
    val found = HashSet<RideFeature>(2)
    hints.forEach { (code, text) ->
        val words = text?.lowercase().orEmpty()
        if (NEGATIONS.any { it in words }) return@forEach
        val key = code?.trim()?.lowercase()
        if (key in BIKE_CODES || BIKE_WORDS.any { it in words }) found += RideFeature.BikeCarriage
        if (key in STEP_FREE_CODES || STEP_FREE_WORDS.any { it in words }) found += RideFeature.StepFree
    }
    return found
}

/**
 * #248: the provider's own words about bicycles on a ride, for the explanation behind the
 * bicycle chip: the text of the first hint about bicycles (by its code or its words) that does
 * not say the opposite, else the first one that does ("Fahrradmitnahme nicht möglich"); null
 * where no hint about bicycles has a text.
 */
fun bikeRemarkText(hints: List<Pair<String?, String?>>): String? {
    var negated: String? = null
    for ((code, text) in hints) {
        val shown = text?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        val words = shown.lowercase()
        val key = code?.trim()?.lowercase()
        if (key !in BIKE_CODES && BIKE_WORDS.none { it in words }) continue
        if (NEGATIONS.none { it in words }) return shown
        if (negated == null) negated = shown
    }
    return negated
}

/**
 * #264: the hints among the notes of a leg of the official VBB HAFAS API ("Notes" / "Note",
 * each as its [type], [key] and text): the attributes ("A", or no type), such as "FB"
 * "Fahrradmitnahme begrenzt möglich", for [rideFeatures] and [bikeRemarkText]. Remarks and
 * disruption notes ("R", "M", "H" and the like) are no hints. Each note is given as type, key and text.
 */
fun vbbNoteHints(notes: List<Triple<String?, String?, String?>>): List<Pair<String?, String?>> =
    notes.filter { (type, _, _) -> type.isNullOrBlank() || type.trim().equals("A", ignoreCase = true) }
        .map { (_, key, text) -> key to text }

/**
 * True while a hint where to board [arriving] for a short change to [next] is still true:
 * the change can be made by the live times, with [walkMinutes] on foot between the two (as
 * [ChangeTime.possible] says it), and the connection is not cancelled. Once the app itself
 * rates the change "zu spät", "kurzer Weg zur S2" promises a train that is gone: the hint goes.
 */
fun boardingHintHolds(arriving: Leg, next: Leg, walkMinutes: Long = 0): Boolean =
    !next.cancelled && changeGapMinutes(arriving, next) >= walkMinutes.coerceAtLeast(0)

/**
 * A change that looked missed is still given its hint for this long after it was first seen so
 * (see [boardingHintShown]): one poll of live data with a delay that is gone at the next one
 * (every 30 s in a trip) does not take the hint away and bring it back; a change still missed
 * at the next poll loses it within 45 to 60 s.
 */
const val BOARDING_HINT_GRACE_MILLIS = 45_000L

/**
 * The changes seen while their boarding hint held, and since when one has looked missed (see
 * [boardingHintShown]); the last [MAX_KEPT] of each, while the app runs. Thread-safe: the
 * screens, the notification and the watch ask from different threads.
 */
object BoardingHintGrace {
    private const val MAX_KEPT = 32
    private val heldAt = object : LinkedHashMap<String, Long>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > MAX_KEPT
    }
    private val missedSince = object : LinkedHashMap<String, Long>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > MAX_KEPT
    }

    /**
     * Whether the hint of the change [key] is shown at [nowMillis], where its change can be
     * made by the live times ([holds]) or not: always while it can; where it cannot, only where
     * it could before and for less than [BOARDING_HINT_GRACE_MILLIS] since it first could not.
     */
    fun shown(key: String, holds: Boolean, nowMillis: Long): Boolean = synchronized(this) {
        if (holds) {
            missedSince.remove(key)
            heldAt[key] = nowMillis
            return true
        }
        if (!heldAt.containsKey(key)) return false
        val since = missedSince.getOrPut(key) { nowMillis }
        nowMillis - since < BOARDING_HINT_GRACE_MILLIS
    }

    /** Forgets everything (for tests). */
    fun clear() = synchronized(this) {
        heldAt.clear()
        missedSince.clear()
    }
}

/**
 * True where the hint where to board [arriving] for the change to [next] is shown: while
 * [boardingHintHolds], and for a short grace after a change that held looks missed (see
 * [BoardingHintGrace]); never for a cancelled connection.
 */
fun boardingHintShown(arriving: Leg, next: Leg, walkMinutes: Long = 0, nowMillis: Long = System.currentTimeMillis()): Boolean {
    if (next.cancelled) return false
    // With the walk: a place that asks with another walk (the short hint asks with none) keeps its own state.
    val key = "${arriving.tripId ?: arriving.line}|${arriving.plannedArrival}|${next.tripId ?: next.line}|${next.plannedDeparture}|$walkMinutes"
    return BoardingHintGrace.shown(key, boardingHintHolds(arriving, next, walkMinutes), nowMillis)
}
