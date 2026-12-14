package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r35wanschluss: "Anschluss" and "Andere Wege" at a change on the watch. Made-up stations only. */
class ChangeChoiceTest {
    private val minute = 60_000L
    private val day = 1_000_000 * minute
    private fun at(minutes: Long) = day + minutes * minute

    private fun ride(line: String, from: String, to: String, leaves: Long, arrives: Long, delay: Int = 0, cancelled: Boolean = false, toId: String? = null) =
        Leg(line, "subway", false, from, to, at(leaves), at(arrives), delay, delay, "1", null, cancelled, toId = toId, toPosition = 52.0 to 13.0)

    private fun walk(from: String, to: String, leaves: Long, arrives: Long) =
        Leg(null, "walking", true, from, to, at(leaves), at(arrives), 0, 0, null, null, false)

    private val plan = Journey(
        listOf(
            walk("Start", "Example Nord", 0, 3),
            ride("U5", "Example Nord", "Example Mitte", 3, 13, toId = "900000001"),
            walk("Example Mitte", "Example Mitte", 13, 15),
            ride("S7", "Example Mitte", "Example Süd", 18, 30),
            ride("Bus 100", "Example Süd", "Ziel", 33, 40),
        ),
        "token",
    )

    private fun option(vararg legs: Leg) = Journey(legs.toList(), null)

    @Test
    fun changesSitBetweenEveryTwoRides() {
        val points = changePoints(plan)
        assertEquals(listOf(1, 2), points.map { it.ride })
        assertEquals(listOf(2, 4), points.map { it.keepLegs })
        assertEquals("U5", points[0].arriving.line)
        assertEquals("S7", points[0].next.line)
        assertNull(changePointAt(plan, 0))
        assertEquals(2, changePointAt(plan, 2)?.ride)
    }

    @Test
    fun searchStartsAtTheStopByIdElseByPosition() {
        val point = changePoints(plan)[0]
        val byId = changeStopPlace(point.arriving)!!
        assertEquals("900000001", byId.id)
        assertEquals(PlaceKind.Stop, byId.kind)
        val byPosition = changeStopPlace(changePoints(plan)[1].arriving)!!
        assertEquals(PlaceKind.Address, byPosition.kind)
        assertTrue(byPosition.id.startsWith("address:"))
        // Leaves a few minutes before the earlier of planned and live arrival.
        assertEquals(at(13) - CHANGE_SEARCH_EARLY_MILLIS, changeSearchStart(point.arriving))
        assertEquals(at(10) - CHANGE_SEARCH_EARLY_MILLIS, changeSearchStart(ride("U5", "A", "B", 0, 13, delay = 3)))
    }

    @Test
    fun takingAWayKeepsTheConnectionUpToTheChange() {
        val point = changePoints(plan)[0]
        val other = option(ride("S7", "Example Mitte", "Ziel", 28, 45))
        val taken = spliceAtChange(plan, point.keepLegs, other)
        assertEquals(listOf(null, "U5", "S7"), taken.legs.map { it.line })
        assertNull(taken.refreshToken)
        assertEquals(at(45), taken.arrival)
        assertEquals(3, restAfter(plan, point).legs.size)
    }

    @Test
    fun connectionsAreLaterRunsOfTheNextLineWithTheChosenMarked() {
        val point = changePoints(plan)[0]
        val current = restAfter(plan, point)
        val options = listOf(
            option(ride("S7", "Example Mitte", "Ziel", 28, 45)),
            option(ride("S7", "Example Mitte", "Ziel", 28, 46)),
            option(ride("S7", "Example Mitte", "Ziel", 8, 25)),
            option(ride("U8", "Example Mitte", "Ziel", 20, 38)),
            option(ride("S7", "Example Mitte", "Ziel", 18, 30)),
        )
        val rows = connectionChoices(options, current, point)
        // The one leaving before the arrival is gone, the run at :28 once, U8 not of the line.
        assertEquals(listOf(at(18), at(28)), rows.map { it.option.rides.first().departure })
        assertEquals(listOf(true, false), rows.map { it.chosen })
    }

    @Test
    fun withoutAnotherRunOfTheLineEveryFirstRideIsOffered() {
        val point = changePoints(plan)[0]
        val rows = connectionChoices(listOf(option(ride("U8", "Example Mitte", "Ziel", 20, 38))), restAfter(plan, point), point)
        assertEquals(listOf("S7", "U8"), rows.map { it.option.rides.first().line })
    }

    @Test
    fun theChosenConnectionStaysWhenTheListIsCut() {
        val point = changePoints(plan)[0]
        val options = (0 until 10).map { option(ride("S7", "Example Mitte", "Ziel", 14L + it, 40L + it)) }
        val rows = connectionChoices(options, restAfter(plan, point), point, limit = 3)
        assertEquals(3, rows.size)
        assertTrue(rows.any { it.chosen })
    }

    @Test
    fun otherWaysLeaveOutTheWorseAndMarkTheCurrent() {
        val point = changePoints(plan)[0]
        val current = restAfter(plan, point)
        val faster = option(ride("RE1", "Example Mitte", "Ziel", 20, 35))
        val worse = option(ride("U8", "Example Mitte", "X", 20, 30), ride("Bus 1", "X", "Y", 31, 40), ride("Bus 2", "Y", "Ziel", 41, 50))
        val cancelled = option(ride("RE2", "Example Mitte", "Ziel", 20, 30, cancelled = true))
        val rows = otherWayChoices(listOf(faster, worse, cancelled, current), current)
        assertEquals(listOf("RE1", "S7"), rows.map { it.option.rides.first().line })
        assertFalse(rows[0].chosen)
        assertEquals(WayCompare(-5, -1), rows[0].compare)
        assertTrue(rows[1].chosen)
    }
}
