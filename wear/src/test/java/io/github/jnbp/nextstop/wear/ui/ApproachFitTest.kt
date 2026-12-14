package io.github.jnbp.nextstop.wear.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r58watch: the way to a ride with the line "→ Wittenau" on round screens, by the rule of the
 * page itself (planFit). The heights are the nominal ones of the page's lines in dp at font
 * scale 1 (Wear Material 3: labelMedium 18, labelSmall 16, bodySmall 14, the platform 26 × 0.72;
 * the phase button 18 + 2 + 8, the walk pill 18 + 6 + 2, the car strip 18 + 2), the band the
 * page's own clearances (34 at the top, 22 at the foot), its lines 2 apart, 14 inside the edge.
 */
class ApproachFitTest {
    // The priorities of TripCompanion (PRIORITY_CHIP, _RATING, _LINE, _DIRECTION, the platform, _FROM, _WALK, _BOARD_ROW).
    private val chip = 92; private val rating = 91; private val line = 85; private val direction = 84
    private val from = 45; private val walk = 64; private val board = 81

    private fun kept(diameter: Float, lines: List<Pair<Int, Float>>): List<Int> = planFit(
        priorities = lines.map { it.first },
        heightAt = { index, _ -> lines[index].second },
        spacing = 2f, top = 34f, bottom = diameter - 22f,
        screenWidth = diameter, screenHeight = diameter, round = true, edge = 14f, maxWidth = diameter - 48f,
    ).kept.map { lines[it].first }

    private val change = listOf(chip to 28f, rating to 18f, line to 19f, direction to 14f, FIT_MUST to 19f, from to 16f, walk to 26f, board to 20f)

    @Test
    fun theDirectionStaysOnEveryRoundScreen() {
        for (diameter in listOf(192f, 204f, 213f, 225f)) {
            assertTrue("$diameter", direction in kept(diameter, change))
            assertTrue("$diameter", direction in kept(diameter, change.filter { it.first != board }))
        }
    }

    @Test
    fun onTheSmallestScreenTheWalkAndTheOriginGoBeforeIt() {
        assertEquals(listOf(chip, rating, line, direction, FIT_MUST, board), kept(192f, change))
        // Without the car strip the walk with its map stays, as before the line was added.
        assertEquals(listOf(chip, rating, line, direction, FIT_MUST, walk), kept(192f, change.filter { it.first != board }))
    }

    @Test
    fun aBigRoundScreenKeepsEverythingButTheOrigin() {
        assertEquals(listOf(chip, rating, line, direction, FIT_MUST, walk, board), kept(225f, change))
    }

    @Test
    fun theLineIsAsWideAsTheScreenAllowsWhereItStands() {
        val plan = planFit(
            priorities = change.map { it.first }, heightAt = { index, _ -> change[index].second },
            spacing = 2f, top = 34f, bottom = 192f - 22f, screenWidth = 192f, screenHeight = 192f, round = true, edge = 14f, maxWidth = 192f - 48f,
        )
        val at = plan.kept.indexOfFirst { change[it].first == direction }
        // 144 dp on a 192 dp screen: the page's margins cap it, not the circle (it stands near the middle).
        assertEquals(144f, plan.widths[at], 0.01f)
    }
}
