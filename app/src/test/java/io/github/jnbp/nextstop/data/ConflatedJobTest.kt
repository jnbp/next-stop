package io.github.jnbp.nextstop.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Collections

class ConflatedJobTest {
    @Test
    fun requestsWhileARunGoesOnRunOnceAfterItWithTheNewest() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val gate = CompletableDeferred<Unit>()
        val ran = Collections.synchronizedList(mutableListOf<Int>())
        val job = ConflatedJob<Int>(scope) { value ->
            ran.add(value)
            if (value == 1) gate.await()
        }
        job.request(1)
        withTimeout(5_000) { while (ran.isEmpty()) delay(5) }
        // A burst while the first run waits: one run after it, with the newest value.
        (2..6).forEach { job.request(it) }
        gate.complete(Unit)
        withTimeout(5_000) { while (ran.size < 2) delay(5) }
        delay(100)
        assertEquals(listOf(1, 6), ran.toList())
        scope.cancel()
    }

    @Test
    fun aFailedRunDoesNotEndTheJob() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val ran = Collections.synchronizedList(mutableListOf<Int>())
        val job = ConflatedJob<Int>(scope) { value ->
            ran.add(value)
            if (value == 1) error("no watch")
        }
        job.request(1)
        withTimeout(5_000) { while (ran.isEmpty()) delay(5) }
        job.request(2)
        withTimeout(5_000) { while (ran.size < 2) delay(5) }
        assertEquals(listOf(1, 2), ran.toList())
        scope.cancel()
    }
}
