package io.github.jnbp.nextstop.data

/*
 * Which stop position of its stop a bus or tram ride is boarded or left at. Pure logic, no Android.
 *
 * One source for the number: where the provider names the position ("Pos. 1") and OpenStreetMap
 * has a position with that number at the stop, that one is taken, wherever in the stop it lies.
 * Before, it had to lie within 150 m of the start of the ride's way, which is the provider's
 * point of the whole station at a big one (S Südkreuz: 153 m from Pos. 1): the position was
 * dropped, the nearer one that lists the line was taken (Pos. 2), and the walk led to "Pos. 2"
 * while the row of the ride said "Pos. 1".
 */

/**
 * A stop position that may be the one of a ride: its number in one form (see [platformNumber];
 * null without one), whether OpenStreetMap lists the line of the ride there, and its distance
 * from where the ride's way starts or ends (else from its stop).
 */
class SpotCandidate<T>(
    val item: T,
    val number: String?,
    val listsLine: Boolean,
    val meters: Double,
    /** rv140: how far it lies on the kerb side of the ride's direction (see kerbOffsetMeters); negative across the street, null unknown. */
    val kerb: Double? = null,
    /** rv140: it is the provider's own quay for this ride (see rideSpotCandidates). */
    val quay: Boolean = false,
)

/** The position picked; [labelled] false where its own number is another than the one the provider names. */
class SpotPick<T>(val item: T, val labelled: Boolean)

/** A position with the number the provider names is taken up to this far from the ride's way: anywhere in its stop. */
const val SPOT_NUMBER_METERS = 400.0

/** A position that lists the line of the ride is taken up to this far from the ride's way. */
const val SPOT_LINE_METERS = 150.0

/** Any other position only this close to the ride's way. */
const val SPOT_NEAR_METERS = 60.0

/**
 * The stop position of [candidates] (those of the ride's own stop, for its kind of vehicle) a
 * ride is boarded or left at: the one with the number the provider names ([wanted], in the
 * form of [platformNumber]; of several the one that lists the line, then the nearest); else the one that lists the line (the only
 * one, or the nearest); else the nearest. rv140: before the line and the distance, the provider's own
 * quay ([SpotCandidate.quay]), and none across the street while one lies on the kerb side of the
 * ride's direction (see [onKerbSide]). Where the provider names a number and the position
 * found carries another one, it is still the place to walk to but is not called by its number
 * ([SpotPick.labelled] false): the ride says the provider's. Null where none is near enough.
 */
fun <T> pickRideSpot(candidates: List<SpotCandidate<T>>, wanted: String?): SpotPick<T>? {
    if (candidates.isEmpty()) return null
    if (wanted != null) {
        // Of several with that number (OpenStreetMap has "3" twice at S+U Alexanderplatz/Memhardstraße,
        // 67 m apart, for other lines), the one that lists the line of the ride, then the nearest.
        val numbered = candidates.filter { it.number == wanted && it.meters <= SPOT_NUMBER_METERS }
        (numbered.filter { it.listsLine }.ifEmpty { numbered }).minByOrNull { it.meters }
            ?.let { return SpotPick(it.item, labelled = true) }
    }
    // rv140: the provider's own quay, where it names one; else not one across the street from the direction of travel.
    candidates.singleOrNull { it.quay }?.takeIf { it.meters <= SPOT_LINE_METERS }?.let { quay ->
        return SpotPick(quay.item, labelled = wanted == null || quay.number == null || quay.number == wanted)
    }
    val sided = onKerbSide(candidates)
    val listed = sided.filter { it.listsLine }
    val byLine = (listed.singleOrNull() ?: listed.minByOrNull { it.meters })?.takeIf { it.meters <= SPOT_LINE_METERS }
    val found = byLine ?: sided.minByOrNull { it.meters }?.takeIf { it.meters <= SPOT_NEAR_METERS } ?: return null
    return SpotPick(found.item, labelled = wanted == null || found.number == null || found.number == wanted)
}
