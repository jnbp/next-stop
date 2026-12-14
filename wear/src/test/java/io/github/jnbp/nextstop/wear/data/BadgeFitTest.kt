package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Test

class BadgeFitTest {
    private val plus = { n: Int -> if (n < 10) 26f else 32f }

    @Test
    fun allBadgesShowWhenTheyFit() {
        assertEquals(3, badgesThatFit(listOf(30f, 30f, 30f), 100f, 2f, plus))
        assertEquals(0, badgesThatFit(emptyList(), 100f, 2f, plus))
    }

    @Test
    fun whatDoesNotFitBecomesPlusN() {
        // 30+2+30+2+30 = 94 > 90: two badges and "+1" (30+2+30+2+26 = 90) fit.
        assertEquals(2, badgesThatFit(listOf(30f, 30f, 30f), 90f, 2f, plus))
        // Wide badges (SEV, Flix): one and "+3".
        assertEquals(1, badgesThatFit(listOf(60f, 60f, 60f, 30f), 90f, 2f, plus))
        // Not even one beside the chip: the chip alone.
        assertEquals(0, badgesThatFit(listOf(80f, 30f), 90f, 2f, plus))
    }

    @Test
    fun theProductWordGoesLikeOnThePhone() {
        assertEquals("17", badgeLine("Tram 17"))
        assertEquals("M48", badgeLine("Bus M48"))
        assertEquals("62", badgeLine("Bus 62"))
        assertEquals("S1", badgeLine("S1"))
        assertEquals("Bus", badgeLine("Bus"))
        assertEquals("ICE 27", badgeLine("ICE 27"))
        assertEquals("Flix 260", badgeLine("FlixBus 260"))
    }
}
