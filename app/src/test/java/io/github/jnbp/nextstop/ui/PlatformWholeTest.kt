package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * rv132 (the walkthrough of 11.12., the sheet of the live trip: "Fußweg 9′ zu S+U Spandau, Gleis" with
 * a lone "2" on the next line): the word of a platform and its number never break apart.
 */
class PlatformWholeTest {
    @Test
    fun theWordAndTheNumberAreKeptTogether() {
        assertEquals("Gleis 2", platformWhole("Gleis 2"))
        assertEquals("Steig 13", platformWhole("Steig 13"))
        assertEquals("Pos. 11", platformWhole("Pos. 11"))
        assertFalse(platformWhole("Platform 103 a").contains(' '))
        assertEquals("2", platformWhole("2"))
    }

    @Test
    fun aLongFreeTextStillWraps() {
        // rv132 review: a provider's free text as platform is no word and number; one piece it would be cut.
        val long = "Bussteig vor dem Haupteingang"
        assertEquals(long, platformWhole(long))
    }
}
