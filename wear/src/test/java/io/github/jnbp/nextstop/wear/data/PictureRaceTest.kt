package io.github.jnbp.nextstop.wear.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The map picture of the watch where the phone is connected but slow, silent or without a picture. */
class PictureRaceTest {
    private val asked = mutableListOf<Boolean>()

    private suspend fun race(
        patience: Long = 40L,
        own: suspend () -> String? = { "own" },
        phone: suspend (() -> Unit) -> String,
    ): Pair<String?, String?> = pictureRace(patience, phone, good = { it.startsWith("picture") }, own = { silent -> asked.add(silent); own() })

    @Test
    fun aQuickPhoneIsAllThatIsNeeded() = runBlocking {
        assertEquals("picture" to null, race(patience = 5_000L) { "picture" })
        assertTrue(asked.isEmpty())
    }

    @Test
    fun aSilentPhoneIsNotWaitedForAlone() = runBlocking {
        var ended = false
        val result = race {
            try {
                awaitCancellation()
            } catch (e: CancellationException) {
                ended = true
                throw e
            }
        }
        assertEquals(null to "own", result)
        assertEquals("once, beside the phone", listOf(true), asked)
        assertTrue("the request to the phone ends", ended)
    }

    @Test
    fun aSignOfThePhoneKeepsTheWatchFromDrawing() = runBlocking {
        val result = race(patience = 500L) { seen ->
            seen()
            delay(700)
            "picture, full"
        }
        assertEquals("picture, full" to null, result)
        assertTrue(asked.isEmpty())
    }

    @Test
    fun aPhoneWithoutAPictureIsFollowedByTheWatch() = runBlocking {
        assertEquals("not drawn" to "own", race(patience = 5_000L) { "not drawn" })
        assertEquals(listOf(false), asked)
    }

    @Test
    fun aLatePhoneStillWinsOverAWatchThatIsNotDone() = runBlocking {
        val result = race(own = { awaitCancellation() }) { delay(120); "picture" }
        assertEquals("picture" to null, result)
    }

    @Test
    fun aWatchThatCannotDrawWaitsForThePhone() = runBlocking {
        assertEquals("picture" to null, race(own = { null }) { delay(150); "picture" })
        val (phone, own) = race(own = { null }) { delay(100); "no answer" }
        assertEquals("no answer", phone)
        assertNull(own)
        assertEquals("never drawn twice", 2, asked.size)
    }
}
