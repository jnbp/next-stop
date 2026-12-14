package io.github.jnbp.nextstop.data

/**
 * A change of platform on a followed journey: the ride [legIndex] now leaves ([departure]) or
 * arrives from/at [now] instead of [planned]. [key] stays the same for the same change, so it
 * is announced once.
 */
data class PlatformShift(
    val legIndex: Int,
    val departure: Boolean,
    val planned: String,
    val now: String,
    val stop: String,
) {
    val key: String get() = "$legIndex|${if (departure) "d" else "a"}|$stop|$now"
}

/** The key under which the platform a ride was first seen with is remembered. */
fun platformKey(leg: Leg, departure: Boolean): String =
    "${leg.tripId ?: leg.line ?: leg.product}|${if (departure) "d|" + leg.from else "a|" + leg.to}"

// A track number with its sections, as some sources send it: "1 D - G", "11 A-C", "7A-C".
private val SECTIONED_TRACK = Regex("^(\\d{1,3})(?:\\s+[A-Za-z]{1,2}(?:\\s?-\\s?[A-Za-z])?|\\s?[A-Za-z]\\s?-\\s?[A-Za-z])?$")

/** The number of the track [platform] names, with or without its sections; null for anything else ("4a" included). */
internal fun trackNumber(platform: String): Int? = SECTIONED_TRACK.matchEntire(platform.trim())?.groupValues?.get(1)?.toInt()

/**
 * Platforms written differently that are the same: " 3 " and "3", "Gl. 7"/"Gleis 7" and "7"
 * (one side with the word, the other without), and one track with or without its sections
 * ("1" and "1 D - G", #172: one source sends the sections, the other not; "4 A-E" and "4 A-C"
 * are both track 4). "4a" and "4b" stay two.
 */
internal fun samePlatform(a: String, b: String): Boolean {
    val first = platformKey(a) ?: return a.isBlank() && b.isBlank()
    val second = platformKey(b) ?: return false
    if (first == second) return true
    val track = trackNumber(first) ?: return false
    return track == trackNumber(second)
}

/**
 * The platform changes of [journey]: per ride, where it is boarded and where it is left, the
 * live platform against the timetable's ([Leg.plannedDeparturePlatform]) where the provider
 * sends both, else against the platform the ride had when it was first seen ([firstSeen], by
 * [platformKey]; see [rememberPlatforms]). Walks and cancelled rides have none.
 */
fun platformShifts(journey: Journey, firstSeen: Map<String, String>): List<PlatformShift> {
    val shifts = mutableListOf<PlatformShift>()
    journey.legs.forEachIndexed { index, leg ->
        if (leg.walking || leg.cancelled) return@forEachIndexed
        val depNow = leg.departurePlatform?.takeIf { it.isNotBlank() }
        val depPlanned = (leg.plannedDeparturePlatform ?: firstSeen[platformKey(leg, true)])?.takeIf { it.isNotBlank() }
        if (depNow != null && depPlanned != null && !samePlatform(depNow, depPlanned)) {
            shifts.add(PlatformShift(index, true, depPlanned.trim(), depNow.trim(), leg.from))
        }
        val arrNow = leg.arrivalPlatform?.takeIf { it.isNotBlank() }
        val arrPlanned = (leg.plannedArrivalPlatform ?: firstSeen[platformKey(leg, false)])?.takeIf { it.isNotBlank() }
        if (arrNow != null && arrPlanned != null && !samePlatform(arrNow, arrPlanned)) {
            shifts.add(PlatformShift(index, false, arrPlanned.trim(), arrNow.trim(), leg.to))
        }
    }
    return shifts
}

/** [firstSeen] with the platforms of [journey] it does not know yet (the first one seen stays). */
fun rememberPlatforms(journey: Journey, firstSeen: Map<String, String>): Map<String, String> {
    var out: MutableMap<String, String>? = null
    for (leg in journey.legs) {
        if (leg.walking) continue
        for (departure in booleanArrayOf(true, false)) {
            val platform = (if (departure) leg.plannedDeparturePlatform ?: leg.departurePlatform else leg.plannedArrivalPlatform ?: leg.arrivalPlatform)
                ?.takeIf { it.isNotBlank() } ?: continue
            val key = platformKey(leg, departure)
            if (key in firstSeen || out?.containsKey(key) == true) continue
            if (out == null) out = firstSeen.toMutableMap()
            out[key] = platform
        }
    }
    return out ?: firstSeen
}

/**
 * The changes of [shifts] still to announce at the step of the trip: those not in [told] whose
 * ride is not over yet (by [rideOver], the index of the last ride that is over, -1 for none).
 * Only where a ride is boarded: a changed platform of arrival stays quiet, marked in the rows
 * of its ride only (see [rowPlatformMoved]), as in the banner (see [bannerPlatformShift]).
 */
fun newPlatformShifts(shifts: List<PlatformShift>, told: Set<String>, rideOver: Int): List<PlatformShift> =
    shifts.filter { it.departure && it.key !in told && it.legIndex > rideOver }

/**
 * True when the platform where [leg] is boarded ([departure]) or left differs from the
 * timetable's: the provider's planned platform, else the one a change of the followed trip
 * ([shifts], see [platformShifts]) names for that stop. Written otherwise ("Gl. 7" and "7") is
 * no change (see [samePlatform]). For the quiet marked platform in the rows of a ride.
 */
fun rowPlatformMoved(leg: Leg, departure: Boolean, shifts: List<PlatformShift> = emptyList()): Boolean {
    val now = (if (departure) leg.departurePlatform else leg.arrivalPlatform)?.takeIf { it.isNotBlank() } ?: return false
    val planned = (if (departure) leg.plannedDeparturePlatform else leg.plannedArrivalPlatform)?.takeIf { it.isNotBlank() }
    if (planned != null) return !samePlatform(now, planned)
    val stop = if (departure) leg.from else leg.to
    return shifts.any { it.departure == departure && it.stop == stop && samePlatform(it.now, now) && !samePlatform(it.planned, now) }
}

/**
 * The change of platform the live trip puts in its banner at [now]: only where a ride still to
 * leave is boarded (the traveller must go elsewhere); a changed platform of arrival shows only
 * in the rows of its ride (see [rowPlatformMoved]). Never one whose old and new platform are
 * the same (see [samePlatform]). The latest such change; null without one.
 */
fun bannerPlatformShift(shifts: List<PlatformShift>, legs: List<Leg>, now: java.time.OffsetDateTime): PlatformShift? =
    shifts.lastOrNull { shift ->
        shift.departure && !samePlatform(shift.now, shift.planned) &&
            legs.getOrNull(shift.legIndex)?.let { !it.walking && it.departure.isAfter(now) } == true
    }
