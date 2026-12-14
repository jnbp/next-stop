package io.github.jnbp.nextstop.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import io.github.jnbp.nextstop.data.PlanBRowStyle
import io.github.jnbp.nextstop.data.planBRowStyleInUse

/** rv156: Plan B's list is compact rows, not the cards of the connections list. */
class PlanBCompactListTest {

    private fun source(path: String): String =
        listOf(File("app/src/main/java/io/github/jnbp/nextstop/$path"), File("src/main/java/io/github/jnbp/nextstop/$path"))
            .first { it.isFile }.readText()

    @Test
    fun `the plan's row is neutral, an earlier way green, a later one neutral`() {
        val marks = ChartMarks(
            notes = mapOf(
                "plan" to ChartMark("Dein Plan", ChartMarkTone.Now),
                "early" to ChartMark("8′ früher", ChartMarkTone.Sooner),
                "late" to ChartMark("3′ später", ChartMarkTone.Later),
            ),
            dashedId = "plan",
        )
        assertEquals(CompactPill.Plan, compactPill(marks, "plan"))
        assertEquals(CompactPill.Earlier, compactPill(marks, "early"))
        assertEquals(CompactPill.Other, compactPill(marks, "late"))
        assertEquals(CompactPill.Other, compactPill(marks, "unknown"))
    }

    @Test
    fun `Plan B's list draws compact rows, the connections list keeps its cards`() {
        val connections = source("ui/Connections.kt")
        val overview = connections.substringAfter("internal fun PlanBOverview(").substringBefore("\n}\n")
        assertTrue("PlanBOverview's list is the compact one", "PlanBCompactList(" in overview)
        assertFalse("PlanBOverview no longer draws the big cards", "JourneyList(" in overview)
        assertTrue("the connections list still draws its cards", Regex("""^\s+JourneyList\(""", RegexOption.MULTILINE).containsMatchIn(connections))
    }

    @Test
    fun `no text of a compact row is as big as the list's 22 sp times`() {
        val compact = listOf("ui/PlanBCompactList.kt", "ui/PlanBRowA.kt", "ui/PlanBRowC.kt", "ui/PlanBRowD.kt").joinToString("\n") { source(it) }
        val sizes = Regex("""fontSize = (\d+)\.sp""").findAll(compact).map { it.groupValues[1].toInt() }.toList()
        assertTrue(sizes.isNotEmpty())
        assertTrue("largest literal size ${sizes.max()}", sizes.max() <= COMPACT_TIME_SP)
        assertTrue(COMPACT_TIME_SP < 22)
        // The chips wrap, they are never cut: no Row of chips with a clip of its own width.
        assertTrue("the lines wrap in a FlowRow", "FlowRow(" in compact)
    }

    @Test
    fun `the take row opens under the picked row in the list, under the chart otherwise`() {
        val block = source("ui/companion/PlanBBlock.kt")
        assertTrue("pickedContent = { option -> PlanBPicked(option, onTake) }" in block)
        assertTrue("if (!listView) shown.firstOrNull { it.key == pickedKey }?.let { option -> PlanBPicked(option, onTake) }" in block)
    }

    @Test
    fun `a release build always shows form B, a debug build the one chosen for the test`() {
        for (stored in PlanBRowStyle.entries) {
            assertEquals(PlanBRowStyle.B, planBRowStyleInUse(debug = false, stored = stored))
            assertEquals(stored, planBRowStyleInUse(debug = true, stored = stored))
        }
    }

    @Test
    fun `the list takes its form only through planBRowStyleInUse with BuildConfig DEBUG, the test row only in debug`() {
        val compact = source("ui/PlanBCompactList.kt")
        assertTrue("planBRowStyleInUse(BuildConfig.DEBUG, AppPrefs(context).planBRowStyleTest)" in compact)
        val row = source("ui/companion/PlanBRowStyleTestRow.kt")
        assertTrue("internal val PLAN_B_ROW_TEST_SHOWN: Boolean get() = BuildConfig.DEBUG" in row)
        val settings = source("ui/companion/CompanionLayoutSettings.kt")
        assertTrue("if (PLAN_B_ROW_TEST_SHOWN) PlanBRowStyleTestRow(" in settings)
        // Nowhere else is the test row put in the settings, nor the stored test form read.
        val main = File(if (File("app/src/main/java").isDirectory) "app/src/main/java" else "src/main/java")
        val readers = main.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { ".planBRowStyleTest" in it.readText() || "PlanBRowStyleTestRow(" in it.readText() }
            .map { it.name }.toSet()
        assertEquals(setOf("PlanBCompactList.kt", "PlanBRowStyleTestRow.kt", "CompanionLayoutSettings.kt"), readers)
    }

    @Test
    fun `the shared axis of form C spans the first departure to the last arrival`() {
        val axis = CompactAxis(1000, 2000)
        assertEquals(0f, axis.at(500), 0f)
        assertEquals(0.5f, axis.at(1500), 0.0001f)
        assertEquals(1f, axis.at(2500), 0f)
        assertEquals(0f, CompactAxis(10, 10).at(10), 0f)
        assertEquals(60L, compactAxis(emptyList()).end - compactAxis(emptyList()).start)
    }
}
