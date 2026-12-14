package io.github.jnbp.nextstop.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv86: the selection check (part 2 of the UI walkthrough) has a time limit of its own (30 min) and
 * runs only its own steps. The steps that part 1 got since (rv81 the live trip, rv83 the regions and
 * the setup's map, the "here" line, a far main station) must stay out of it, or its pairs no longer
 * fit. Read from the source of the walkthrough (androidTest, which the unit tests cannot run).
 */
class WalkthroughSelectionStepsTest {
    private val path = "src/androidTest/java/io/github/jnbp/nextstop/walkthrough/UiWalkthroughTest.kt"

    private fun source(): String? = listOf(File(path), File("app/$path")).firstOrNull { it.isFile }?.readText()

    /** The body of `fun [name]()`: from its line to the next function of the class. */
    private fun body(text: String, name: String): String {
        val start = text.indexOf("fun $name()")
        assertTrue("no fun $name() in the walkthrough", start >= 0)
        val end = Regex("\n    (private )?fun ").find(text, start + 1)?.range?.first ?: text.length
        return text.substring(start, end)
    }

    private val partOneOnly = listOf(
        "regionUpgrade()", "setupRegion()", "liveTripCorrections()", "openRegions()", "unfoldCountry()", "unfoldOperators()",
        "unfoldCountedCountry()", "closeRegions()", "hereCard()", "farMainStation()", "openJourney()", "lineRoute()", "openSettings()",
        // rv90: Plan B under a change of the journey page (before, the chips "Anschluss" and "Andere Wege").
        "changePlanB()",
    )

    @Test
    fun theSelectionCheckRunsNoneOfThePartOneSteps() {
        val text = source() ?: return
        val walk = body(text, "walkSteps")
        val selection = body(text, "selectionCheck")
        for (call in partOneOnly) {
            assertTrue("$call is no step of part 1 any more: update this list", call in walk)
            assertTrue("$call runs in the selection check, whose 30 min do not hold it", call !in selection)
        }
        // Its own steps, as before.
        for (call in listOf("prepare()", "launch()", "ensureBerlin()", "selectionSearch(pair)", "selectionLevels(pair, held)", "selectionLater(pair, held.first())")) {
            assertTrue("$call missing in the selection check", call in selection)
        }
    }
}
