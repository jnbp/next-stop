package io.github.jnbp.nextstop.ui

import java.io.File
import org.junit.Test

/**
 * r66: the analysis of a run of the selection check, from Gradle: "./gradlew :app:testPlayDebugUnitTest
 * --tests '*SelectionCheckRunTest' -Pnextstop.selection.dir=app/build/ui-walkthrough/selection"
 * writes selection-check.md into that folder (docs/ui-walkthrough.md). Without the property it
 * does nothing. It never fails on what it finds: the report says it.
 */
class SelectionCheckRunTest {
    @Test
    fun writesTheReport() {
        val dir = System.getProperty("nextstop.selection.dir")?.let { File(it) }
        if (dir == null || !dir.isDirectory) return
        val report = SelectionCheck.report(dir)
        File(dir, "selection-check.md").writeText(report)
        println(report.lineSequence().take(6).joinToString("\n"))
    }
}
