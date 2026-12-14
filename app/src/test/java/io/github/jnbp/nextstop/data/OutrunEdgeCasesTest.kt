package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r43 review: edge cases of withoutOutrunTighter that the rule must survive (near twins seconds
 * apart, the order of the list, the memory of the hysteresis, day changes, many journeys).
 * Made-up stops only.
 */
class OutrunEdgeCasesTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T14:00:00+01:00")
    private fun at(minutes: Long, seconds: Long = 0, base: OffsetDateTime = start) = base.plusMinutes(minutes).plusSeconds(seconds)
    private val home = Stop("900000000", "Stop 0", 51.99, 13.0, null)
    private val a = Stop("900000001", "Stop 1", 52.0, 13.0, null)
    private val b = Stop("900000002", "Stop 2", 52.01, 13.0, null)
    private val end = Stop("900000009", "Stop 9", 52.05, 13.0, null)

    private fun ride(line: String, from: Stop, to: Stop, leaves: OffsetDateTime, arrives: OffsetDateTime, live: Boolean = false) = Leg(
        line, "subway", false, from.name, to.name, leaves, leaves, arrives, arrives,
        null, null, null, false, realtime = live, fromPlace = from, toPlace = to, tripId = "$line-$leaves",
    )
    private fun walk(from: Stop, to: Stop, leaves: OffsetDateTime, arrives: OffsetDateTime) = Leg(
        null, "walk", true, from.name, to.name, leaves, leaves, arrives, arrives, null, null, null, false, fromPlace = from, toPlace = to,
    )

    /** One change; the walk to the first ride starts [walkSeconds] after 14:00, the last walk ends [endSeconds] after 14:40. */
    private fun bus(walkSeconds: Long, endSeconds: Long = 0, lines: String = "", base: OffsetDateTime = start) = Journey(listOf(
        walk(home, a, at(0, walkSeconds, base), at(5, 0, base)),
        ride("A$lines", a, b, at(5, 0, base), at(15, 0, base)),
        ride("B$lines", b, end, at(20, 0, base), at(38, 0, base)),
        walk(end, home, at(38, 0, base), at(40, endSeconds, base)),
    ))

    private val levels = HashMap<String, TransferComfort>()
    private fun level(journey: Journey, level: TransferComfort = TransferComfort.Normal) = journey.also { levels[it.id] = level }
    private fun run(list: List<Journey>, now: OffsetDateTime? = null, hiddenBefore: Set<String> = emptySet()) =
        withoutOutrunTighter(list, levelOf = { levels.getValue(it.id) }, now = now, hiddenBefore = hiddenBefore)

    private fun <T> permutations(list: List<T>): List<List<T>> =
        if (list.size <= 1) listOf(list) else list.indices.flatMap { i -> permutations(list - list[i]).map { listOf(list[i]) + it } }

    @Test
    fun nearTwinsOfOneBusSecondsApartNeverAllGo() {
        // The same bus, the walks timed from where the phone was: 14:00:00, 14:00:50, 14:01:40,
        // all there at 14:40. Each two of them within 59 seconds count as leaving together, the
        // first and the last do not: the one of 14:01:40 is the best (latest to leave).
        val y = level(bus(0))
        val z = level(bus(50))
        val x = level(bus(100))
        for (list in permutations(listOf(y, z, x))) {
            assertEquals(listOf(x), run(list))
        }
    }

    @Test
    fun nearTwinsWithArrivalsSecondsApartNeverAllGo() {
        // Leaving 14:00:01 / 14:00:30 / 14:01:00, there 14:39:00 / 14:39:30 / 14:40:00 (last walks
        // timed live): the first is a minute earlier than the last.
        val first = level(bus(1, -60))
        val second = level(bus(30, -30))
        val third = level(bus(60, 0))
        for (list in permutations(listOf(first, second, third))) {
            val shown = run(list)
            assertTrue("nothing left of $list", shown.isNotEmpty())
            assertEquals(shown.toSet(), run(listOf(first, second, third)).toSet())
        }
    }

    @Test
    fun theOrderOfTheListDoesNotMatterAndOneAlwaysStays() {
        val random = Random(43)
        repeat(300) {
            levels.clear()
            val list = (0 until 6).map {
                val lines = if (random.nextBoolean()) "" else "x"
                val journey = bus(random.nextInt(130).toLong(), random.nextInt(130).toLong() - 65, lines)
                level(journey, TransferComfort.values()[random.nextInt(3)])
            }.distinctBy { it.id }
            val shown = run(list)
            assertTrue(shown.isNotEmpty())
            for (n in 0 until 4) {
                val shuffled = list.shuffled(random)
                assertEquals(shown.map { it.id }.toSet(), run(shuffled).map { it.id }.toSet())
            }
        }
    }

    @Test
    fun onlyAJourneyThatStaysHidesAnother() {
        // C leaves 14:00:20 (there 14:36), B 14:01:10 (14:38), A 14:02:00 (14:40), on other lines:
        // C hides B, B would hide A, C leaves too early to hide A. B is not shown, so A stays.
        val a = level(bus(120, 0, "a"))
        val b = level(bus(70, -120, "b"))
        val c = level(bus(20, -240, "c"))
        for (list in permutations(listOf(a, b, c))) {
            assertEquals(setOf(c, a), run(list).toSet())
        }
        // One that leaves late enough to hide A itself: only it is left.
        val late = level(bus(65, -240, "l"))
        for (list in permutations(listOf(a, b, late))) {
            assertEquals(listOf(late), run(list))
        }
    }

    @Test
    fun whatIsShownHidesNothingOfItselfAndEveryHiddenOneByAShownOne() {
        val random = Random(17)
        repeat(200) {
            levels.clear()
            val list = (0 until 7).map {
                val journey = bus(random.nextInt(240).toLong(), random.nextInt(300).toLong() - 150, "${random.nextInt(3)}")
                level(journey, TransferComfort.values()[random.nextInt(3)])
            }.distinctBy { it.id }
            val shown = run(list)
            assertEquals(shown, run(shown))
            for (hidden in list - shown.toSet()) assertEquals(shown.toSet(), run(shown + hidden).toSet())
        }
    }

    @Test
    fun theMemoryOfTheHysteresisHoldsOnlyForTheJourneyThatHid() {
        // Ours leaves 14:00, there 14:40; the other one leaves 14:02, there 14:40:30. A faster one
        // hid ours (there 14:35): once it is gone (cancelled, a change missed), ours shows again,
        // even remembered as hidden: the other one gets there later.
        val ours = level(bus(0))
        val other = level(Journey(listOf(
            walk(home, a, at(2), at(5)), ride("C", a, b, at(5), at(15)), ride("D", b, end, at(20), at(38)), walk(end, home, at(38), at(40, 30)),
        )))
        val faster = level(Journey(listOf(
            walk(home, a, at(0), at(5)), ride("E", a, b, at(5), at(15)), ride("F", b, end, at(18), at(33)), walk(end, home, at(33), at(35)),
        )), TransferComfort.Relaxed)
        val before = outrunMemory(listOf(ours, other, faster), levelOf = { levels.getValue(it.id) })
        assertFalse(ours in before.shown)
        val after = withoutOutrunTighter(listOf(ours, other), levelOf = { levels.getValue(it.id) }, hiddenBefore = before.hidden)
        assertEquals(listOf(ours, other), after)
        // A plain id (the memory before the review) gave the band against any one: ours stayed hidden.
        val plain = withoutOutrunTighter(listOf(ours, other), levelOf = { levels.getValue(it.id) }, hiddenBefore = setOf(ours.id))
        assertEquals(listOf(other), plain)
        // Against the one that hid it the band still holds: 14:39:30 against 14:39:10 stays hidden.
        val jitter = level(Journey(faster.legs.dropLast(1) + walk(end, home, at(33), at(39, 30))), TransferComfort.Relaxed)
        val stillHidden = withoutOutrunTighter(listOf(ours, other, jitter), levelOf = { levels.getValue(it.id) }, hiddenBefore = setOf(outrunMemoryKey(ours.id, jitter.id)))
        assertFalse(ours in stillHidden)
    }

    @Test
    fun overMidnightAndTheChangeOfTime() {
        // Over midnight and over the night the clocks go back: epoch seconds, not the clock.
        val night = OffsetDateTime.parse("2026-10-24T23:50:00+02:00")
        val fast = level(bus(0, -300, base = night))
        val slow = level(bus(0, 0, lines = "s", base = night))
        assertEquals(listOf(fast), run(listOf(slow, fast)))
        // The same instant written in winter time is the same time.
        val winter = level(Journey(slow.legs.map { leg ->
            leg.copy(departure = leg.departure.withOffsetSameInstant(java.time.ZoneOffset.ofHours(1)), arrival = leg.arrival.withOffsetSameInstant(java.time.ZoneOffset.ofHours(1)))
        }))
        assertEquals(listOf(fast), run(listOf(winter, fast)))
    }

    @Test
    fun aWalkOnlyJourneyIsKeptAndHidesOnlyWhatItBeats() {
        val onFoot = level(Journey(listOf(walk(home, end, at(0), at(30)))), TransferComfort.Relaxed)
        val longWalk = level(Journey(listOf(walk(home, end, at(0), at(90)))), TransferComfort.Relaxed)
        val ride = level(bus(0))
        // It gets there ten minutes earlier: the ride goes; a walk of 90 minutes stays and hides nothing.
        assertEquals(listOf(onFoot), run(listOf(ride, onFoot)))
        assertEquals(listOf(ride, longWalk), run(listOf(ride, longWalk)))
    }

    @Test
    fun manyJourneysAreQuick() {
        val random = Random(7)
        for (count in listOf(600, 1500)) {
            levels.clear()
            val list = (0 until count).map { index ->
                val base = start.plusMinutes((index / 3).toLong())
                level(bus(random.nextInt(120).toLong(), random.nextInt(600).toLong() - 300, lines = "${index % 7}", base = base), TransferComfort.values()[random.nextInt(4)])
            }.distinctBy { it.id }
            // As the app runs it: with the memory of the time before.
            var memory = outrunMemory(list, levelOf = { levels.getValue(it.id) }).hidden
            val began = System.nanoTime()
            repeat(3) { memory = outrunMemory(list, levelOf = { levels.getValue(it.id) }, hiddenBefore = memory).hidden }
            val millis = (System.nanoTime() - began) / 3_000_000
            assertTrue("$count journeys took $millis ms", millis < 150)
        }
    }
}
