package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The same disruption near several watched places is told once, naming the places together. Made-up places. */
class PlaceNoticeGroupsTest {
    private val nine = "U9: Kein Halt: Stop X"

    @Test
    fun theSameTextNearThreePlacesIsOneNotification() {
        val groups = groupPlaceNotices(
            listOf(PlaceNotices("a", "Home", listOf(nine)), PlaceNotices("b", "Work", listOf(nine)), PlaceNotices("c", "Gym", listOf(nine))),
        ) { it }
        assertEquals(1, groups.size)
        assertEquals(listOf("Home", "Work", "Gym"), groups[0].names)
        assertEquals(listOf("a", "b", "c"), groups[0].keys)
        assertEquals(listOf(nine), groups[0].notices)
    }

    @Test
    fun noticesNearOnlyOnePlaceStayWithIt() {
        val groups = groupPlaceNotices(
            listOf(PlaceNotices("a", "Home", listOf(nine, "M10: Umleitung")), PlaceNotices("b", "Work", listOf(nine))),
        ) { it }
        assertEquals(2, groups.size)
        assertEquals(listOf("Home", "Work"), groups[0].names)
        assertEquals(listOf(nine), groups[0].notices)
        assertEquals(listOf("Home"), groups[1].names)
        assertEquals(listOf("M10: Umleitung"), groups[1].notices)
    }

    @Test
    fun noticesNearTheSamePlacesShareTheirNotification() {
        val both = listOf(nine, "S1: Ersatzverkehr")
        val groups = groupPlaceNotices(listOf(PlaceNotices("a", "Home", both), PlaceNotices("b", "Work", both), PlaceNotices("c", "Gym", emptyList()))) { it }
        assertEquals(1, groups.size)
        assertEquals(both, groups[0].notices)
        assertEquals(listOf("Home", "Work"), groups[0].names)
    }

    @Test
    fun thePlacesReadAsOnePhrase() {
        assertEquals("Home", namedPlaces(listOf("Home"), "und"))
        assertEquals("Home und Work", namedPlaces(listOf("Home", "Work"), "und"))
        assertEquals("Home, Work und Gym", namedPlaces(listOf("Home", "Work", "Gym"), "und"))
        assertNull(namedPlaces(listOf("A", "B", "C", "D"), "und"))
    }

    // rv73: watched routes join the places: keys of routes are their ids, those of places "place:…".
    private val isRoute: (String) -> Boolean = { !it.startsWith("place:") }

    @Test
    fun theSameTextOnARouteAndNearAPlaceIsOneNotification() {
        val groups = groupPlaceNotices(
            listOf(PlaceNotices("r1", "A → B", listOf(nine, "M10: Umleitung")), PlaceNotices("place:a", "Home", listOf(nine))),
        ) { it }
        assertEquals(2, groups.size)
        assertEquals(listOf("r1", "place:a"), groups[0].keys)
        assertEquals(listOf(nine), groups[0].notices)
        assertEquals(NoticeScope.Mixed, noticeScope(groups[0], isRoute))
        assertEquals(listOf("r1"), groups[1].keys)
        assertEquals(NoticeScope.Route, noticeScope(groups[1], isRoute))
    }

    @Test
    fun theSameTextOnSeveralRoutesIsOneNotification() {
        val groups = groupPlaceNotices(listOf(PlaceNotices("r1", "A → B", listOf(nine)), PlaceNotices("r2", "C → D", listOf(nine)))) { it }
        assertEquals(1, groups.size)
        assertEquals(listOf("A → B", "C → D"), groups[0].names)
        assertEquals(NoticeScope.Mixed, noticeScope(groups[0], isRoute))
    }

    @Test
    fun placesAloneStayAsBefore() {
        val groups = groupPlaceNotices(listOf(PlaceNotices("place:a", "Home", listOf(nine)), PlaceNotices("place:b", "Work", listOf(nine)))) { it }
        assertEquals(NoticeScope.Places, noticeScope(groups[0], isRoute))
    }

    @Test
    fun aCancelledRouteWithoutANotificationOfItsOwnIsToldApart() {
        val groups = groupPlaceNotices(
            listOf(PlaceNotices("r1", "A → B", listOf(nine)), PlaceNotices("r2", "C → D", listOf(nine, "S1: Ersatzverkehr")), PlaceNotices("place:a", "Home", listOf(nine))),
        ) { it }
        // r2 has its own notification (S1) and says it there; r1 only shares one; r3 had no news.
        assertEquals(listOf("r1", "r3"), cancelledLeft(groups, listOf("r1", "r2", "r3")))
    }
}
