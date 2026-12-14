package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r38wlist: the line band of a result card never cuts a badge ("ICE 373" clipped, "IC" cut). */
class BandFitTest {
    private val plus = { n: Int -> if (n < 10) 24f else 30f }
    private fun ride(share: Float, full: Float, short: Float? = null, far: Boolean = false) = BandLeg(share, full, short, far)
    private fun walk(share: Float) = BandLeg(share, null)

    @Test
    fun trainsDropToTheirCategory() {
        assertEquals("ICE", badgeCategory("ICE 373", "express"))
        assertEquals("IC", badgeCategory("IC 2041", "express"))
        assertEquals("RE", badgeCategory("RE 1", "regional"))
        assertEquals("FLX", badgeCategory("FLX 30", "express"))
        assertNull(badgeCategory("FEX", "regional"))
        assertNull(badgeCategory("M48", "bus"))
        assertNull(badgeCategory("S5", "suburban"))
        assertNull(badgeCategory(null, "express"))
    }

    @Test
    fun everythingAsItIsWhereItFits() {
        val legs = listOf(ride(0.3f, 20f), walk(0.1f), ride(0.6f, 40f, 22f, far = true))
        val fit = fitBand(legs, 200f, 2f, 4f, plus)
        assertEquals(3, fit.shown)
        assertEquals(0, fit.hidden)
        assertTrue(fit.shortened.isEmpty())
        assertEquals(200f, fit.widths.sum() + 2 * 2f, 0.01f)
        // Every pill at least its name.
        assertTrue(fit.widths[0] >= 20f && fit.widths[2] >= 40f)
    }

    @Test
    fun aShortShareNeverCutsTheName() {
        // The long ride's share alone would leave the short one 0.1 * 200 = 20 < 30.
        val legs = listOf(ride(0.1f, 30f), ride(0.9f, 20f))
        val fit = fitBand(legs, 200f, 2f, 4f, plus)
        assertTrue(fit.widths[0] >= 30f)
    }

    @Test
    fun longDistanceDropsToItsCategoryFirst() {
        // U9 S5 ICE 373 U2 10 on a narrow card: 20+20+46+20+20 + 4 gaps = 134 > 120.
        val legs = listOf(ride(0.2f, 20f), ride(0.2f, 20f), ride(0.2f, 46f, 24f, far = true), ride(0.2f, 20f), ride(0.2f, 20f))
        val fit = fitBand(legs, 120f, 2f, 4f, plus)
        assertEquals(setOf(2), fit.shortened)
        assertEquals(5, fit.shown)
        assertEquals(0, fit.hidden)
    }

    @Test
    fun regionalOnlyAfterLongDistance() {
        val legs = listOf(ride(0.5f, 30f, 18f), ride(0.5f, 46f, 24f, far = true))
        // 30 + 46 + 2 = 78 > 70; ICE alone saves 22: 54 fits, RE 1 keeps its number.
        assertEquals(setOf(1), fitBand(legs, 70f, 2f, 4f, plus).shortened)
        // 50: both drop (18 + 24 + 2 = 44).
        assertEquals(setOf(0, 1), fitBand(legs, 50f, 2f, 4f, plus).shortened)
    }

    @Test
    fun whatStillDoesNotFitBecomesPlusN() {
        val legs = listOf(ride(0.25f, 30f), walk(0.1f), ride(0.25f, 30f), walk(0.1f), ride(0.3f, 30f))
        // All: 30+4+30+4+30 + 4 gaps = 106 > 90. Two rides and "+1": 30+4+30 + 2 gaps + 24 + 2 = 94 > 90;
        // one ride and "+2": 30 + 2 + 24 = 56 fits; the walk after it is dropped.
        val fit = fitBand(legs, 90f, 2f, 4f, plus)
        assertEquals(1, fit.shown)
        assertEquals(2, fit.hidden)
        assertEquals(0f, fit.widths[1], 0f)
        assertEquals(90f - 24f - 2f, fit.widths[0], 0.01f)
    }

    @Test
    fun notOneRideFitsTheChipAlone() {
        val fit = fitBand(listOf(ride(1f, 80f)), 40f, 2f, 4f, plus)
        assertEquals(0, fit.shown)
        assertEquals(1, fit.hidden)
    }

    @Test
    fun walksOfNoShareAreNotDrawn() {
        val legs = listOf(walk(0f), ride(1f, 30f))
        val fit = fitBand(legs, 100f, 2f, 4f, plus)
        assertEquals(0f, fit.widths[0], 0f)
        assertEquals(100f, fit.widths[1], 0.01f)
    }
}
