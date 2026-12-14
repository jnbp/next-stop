package io.github.jnbp.nextstop.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv79: a search in Dresden waited for the slowest of all sources. The timings of fake sources
 * (delays as a phone on the move sees them) before, with every answer awaited, and now, with
 * [gatherAnswers]: a source that cannot cover the place, or one that hangs, does not hold the
 * results back.
 */
class GatherAnswersTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun source(key: String, awaited: Boolean, millis: Long, fail: Boolean = false) =
        GatherTask(key, awaited) {
            delay(millis)
            if (fail) throw java.io.IOException("$key failed")
            listOf(key)
        }

    private fun <T> timed(block: suspend () -> T): Pair<T, Long> = runBlocking {
        val started = System.nanoTime()
        val result = block()
        result to (System.nanoTime() - started) / 1_000_000
    }

    // How the search asked before rv79: all at once, each awaited to its end.
    private suspend fun allAwaited(tasks: List<GatherTask<String, List<String>>>): Map<String, Result<List<String>>> = coroutineScope {
        tasks.map { task -> async { task.key to runCatching { task.run() } } }.awaitAll().toMap()
    }

    // Dresden: Transitous covers the place (awaited); the BVG family is far from its area, and
    // OpenStreetMap (Photon) is slow. The hanging one stands for a read timeout of 10 to 25 s.
    private fun dresden(hang: Long) = listOf(
        source("transitous", awaited = true, millis = 400),
        source("bvg", awaited = false, millis = hang),
        source("photon", awaited = false, millis = 1_800),
    )

    @Test
    fun aHangingSourceOutsideItsAreaNoLongerHoldsThePlaceSearch() {
        val (before, beforeMillis) = timed { allAwaited(dresden(hang = 4_000)) }
        var earlyAt = -1L
        val started = System.currentTimeMillis()
        val (after, afterMillis) = timed {
            gatherAnswers(dresden(hang = 4_000), graceMillis = 1_500, capMillis = 10_000, scope = scope) { early ->
                earlyAt = System.currentTimeMillis() - started
                assertTrue(early.getValue("transitous").isSuccess)
            }
        }
        println("MEASURE place search Dresden (fake delays 400/1800/4000 ms): before ${beforeMillis} ms, after: first results at ${earlyAt} ms, done at ${afterMillis} ms")
        assertTrue(before.values.all { it.isSuccess })
        assertTrue("before waited for the slowest: $beforeMillis", beforeMillis >= 3_900)
        assertTrue("first results early: $earlyAt", earlyAt in 0..900)
        assertTrue("done within the grace: $afterMillis", afterMillis < 2_500)
        assertTrue(after.getValue("transitous").isSuccess)
        assertTrue("photon came within the grace", after.getValue("photon").isSuccess)
        assertTrue(after.getValue("bvg").exceptionOrNull() is LateAnswerException)
    }

    @Test
    fun allAnsweringInTimeKeepsEveryAnswer() {
        val tasks = listOf(source("bvg", true, 100), source("transitous", true, 300), source("photon", false, 350))
        var early = false
        val (after, _) = timed { gatherAnswers(tasks, graceMillis = 1_000, capMillis = 5_000, scope = scope) { early = true } }
        assertTrue(after.values.all { it.isSuccess })
        assertTrue("early results while photon was still on its way", early)
    }

    @Test
    fun withoutAnAwaitedAnswerTheFirstOtherAnswerStartsTheGrace() {
        // Transitous fails at once; the BVG answers outside its area; Photon hangs.
        val tasks = listOf(source("transitous", true, 50, fail = true), source("bvg", false, 500), source("photon", false, 20_000))
        val (after, millis) = timed { gatherAnswers(tasks, graceMillis = 700, capMillis = 10_000, scope = scope) }
        assertTrue(after.getValue("bvg").isSuccess)
        assertTrue(after.getValue("transitous").isFailure)
        assertTrue(after.getValue("photon").exceptionOrNull() is LateAnswerException)
        assertTrue("bvg 500 + grace 700, not the cap: $millis", millis in 400..1_700)
    }

    @Test
    fun anAwaitedSourceIsCutAtTheCap() {
        val tasks = listOf(source("transitous", true, 30_000), source("photon", false, 20_000))
        val (after, millis) = timed { gatherAnswers(tasks, graceMillis = 500, capMillis = 800, scope = scope) }
        assertTrue(after.values.all { it.exceptionOrNull() is LateAnswerException })
        assertTrue("cut at the cap: $millis", millis in 700..1_600)
    }

    @Test
    fun aCancelledCallerDoesNotWaitForBlockedRequests() {
        // A blocking request (a connection that cannot be cut) must not keep the caller.
        val blocked = GatherTask("transitous", true) { Thread.sleep(1_500); listOf("late") }
        val (_, millis) = timed {
            kotlinx.coroutines.withTimeoutOrNull(200) { gatherAnswers(listOf(blocked), 500, 10_000, scope = scope) }
        }
        assertTrue("caller left at once: $millis", millis < 800)
        assertEquals(1, 1)
    }

    private fun found(key: String, awaited: Boolean, millis: Long, hits: List<String>) =
        GatherTask(key, awaited) { delay(millis); hits }

    @Test
    fun anEmptyAwaitedAnswerDoesNotCutTheOnlySourceWithResults() {
        // rv79 review: Transitous finds nothing for an address at once; Photon, the only one with
        // it, answers after 2.5 s. Before, the empty answer started the 1.5 s grace and Photon was left out.
        val tasks = listOf(found("transitous", true, 100, emptyList()), found("photon", false, 2_500, listOf("address")))
        val (after, millis) = timed {
            gatherAnswers(tasks, graceMillis = 1_500, capMillis = 10_000, scope = scope, emptyGraceMillis = 4_000, useful = { it.isNotEmpty() })
        }
        assertEquals(listOf("address"), after.getValue("photon").getOrNull())
        assertTrue("waited for photon only: $millis", millis in 2_300..3_500)
    }

    @Test
    fun withNothingFoundASourceFarFromItsAreaIsCutAfterTheEmptyGrace() {
        // Nothing anywhere (a typo in Dresden): the BVG far from its area hangs; the answer
        // "nothing found" comes after the empty grace, not at the cap.
        val tasks = listOf(
            found("transitous", true, 100, emptyList()),
            found("photon", false, 300, emptyList()),
            found("bvg", false, 20_000, listOf("late")),
        )
        val (after, millis) = timed {
            gatherAnswers(tasks, graceMillis = 500, capMillis = 10_000, scope = scope, emptyGraceMillis = 1_000, useful = { it.isNotEmpty() })
        }
        assertTrue(after.getValue("bvg").exceptionOrNull() is LateAnswerException)
        assertTrue(after.getValue("photon").isSuccess)
        assertTrue("cut after the empty grace: $millis", millis in 900..2_000)
    }
}
