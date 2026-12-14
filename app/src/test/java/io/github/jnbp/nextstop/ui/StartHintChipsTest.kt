package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.PlaceKind
import io.github.jnbp.nextstop.data.Stop
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** rv136: the chips of the hint under "Von": one tap sets the start and the hint goes. */
class StartHintChipsTest {
    private val stop = Stop(id = "stop-1", name = "Musterplatz (Berlin)", latitude = 52.5, longitude = 13.4, distanceMeters = 120)

    @After
    fun clear() {
        StartOpen.notice.value = null
    }

    private fun hint(taken: MutableList<String>, stop: Stop? = this.stop) =
        StartNotice.Far(stop = stop, takeStop = { taken += "stop" }, takeHere = { taken += "here" })

    @Test
    fun theStopChipTakesTheStopAndHidesTheHint() {
        val taken = mutableListOf<String>()
        val shown = hint(taken)
        StartOpen.notice.value = shown
        takeStartChip(shown, StartChip.Stop)
        assertEquals(listOf("stop"), taken)
        assertNull(StartOpen.notice.value)
    }

    @Test
    fun theLocationChipTakesTheOwnLocationAndHidesTheHint() {
        val taken = mutableListOf<String>()
        val shown = hint(taken, stop = null)
        StartOpen.notice.value = shown
        takeStartChip(shown, StartChip.Here)
        assertEquals(listOf("here"), taken)
        assertNull(StartOpen.notice.value)
    }

    @Test
    fun aTapOnAnOldHintLeavesANewerLineAlone() {
        val taken = mutableListOf<String>()
        val old = hint(taken)
        val newer = StartNotice.Reset {}
        StartOpen.notice.value = newer
        takeStartChip(old, StartChip.Here)
        assertEquals(listOf("here"), taken)
        assertSame(newer, StartOpen.notice.value)
    }

    @Test
    fun theCloseButtonHidesTheHintForThisVisit() {
        val taken = mutableListOf<String>()
        StartOpen.hintClosed = false
        StartOpen.notice.value = hint(taken)
        StartOpen.closeHint()
        assertNull(StartOpen.notice.value)
        assertEquals(emptyList<String>(), taken)
        org.junit.Assert.assertTrue(StartOpen.hintClosed)
        StartOpen.hintClosed = false
    }

    @Test
    fun myLocationIsTheCurrentLocationStartNotAnAddress() {
        val here = currentLocationStop("Aktueller Standort", 52.51 to 13.39)
        assertEquals(CURRENT_LOCATION_ID, here.id)
        assertEquals(PlaceKind.Address, here.kind)
        assertEquals(52.51 to 13.39, here.position)
        assertNull(here.distanceMeters)
    }
}
