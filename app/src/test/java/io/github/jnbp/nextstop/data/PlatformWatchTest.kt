package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Changes of platform on a followed journey, with made-up stations. */
class PlatformWatchTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T${clock}:00+01:00")

    private fun ride(dep: String?, arr: String?, plannedDep: String? = null, plannedArr: String? = null) = Leg(
        "RE1", "regional", false, "Example A", "Example B", at("10:00"), at("10:00"), at("10:30"), at("10:30"),
        dep, arr, null, false, tripId = "re1", plannedDeparturePlatform = plannedDep, plannedArrivalPlatform = plannedArr,
    )

    @Test
    fun theProvidersPlannedPlatformCounts() {
        val shifts = platformShifts(Journey(listOf(ride("5", "2", plannedDep = "3"))), emptyMap())
        assertEquals(1, shifts.size)
        assertEquals("3", shifts[0].planned)
        assertEquals("5", shifts[0].now)
        assertTrue(shifts[0].departure)
    }

    @Test
    fun withoutAPlannedPlatformTheFirstSeenOneCounts() {
        val first = Journey(listOf(ride("3", "2")))
        val seen = rememberPlatforms(first, emptyMap())
        assertTrue(platformShifts(first, seen).isEmpty())
        val later = Journey(listOf(ride("3", "4")))
        val shifts = platformShifts(later, rememberPlatforms(later, seen))
        assertEquals(1, shifts.size)
        assertEquals("2", shifts[0].planned)
        assertEquals("4", shifts[0].now)
        assertEquals(false, shifts[0].departure)
    }

    @Test
    fun theSamePlatformWrittenOtherwiseIsNoChange() {
        assertTrue(platformShifts(Journey(listOf(ride(" 3", "2", plannedDep = "3"))), emptyMap()).isEmpty())
    }

    @Test
    fun aChangeIsToldOnceAndNotForARideThatIsOver() {
        val shifts = platformShifts(Journey(listOf(ride("5", "2", plannedDep = "3"))), emptyMap())
        assertEquals(1, newPlatformShifts(shifts, emptySet(), -1).size)
        assertTrue(newPlatformShifts(shifts, setOf(shifts[0].key), -1).isEmpty())
        assertTrue(newPlatformShifts(shifts, emptySet(), 0).isEmpty())
    }

    @Test
    fun aChangedPlatformOfArrivalIsNotAnnounced() {
        val shifts = platformShifts(Journey(listOf(ride("3", "4", plannedDep = "3", plannedArr = "2"))), emptyMap())
        assertEquals(1, shifts.size)
        assertEquals(false, shifts[0].departure)
        assertTrue(newPlatformShifts(shifts, emptySet(), -1).isEmpty())
        // Both changed: only the one of departure is told.
        val both = platformShifts(Journey(listOf(ride("5", "4", plannedDep = "3", plannedArr = "2"))), emptyMap())
        assertEquals(2, both.size)
        assertEquals(listOf(true), newPlatformShifts(both, emptySet(), -1).map { it.departure })
    }

    @Test
    fun theWordBeforeTheNumberIsNoChange() {
        for ((now, planned) in listOf("7" to "Gl. 7", "Gleis 7" to "7", "gl.7" to "Gleis  7", "Platform 7" to "Gl. 7", "Steig 7" to "7", "7 " to "GLEIS 7")) {
            assertTrue("$now / $planned", platformShifts(Journey(listOf(ride(now, "2", plannedDep = planned))), emptyMap()).isEmpty())
        }
    }

    @Test
    fun aChangeOnlyInTheSectionsIsNoChangeOfPlatform() {
        assertTrue(samePlatform("4 A-E", "4 A-C"))
        assertTrue(samePlatform("Gleis 4 A-E", "4"))
        assertTrue(samePlatform("Gl. 11 A - C", "11 D-G"))
        assertEquals(false, samePlatform("4 A-E", "5 A-E"))
    }

    @Test
    fun otherTracksStayAChangeWithOrWithoutTheWord() {
        assertEquals(false, samePlatform("Gl. 7", "8"))
        assertEquals(false, samePlatform("4a", "4b"))
        assertEquals(false, samePlatform("Gleis 4a", "Gl. 4b"))
        val shifts = platformShifts(Journey(listOf(ride("Gleis 8", "2", plannedDep = "Gl. 7"))), emptyMap())
        assertEquals(1, shifts.size)
    }

    @Test
    fun blanksOfAnyKindAndOtherWordsAreNoChange() {
        for ((now, planned) in listOf("7" to "Gl.\u00A07", "Gleis\u202F7" to "7", "Track 7" to "Gl. 7", "Pl. 7" to "7", "7A" to "Gl. 7a", "Gl. 7" to "Gl 7")) {
            assertTrue("$now / $planned", samePlatform(now, planned))
            assertTrue(platformShifts(Journey(listOf(ride(now, now, plannedDep = planned, plannedArr = planned))), emptyMap()).isEmpty())
        }
    }

    @Test
    fun onlyAChangeWhereARideIsBoardedGoesInTheBanner() {
        val leg = ride("5", "8", plannedDep = "5", plannedArr = "7")
        val shifts = platformShifts(Journey(listOf(leg)), emptyMap())
        assertEquals(1, shifts.size)
        assertEquals(null, bannerPlatformShift(shifts, listOf(leg), at("09:50")))
        // The quiet mark in the ride's row says it.
        assertTrue(rowPlatformMoved(leg, departure = false, shifts = shifts))
        assertEquals(false, rowPlatformMoved(leg, departure = true, shifts = shifts))
        val boarding = ride("6", "7", plannedDep = "5")
        val board = platformShifts(Journey(listOf(boarding)), emptyMap())
        assertEquals("6", bannerPlatformShift(board, listOf(boarding), at("09:50"))?.now)
        // Once the ride has left, no banner any more.
        assertEquals(null, bannerPlatformShift(board, listOf(boarding), at("10:01")))
    }

    @Test
    fun aChangeSeenOnlyAgainstTheFirstPlatformMarksTheRowToo() {
        val first = Journey(listOf(ride("3", "2")))
        val seen = rememberPlatforms(first, emptyMap())
        val moved = ride("3", "4")
        val shifts = platformShifts(Journey(listOf(moved)), seen)
        assertTrue(rowPlatformMoved(moved, departure = false, shifts = shifts))
        assertEquals(false, rowPlatformMoved(moved, departure = true, shifts = shifts))
    }

    @Test
    fun theSameOldAndNewIsNeverABannerEvenWhenGivenOne() {
        val leg = ride("7", "2")
        val bogus = listOf(PlatformShift(0, true, "Gl. 7", "7", "Example A"))
        assertEquals(null, bannerPlatformShift(bogus, listOf(leg), at("09:50")))
    }
}
