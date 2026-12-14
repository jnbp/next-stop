package io.github.jnbp.nextstop.ui

import androidx.compose.ui.graphics.Color
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv171: the pill of "Every minute counts" wears the rim of its neighbours in the chip row. */
class EveryMinuteRimTest {
    private val rim = Color(0x33FFFFFF)
    private val blue = Color(0xFF1B4FD8)

    @Test
    fun offTakesTheGlassRimOfTheRow() {
        assertEquals(rim, everyMinuteRim(active = false, offRim = rim, onRim = blue))
    }

    @Test
    fun onTurnsTheRimBlue() {
        assertEquals(blue, everyMinuteRim(active = true, offRim = rim, onRim = blue))
    }

    @Test
    fun thePillDrawsItsRimLikeTheOtherChips() {
        val source = listOf("src/main/java", "app/src/main/java")
            .map { File(it, "io/github/jnbp/nextstop/ui/Components.kt") }
            .first { it.exists() }
            .readText()
        val pill = source.substringAfter("fun EveryMinuteChip(").substringBefore("private val EVERY_MINUTE_TRACK_WIDTH")
        assertTrue("the pill has a 1 dp rim", pill.contains(".border(1.dp, rim, shape)"))
        assertTrue("its rim is the glass rim of the row", pill.contains("glassRim()"))
    }
}
