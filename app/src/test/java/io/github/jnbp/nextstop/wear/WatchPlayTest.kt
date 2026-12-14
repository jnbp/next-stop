package io.github.jnbp.nextstop.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv187: "Open in the Play Store on the watch" is there in the Play build and opens with any watch. */
class WatchPlayTest {
    @Test
    fun theRowIsThereInThePlayBuildOnly() {
        assertTrue(watchPlayOffered("play"))
        assertFalse(watchPlayOffered("github"))
    }

    @Test
    fun aWatchWithOrWithoutTheAppGetsTheListing() {
        assertEquals(WatchPlayAction.Open, watchPlayAction(WatchState.Connected))
        assertEquals(WatchPlayAction.Open, watchPlayAction(WatchState.NoApp))
    }

    @Test
    fun withoutAWatchOnlyANoteShows() {
        assertEquals(WatchPlayAction.NoWatch, watchPlayAction(WatchState.None))
        assertEquals(WatchPlayAction.NoWatch, watchPlayAction(null))
    }
}
