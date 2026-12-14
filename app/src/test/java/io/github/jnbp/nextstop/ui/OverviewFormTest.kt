package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.PlanBForm
import io.github.jnbp.nextstop.data.PlanBView
import io.github.jnbp.nextstop.data.planBForm
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv151: list or chart, switched in the search options of the overview (rv154: with the row of the settings). */
class OverviewFormTest {
    private fun ui(name: String): String {
        val dir = listOf(File("app/src/main/java/io/github/jnbp/nextstop/ui"), File("src/main/java/io/github/jnbp/nextstop/ui")).first { it.isDirectory }
        return File(dir, name).readText()
    }

    @Test
    fun theToggleIsChartFirstListSecond() {
        assertEquals(0, OverviewForm.index(listView = false))
        assertEquals(1, OverviewForm.index(listView = true))
        assertEquals(false, OverviewForm.listPicked(0))
        assertEquals(true, OverviewForm.listPicked(1))
    }

    @Test
    fun planBAsTheOverviewFollowsTheSwitch() {
        var connectionsList = false
        assertEquals(PlanBForm.Columns, planBForm(PlanBView.AsConnections, connectionsList))
        connectionsList = OverviewForm.listPicked(1)
        assertEquals(PlanBForm.Cards, planBForm(PlanBView.AsConnections, connectionsList))
        // The other two forms do not follow it.
        assertEquals(PlanBForm.Cards, planBForm(PlanBView.List, false))
        assertEquals(PlanBForm.Columns, planBForm(PlanBView.Chart, true))
    }

    @Test
    fun theSwitchWritesTheOneSettingOfTheSettings() {
        val root = ui("AppRoot.kt")
        // The entry of the options and the settings both store connectionsList, nothing else.
        val sheetCall = root.substringAfter("SearchOptionsSheet(").substringBefore("\n        }\n")
        assertTrue(sheetCall.contains("onListView = { value ->"))
        assertTrue(sheetCall.contains("prefs.connectionsList = value"))
        assertEquals(2, Regex("""prefs\.connectionsList = value""").findAll(root).count())
        val sheet = ui("SearchOptionsSheet.kt")
        // rv154: the options show the very row of the settings, no entry of their own.
        assertTrue(sheet.contains("ConnectionsViewRow(shape = groupShape(0, 0), listView = listView, onListView = onListView)"))
        assertTrue(!sheet.contains("OverviewFormRow"))
        assertTrue(ui("OtherScreens.kt").contains("ConnectionsViewRow(shape = groupShape(3, SEARCH_LAST), listView = listView, onListView = onListView)"))
        assertTrue(!Regex("""connectionsList|AppPrefs\(.*\)\.connectionsList""").containsMatchIn(sheet))
    }

    @Test
    fun theOverviewChangesItsFormInOneAnimatedContent() {
        val connections = ui("Connections.kt")
        assertTrue(connections.contains("transitionSpec = { OverviewForm.transition(toList = targetState, animate = formAnimate) }"))
        assertTrue(connections.contains("label = \"overviewForm\""))
    }
}
