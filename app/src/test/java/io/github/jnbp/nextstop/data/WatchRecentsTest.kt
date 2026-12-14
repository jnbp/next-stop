package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r39whint: the recent places of the watch are the phone's history of picked places in its
 * order, and places picked on the watch join that history (newest first, each once).
 */
class WatchRecentsTest {
    private fun stop(id: String, lat: Double? = 52.5) = Stop(id, "Stop $id", lat, lat?.let { 13.4 }, null)

    @Test
    fun theWatchGetsTheHistoryInItsOrder() {
        val history = listOf(stop("new"), stop("b"), stop("c"))
        assertEquals(listOf("new", "b", "c"), watchRecentPlaces(history).map { it.id })
        // Before, up to six destinations of older searches stood before it and eight were kept:
        // the place just picked could be cut off. Now all the phone keeps, up to its limit.
        val long = (1..60).map { stop("p$it") }
        assertEquals(WATCH_RECENT_COUNT, watchRecentPlaces(long).size)
        assertEquals("p1", watchRecentPlaces(long).first().id)
    }

    @Test
    fun placesTheWatchCannotSearchToStayOff() {
        val address = stop("addr", lat = null).copy(kind = PlaceKind.Address)
        assertEquals(listOf("a", "s"), watchRecentPlaces(listOf(stop("a"), address, stop("s", lat = null), stop("a"))).map { it.id })
    }

    @Test
    fun picksOfTheWatchGoOnTopNewestFirst() {
        val history = listOf(stop("x"), stop("a"), stop("y"))
        val picks = listOf(WatchPick(stop("b"), 20), WatchPick(stop("a"), 30), WatchPick(stop("old"), 5))
        val (merged, taken) = mergeWatchPicks(history, picks, takenUntil = 10)
        assertEquals(listOf("a", "b", "x", "y"), merged.map { it.id })
        assertEquals(30L, taken)
        // Taken already: the same history, nothing written again.
        val (again, still) = mergeWatchPicks(merged, picks, takenUntil = 30)
        assertSame(merged, again)
        assertEquals(30L, still)
    }

    @Test
    fun theHistoryKeepsItsOwnEntryAndItsLimit() {
        val known = stop("a").copy(products = setOf("subway"))
        val (merged, _) = mergeWatchPicks(listOf(stop("x"), known), listOf(WatchPick(stop("a"), 9)), takenUntil = 0, limit = 2)
        assertEquals(listOf(known, stop("x")), merged)
        val (cut, _) = mergeWatchPicks((1..5).map { stop("p$it") }, listOf(WatchPick(stop("n"), 1)), 0, limit = 3)
        assertEquals(listOf("n", "p1", "p2"), cut.map { it.id })
    }

    @Test
    fun theDataItemOfTheWatchIsRead() {
        val json = """{"picks":[{"place":{"id":"900100001","key":"k","name":"Stop A","lat":52.5,"lon":13.4,"kind":"stop"},"at":1700},
            {"place":{"id":"addr","name":"Street 1","lat":52.4,"lon":13.3,"kind":"address"},"at":1600},
            {"place":{"id":"","name":"x"},"at":1},{"place":{"id":"y","name":"y"}}]}"""
        val picks = parseWatchPicks(json)
        assertEquals(listOf("900100001", "addr"), picks.map { it.place.id })
        assertEquals(PlaceKind.Address, picks[1].place.kind)
        assertEquals(1700L, picks[0].at)
        assertTrue(parseWatchPicks(null).isEmpty())
        assertTrue(parseWatchPicks("{").isEmpty())
    }

    @Test
    fun aPickOnThePhoneGoesOnTopOfTheStoredHistory() {
        // The stored history already has a place picked on the watch ("w") the screen had not read yet.
        val stored = listOf(stop("w"), stop("a"), stop("b"))
        assertEquals(listOf("b", "w", "a"), historyWithPick(stored, stop("b")).map { it.id })
        assertEquals(listOf("c", "w"), historyWithPick(stored, stop("c"), limit = 2).map { it.id })
    }
}
