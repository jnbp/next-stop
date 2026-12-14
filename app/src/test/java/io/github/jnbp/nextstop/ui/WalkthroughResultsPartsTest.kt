package io.github.jnbp.nextstop.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv98: a UI walkthrough run after a selection check removed the folder "selection" of
 * app/build/ui-walkthrough (collectUiWalkthrough was a Sync, which deletes whatever the new run did
 * not bring). Each part now empties only its own results, in Gradle and on the device. Read from
 * the build script and the walkthrough's source (neither runs in the unit tests).
 */
class WalkthroughResultsPartsTest {
    // From the root of the project first (it has a build.gradle.kts of its own), else from app/ (Gradle).
    private fun read(path: String): String? = listOf(File("app/$path"), File(path)).firstOrNull { it.isFile }?.readText()

    /** The text of the block that starts at [start], up to its closing brace at the start of a line. */
    private fun block(text: String, start: String): String {
        val from = text.indexOf(start)
        assertTrue("no \"$start\"", from >= 0)
        val end = text.indexOf("\n}\n", from)
        return text.substring(from, if (end < 0) text.length else end)
    }

    @Test
    fun theCollectionEmptiesOnlyThePartOfItsRun() {
        val script = read("build.gradle.kts") ?: return
        assertFalse("a Sync removes the other part's results", "tasks.register<Sync>(\"collectUiWalkthrough\")" in script)
        val task = block(script, "tasks.register<Copy>(\"collectUiWalkthrough\")")
        // The selection check empties its folder, the walkthrough only the files at the top.
        assertTrue(Regex("""if \(selection\) \{\s*root\.resolve\("selection"\)\.deleteRecursively\(\)""").containsMatchIn(task))
        assertTrue("root.listFiles()?.filter { it.isFile }" in task)
        assertFalse("the whole folder is emptied", Regex("""root\.deleteRecursively\(\)""").containsMatchIn(task))
        // Only the files of its own part are copied.
        assertTrue(Regex("""if \(inSelection != selection\) \{\s*exclude\(\)""").containsMatchIn(task))
        // The part comes from the same property that picks the test.
        assertTrue("val uiWalkthroughSelection = providers.gradleProperty(\"nextstop.walkthrough\").orNull == \"selection\"" in script)
    }

    @Test
    fun onTheDeviceTheSelectionCheckLeavesTheWalkthroughsFiles() {
        val source = read("src/androidTest/java/io/github/jnbp/nextstop/walkthrough/UiWalkthroughTest.kt") ?: return
        assertTrue("dir = File(outputDir(clean = false), \"selection\")" in source)
        assertTrue("if (clean) folder.listFiles()" in source)
    }
}
