package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * withoutClearlyWorse and withoutDominated compare each journey only with those that can beat it
 * (leaving within its time; on the same lines): they keep exactly what comparing every pair kept.
 * Made-up stops only.
 */
class PairFiltersWindowTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T06:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String) = Stop("90000000$id", "Stop $id", 52.0 + id.length * 0.001, 13.0, null)
    private fun ride(line: String, from: String, to: String, leaves: Long, arrives: Long, features: Set<RideFeature>, cancelled: Boolean = false) = Leg(
        line, "subway", false, "Stop $from", "Stop $to", at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, cancelled, fromPlace = stop(from), toPlace = stop(to), tripId = "$line-$from-$leaves", features = features,
    )
    private fun walk(from: String, to: String, leaves: Long, arrives: Long) = Leg(
        null, "walking", true, "Stop $from", "Stop $to", at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = stop(from), toPlace = stop(to),
    )

    private fun randomJourneys(random: Random, count: Int): List<Journey> = (0 until count).map {
        val leaves = random.nextLong(0, 600)
        val lines = listOf("U1", "U2", "U3", "S5")
        val features = if (random.nextBoolean()) setOf(RideFeature.values().first()) else emptySet()
        val walkFirst = random.nextInt(4) == 0
        val t0 = if (walkFirst) leaves + random.nextLong(1, 6) else leaves
        val firstEnd = t0 + random.nextLong(3, 30)
        val legs = ArrayList<Leg>()
        if (walkFirst) legs += walk("A", "B", leaves, t0)
        legs += ride(lines[random.nextInt(lines.size)], "B", "C", t0, firstEnd, features, cancelled = random.nextInt(25) == 0)
        if (random.nextInt(3) != 0) {
            val next = firstEnd + random.nextLong(0, 12)
            legs += ride(lines[random.nextInt(lines.size)], "C", "Z", next, next + random.nextLong(3, 40), features)
        }
        Journey(legs)
    }

    // Every pair, as the filters did before.
    private fun allPairsClearlyWorse(journeys: List<Journey>, keep: Set<String>): List<Journey> {
        fun kept(journey: Journey) = journey.split != null || journey.keptId != null || journey.id in keep
        val beaten = BooleanArray(journeys.size) { i -> journeys.indices.any { j -> j != i && clearlyBetter(journeys[j], journeys[i]) } }
        return journeys.filterIndexed { i, journey ->
            kept(journey) || !beaten[i] ||
                journeys.indices.none { j -> j != i && (!beaten[j] || kept(journeys[j])) && clearlyBetter(journeys[j], journeys[i]) }
        }
    }

    private fun allPairsDominated(journeys: List<Journey>): List<Journey> = journeys.filterIndexed { i, journey ->
        journey.split != null || journeys.indices.none { j ->
            j != i && dominates(journeys[j], journeys[i]) && (j < i || !dominates(journeys[i], journeys[j]))
        }
    }

    @Test
    fun clearlyWorseKeepsWhatEveryPairKept() {
        val random = Random(40)
        repeat(60) { round ->
            val journeys = randomJourneys(random, 5 + round * 3)
            val keep = journeys.filterIndexed { i, _ -> i % 7 == 3 }.map { it.id }.toSet()
            assertEquals(allPairsClearlyWorse(journeys, keep).map { it.id }, withoutClearlyWorse(journeys, keep).map { it.id })
            assertEquals(allPairsClearlyWorse(journeys, emptySet()).map { it.id }, withoutClearlyWorse(journeys).map { it.id })
        }
    }

    @Test
    fun dominatedKeepsWhatEveryPairKept() {
        val random = Random(41)
        repeat(60) { round ->
            val journeys = randomJourneys(random, 5 + round * 3)
            assertEquals(allPairsDominated(journeys).map { it.id }, withoutDominated(journeys).map { it.id })
        }
    }
}
