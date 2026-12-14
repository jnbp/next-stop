package io.github.jnbp.nextstop.data

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

/*
 * rv140: the stop position of a bus or tram ride on the side of its direction of travel. Pure
 * logic, no Android.
 *
 * A stop of the VBB has one point for both directions (HAFAS gives the stop place, not the
 * position), and OpenStreetMap lists the line at the positions of both directions without a
 * number. rideSpot took the position nearest to the end of the ride's way, which ends at that
 * one point: wherever the point lay, the ride was drawn to, left at and walked from that side,
 * often the one of the other direction across the street. Now, where the ride's way gives its
 * direction, a position on the far side of the street is not taken while one lies on the
 * kerb side of the traffic (right in most countries, left in those of [trafficSideAt]); a
 * provider point that is already the quay (a DHID of a quay, from Transitous) decides first.
 */

/** Which side of the street the traffic keeps to, and so the side its stops are on. */
enum class TrafficSide { Right, Left }

// Boxes (south, west, north, east) of the countries with traffic on the left where the app
// has station packs; coarse, cut to stay off their neighbours with traffic on the right (the
// towns on both sides of a border are tested in StopSideTest).
private val LEFT_HAND_BOXES = listOf(
    doubleArrayOf(49.85, -6.5, 51.5, 1.5), // Great Britain, south of the Thames (not Calais, Boulogne)
    doubleArrayOf(51.5, -10.7, 61.0, 1.8), // Great Britain north of it, Ireland, Northern Ireland
    doubleArrayOf(51.3, -10.7, 51.5, -6.5), // the south of Ireland
    doubleArrayOf(49.15, -2.7, 49.75, -2.0), // Jersey, Guernsey
    doubleArrayOf(32.2, -65.0, 32.45, -64.6), // Bermuda
    doubleArrayOf(34.5, 32.2, 35.7, 34.6), // Cyprus
    doubleArrayOf(35.78, 14.15, 36.1, 14.6), // Malta
    doubleArrayOf(30.9, 129.4, 35.7, 135.5), // Japan: Kyushu, Shikoku, western Honshu (not Busan)
    doubleArrayOf(33.4, 135.5, 38.0, 141.2), // central Honshu
    doubleArrayOf(38.0, 139.5, 41.6, 142.2), // northern Honshu
    doubleArrayOf(41.3, 139.3, 45.6, 145.9), // Hokkaido (not Vladivostok)
    doubleArrayOf(24.0, 122.9, 28.5, 131.4), // Okinawa (not Taiwan)
    doubleArrayOf(22.15, 113.82, 22.42, 114.45), // Hong Kong (not Shekou)
    doubleArrayOf(22.42, 113.98, 22.51, 114.45), // the New Territories up to the border (not Futian, Luohu)
    doubleArrayOf(22.10, 113.52, 22.214, 113.60), // Macau (not Zhuhai)
    doubleArrayOf(23.5, 63.3, 29.0, 71.0), // Pakistan: Sindh, Balochistan (not Iran)
    doubleArrayOf(29.0, 67.0, 31.2, 80.0), // Pakistan, northern India (not Kandahar)
    doubleArrayOf(31.2, 70.6, 34.6, 77.5), // Punjab, Islamabad, Peshawar, Kashmir (not Jalalabad, Khost)
    doubleArrayOf(5.8, 68.0, 29.0, 83.0), // India, Sri Lanka, the Maldives
    doubleArrayOf(5.8, 83.0, 28.25, 88.5), // eastern India, Nepal
    doubleArrayOf(29.0, 73.0, 32.5, 79.0), // Himachal Pradesh, Uttarakhand (not Tibet)
    doubleArrayOf(29.0, 79.0, 30.5, 81.0), // Uttarakhand, western Nepal
    doubleArrayOf(21.0, 88.0, 27.4, 92.6), // Kolkata, Bangladesh, Bhutan, Assam (not Yadong, Myanmar)
    doubleArrayOf(25.5, 92.6, 27.0, 95.0), // Assam, Nagaland
    doubleArrayOf(27.0, 92.6, 28.0, 96.0), // upper Assam, Arunachal Pradesh
    doubleArrayOf(24.4, 93.6, 25.2, 94.2), // Imphal (not Tamu)
    doubleArrayOf(23.3, 92.6, 24.3, 93.1), // Aizawl
    doubleArrayOf(12.5, 99.3, 15.5, 102.3), // Thailand: Bangkok, the centre (not Poipet, Myanmar)
    doubleArrayOf(14.4, 101.0, 17.6, 104.5), // Isan (not Vientiane, Savannakhet)
    doubleArrayOf(17.6, 98.7, 20.0, 100.3), // the north (not Tachileik)
    doubleArrayOf(5.6, 98.2, 9.8, 102.2), // the south, Phuket (not Kawthaung)
    doubleArrayOf(9.8, 99.0, 12.5, 102.2), // the isthmus (not Myeik, Koh Kong)
    doubleArrayOf(-9.0, 95.0, 6.8, 104.6), // Sumatra, Peninsular Malaysia, Singapore
    doubleArrayOf(-9.0, 104.6, -5.8, 116.0), // Java, Bali
    doubleArrayOf(0.8, 109.5, 7.5, 119.2), // Sarawak, Sabah, Brunei (not the Philippines)
    doubleArrayOf(-4.8, 30.9, 3.4, 40.9), // Kenya, Uganda, northern Tanzania (not Ethiopia, Somalia, Rwanda)
    doubleArrayOf(-11.8, 30.9, -4.8, 40.6), // Tanzania
    doubleArrayOf(-35.0, 11.7, -17.5, 41.0), // South Africa and its neighbours (not Angola, Madagascar)
    doubleArrayOf(-44.0, 112.0, -10.0, 154.0), // Australia
    doubleArrayOf(-47.5, 166.0, -34.0, 179.0), // New Zealand
)

/** The side of the street traffic keeps to at [point]: [TrafficSide.Left] in the countries of LEFT_HAND_BOXES. */
fun trafficSideAt(point: Pair<Double, Double>): TrafficSide =
    if (LEFT_HAND_BOXES.any { point.first >= it[0] && point.second >= it[1] && point.first <= it[2] && point.second <= it[3] }) {
        TrafficSide.Left
    } else {
        TrafficSide.Right
    }

// A short stretch at the end of the way that turns off it by this much or more is a hop out to
// the provider's point of the stop, not the street: it is left out.
private const val HOP_METERS = 30.0
private const val HOP_TURN_DEGREES = 60.0

// The side is measured from the stretches of this last part of the way up to the stop ...
private const val SIDE_WINDOW_METERS = 150.0

// ... that are at least this long (a kink of the way says nothing about the street) ...
private const val MIN_STRETCH_METERS = 3.0

// ... and only for a position this close to one of them; one farther off (a bay of a bus
// station, a stop round the corner) lies on no side of this way.
const val SIDE_NEAR_METERS = 30.0

// A way shorter than this up to the stop gives no direction.
private const val MIN_DIRECTION_METERS = 10.0

/** A position at least this far on one side of the way lies on that side; nearer, on the way itself. */
const val SIDE_MIN_METERS = 2.5

/** A provider's point of a quay is the position this close to it, where the next one is [QUAY_MARGIN_METERS] farther. */
const val QUAY_METERS = 20.0
const val QUAY_MARGIN_METERS = 8.0

// Metres east and north of [origin] (flat earth, fine for a stop).
private fun local(origin: Pair<Double, Double>, p: Pair<Double, Double>): DoubleArray = doubleArrayOf(
    (p.second - origin.second) * 111_320.0 * cos(Math.toRadians(origin.first)),
    (p.first - origin.first) * 111_320.0,
)

/**
 * How far [point] lies from the ride's way [path] on the kerb side of its traffic ([side]) where
 * the ride is boarded ([boarding], the start of the way) or left (its end), in metres: positive
 * on the side the ride stops at, negative across the street. Measured from the stretch of the
 * last SIDE_WINDOW_METERS of the way up to the stop that lies nearest to [point], in that
 * stretch's own direction, so a corner, a roundabout or a turning loop just before the stop
 * counts the side of the street the stop is on; a short hop out to the provider's point at the
 * end of the way is left out first. Null where the way is too short to give a direction or
 * [point] lies farther than [SIDE_NEAR_METERS] from it.
 */
fun kerbOffsetMeters(path: List<Pair<Double, Double>>, boarding: Boolean, point: Pair<Double, Double>, side: TrafficSide): Double? {
    if (path.size < 2) return null
    // The way up to the stop, the stop at its end: for boarding, the way backwards.
    val way = if (boarding) path.asReversed() else path
    val travel = way.filterIndexed { index, p -> index == 0 || p != way[index - 1] }
    if (travel.size < 2) return null
    var end = travel.lastIndex
    while (end >= 2 && PathJoin.meters(travel[end - 1], travel[end]) <= HOP_METERS &&
        PathJoin.turnDegrees(travel[end - 2], travel[end - 1], travel[end]) >= HOP_TURN_DEGREES
    ) {
        end--
    }
    var length = 0.0
    for (index in 1..end) length += PathJoin.meters(travel[index - 1], travel[index])
    if (length < MIN_DIRECTION_METERS) return null
    // [travel] runs toward the stop; for boarding the ride runs the other way.
    val sign = if (boarding) -1.0 else 1.0
    var left: Double? = null
    var bestDistance = Double.MAX_VALUE
    var walked = 0.0
    for (index in end downTo 1) {
        val a = local(point, travel[index - 1])
        val b = local(point, travel[index])
        val sx = b[0] - a[0]
        val sy = b[1] - a[1]
        val sl = sqrt(sx * sx + sy * sy)
        if (sl > 0.0 && (sl >= MIN_STRETCH_METERS || end == 1)) {
            val share = (-(a[0] * sx + a[1] * sy) / (sl * sl)).coerceIn(0.0, 1.0)
            val cx = a[0] + sx * share
            val cy = a[1] + sy * share
            val distance = sqrt(cx * cx + cy * cy)
            if (distance < bestDistance) {
                bestDistance = distance
                // The point (the origin) relative to the stretch in the ride's direction: positive to its left.
                left = sign * (sx * (-a[1]) - sy * (-a[0])) / sl
            }
        }
        walked += sl
        if (walked >= SIDE_WINDOW_METERS) break
    }
    val toLeft = left?.takeIf { bestDistance <= SIDE_NEAR_METERS } ?: return null
    return if (side == TrafficSide.Right) -toLeft else toLeft
}

/**
 * True where the provider's stop [id] is a quay, not a whole stop place: a DHID with the parts of
 * its area and quay ("de:11000:900000000:1:50" in a Transitous id). The point of such a stop is
 * where the vehicle of that direction stops. VBB numbers (the HAFAS of the VBB) are stop places.
 */
fun isQuayId(id: String?): Boolean = id != null && QUAY_DHID.containsMatchIn(id)

private val QUAY_DHID = Regex("(?<![0-9A-Za-z])de:[0-9]{5}:[0-9A-Za-z_]+:[0-9A-Za-z_]+:[0-9A-Za-z_]+")

/**
 * The candidates for [pickRideSpot] of the stop positions [items] of a ride's stop: each with its
 * number, whether it lists the line, its distance from [anchor] (where the ride's way starts or
 * ends, else the stop), how far it lies on the kerb side of the way [path] (see
 * [kerbOffsetMeters]; null without a way), and whether it is the provider's own quay: [quay] (see
 * [isQuayId]) and the one position right at the provider's point [place].
 */
fun <T> rideSpotCandidates(
    items: List<T>,
    position: (T) -> Pair<Double, Double>,
    number: (T) -> String?,
    listsLine: (T) -> Boolean,
    anchor: Pair<Double, Double>,
    path: List<Pair<Double, Double>>,
    boarding: Boolean,
    side: TrafficSide,
    place: Pair<Double, Double>?,
    quay: Boolean,
): List<SpotCandidate<T>> {
    val quayItem = if (quay && place != null) {
        val byDistance = items.map { it to PathJoin.meters(place, position(it)) }.sortedBy { it.second }
        val first = byDistance.firstOrNull()
        val second = byDistance.getOrNull(1)
        first?.takeIf { it.second <= QUAY_METERS && (second == null || second.second - it.second >= QUAY_MARGIN_METERS) }?.first
    } else {
        null
    }
    return items.map { item ->
        SpotCandidate(
            item,
            number(item),
            listsLine(item),
            PathJoin.meters(anchor, position(item)),
            kerb = kerbOffsetMeters(path, boarding, position(item), side),
            quay = quayItem != null && item === quayItem,
        )
    }
}

/**
 * [candidates] without those across the street from the ride's direction (see [SpotCandidate.kerb])
 * where at least one lies on the kerb side; all of them where none or all lie on one side, or
 * the direction is not known.
 */
fun <T> onKerbSide(candidates: List<SpotCandidate<T>>): List<SpotCandidate<T>> {
    val kerb = candidates.any { (it.kerb ?: 0.0) >= SIDE_MIN_METERS }
    val across = candidates.any { (it.kerb ?: 0.0) <= -SIDE_MIN_METERS }
    if (!kerb || !across) return candidates
    return candidates.filter { (it.kerb ?: 0.0) > -SIDE_MIN_METERS }
}

/** A walk after a ride starts at its stop position only this far from where the provider starts it. */
const val WALK_FROM_SPOT_METERS = 150.0

/**
 * The way [path] of a walk after a bus or tram ride led from the stop position [spot] where the
 * ride is left, instead of the provider's point of the stop (often across the street): a
 * straight walk starts at [spot], a way of its own is cut where [spot] lies beside it. Null
 * where it already starts there, has no way, or starts farther than [WALK_FROM_SPOT_METERS] away.
 */
fun walkFromSpot(path: List<Pair<Double, Double>>, spot: Pair<Double, Double>): List<Pair<Double, Double>>? {
    val first = path.firstOrNull() ?: return null
    if (abs(first.first - spot.first) < 1e-9 && abs(first.second - spot.second) < 1e-9) return null
    if (PathJoin.meters(first, spot) > WALK_FROM_SPOT_METERS) return null
    return when (path.size) {
        1 -> listOf(spot, first)
        2 -> listOf(spot, path[1])
        else -> PathJoin.attachStart(path.drop(1), spot, always = true)
    }
}
