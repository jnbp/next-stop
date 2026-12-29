package io.github.jnbp.nextstop.data

import java.io.File
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Geplant" on "My routes" with many trips: the soonest two, then "N weitere geplant". Made-up places. */
class PlannedFoldTest {
    private fun at(day: Int, clock: String): OffsetDateTime = OffsetDateTime.parse("2026-12-%02dT%s:00+01:00".format(day, clock))

    private fun trip(id: String, day: Int, clock: String): PlannedTrip {
        val dep = at(day, clock)
        val ride = Leg("RE1", "regional", false, "Example A", "Example $id", dep, dep, dep.plusMinutes(30), dep.plusMinutes(30), null, null, null, false, tripId = "t$id")
        val journey = Journey(listOf(ride))
        return PlannedTrip(id, journey, "Example A", "Example $id", plannedLeaveTime(journey), 10)
    }

    private val five = listOf(trip("e", 18, "09:00"), trip("b", 13, "07:00"), trip("d", 15, "12:00"), trip("a", 12, "22:00"), trip("c", 13, "18:00"))

    @Test
    fun threeOrFewerShowAllWithoutTheRow() {
        for (count in 0..3) {
            val trips = five.take(count)
            val fold = plannedFold(trips, open = false)
            assertEquals(trips.sortedBy { it.leaveAt }, fold.shown)
            assertEquals(0, fold.hidden)
            assertFalse(fold.foldable)
        }
    }

    @Test
    fun moreThanThreeShowTheSoonestTwoFolded() {
        val fold = plannedFold(five, open = false)
        assertEquals(listOf("a", "b"), fold.shown.map { it.id })
        assertEquals(3, fold.hidden)
        assertTrue(fold.foldable)
        assertEquals(2, plannedFold(five.take(4), open = false).shown.size)
        assertEquals(2, plannedFold(five.take(4), open = false).hidden)
    }

    @Test
    fun openShowsAllInTimeOrderAndKeepsTheRow() {
        val fold = plannedFold(five, open = true)
        assertEquals(listOf("a", "b", "c", "d", "e"), fold.shown.map { it.id })
        assertEquals(0, fold.hidden)
        assertTrue(fold.foldable)
    }

    @Test
    fun theOpenListKeepsItsDayHeaders() {
        val zone = java.time.ZoneId.of("Europe/Berlin")
        val days = plannedDays(plannedFold(five, open = true).shown, at(12, "20:00"), zone)
        assertEquals(listOf(0L, 1L, 3L, 6L), days.map { it.days })
        assertEquals(listOf("b", "c"), days[1].trips.map { it.id })
    }

    @Test
    fun countTextInGermanAndEnglish() {
        assertEquals("3 weitere geplant", String.format(plural("values-de", "other"), 3))
        assertEquals("1 weitere geplant", String.format(plural("values-de", "one"), 1))
        assertEquals("3 more planned", String.format(plural("values", "other"), 3))
        assertEquals("1 more planned", String.format(plural("values", "one"), 1))
    }

    private fun plural(folder: String, quantity: String): String {
        val main = listOf("src/main", "app/src/main").map(::File).first { it.isDirectory }
        val text = File(main, "res/$folder/strings_myways.xml").readText()
        val block = Regex("<plurals name=\"myways_more_planned\">(.*?)</plurals>", RegexOption.DOT_MATCHES_ALL).find(text)!!.groupValues[1]
        return Regex("<item quantity=\"$quantity\">([^<]*)</item>").find(block)!!.groupValues[1]
    }
}
