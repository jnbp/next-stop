package io.github.jnbp.nextstop.wear.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pop of the rating of a change on the watch. */
class LevelPopRuleTest {
    @Test
    fun popsOnAppearingAndOnANewLevelButNotInAmbient() {
        assertTrue(watchLevelPopDue(WATCH_LEVEL_POP_NONE, 0, ambient = false))
        assertTrue(watchLevelPopDue(0, 2, ambient = false))
        assertFalse(watchLevelPopDue(2, 2, ambient = false))
        assertFalse(watchLevelPopDue(WATCH_LEVEL_POP_NONE, 0, ambient = true))
        assertFalse(watchLevelPopDue(0, 2, ambient = true))
        assertFalse(watchLevelPopDue(WATCH_LEVEL_POP_NONE, -1, ambient = false))
        assertTrue(WATCH_LEVEL_POP_SCALE > 1f && WATCH_LEVEL_POP_SCALE < 1.15f)
    }
}
