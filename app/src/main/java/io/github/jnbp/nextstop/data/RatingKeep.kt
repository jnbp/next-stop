package io.github.jnbp.nextstop.data

import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference
import java.time.OffsetDateTime

/*
 * r47 review: where the rated changes of a journey are kept beyond the journey object itself
 * (see ChangeRatings). A journey was rated once per object, and every copy lost it: the grouped
 * copies of every selection pass (groupFeederAlternatives), the copy with the level of the search
 * that found it, every journey of a refresh and every journey rule 3 puts together. Two tables,
 * both bounded and under the lock of ChangeRatings:
 * - by the very list of legs (a copy of a journey has the same list): the answer as it is;
 * - by what the rating reads of the legs (RatingKey: everything of a leg but its notices,
 *   colours, occupancy and hints): the ratings without the legs, bound to the legs of the journey that
 *   asks (a refresh that changed nothing the rating reads).
 */

/** The most answers each table keeps (the least recently used go first). */
internal const val RATINGS_KEPT_MOST = 4096

/**
 * What the rating reads of the legs of a journey, as two hashes of 64 bits and the number of legs.
 * r49 (review): the hashes are made from the values themselves where that is cheap (every
 * character of a string, the bits of a number, the fields of stops, stopovers and lists), not
 * from their hashCode of 32 bits: two trips or stations whose names happen to share a hashCode
 * ("Aa" and "BB" do) gave two journeys one key, and one the ratings of the other.
 */
internal class RatingKey(private val a: Long, private val b: Long, private val legs: Int) {
    override fun equals(other: Any?): Boolean = other is RatingKey && other.a == a && other.b == b && other.legs == legs
    override fun hashCode(): Int = (a xor (a ushr 32)).toInt() * 31 + legs
}

private class KeyMix {
    var a = -0x61c8864680b583ebL
    var b = 0x27d4eb2f165667c5L

    fun add(value: Long) {
        a = (a xor value) * -0x00ae502812aa7333L
        a = a xor (a ushr 32)
        b = (b + value) * -0x3b314601e57a13adL
        b = b xor (b ushr 29)
    }

    // Every character, four to a step, and the length (so "ab" + "c" is not "a" + "bc").
    fun add(text: String) {
        add(text.length.toLong() xor 0x53747231L)
        var at = 0
        while (at < text.length) {
            var packed = 0L
            var n = 0
            while (n < 4 && at < text.length) {
                packed = (packed shl 16) or text[at].code.toLong()
                at++
                n++
            }
            add(packed)
        }
    }

    fun add(stop: Stop) {
        add(0x53746f70L)
        add(stop.id); add(stop.name); add(stop.latitude); add(stop.longitude); add(stop.distanceMeters)
        add(stop.products); add(stop.kind); add(stop.postcode); add(stop.areas)
        // What else a stop holds (its detail): by its hashCode.
        add(stop.hashCode().toLong())
    }

    fun add(stop: Stopover) {
        add(0x4f766572L)
        add(stop.name); add(stop.arrival); add(stop.departure); add(stop.place); add(stop.delaySeconds)
        add(stop.plannedArrival); add(stop.plannedDeparture)
        add(stop.hashCode().toLong())
    }

    fun add(value: Any?) {
        when (value) {
            null -> add(0x5bd1e995L)
            is String -> add(value)
            is Boolean -> add(value)
            is Int -> add(value.toLong() xor 0x496e74L)
            is Long -> add(value)
            is Double -> add(value.toRawBits())
            is Float -> add(value.toRawBits().toLong())
            is OffsetDateTime -> add(value)
            is Stop -> add(value)
            is Stopover -> add(value)
            is Enum<*> -> add(value.name)
            is Collection<*> -> {
                add(value.size.toLong() xor 0x4c697374L)
                // A set has no order of its own: its strings sorted.
                if (value is Set<*> && value.all { it is String }) for (item in value.map { it as String }.sorted()) add(item) else for (item in value) add(item)
            }
            is Pair<*, *> -> {
                add(value.first)
                add(value.second)
            }
            // Anything else (a walk target, a seated part): its hashCode of 32 bits.
            else -> add(value.hashCode().toLong())
        }
    }

    fun add(value: Boolean) = add(if (value) 1L else 2L)
    fun add(time: OffsetDateTime?) = add(if (time == null) Long.MIN_VALUE else time.toEpochSecond() * 1_000_000_007L + time.nano)

    fun add(leg: Leg) {
        add(leg.line); add(leg.timetableLine); add(leg.product); add(leg.walking); add(leg.from); add(leg.to)
        add(leg.departure); add(leg.plannedDeparture); add(leg.arrival); add(leg.plannedArrival)
        add(leg.departurePlatform); add(leg.arrivalPlatform); add(leg.plannedDeparturePlatform); add(leg.plannedArrivalPlatform)
        add(leg.direction); add(leg.cancelled); add(leg.realtime); add(leg.fromPlace); add(leg.toPlace); add(leg.tripId)
        add(leg.walkTarget); add(leg.walkExit); add(leg.boardingSpot); add(leg.alightingSpot)
        add(leg.additional); add(leg.walkMeters); add(leg.arrivalEstimated); add(leg.stayOnBoard); add(leg.cycling)
        // Not its hints (bicycles, step-free): the rating never reads them, and a copy that only took
        // the hints of its twin from another source (rv123, withTwinDetails) keeps its ratings.
        add(leg.throughRuns)
        add(leg.stopovers.size.toLong())
        for (stop in leg.stopovers) add(stop)
        add(leg.path.size.toLong())
        for (point in leg.path) {
            add(point.first.toRawBits())
            add(point.second.toRawBits())
        }
        add(leg.seatedParts.size.toLong())
        for (part in leg.seatedParts) add(part)
    }
}

/** The key of [legs] (see RatingKey). */
internal fun ratingKeyOf(legs: List<Leg>): RatingKey {
    val mix = KeyMix()
    for (leg in legs) mix.add(leg)
    return RatingKey(mix.a, mix.b, legs.size)
}

/** The ratings of a journey without its legs: per change the leg it leads to, the walk, the rating and the spare. */
internal class DetachedRating(
    val version: Int,
    val epoch: Int,
    private val nextIndex: IntArray,
    private val walkMinutes: LongArray,
    private val spare: LongArray,
    private val ratings: List<Tightness>,
) {
    /** These ratings on the legs of [journey] (one with the same RatingKey); null where they do not fit after all. */
    fun on(journey: Journey): RatedChanges? {
        if (nextIndex.isEmpty()) return RatedChanges(emptyList(), ratings)
        val legs = journey.plausible().legs
        val changes = ArrayList<JourneyChange>(nextIndex.size)
        for (at in nextIndex.indices) {
            val to = nextIndex[at]
            var from = to - 1
            while (from >= 0 && legs[from].walking) from--
            if (from < 0 || to >= legs.size || legs[to].walking) return null
            changes += JourneyChange(legs[from], legs[to], walkMinutes[at], to, ratings[at]).also { it.knownSpare = spare[at] }
        }
        return RatedChanges(changes, ratings)
    }

    companion object {
        fun of(rated: RatedChanges, version: Int, epoch: Int) = DetachedRating(
            version, epoch,
            IntArray(rated.changes.size) { rated.changes[it].nextIndex },
            LongArray(rated.changes.size) { rated.changes[it].walkMinutes },
            LongArray(rated.changes.size) { rated.changes[it].knownSpare },
            rated.ratings,
        )
    }
}

/** A list of legs by identity, held weakly (the table must not keep a search alive). */
private class LegsRef(legs: List<Leg>, queue: ReferenceQueue<List<Leg>>?) : WeakReference<List<Leg>>(legs, queue) {
    private val hash = System.identityHashCode(legs)
    override fun hashCode(): Int = hash
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        val mine = get() ?: return false
        return other is LegsRef && other.get() === mine
    }
}

/** The two tables (see the comment above). Not thread-safe: used under the lock of ChangeRatings. */
internal class RatingTables(private val most: Int = RATINGS_KEPT_MOST) {
    private val queue = ReferenceQueue<List<Leg>>()
    private val byLegs = object : LinkedHashMap<LegsRef, KeptRating>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LegsRef, KeptRating>?): Boolean = size > most
    }
    private val byContent = object : LinkedHashMap<RatingKey, DetachedRating>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<RatingKey, DetachedRating>?): Boolean = size > most
    }

    val size: Int get() = maxOf(byLegs.size, byContent.size)

    private fun expunge() {
        while (true) {
            val gone = queue.poll() ?: return
            byLegs.remove(gone)
        }
    }

    fun ofLegs(legs: List<Leg>): KeptRating? {
        expunge()
        return byLegs[LegsRef(legs, null)]
    }

    fun ofContent(key: RatingKey): DetachedRating? = byContent[key]

    fun keep(legs: List<Leg>, kept: KeptRating, key: RatingKey?) {
        expunge()
        byLegs[LegsRef(legs, queue)] = kept
        if (key != null) byContent[key] = DetachedRating.of(kept.rated, kept.version, kept.epoch)
    }

    fun clear() {
        byLegs.clear()
        byContent.clear()
    }
}
