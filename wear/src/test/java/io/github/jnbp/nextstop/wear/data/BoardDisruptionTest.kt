package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoardDisruptionTest {
    private fun run(vararg warnings: String) = Departure(
        line = "S8", product = "suburban", direction = "Flughafen", time = 0L, delayMinutes = null,
        platform = "2", cancelled = false, warnings = warnings.toList(),
    )

    @Test
    fun theFirstWarningShowsWithTheCountOfTheOthers() {
        assertNull(boardDisruption(listOf(run(), run())))
        assertEquals("Bauarbeiten" to 0, boardDisruption(listOf(run("Bauarbeiten"), run(" Bauarbeiten "))))
        assertEquals("Bauarbeiten" to 1, boardDisruption(listOf(run(), run("Bauarbeiten"), run("Aufzug defekt", "Bauarbeiten"))))
    }
}
