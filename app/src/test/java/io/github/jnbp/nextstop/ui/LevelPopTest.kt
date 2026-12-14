package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pop of the level pill of a change. */
class LevelPopTest {
    @Test
    fun popsOnAppearingAndOnANewLevelOnly() {
        assertTrue(levelPopDue(LEVEL_POP_NONE, 0))
        assertTrue(levelPopDue(1, 2))
        assertFalse(levelPopDue(2, 2))
        // No level (a change that can no longer be made): no pop.
        assertFalse(levelPopDue(LEVEL_POP_NONE, -2))
        assertFalse(levelPopDue(1, -2))
        assertTrue(LEVEL_POP_SCALE > 1f && LEVEL_POP_SCALE < 1.15f)
    }
}
