package io.github.jnbp.nextstop.data

import java.io.File
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv95: which ways Plan B shows under a change, and how its folded row fits one line. Made-up stops only. */
class PlanBShownTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T10:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)

    private fun ride(line: String, leaves: Long, arrives: Long) =
        Leg(line, "suburban", false, "Stop D", "Stop Z", at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false, tripId = "$line@$leaves")

    // The plan arrives at 10:30; [delta] against it.
    private fun way(line: String, delta: Long, level: TransferComfort = TransferComfort.Relaxed, second: String? = null): PlanBOption {
        val legs = if (second == null) listOf(ride(line, 15 + delta, 30 + delta)) else listOf(ride(line, 15 + delta, 22 + delta), ride(second, 24 + delta, 30 + delta))
        val journey = Journey(legs)
        return PlanBOption("$line$second$delta", journey, journey, 1, null, PlanBSource.OtherWay, delta, level)
    }

    private fun shown(vararg options: PlanBOption, plan: String? = "S1", level: TransferComfort? = TransferComfort.Normal) =
        planBShown(options.sortedBy { it.deltaMinutes }, plan, level).map { it.key }

    @Test
    fun soonerAndSameArrivalWaysAreAllShown() {
        val keys = shown(way("S7", -7), way("S5", -3), way("U8", 0), way("S9", -1))
        assertEquals(listOf("S7null-7", "S5null-3", "S9null-1", "U8null0"), keys)
    }

    @Test
    fun laterWaysOnlyWhileTheyAddSomethingAndAtMostTwo() {
        // The owner's case: one sooner way, then the same relaxed line later and later.
        val keys = shown(way("S7", -7), way("S7", 6), way("S7", 13), way("S7", 20))
        assertEquals(listOf("S7null-7"), keys)
        // Other routes add something, but never more than two later ones.
        val more = shown(way("S7", -7), way("U8", 6), way("M4", 13), way("S5", 20))
        assertEquals(listOf("S7null-7", "U8null6", "M4null13"), more)
        // The plan's own line later adds nothing unless its change is easier than the plan's.
        assertEquals(listOf("S7null-2"), shown(way("S7", -2), way("S1", 10, TransferComfort.Normal)))
        assertEquals(listOf("S7null-2", "S1null10"), shown(way("S7", -2, TransferComfort.Risky), way("S1", 10, TransferComfort.Relaxed)))
    }

    @Test
    fun laterThanHalfAnHourOnlyWhereNothingBetterIsThere() {
        assertEquals(listOf("S7null-2"), shown(way("S7", -2), way("U8", 35)))
        // Nothing sooner, nothing within half an hour: the soonest later one still shows, the far ones after it do not.
        assertEquals(listOf("U8null35"), shown(way("U8", 35), way("S5", 50), plan = null, level = null))
        // A later way on the plan's route is shown where it is all there is.
        assertEquals(listOf("S1null12"), shown(way("S1", 12, TransferComfort.Normal)))
        assertEquals(PLAN_B_LATER_MAX, 2)
        assertEquals(PLAN_B_LATER_MINUTES, 30L)
    }

    @Test
    fun theFoldedRowCountsWhatIsShownAndItsBestIsAmongThem() {
        val all = listOf(way("S7", -7), way("S7", 6), way("S7", 13), way("U8", 20)).sortedBy { it.deltaMinutes }
        val inline = planBShown(all, "S1", TransferComfort.Normal)
        val summary = planBSummary(inline)!!
        assertEquals(inline.size, summary.count)
        assertEquals(-7L, summary.bestDeltaMinutes)
        assertTrue(inline.size <= PLAN_B_INLINE)
        // Many sooner ways are capped at the inline limit.
        val many = (1..9).map { way("X$it", -it.toLong()) }.sortedBy { it.deltaMinutes }
        assertEquals(PLAN_B_INLINE, planBShown(many).size)
    }

    @Test
    fun theCountGoesBeforeTheGainIsCut() {
        assertEquals(PlanBHeadFit.Both, planBHeadFit(available = 200f, bothWidth = 180f))
        assertEquals(PlanBHeadFit.Both, planBHeadFit(available = 180f, bothWidth = 180f))
        assertEquals(PlanBHeadFit.GainOnly, planBHeadFit(available = 150f, bothWidth = 180f))
        assertEquals("5 Wege · bis 7′ früher", planBHeadDetail("5 Wege", "bis 7′ früher", PlanBHeadFit.Both))
        assertEquals("bis 7′ früher", planBHeadDetail("5 Wege", "bis 7′ früher", PlanBHeadFit.GainOnly))
    }

    /** The words of the folded row stay short in both languages: "Plan B · 12 Wege · bis 15′ früher" at most. */
    @Test
    fun theFoldedWordsAreShortInGermanAndEnglish() {
        for (folder in listOf("values", "values-de")) {
            val xml = listOf(File("app/src/main/res/$folder/strings_rv95p.xml"), File("src/main/res/$folder/strings_rv95p.xml")).first { it.isFile }.readText()
            fun string(name: String) = Regex("<string name=\"$name\">([^<]*)</string>").find(xml)!!.groupValues[1]
            val ways = Regex("<item quantity=\"other\">([^<]*)</item>").find(xml)!!.groupValues[1].replace("%d", "12")
            for (gain in listOf("rv95_gain_earlier", "rv95_gain_same", "rv95_gain_later")) {
                val line = "Plan B · $ways · " + string(gain).replace("%d", "15")
                // About 36 characters fit beside the arrow in the card on a 360 dp phone at 13 sp (Plan B bold, 14 sp).
                assertTrue("$folder: $line", line.length <= 36)
            }
        }
    }

    /**
     * rv124 (design A): the age sits at the right of the head row ("vor 59 s", 12 sp, the refresh
     * mark beside it) and is laid out before the words, so where the head is narrow the count goes
     * first (planBHeadFit gets what is left). With the count gone, the gain and an age in seconds
     * still fit beside the arrow on a 360 dp phone in both languages (same budget as above: about
     * 36 characters at 13 sp; the age counts 12/13 of a character each, the mark about two).
     */
    @Test
    fun theGainAndTheAgeFitWhereTheCountGoes() {
        for (folder in listOf("values", "values-de")) {
            val xml = listOf(File("app/src/main/res/$folder/strings_rv95p.xml"), File("src/main/res/$folder/strings_rv95p.xml")).first { it.isFile }.readText()
            val fresh = listOf(File("app/src/main/res/$folder/strings_rv112fresh.xml"), File("src/main/res/$folder/strings_rv112fresh.xml")).first { it.isFile }.readText()
            fun string(text: String, name: String) = Regex("<string name=\"$name\">([^<]*)</string>").find(text)!!.groupValues[1]
            val age = string(fresh, "rv112_fresh_short_seconds").replace("%1\$d", "59")
            assertTrue("$folder: $age", age.length <= 9)
            for (gain in listOf("rv95_gain_earlier", "rv95_gain_same", "rv95_gain_later")) {
                val words = "Plan B · " + string(xml, gain).replace("%d", "15")
                val budget = words.length + age.length * 12.0 / 13.0 + 2.0
                assertTrue("$folder: $words + $age = $budget", budget <= 36.0)
                // The full line with the count is not promised beside the age: planBHeadFit drops the count first.
                assertEquals(PlanBHeadFit.GainOnly, planBHeadFit(available = 100f, bothWidth = 150f))
            }
        }
    }

    /** rv95 review: the edges of [planBShown]. */
    @Test
    fun edgesNoWaysTiesAndASameArrivalAsTheOnlyBetterOne() {
        // No way at all: nothing, and the folded row has no numbers.
        assertEquals(emptyList<String>(), shown())
        assertEquals(null, planBSummary(planBShown(emptyList())))
        // Two ways at the same arrival on other routes: both, the one with fewer rides first.
        assertEquals(listOf("U8null0", "S5M4-0"), shown(way("S5", 0, second = "M4").let { PlanBOption("S5M4-0", it.whole, it.rest, 1, null, PlanBSource.OtherWay, 0, TransferComfort.Relaxed) }, way("U8", 0)))
        // A way at the same arrival counts as something better: a way more than half an hour later is then left out.
        assertEquals(listOf("U8null0"), shown(way("U8", 0), way("S5", 40)))
        // The same arrival on the plan's own route (another run of it) is still shown: it is no later.
        assertEquals(listOf("S1null0"), shown(way("S1", 0, TransferComfort.Normal)))
        // Only later ways, all on the plan's route and no easier: the soonest one alone.
        assertEquals(listOf("S1null8"), shown(way("S1", 8, TransferComfort.Normal), way("S1", 18, TransferComfort.Normal)))
    }
}
