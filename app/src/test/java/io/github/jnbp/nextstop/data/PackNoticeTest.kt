package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the download notification shows as the download manager's jobs change (PackNotice.kt). */
class PackNoticeTest {
    private fun loading(id: String, loaded: Long, total: Long = 1_000) = PackJob(id, PackJobState.Downloading, loaded, total)

    @Test
    fun aRunningDownloadShowsItsProgressInStepsOfTenPercent() {
        assertEquals(PackNotice.Progress("berlin", 0), nextPackNotice(null, listOf(loading("berlin", 0, 0))))
        assertEquals(PackNotice.Progress("berlin", 40), nextPackNotice(null, listOf(loading("berlin", 449))))
        assertEquals(PackNotice.Progress("berlin", 100), nextPackNotice(null, listOf(loading("berlin", 1_000))))
        assertEquals(-1, packProgressPercent(10, 0))
        assertEquals(50, packProgressPercent(5, 10))
        assertEquals(100, packProgressPercent(20, 10))
        // Queued or waiting jobs alone show nothing.
        assertNull(nextPackNotice(null, listOf(PackJob("bayern", PackJobState.Queued))))
    }

    @Test
    fun theEndSaysLoadedAndAFailureNothing() {
        val shown = PackNotice.Progress("berlin", 90)
        assertEquals(PackNotice.Done("berlin"), nextPackNotice(shown, emptyList(), installed = "berlin"))
        // What the next change of the jobs brings keeps the end on screen.
        assertEquals(PackNotice.Done("berlin"), nextPackNotice(PackNotice.Done("berlin"), emptyList()))
        val failed = PackJob("berlin", PackJobState.Failed, failure = PackFailure.Integrity)
        assertNull(nextPackNotice(shown, listOf(failed)))
        // Its next try, made by itself, says nothing either; one the user asked for does.
        val again = loading("berlin", 100).copy(attempts = 1)
        assertNull(nextPackNotice(null, listOf(again)))
        assertEquals(PackNotice.Progress("berlin", 10), nextPackNotice(null, listOf(again.copy(attempts = 0))))
    }

    @Test
    fun aDownloadThatWaitsOrIsCancelledTakesItsNotificationAway() {
        val shown = PackNotice.Progress("berlin", 30)
        assertNull(nextPackNotice(shown, listOf(PackJob("berlin", PackJobState.Paused, 300, 1_000, pause = PackPause.Background))))
        assertNull(nextPackNotice(shown, emptyList()))
        // The next region of the queue replaces the end of the one before.
        assertEquals(PackNotice.Progress("bayern", 0), nextPackNotice(PackNotice.Done("berlin"), listOf(loading("bayern", 0))))
    }
}
