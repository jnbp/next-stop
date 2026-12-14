package io.github.jnbp.nextstop.data

/*
 * rv106: where Transitous, the wide provider, has timetable data: the countries of the asset
 * region-coverage.json (Transitous's feed list, about a hundred countries on every continent),
 * each as one or a few rough boxes. Before, the app took Transitous for Europe only (a box from
 * Iceland to the Urals); a phone in New York or Tokyo was "outside" and the app showed
 * Alexanderplatz. The boxes are generous (a country's box also takes in some of its
 * neighbours' land and its coasts): a place in one of them is asked about, and where Transitous
 * has nothing there it answers with nothing, as for a village without a stop. Only where no box
 * lies does the app say honestly that it has no data (rv89_outside_area).
 *
 * The countries must stay those of region-coverage.json (WorldReachTest compares them), so the
 * app never claims a country Transitous has no feed for, and a country added to the feed list
 * is noticed. No Android: tested on the JVM.
 */

/** A box in degrees: [south], [west], [north], [east]; never across the antimeridian. */
class ReachBox(val south: Double, val west: Double, val north: Double, val east: Double) {
    fun holds(latitude: Double, longitude: Double, margin: Double = REACH_MARGIN_DEGREES): Boolean =
        latitude >= south - margin && latitude <= north + margin && longitude >= west - margin && longitude <= east + margin
}

/** How far beyond its box (degrees, about 30 km) a place still counts: borders, coasts, ferries. */
const val REACH_MARGIN_DEGREES = 0.3

private fun box(south: Double, west: Double, north: Double, east: Double) = ReachBox(south, west, north, east)

/** The rough boxes of the countries Transitous has feeds for, by ISO 3166-1 alpha-2 code. */
val TRANSITOUS_REACH: Map<String, List<ReachBox>> = mapOf(
    "AD" to listOf(box(42.4, 1.4, 42.7, 1.8)),
    "AE" to listOf(box(22.6, 51.5, 26.1, 56.4)),
    "AL" to listOf(box(39.6, 19.2, 42.7, 21.1)),
    "AM" to listOf(box(38.8, 43.4, 41.3, 46.7)),
    "AR" to listOf(box(-55.1, -73.6, -21.7, -53.6)),
    "AT" to listOf(box(46.3, 9.5, 49.1, 17.2)),
    "AU" to listOf(box(-43.7, 112.9, -10.6, 153.7)),
    "AZ" to listOf(box(38.3, 44.7, 41.95, 50.6)),
    "BA" to listOf(box(42.5, 15.7, 45.3, 19.7)),
    "BE" to listOf(box(49.4, 2.5, 51.6, 6.5)),
    "BG" to listOf(box(41.2, 22.3, 44.3, 28.7)),
    "BM" to listOf(box(32.2, -65.0, 32.5, -64.6)),
    "BO" to listOf(box(-22.95, -69.7, -9.6, -57.4)),
    "BR" to listOf(box(-33.8, -74.0, 5.3, -34.7)),
    "CA" to listOf(box(41.6, -141.1, 83.2, -52.5)),
    "CD" to listOf(box(-13.5, 12.2, 5.4, 31.4)),
    "CH" to listOf(box(45.8, 5.9, 47.9, 10.5)),
    "CI" to listOf(box(4.3, -8.7, 10.8, -2.4)),
    "CL" to listOf(box(-56.0, -75.8, -17.4, -66.9)),
    "CM" to listOf(box(1.6, 8.4, 13.1, 16.2)),
    // China in three parts, so Mongolia between them stays out.
    "CN" to listOf(box(18.1, 97.3, 41.0, 124.0), box(38.5, 115.0, 53.6, 134.8), box(26.8, 73.5, 49.2, 97.3)),
    "CO" to listOf(box(-4.3, -79.1, 12.5, -66.8)),
    "CR" to listOf(box(8.0, -86.0, 11.3, -82.5)),
    "CY" to listOf(box(34.5, 32.2, 35.75, 34.65)),
    "CZ" to listOf(box(48.5, 12.0, 51.1, 18.9)),
    "DE" to listOf(box(47.2, 5.8, 55.1, 15.1)),
    "DK" to listOf(box(54.5, 8.0, 57.8, 15.2)),
    "DO" to listOf(box(17.5, -72.1, 20.0, -68.3)),
    "DZ" to listOf(box(18.9, -8.7, 37.1, 12.0)),
    "EE" to listOf(box(57.5, 21.7, 59.7, 28.3)),
    "EG" to listOf(box(22.0, 24.6, 31.7, 36.9)),
    // Spain with the Canary Islands.
    "ES" to listOf(box(35.9, -9.4, 43.8, 4.4), box(27.6, -18.2, 29.5, -13.4)),
    "ET" to listOf(box(3.4, 32.9, 14.9, 48.0)),
    "FI" to listOf(box(59.7, 20.5, 70.1, 31.6)),
    // France with Corsica and the overseas departments (Guadeloupe, Martinique, Guyane, Réunion,
    // Mayotte), whose networks are in the French national feed list Transitous reads.
    "FR" to listOf(
        box(41.3, -5.2, 51.1, 9.6), box(15.8, -61.85, 16.55, -61.0), box(14.35, -61.25, 14.9, -60.8),
        box(2.1, -54.6, 5.8, -51.6), box(-21.4, 55.2, -20.85, 55.85), box(-13.05, 45.0, -12.6, 45.3),
    ),
    "GB" to listOf(box(49.9, -8.7, 60.9, 1.8)),
    "GE" to listOf(box(41.0, 40.0, 43.6, 46.8)),
    "GG" to listOf(box(49.4, -2.7, 49.5, -2.5)),
    "GH" to listOf(box(4.7, -3.3, 11.2, 1.2)),
    "GL" to listOf(box(59.7, -73.3, 83.7, -11.3)),
    "GR" to listOf(box(34.8, 19.3, 41.8, 29.7)),
    "HK" to listOf(box(22.1, 113.8, 22.6, 114.45)),
    "HN" to listOf(box(12.9, -89.4, 16.5, -83.1)),
    "HR" to listOf(box(42.4, 13.4, 46.6, 19.5)),
    "HU" to listOf(box(45.7, 16.1, 48.6, 22.9)),
    "ID" to listOf(box(-11.0, 95.0, 6.1, 141.1)),
    "IE" to listOf(box(51.4, -10.7, 55.4, -5.9)),
    "IL" to listOf(box(29.4, 34.2, 33.4, 35.95)),
    "IN" to listOf(box(6.7, 68.1, 35.7, 97.4)),
    "IS" to listOf(box(63.3, -24.6, 66.6, -13.4)),
    "IT" to listOf(box(35.5, 6.6, 47.1, 18.6)),
    "JP" to listOf(box(24.0, 122.9, 45.6, 146.0)),
    "KE" to listOf(box(-4.7, 33.9, 5.0, 41.9)),
    "KH" to listOf(box(10.4, 102.3, 14.7, 107.7)),
    "KR" to listOf(box(33.1, 124.6, 38.7, 131.9)),
    "LK" to listOf(box(5.9, 79.6, 9.9, 81.9)),
    "LT" to listOf(box(53.9, 20.9, 56.5, 26.9)),
    "LU" to listOf(box(49.4, 5.7, 50.2, 6.6)),
    "LV" to listOf(box(55.7, 20.9, 58.1, 28.3)),
    "MA" to listOf(box(27.6, -13.2, 35.95, -1.0)),
    "MC" to listOf(box(43.72, 7.4, 43.76, 7.45)),
    "MD" to listOf(box(45.4, 26.6, 48.5, 30.2)),
    "ME" to listOf(box(41.8, 18.4, 43.6, 20.4)),
    "MK" to listOf(box(40.8, 20.4, 42.4, 23.1)),
    "ML" to listOf(box(10.1, -12.3, 25.0, 4.3)),
    "MX" to listOf(box(14.5, -118.4, 32.8, -86.7)),
    "MY" to listOf(box(0.8, 99.6, 7.4, 119.3)),
    "NG" to listOf(box(4.2, 2.6, 13.9, 14.7)),
    "NI" to listOf(box(10.7, -87.7, 15.1, -82.6)),
    "NL" to listOf(box(50.7, 3.3, 53.6, 7.3)),
    "NO" to listOf(box(57.9, 4.4, 71.2, 31.2)),
    "NZ" to listOf(box(-47.4, 166.3, -34.3, 178.6)),
    "OM" to listOf(box(16.6, 52.0, 26.4, 59.9)),
    "PE" to listOf(box(-18.4, -81.4, 0.0, -68.6)),
    "PH" to listOf(box(4.6, 116.9, 21.2, 126.7)),
    "PK" to listOf(box(23.6, 60.8, 37.1, 77.9)),
    "PL" to listOf(box(49.0, 14.1, 54.9, 24.2)),
    "PR" to listOf(box(17.9, -67.3, 18.6, -65.2)),
    // Portugal with the Azores and Madeira.
    "PT" to listOf(box(36.9, -9.6, 42.2, -6.1), box(36.9, -31.3, 39.8, -25.0), box(32.4, -17.3, 33.2, -16.2)),
    "RO" to listOf(box(43.6, 20.2, 48.3, 29.8)),
    "RS" to listOf(box(42.2, 18.8, 46.2, 23.1)),
    // Russia west and east of the Urals.
    "RU" to listOf(box(41.1, 19.6, 70.0, 60.0), box(50.0, 60.0, 78.0, 180.0)),
    "RW" to listOf(box(-2.85, 28.8, -1.05, 30.9)),
    "SE" to listOf(box(55.3, 10.9, 69.1, 24.2)),
    "SG" to listOf(box(1.15, 103.6, 1.48, 104.1)),
    "SI" to listOf(box(45.4, 13.3, 46.9, 16.6)),
    "SK" to listOf(box(47.7, 16.8, 49.6, 22.6)),
    "SL" to listOf(box(6.9, -13.3, 10.0, -10.3)),
    "TH" to listOf(box(5.6, 97.3, 20.5, 105.7)),
    "TN" to listOf(box(30.2, 7.5, 37.6, 11.6)),
    "TR" to listOf(box(35.8, 25.6, 42.1, 44.8)),
    "TW" to listOf(box(21.9, 119.3, 25.3, 122.1)),
    "UA" to listOf(box(44.4, 22.1, 52.4, 40.3)),
    "UG" to listOf(box(-1.5, 29.5, 4.3, 35.1)),
    // The United States: the 48 states, Alaska and Hawaii.
    "US" to listOf(box(24.4, -124.9, 49.4, -66.9), box(51.2, -179.2, 71.4, -129.9), box(18.9, -160.3, 22.3, -154.8)),
    "UY" to listOf(box(-35.0, -58.5, -30.1, -53.1)),
    "VE" to listOf(box(0.6, -73.4, 12.2, -59.8)),
    "XK" to listOf(box(41.85, 20.0, 43.3, 21.8)),
    "ZA" to listOf(box(-34.9, 16.4, -22.1, 32.9)),
    "ZW" to listOf(box(-22.5, 25.2, -15.6, 33.1)),
)

// Every box once, for the check of a position.
private val REACH_BOXES: List<ReachBox> = TRANSITOUS_REACH.values.flatten()

/** True where Transitous has feeds for the country around the position (see [TRANSITOUS_REACH]). */
fun inTransitousReach(latitude: Double, longitude: Double): Boolean =
    REACH_BOXES.any { it.holds(latitude, longitude) }

/** The countries whose box holds the position (several near a border); for tests and the report. */
fun reachCountriesAt(latitude: Double, longitude: Double): List<String> =
    TRANSITOUS_REACH.filterValues { boxes -> boxes.any { it.holds(latitude, longitude) } }.keys.sorted()

/**
 * True inside the rough box around Europe that was the whole area of the wide providers before
 * rv106 (Iceland and Portugal to the Urals' foot, Crete to the North Cape). It still counts as
 * covered as it did, so nothing changes there; and search keeps its European habits inside it
 * (a far namesake is dropped only between continents, see [farAbroad]).
 */
fun inEurope(latitude: Double, longitude: Double): Boolean =
    latitude in 34.0..71.5 && longitude in -25.0..45.0

/** Between two points farther apart than this, search treats them as far abroad of each other (rv106). */
const val FAR_AWAY_METERS = 1_500_000.0

/**
 * True when [b] lies far abroad of [a]: more than [FAR_AWAY_METERS] apart and not both in
 * Europe (inside Europe the search keeps every far place as before rv106).
 */
fun farAbroad(a: Pair<Double, Double>, b: Pair<Double, Double>): Boolean =
    groundDistance(a, b) > FAR_AWAY_METERS && !(inEurope(a.first, a.second) && inEurope(b.first, b.second))
