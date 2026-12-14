package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r39whint: "Zuletzt" on the watch is the phone's history; a pick on the watch shows on top at
 * once and goes to the phone, which says up to when it took the picks ("watchPicksAt").
 */
class RecentPicksTest {
    private fun place(id: String) = Place(id, "Stop $id", 52.5, 13.4)
    private fun synced(id: String) = SyncedPlace(place(id), "Stop $id", null)

    @Test
    fun aPickGoesOnTopOnce() {
        val picks = withPick(withPick(emptyList(), place("a"), 10), place("b"), 20)
        assertEquals(listOf("b", "a"), picks.map { it.place.id })
        val again = withPick(picks, place("a"), 30)
        assertEquals(listOf("a", "b"), again.map { it.place.id })
        assertEquals(RECENT_PICKS_KEPT, (1..20).fold(emptyList<RecentPick>()) { list, i -> withPick(list, place("p$i"), i.toLong()) }.size)
    }

    @Test
    fun picksThePhoneHasNotTakenShowOnTopOfItsList() {
        val phone = listOf(synced("x"), synced("a"), synced("y"))
        val picks = listOf(RecentPick(place("a"), 30), RecentPick(place("b"), 20))
        // Not taken yet: both on top, the newest first, "a" once.
        assertEquals(listOf("a", "b", "x", "y"), shownRecent(phone, picks, takenUntil = 10).map { it.place.id })
        // Taken: the phone's list as it is (it has them where its history put them).
        assertEquals(listOf("x", "a", "y"), shownRecent(phone, picks, takenUntil = 30).map { it.place.id })
        // One taken, one still on its way.
        assertEquals(listOf("a", "x", "y"), shownRecent(phone, picks, takenUntil = 20).map { it.place.id })
    }

    @Test
    fun aPickThePhoneListsKeepsItsLabel() {
        val phone = listOf(synced("x"), SyncedPlace(place("a"), "A short", null))
        val shown = shownRecent(phone, listOf(RecentPick(place("a"), 30)), takenUntil = 10)
        assertEquals(listOf("a", "x"), shown.map { it.place.id })
        assertEquals("A short", shown.first().label)
    }

    @Test
    fun thePicksSurviveTheStoreAndTheirJson() {
        val picks = listOf(RecentPick(place("a").copy(key = "k1"), 30), RecentPick(place("b").copy(kind = PlaceKind.Address), 20))
        assertEquals(picks, parsePicks(picksJson(picks)))
        assertTrue(parsePicks(null).isEmpty())
        assertTrue(parsePicks("not json").isEmpty())
    }

    @Test
    fun thePhoneSaysUpToWhenItTookThem() {
        assertEquals(1234L, SyncedPlaces.parse("""{"recent":[],"watchPicksAt":1234}""").phonePicksAt)
        assertEquals(0L, SyncedPlaces.parse("""{"recent":[]}""").phonePicksAt)
    }
}
