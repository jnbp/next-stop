package io.github.jnbp.nextstop.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * r66: the captures of the selection check kept as fixtures (src/test/resources/selection-captures,
 * copied there by tools/selection_fixtures.sh) still pass every check of SelectionCheck with the
 * code as it is now: the selection of current, live data as regression tests. Without fixtures
 * there is nothing to check.
 */
class SelectionCaptureFixturesTest {
    /** The folder of the fixtures: from the class path (Gradle), else from the module or the repository folder. */
    private fun folder(): File? {
        javaClass.classLoader?.getResource("$FOLDER/README.md")?.let { url -> if (url.protocol == "file") return File(url.toURI()).parentFile }
        return listOf(File("src/test/resources/$FOLDER"), File("app/src/test/resources/$FOLDER")).firstOrNull { it.isDirectory }
    }

    /**
     * The selection of the code as it is now, made from the inputs of every fixture, passes every
     * check. A rule changed on purpose changes what the code shows (the replay of the capture as
     * it was is printed, not judged): the checks still hold, or the change broke one.
     */
    @Test
    fun theSelectionOfEveryFixturePassesTheSelectionCheck() {
        val dir = folder() ?: return
        val captures = SelectionCheck.read(dir)
        val now = captures.map { SelectionCheck.recaptured(it) }
        val violations = SelectionCheck.violations(now).map { it.file + " " + it.kind + ": " + it.text }
        assertEquals("of ${captures.size} captures in $dir", emptyList<String>(), violations)
        val changed = captures.flatMap { SelectionCheck.checkCapture(it) }.filter { it.kind == "replay" }
        if (changed.isNotEmpty()) println("SelectionCaptureFixturesTest: the code shows otherwise than when captured:\n" + changed.joinToString("\n") { it.file + ": " + it.text })
    }

    private companion object {
        const val FOLDER = "selection-captures"
    }
}
