package io.github.jnbp.nextstop.wear.data

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PositionTest {
    private suspend fun firstAnswer(asks: List<suspend () -> String?>, graceMillis: Long = 200, limitMillis: Long = 5_000, error: (String) -> Float = { 0f }) =
        bestAnswer(asks, good = 100f, graceMillis = graceMillis, limitMillis = limitMillis, error = error)

    @Test
    fun aRoughFixWaitsAMomentForABetterOne() = runBlocking {
        val error = { fix: String -> if (fix == "cells") 800f else 10f }
        assertEquals("gps", firstAnswer(listOf({ "cells" }, { delay(20); "gps" }), 5_000, error = error))
        // None better in time, or none at all: the rough one.
        assertEquals("cells", firstAnswer(listOf({ "cells" }, { awaitCancellation() }), 20, error = error))
        // Come late: the end of the search does not lose it.
        assertEquals("cells", firstAnswer(listOf({ "cells" }, { awaitCancellation() }), 5_000, limitMillis = 100, error = error))
        assertNull(firstAnswer(listOf({ awaitCancellation() }), limitMillis = 20))
        assertEquals("cells", firstAnswer(listOf({ "cells" }, { null }), 5_000, error = error))
    }

    @Test
    fun aPositionFromBeforeIsOld() {
        assertEquals(false, Position(1.0, 1.0, fromPhone = false, timeMillis = 1_000_000).isOld(now = 1_060_000))
        assertEquals(true, Position(1.0, 1.0, fromPhone = false, timeMillis = 1_000_000).isOld(now = 1_600_000))
    }

    @Test
    fun aSourceWithoutAnAnswerDoesNotEndTheSearch() = runBlocking {
        // "fused" gives nothing at once, the GPS answers a little later.
        assertEquals("gps", firstAnswer(listOf<suspend () -> String?>({ null }, { delay(20); "gps" })))
    }

    @Test
    fun theFirstFixWinsAndTheOthersEnd() = runBlocking {
        val fix = withTimeout(5_000) { firstAnswer(listOf<suspend () -> String?>({ awaitCancellation() }, { "gps" })) }
        assertEquals("gps", fix)
    }

    @Test
    fun noneWhereNoSourceAnswers() = runBlocking {
        assertNull(firstAnswer(listOf<suspend () -> String?>({ null }, { null })))
        assertNull(firstAnswer(emptyList<suspend () -> String?>()))
    }

    @Test
    fun withoutAPositionTheMapOpensAtAPlaceOfTheUser() {
        fun place(id: String, icon: String? = null, at: Double? = 1.0) = SyncedPlace(Place(id = id, name = id, latitude = at, longitude = at), id, icon)
        val home = place("home", "Home")
        assertEquals("home", mapPlaceWithoutPosition(SyncedPlaces(favorites = listOf(place("stop")), saved = listOf(home)))?.id)
        // A place without coordinates is no place for a map.
        assertEquals("stop", mapPlaceWithoutPosition(SyncedPlaces(favorites = listOf(place("stop")), saved = listOf(place("home", "Home", at = null))))?.id)
        assertEquals("last", mapPlaceWithoutPosition(SyncedPlaces(recent = listOf(place("last"))))?.id)
        assertNull(mapPlaceWithoutPosition(SyncedPlaces()))
    }
}
