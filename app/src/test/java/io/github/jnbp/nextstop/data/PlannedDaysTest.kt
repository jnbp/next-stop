package io.github.jnbp.nextstop.data

import java.io.File
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv153: several trips planned ahead, grouped by day, the next one first. Made-up places. */
class PlannedDaysTest {
    private val zone: ZoneId = ZoneId.of("Europe/Berlin")
    private fun at(day: Int, clock: String): OffsetDateTime = OffsetDateTime.parse("2026-12-%02dT%s:00+01:00".format(day, clock))

    private fun trip(id: String, day: Int, clock: String, to: String = "Example $id"): PlannedTrip {
        val dep = at(day, clock)
        val ride = Leg("RE1", "regional", false, "Example A", to, dep, dep, dep.plusMinutes(40), dep.plusMinutes(40), null, null, null, false, tripId = "t$id")
        val journey = Journey(listOf(ride))
        return PlannedTrip(id, journey, "Example A", to, plannedLeaveTime(journey), 10)
    }

    private val now = at(12, "20:00")
    private val later = trip("c", 17, "07:49")
    private val tonight = trip("a", 12, "22:10")
    private val tomorrow = trip("b", 13, "06:30")
    private val tomorrowLate = trip("d", 13, "18:00")

    @Test
    fun groupedByLocalDayInTimeOrder() {
        val days = plannedDays(listOf(later, tomorrowLate, tonight, tomorrow), now, zone)
        assertEquals(listOf(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 17)), days.map { it.date })
        assertEquals(listOf(0L, 1L, 5L), days.map { it.days })
        assertEquals(listOf("b", "d"), days[1].trips.map { it.id })
    }

    @Test
    fun aTripJustAfterMidnightBelongsToTomorrow() {
        val days = plannedDays(listOf(trip("x", 13, "00:05")), at(12, "23:50"), zone)
        assertEquals(1L, days.single().days)
    }

    @Test
    fun dayLabelsInGermanAndEnglish() {
        val days = plannedDays(listOf(tonight, tomorrow, later), now, zone)
        val de = DateTimeFormatter.ofPattern("EEEE, dd.MM.", Locale.GERMAN)
        val en = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.ENGLISH)
        val german = PlannedDayWords("Heute", "Morgen") { it.format(de) }
        val english = PlannedDayWords("Today", "Tomorrow") { it.format(en) }
        assertEquals(listOf("Heute", "Morgen", "Donnerstag, 17.12."), days.map { plannedDayLabel(it, german) })
        assertEquals(listOf("Today", "Tomorrow", "Thursday, Dec 17"), days.map { plannedDayLabel(it, english) })
    }

    @Test
    fun edgesUnderTheNextTrip() {
        assertEquals(0, plannedStackEdges(0))
        assertEquals(0, plannedStackEdges(1))
        assertEquals(1, plannedStackEdges(2))
        assertEquals(2, plannedStackEdges(3))
        assertEquals(2, plannedStackEdges(9))
    }

    @Test
    fun severalTripsAreKeptAndEachGetsItsOwnCheck() {
        val all = listOf(tonight, tomorrow, later)
        val back = plannedTripsOf(plannedTripsJson(all))
        assertEquals(listOf("a", "b", "c"), back.map { it.id })
        // The alarm wakes for the soonest; the next one on the watch is the soonest too.
        assertEquals(tonight.remindAt, plannedWakeUp(all.reversed(), now))
        assertEquals("a", nextPlannedTrip(all.reversed(), now, 24 * 60L)?.id)
        // The background checks are planned per trip, not only for the next one.
        val changes = plannedWorkChanges(emptyMap(), all, now, zone, on = true)
        val wanted = all.filter { plannedTripNextCheck(it, now, zone, true) != null }.map { it.id }.toSet()
        assertTrue("several trips have checks: $wanted", wanted.size >= 2)
        assertEquals(wanted, changes.scheduled.keys)
    }

    @Test
    fun theSameJourneyIsNotPlannedTwiceOnRestore() {
        val list = listOf(tonight, tomorrow)
        assertEquals(list, withRestored(list, tonight.copy(id = "other")))
        assertEquals(listOf("a", "b", "c"), withRestored(list, later).map { it.id })
    }

    @Test
    fun startPageShowsOnlyTheNextAndMyRoutesListsThemAll() {
        val ui = File(sourceRoot(), "ui")
        val start = File(ui, "CompanionExtras.kt").readText()
        assertTrue(start.contains("for (trip in shown.take(1))"))
        assertTrue(start.contains("PlannedStackHint(more ="))
        val ways = File(ui, "OtherScreens.kt").readText()
        assertFalse(ways.contains("MAX_PLANNED_SHOWN"))
        assertTrue(ways.contains("PlannedTimeline(trips = upcoming"))
    }

    // Gradle runs unit tests from app/, a plain run from the repo root.
    private fun sourceRoot(): File {
        val rel = "src/main/java/io/github/jnbp/nextstop"
        return listOf(File(rel), File("app/$rel")).first { it.isDirectory }
    }
}
