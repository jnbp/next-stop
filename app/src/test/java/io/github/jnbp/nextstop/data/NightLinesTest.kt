package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night lines of OSM stop positions by day: hidden only with the setting on, from 6:00 to 21:59. */
class NightLinesTest {
    private val lines = listOf(OsmLine("M10", "tram"), OsmLine("106", "bus"), OsmLine("N9", "bus"))

    @Test
    fun nightLineNames() {
        assertTrue(isNightLine("N9"))
        assertTrue(isNightLine("N1"))
        assertTrue(isNightLine("N65"))
        assertFalse(isNightLine("N"))
        assertFalse(isNightLine("NE5"))
        assertFalse(isNightLine("M10"))
        assertFalse(isNightLine("106"))
        assertFalse(isNightLine("X9N"))
    }

    @Test
    fun nightHoursRunFromTenToSix() {
        assertTrue(nightLineHour(22))
        assertTrue(nightLineHour(23))
        assertTrue(nightLineHour(0))
        assertTrue(nightLineHour(5))
        assertFalse(nightLineHour(6))
        assertFalse(nightLineHour(12))
        assertFalse(nightLineHour(21))
    }

    @Test
    fun settingOffShowsEveryLineAtAnyHour() {
        for (hour in 0..23) assertEquals(lines, shownOsmLines(lines, nightOnly = false, hour = hour))
    }

    @Test
    fun settingOnHidesNightLinesByDayOnly() {
        assertEquals(lines.take(2), shownOsmLines(lines, nightOnly = true, hour = 14))
        assertEquals(lines.take(2), shownOsmLines(lines, nightOnly = true, hour = 6))
        assertEquals(lines, shownOsmLines(lines, nightOnly = true, hour = 22))
        assertEquals(lines, shownOsmLines(lines, nightOnly = true, hour = 3))
    }

    @Test
    fun onlyNightLinesLeaveNoneByDay() {
        assertEquals(emptyList<OsmLine>(), shownOsmLines(listOf(OsmLine("N9", "bus")), nightOnly = true, hour = 12))
    }
}
