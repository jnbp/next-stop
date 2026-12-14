package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv81: every suggestion of a followed trip (the shortcut alert, Plan B, the repair of a broken
 * change) is meaningfully different and really better. The S 9 runs from Hafen over Am Markt
 * and Südpark to Birkenweg and on towards S Waldsee; some runs end halfway, at S Lindenhof.
 * A run of the S 9 behind another one never gets anywhere first. Made-up stops and times.
 */
class SuggestionScenarioTest {
    private val base: OffsetDateTime = OffsetDateTime.parse("2026-11-20T17:00:00+01:00")
    private fun at(minutes: Long) = base.plusMinutes(minutes)
    private fun stop(name: String) = Stop("id-$name", name, 51.3 + name.length * 0.01, 9.4, null)
    private fun call(name: String, live: Long, planned: Long = live) =
        Stopover(name, at(live), at(live), stop(name), ((live - planned) * 60).toInt(), at(planned), at(planned))

    private fun ride(
        line: String,
        from: String,
        to: String,
        leaves: Long,
        arrives: Long,
        trip: String,
        towards: String,
        late: Long = 0,
        live: Boolean = true,
        stops: List<Stopover> = emptyList(),
        product: String = "suburban",
    ) = Leg(
        line, product, false, from, to, at(leaves), at(leaves - late), at(arrives), at(arrives - late),
        null, null, towards, false, realtime = live, fromPlace = stop(from), toPlace = stop(to), tripId = trip, stopovers = stops,
    )

    private val nobodyKnown = KnownWays("none", at(-120), emptyMap())
    private val alertOnly = ShortcutRules(everyMinute = false, userLevel = TransferComfort.Normal)

    // The plan: the S 9 towards S Waldsee, 3 minutes late, from Hafen 17:20 to Birkenweg 17:40.
    private val planRide = ride(
        "S9", "Hafen", "Birkenweg", 20, 40, "w2", "S Waldsee", late = 3,
        stops = listOf(call("Hafen", 20, 17), call("Am Markt", 24, 21), call("Südpark", 30, 27), call("Birkenweg", 40, 37)),
    )
    private val plan = Journey(listOf(planRide))

    // The same S 9 to Südpark, then the short run towards S Lindenhof behind it, with timetable times only.
    private fun resplit(fromStop: String = "Hafen", leaves: Long = 20) = Journey(
        listOf(
            ride("S9", fromStop, "Südpark", leaves, 30, "w2", "S Waldsee", late = 3, stops = listOf(call(fromStop, leaves, leaves - 3), call("Südpark", 30, 27))),
            ride("S9", "Südpark", "Birkenweg", 34, 37, "l7", "S Lindenhof", live = false, stops = listOf(call("Südpark", 34), call("Birkenweg", 37))),
        ),
    )

    private fun pick(current: Journey, now: OffsetDateTime, options: List<Journey>) =
        shortcutPick(current, replanPoint(current, now)!!, options, emptyMap(), nobodyKnown, alertOnly, at(-120), now)

    @Test
    fun aChangeIntoAShortRunOfTheSameLineIsNoShortcut() {
        assertNull(pick(plan, at(10), listOf(resplit())))
    }

    @Test
    fun onBoardAChangeIntoTheRunBehindIsNoShortcutEither() {
        assertNull(pick(plan, at(22), listOf(resplit("Am Markt", 24))))
    }

    @Test
    fun anotherLineThatIsReallyFasterIsStillOffered() {
        val u4 = Journey(listOf(ride("U4", "Hafen", "Birkenweg", 22, 34, "u4", "Seeufer", product = "subway")))
        val found = pick(plan, at(10), listOf(resplit(), u4))
        assertNotNull(found)
        assertEquals("U4", found!!.option.rides.first().line)
        assertEquals(6 * 60L, found.gainSeconds)
    }

    @Test
    fun aTimetableRunOfTheLateLineDoesNotLookFaster() {
        // Another S 9 run with timetable times only, planned to arrive 3 minutes before the late
        // plan does: the line is late, so it is taken to be just as late, and nothing is won.
        val timetable = Journey(listOf(ride("S9", "Hafen", "Birkenweg", 21, 37, "w3", "S Waldsee", live = false)))
        assertNull(pick(plan, at(10), listOf(timetable)))
    }

    // Plan B and the repair: the S 9 to Südpark, there the bus 110 on to Birkenweg.
    private fun withBus(busLeaves: Long) = Journey(
        listOf(
            ride("S9", "Hafen", "Südpark", 20, 30, "w2", "S Waldsee", late = 3, stops = listOf(call("Hafen", 20, 17), call("Südpark", 30, 27))),
            ride("110", "Südpark", "Birkenweg", busLeaves, busLeaves + 8, "b110", "Waldfriedhof", product = "bus"),
        ),
    )
    private val shortRunFromSuedpark = Journey(listOf(ride("S9", "Südpark", "Birkenweg", 34, 37, "l7", "S Lindenhof", live = false)))

    @Test
    fun planBOffersNoChangeIntoTheRunBehind() {
        val options = planBOptions(withBus(34), keepLegs = 1, connections = emptyList(), ways = listOf(shortRunFromSuedpark), exits = emptyList())
        assertTrue(options.none { it.rest.rides.first().line == "S9" })
    }

    @Test
    fun aBrokenChangeIsNotRepairedWithTheRunBehind() {
        // The bus leaves before the late S 9 gets there: broken. The run behind is no repair.
        val broken = withBus(29)
        assertNotNull(brokenChange(broken))
        assertNull(repairedJourney(broken, 1, listOf(shortRunFromSuedpark)))
    }
}
