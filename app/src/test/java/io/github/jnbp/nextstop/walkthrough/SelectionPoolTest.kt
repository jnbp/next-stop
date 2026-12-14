package io.github.jnbp.nextstop.walkthrough

import io.github.jnbp.nextstop.data.TransferComfort
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv115: how a run of the selection check picks its pairs (SelectionPool.kt, shared with the
 * walkthrough): the fixed eleven always, three of the pool by the date, the whole pool "wide".
 */
class SelectionPoolTest {
    private val planPath = "src/androidTest/java/io/github/jnbp/nextstop/walkthrough/SelectionCheckPlan.kt"

    /** The ids of the fixed pairs, read from the walkthrough's plan (androidTest, out of reach of the unit tests). */
    private fun fixedIds(): List<String> {
        val file = listOf(File(planPath), File("app/$planPath")).first { it.isFile }
        return Regex("""SelectionPair\("(\w+)"""").findAll(file.readText()).map { it.groupValues[1] }.toList()
    }

    private fun fixed(): List<SelectionPair> = fixedIds().map { SelectionPair(it, it, it, it, it, it) }

    private fun fixedHeld(index: Int): TransferComfort = TransferComfort.entries[index % TransferComfort.entries.size]

    @Test
    fun theFixedPairsStayAsTheyWere() {
        assertEquals(
            listOf("01direct", "02su", "03two", "04bustram", "05lowfreq", "06longdist", "11dresden", "07walk", "08ostkreuz", "09suburb", "10sev"),
            fixedIds(),
        )
    }

    @Test
    fun poolIdsAreStableNamesApartFromTheFixedOnes() {
        val ids = SELECTION_POOL.map { it.id }
        assertEquals(24, ids.size)
        assertEquals(ids.size, ids.toSet().size)
        for ((at, id) in ids.withIndex()) {
            assertTrue(id, Regex("""p\d\d[a-z0-9]+""").matches(id))
            assertEquals("numbered in order: $id", at + 1, id.substring(1, 3).toInt())
        }
        assertTrue(ids.none { it in fixedIds() })
        for (pair in SELECTION_POOL) {
            assertTrue("${pair.id}: the word is in the query", pair.fromQuery.contains(pair.fromWord, true) || pair.fromWord.split(' ').all { pair.fromQuery.contains(it, true) })
            assertTrue("${pair.id}: the word is in the query", pair.toQuery.contains(pair.toWord, true))
        }
        assertEquals(listOf("p20paris", "p21wien", "p22zurich", "p23tokyo", "p24nyc"), SELECTION_POOL.filter { it.world }.map { it.id })
    }

    @Test
    fun eightDaysInARowTakeTheWholePoolOnce() {
        val start = LocalDate.of(2026, 12, 11)
        val taken = (0L until 8L).flatMap { selectionPoolPick(start.plusDays(it)) }
        assertEquals((0 until 24).toList(), taken.sorted())
        // The ninth day starts over.
        assertEquals(selectionPoolPick(start), selectionPoolPick(start.plusDays(8)))
    }

    @Test
    fun aDayTakesOnePairOfEachGroup() {
        for (day in 0L until 8L) {
            val pick = selectionPoolPick(LocalDate.of(2026, 12, 1).plusDays(day))
            assertEquals(3, pick.size)
            assertEquals(listOf(0, 1, 2), pick.map { it / 8 })
        }
    }

    @Test
    fun noJumpAtNewYear() {
        val last = selectionPoolPick(LocalDate.of(2026, 12, 31)).first()
        val first = selectionPoolPick(LocalDate.of(2027, 1, 1)).first()
        assertEquals((last + 1) % 8, first)
    }

    @Test
    fun picksOfOtherSizes() {
        assertEquals(listOf(0, 1, 2, 3, 4), selectionPoolPick(LocalDate.of(2026, 1, 1), size = 5, count = 9))
        assertEquals(emptyList<Int>(), selectionPoolPick(LocalDate.of(2026, 1, 1), size = 0))
        // 25 pairs, 3 a day: a stride of 9, the last part short; still each once in 9 days.
        val taken = (0L until 9L).flatMap { selectionPoolPick(LocalDate.of(2026, 1, 1).plusDays(it), size = 25, count = 3) }
        assertEquals((0 until 25).toList(), taken.sorted())
    }

    @Test
    fun theLevelsHeldDifferWithinADayAndEvenOutOverThePool() {
        for (day in 0L until 8L) {
            val levels = selectionPoolPick(LocalDate.of(2026, 12, 1).plusDays(day)).map { poolHeldLevel(it) }
            assertEquals(levels.toString(), 3, levels.toSet().size)
        }
        val counts = SELECTION_POOL.indices.groupingBy { poolHeldLevel(it) }.eachCount()
        assertEquals(TransferComfort.entries.associateWith { 6 }, counts)
        // Always the same for a pair.
        assertEquals(poolHeldLevel(19), poolHeldLevel(19))
    }

    @Test
    fun choices() {
        assertTrue(selectionChoice(null) === SelectionChoice.Day)
        assertTrue(selectionChoice("") === SelectionChoice.Day)
        assertTrue(selectionChoice("day") === SelectionChoice.Day)
        assertTrue(selectionChoice("default") === SelectionChoice.Day)
        assertTrue(selectionChoice("wide") === SelectionChoice.Wide)
        assertTrue(selectionChoice(" Wide ") === SelectionChoice.Wide)
        assertTrue(selectionChoice("fixed") === SelectionChoice.Fixed)
        assertEquals(listOf("01direct", "p20paris"), (selectionChoice("pairs:01direct, p20paris,") as SelectionChoice.Pairs).ids)
        assertNull(selectionChoice("pairs:"))
        assertNull(selectionChoice("pairs: , "))
        assertNull(selectionChoice("all"))
        assertNull(selectionChoice("01direct"))
        // The older -Pnextstop.selection.pairs is the same as "pairs:"; named two ways it is refused.
        assertEquals(listOf("07walk", "p01spandau"), (selectionChoice(null, "07walk,p01spandau") as SelectionChoice.Pairs).ids)
        assertTrue(selectionChoice("wide", "") === SelectionChoice.Wide)
        assertNull(selectionChoice("wide", "07walk"))
        assertNull(selectionChoice("pairs:01direct", "07walk"))
    }

    @Test
    fun runsOfEachChoice() {
        val date = LocalDate.of(2026, 12, 11)
        val day = selectionRun(SelectionChoice.Day, date, fixed(), fixedHeld = ::fixedHeld)
        assertEquals("day", day.mode)
        assertEquals(14, day.pairs.size)
        assertEquals(fixedIds(), day.pairs.take(11).map { it.id })
        assertEquals(selectionPoolPick(date).map { SELECTION_POOL[it].id }, day.poolPick)
        assertEquals(day.poolPick, day.pairs.drop(11).map { it.id })
        // The fixed pairs hold their levels as before the pool.
        fixedIds().forEachIndexed { index, id -> assertEquals(fixedHeld(index), day.held[id]) }
        selectionPoolPick(date).forEach { assertEquals(poolHeldLevel(it), day.held[SELECTION_POOL[it].id]) }

        val wide = selectionRun(SelectionChoice.Wide, date, fixed(), fixedHeld = ::fixedHeld)
        assertEquals(35, wide.pairs.size)
        assertEquals(SELECTION_POOL.map { it.id }, wide.poolPick)

        val only = selectionRun(SelectionChoice.Fixed, date, fixed(), fixedHeld = ::fixedHeld)
        assertEquals(fixedIds(), only.pairs.map { it.id })
        assertEquals(emptyList<String>(), only.poolPick)

        // Named pairs in the order of the plan, each with its own level; ids that are no pair said.
        val named = selectionRun(SelectionChoice.Pairs(listOf("p20paris", "07walk", "nope")), date, fixed(), fixedHeld = ::fixedHeld)
        assertEquals(listOf("07walk", "p20paris"), named.pairs.map { it.id })
        assertEquals(fixedHeld(fixedIds().indexOf("07walk")), named.held["07walk"])
        assertEquals(poolHeldLevel(19), named.held["p20paris"])
        assertEquals(listOf("p20paris"), named.poolPick)
        assertEquals(listOf("nope"), named.unknown)
    }

    @Test
    fun limits() {
        val hard = 150 * 60_000L
        assertEquals(30 * 60_000L, selectionLimitMillis(11, false, hard))
        assertEquals(30 * 60_000L, selectionLimitMillis(5, false, hard))
        assertEquals(30 * 60_000L + 3 * 165_000L, selectionLimitMillis(14, false, hard))
        assertEquals(30 * 60_000L + 24 * 165_000L, selectionLimitMillis(35, false, hard))
        assertEquals(100 * 60_000L, selectionLimitMillis(11, true, hard))
        assertEquals(145 * 60_000L, selectionLimitMillis(35, true, hard))
    }
}
