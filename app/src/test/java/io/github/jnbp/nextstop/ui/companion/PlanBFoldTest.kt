package io.github.jnbp.nextstop.ui.companion

import io.github.jnbp.nextstop.data.PickerMode
import io.github.jnbp.nextstop.data.pickersAfterFoldedDefault
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * rv132 (the owner on a live trip, 11.12.: Plan B under "Umstieg · 7′" was unfolded by itself): Plan B
 * in the Live-Fahrt follows "Anschluss unterwegs wählen", whose default is now "Immer eingeklappt":
 * folded until opened by hand. Before, the default "Nur nächstes ausgeklappt" (#203) unfolded the
 * change ahead of every trip; whoever chooses it still gets that.
 */
class PlanBFoldTest {
    @Test
    fun byDefaultTheChangeAheadIsFolded() {
        assertEquals(PickerMode.Folded, PickerMode.fromStored(null))
        assertEquals(PickerShow.Link, planBShow(keepLegs = 2, over = false, active = 2, open = null, mode = PickerMode.fromStored(null)))
        assertEquals(PickerShow.Link, planBShow(keepLegs = 2, over = false, active = 2, open = null))
    }

    @Test
    fun nextOpenChosenOpensTheNextChangeUntilFoldedByHand() {
        assertEquals(PickerShow.Open, planBShow(keepLegs = 2, over = false, active = 2, open = null, mode = PickerMode.NextOpen))
        assertEquals(PickerShow.Link, planBShow(keepLegs = 4, over = false, active = 2, open = null, mode = PickerMode.NextOpen))
        assertEquals(PickerShow.Link, planBShow(keepLegs = 2, over = false, active = 2, open = null, mode = PickerMode.NextOpen, folded = 2))
        assertEquals(PickerShow.Open, planBShow(keepLegs = 2, over = false, active = 2, open = null, mode = PickerMode.AllOpen))
    }

    @Test
    fun openedByHandOrByTheBarItIsOpenUntilFoldedAgain() {
        // A tap on its head, "Anschluss verpasst" and "Anderen Anschluss wählen" all call CompanionOffers.choose.
        assertEquals(PickerShow.Open, planBShow(keepLegs = 2, over = false, active = 2, open = 2))
        assertEquals(PickerShow.Link, planBShow(keepLegs = 4, over = false, active = 2, open = 2))
        assertEquals(PickerShow.None, planBShow(keepLegs = 2, over = true, active = 2, open = 2))
    }

    @Test
    fun theOldDefaultStoredTurnsIntoTheNewOneChoicesStay() {
        // Nothing stored, or the old default (also written by a reset): the new default.
        assertEquals(null, pickersAfterFoldedDefault(null))
        assertEquals(null, pickersAfterFoldedDefault("NextOpen"))
        assertEquals(PickerMode.Folded, PickerMode.fromStored(pickersAfterFoldedDefault("NextOpen")))
        // Chosen by hand: kept.
        assertEquals("AllOpen", pickersAfterFoldedDefault("AllOpen"))
        assertEquals("Folded", pickersAfterFoldedDefault("Folded"))
    }
}
