package io.github.jnbp.nextstop.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv103: the full-screen suggestion's status bar: dark icons over a light ground, light ones over a dark one (not the dialog's faint defaults). */
class DialogBarsTest {
    @Test
    fun darkIconsOverALightGroundLightOnesOverADarkOne() {
        assertTrue(darkBarIconsOver(Color(0xFFEFF0F5)))
        assertTrue(darkBarIconsOver(Color.White))
        assertFalse(darkBarIconsOver(Color(0xFF15171C)))
        assertFalse(darkBarIconsOver(Color.Black))
    }
}
