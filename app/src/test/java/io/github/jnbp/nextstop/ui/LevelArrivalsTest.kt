package io.github.jnbp.nextstop.ui

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv79: Dresden to Berlin at Transitous, three long-distance searches (one per level of change
 * time) at once. Before, nothing showed until the slowest had answered; now the chosen level's
 * journeys show when they are there and the others are merged in later.
 */
class LevelArrivalsTest {
    private fun now() = System.currentTimeMillis()

    // Fake delays of the three levels (Relaxed, Normal, Risky) as a long search sees them.
    private val delays = mapOf("Relaxed" to 1_900L, "Normal" to 700L, "Risky" to 3_200L)

    private suspend fun fetch(level: String): String {
        delay(delays.getValue(level))
        if (level == "Broken") throw java.io.IOException("no answer")
        return "page $level"
    }

    @Test
    fun theChosenLevelShowsWithoutWaitingForTheSlowest() = runBlocking {
        val beforeStart = now()
        coroutineScope { delays.keys.map { async { fetch(it) } }.awaitAll() }
        val before = now() - beforeStart
        val started = now()
        val batches = mutableListOf<Pair<List<String>, Long>>()
        val all = fetchAsTheyCome(delays.keys, "Normal", 2_500L, ::fetch) { batch, first ->
            if (first) assertTrue(batches.isEmpty())
            batches.add(batch.map { it.first } to now() - started)
        }
        println("MEASURE journey search, 3 levels (fake 700/1900/3200 ms): before first results at $before ms, after at ${batches.first().second} ms, all merged at ${batches.last().second} ms")
        assertTrue("before: the slowest", before >= 3_100)
        assertEquals(listOf("Normal"), batches.first().first)
        assertTrue("first batch early: ${batches.first().second}", batches.first().second < 1_200)
        assertEquals(listOf(listOf("Normal"), listOf("Relaxed"), listOf("Risky")), batches.map { it.first })
        assertEquals(3, all.size)
    }

    @Test
    fun anotherLevelShowsAfterTheSoloWaitWhenTheChosenOneIsSlow() = runBlocking {
        val started = now()
        val batches = mutableListOf<Pair<List<String>, Long>>()
        // The chosen level is the slow one (Risky): Normal comes at 700, Relaxed at 1900.
        fetchAsTheyCome(delays.keys, "Risky", 1_000L, ::fetch) { batch, _ -> batches.add(batch.map { it.first } to now() - started) }
        assertEquals(listOf("Normal"), batches[0].first)
        assertTrue("shown at the solo wait: ${batches[0].second}", batches[0].second in 900..1_500)
        assertEquals(listOf(listOf("Normal"), listOf("Relaxed"), listOf("Risky")), batches.map { it.first })
    }

    @Test
    fun aFailedChosenLevelLetsTheOthersShowAtOnce() = runBlocking {
        val started = now()
        val keys = listOf("Broken", "Normal")
        val batches = mutableListOf<Pair<List<String>, Long>>()
        val slow = mapOf("Broken" to 100L, "Normal" to 700L)
        val all = fetchAsTheyCome(keys, "Broken", 5_000L, { key: String -> delay(slow.getValue(key)); if (key == "Broken") throw java.io.IOException("x"); key }) { batch, _ ->
            batches.add(batch.map { it.first } to now() - started)
        }
        assertEquals(listOf(listOf("Normal")), batches.map { it.first })
        assertTrue(batches[0].second < 1_300)
        assertTrue(all.first { it.first == "Broken" }.second.isFailure)
    }

    @Test
    fun allFailedHandsNothingOver() = runBlocking {
        var called = false
        val all = fetchAsTheyCome(listOf("a", "b"), "a", 100L, { _: String -> throw java.io.IOException("down") }) { _, _ -> called = true }
        assertTrue(!called)
        assertTrue(all.all { it.second.isFailure })
    }

    @Test
    fun aSearchShownEarlyKeepsTheReferencesThatMovedOn() {
        // rv79 review: a later page loaded while the other levels came moved the reference of its
        // level on; the end of the search set those of the first pages again, so "later" asked for
        // a page already shown.
        val current = mapOf("normal" to "later-page-2", "relaxed" to "relaxed-1")
        val found = listOf("normal" to "normal-1", "relaxed" to "relaxed-1", "sprint" to null)
        org.junit.Assert.assertEquals(current, searchEndRefs(true, current, found))
        org.junit.Assert.assertEquals(mapOf("normal" to "normal-1", "relaxed" to "relaxed-1"), searchEndRefs(false, emptyMap<String, String>(), found))
    }

    /**
     * rv131 (Warsaw, 11.12.): the chosen level answered first with nothing, so the list said
     * "Keine Verbindungen gefunden" until the other levels' connections came a moment later. An
     * empty answer now waits for the others; it shows alone only once all are there.
     */
    @Test
    fun anEmptyFirstAnswerWaitsForTheOthers() = runBlocking {
        val started = now()
        val slow = mapOf("Normal" to 100L, "Relaxed" to 600L)
        val batches = mutableListOf<Pair<List<String>, Long>>()
        fetchAsTheyCome(slow.keys, "Normal", 2_500L, { key: String -> delay(slow.getValue(key)); if (key == "Normal") "" else "page" }, empty = { it.isEmpty() }) { batch, first ->
            if (first) assertTrue(batches.isEmpty())
            batches.add(batch.map { it.first } to now() - started)
        }
        assertEquals(1, batches.size)
        assertEquals(listOf("Normal", "Relaxed"), batches[0].first)
        assertTrue("not before the found answer: ${batches[0].second}", batches[0].second >= 550)
    }

    @Test
    fun allEmptyShowsOnceAllAreThere() = runBlocking {
        val slow = mapOf("Normal" to 100L, "Relaxed" to 300L)
        val batches = mutableListOf<List<String>>()
        fetchAsTheyCome(slow.keys, "Normal", 2_500L, { key: String -> delay(slow.getValue(key)); "" }, empty = { it.isEmpty() }) { batch, _ ->
            batches.add(batch.map { it.first })
        }
        assertEquals(listOf(listOf("Normal", "Relaxed")), batches)
    }

    /** rv131 review: an empty answer and a failed one end the wait (no endless search), the empty one shown. */
    @Test
    fun anEmptyAnswerBesideAFailureEndsTheWait() = runBlocking {
        val batches = mutableListOf<List<String>>()
        val results = fetchAsTheyCome(listOf("Normal", "Relaxed"), "Normal", 2_500L, { key: String ->
            delay(if (key == "Normal") 50L else 200L)
            if (key == "Relaxed") throw java.io.IOException("timeout") else ""
        }, empty = { it.isEmpty() }) { batch, _ -> batches.add(batch.map { it.first }) }
        assertEquals(listOf(listOf("Normal")), batches)
        assertEquals(2, results.size)
        assertTrue(results.any { it.second.isFailure })
    }
}
