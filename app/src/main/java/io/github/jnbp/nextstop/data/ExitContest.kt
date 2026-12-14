package io.github.jnbp.nextstop.data

/*
 * The door of a station by the way really walked. Pure logic, no Android.
 *
 * The exit of a walk from a station (and the entrance of a walk to one) is chosen by straight
 * lines where the provider gives the walk as a straight line only: platform - door - place. At
 * U Walther-Schreiber-Platz the platform lies under one street and another leaves the square
 * at its south end at a narrow angle: for a place in that street the north exit B is the nearest
 * door by air, but the way from it runs back south to the square and only then up the other
 * street; the south exit C is some 150 m shorter. Straight lines cannot know the
 * block between the two streets; the foot router can. Its way from the chosen door is asked
 * for anyway (it is the line drawn on the map); where that way is so long that another door
 * could be shorter, the ways from those doors are asked too, and the shortest in all (inside
 * and outside) is remembered for that station and place: the next time the walk is led (a
 * refresh of the journey, another search), it takes that door.
 */

/**
 * One door of a station for a walk: [insideMeters] between the platform and the door (straight),
 * [straightMeters] between the door and the place outside (straight), and [wayMeters] of the
 * real way outside where the router gave one (null: not known).
 */
class DoorWay<T>(val door: T, val insideMeters: Double, val straightMeters: Double, val wayMeters: Double? = null) {
    /** The shortest the whole walk through this door can be. */
    val leastMeters: Double get() = insideMeters + straightMeters

    /** The whole walk through this door by the real way; null where that is not known. */
    val realMeters: Double? get() = wayMeters?.let { insideMeters + it }

    /** This door with the real way outside of [meters] (null: the router had none). */
    fun withWay(meters: Double?): DoorWay<T> = DoorWay(door, insideMeters, straightMeters, meters)
}

/** Another door is taken only where the walk through it is at least this much shorter. */
const val DOOR_MARGIN_METERS = 40.0

/** At most this many other doors are asked for per walk (the foot router is a shared public server). */
const val DOOR_RIVALS = 2

/**
 * Other doors are asked for only where the real way from the chosen door is a detour: at least
 * this many times its straight line and this many metres longer. A way in the streets is
 * usually 1.2 to 1.4 times its line; then no request is spent.
 */
const val DOOR_DETOUR_FACTOR = 1.5
const val DOOR_DETOUR_EXTRA_METERS = 100.0

/**
 * The doors of [others] worth asking the router for, given the real way from the [chosen] door:
 * none unless that way is a detour (see [DOOR_DETOUR_FACTOR]); then those through which the
 * walk could be shorter than the chosen one's by [DOOR_MARGIN_METERS] even along a straight
 * line, the most promising first, at most [DOOR_RIVALS]. None while the way from the chosen
 * door is not known.
 */
fun <T> doorRivals(chosen: DoorWay<T>, others: List<DoorWay<T>>): List<DoorWay<T>> {
    val way = chosen.wayMeters ?: return emptyList()
    if (way < DOOR_DETOUR_FACTOR * chosen.straightMeters || way - chosen.straightMeters < DOOR_DETOUR_EXTRA_METERS) return emptyList()
    val real = chosen.insideMeters + way
    return others.filter { it.leastMeters + DOOR_MARGIN_METERS <= real }.sortedBy { it.leastMeters }.take(DOOR_RIVALS)
}

/**
 * The door to take once the ways are known: of the [chosen] door and its [rivals] (see
 * [doorRivals]; one without a way is left out, the router had none), the one with the
 * shortest walk in all, but the chosen one unless another is shorter by [DOOR_MARGIN_METERS].
 */
fun <T> shortestDoor(chosen: DoorWay<T>, rivals: List<DoorWay<T>>): T {
    val real = chosen.realMeters ?: return chosen.door
    val best = rivals.filter { it.realMeters != null }.minByOrNull { it.realMeters!! } ?: return chosen.door
    return if (best.realMeters!! + DOOR_MARGIN_METERS <= real) best.door else chosen.door
}

/**
 * The doors learned (see above), by station and place: kept while the app runs, the last
 * [MAX_KEPT]. A door is a position (latitude, longitude) of an entrance of the station.
 */
object ExitMemory {
    private const val MAX_KEPT = 64
    private val learned = object : LinkedHashMap<String, Pair<Double, Double>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Double, Double>>?): Boolean = size > MAX_KEPT
    }

    /**
     * The key of a walk between the station at [station] and the place at [place]: [leaving] for
     * the way out (its exit), else the way in (its entrance). Places within some 10 m share one.
     */
    fun key(station: Pair<Double, Double>, place: Pair<Double, Double>, leaving: Boolean): String =
        String.format(
            java.util.Locale.ROOT, "%s|%.4f,%.4f|%.4f,%.4f",
            if (leaving) "out" else "in", station.first, station.second, place.first, place.second,
        )

    /** Remembers [door] as the one to take for [key]. */
    fun learn(key: String, door: Pair<Double, Double>) = synchronized(learned) { learned[key] = door }

    /** The door learned for [key]; null where none was. */
    fun doorFor(key: String): Pair<Double, Double>? = synchronized(learned) { learned[key] }

    /** True where [door] was learned for some walk: a fresh walk led through it wins over a kept one (see WalkAccess.keptWay). */
    fun isLearned(door: Pair<Double, Double>?): Boolean = door != null && synchronized(learned) { learned.containsValue(door) }

    /** Forgets everything (for tests). */
    fun clear() = synchronized(learned) { learned.clear() }
}

/**
 * A walk whose door the router is asked about: its [key] in [ExitMemory], the [place] outside
 * it leads to ([leaving]) or comes from, the door [chosen] by straight lines and the [others]
 * of the station that lead to the same platform.
 */
class DoorContest(
    val key: String,
    val place: Pair<Double, Double>,
    val leaving: Boolean,
    val chosen: DoorWay<Pair<Double, Double>>,
    val others: List<DoorWay<Pair<Double, Double>>>,
)
