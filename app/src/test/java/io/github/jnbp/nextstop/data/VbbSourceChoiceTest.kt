package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The official VBB API among the data sources: an access id for the VBB's demo system changes
 * nothing until the switch "VBB (offiziell, Testsystem)" is on, and the id is in no text of the choice.
 */
class VbbSourceChoiceTest {
    @Test
    fun theDemoSystemAnswersOnlyOnceSwitchedOn() {
        assertTrue(isVbbTestSystem(VbbHafasSource.TEST_URL))
        assertFalse(isVbbTestSystem(VbbHafasSource.PRODUCTION_URL))
        assertFalse(isVbbTestSystem("https://fahrinfo.vbb.de/restproxy/latest"))
        // A built-in id for the demo system changes nothing by itself: the sources in use stay as they were.
        val withId = SourceChoice(builtInVbbAccessId = ID, vbbBaseUrl = VbbHafasSource.TEST_URL)
        assertFalse(withId.configured(Backend.Vbb))
        assertEquals(SourceChoice().inUse, withId.inUse)
        assertTrue(withId.copy(vbbTestOn = true).configured(Backend.Vbb))
        assertEquals(Backend.Vbb, withId.copy(vbbTestOn = true).inUse.first())
        // The production system needs no switch, and the switch is nothing without an id.
        assertTrue(SourceChoice(builtInVbbAccessId = ID, vbbBaseUrl = VbbHafasSource.PRODUCTION_URL).configured(Backend.Vbb))
        assertFalse(SourceChoice(vbbBaseUrl = VbbHafasSource.TEST_URL, vbbTestOn = true).configured(Backend.Vbb))
    }

    @Test
    fun theChoiceNeverPrintsTheId() {
        assertFalse(ID in SourceChoice(builtInVbbAccessId = ID, vbbBaseUrl = VbbHafasSource.TEST_URL, vbbTestOn = true).toString())
        assertFalse(ID in SourceChoice(vbbAccessId = ID).toString())
    }

    private companion object {
        // Made up; no access id of anyone.
        const val ID = "made-up-test-id-0000"
    }
}
