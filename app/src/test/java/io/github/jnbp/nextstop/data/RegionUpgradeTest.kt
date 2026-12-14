package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** rv69: the step "Deine Region" once for those who finished the setup before every region was a download. */
class RegionUpgradeTest {
    private fun decide(setupDone: Boolean = true, seen: Boolean = false, packServer: Boolean = true, regionOnPhone: Boolean = false) =
        regionUpgrade(setupDone = setupDone, regionStepSeen = seen, packServer = packServer, regionOnPhone = regionOnPhone)

    @Test
    fun anUpgraderWithoutARegionSeesTheStepOnce() {
        assertEquals(RegionUpgrade.Show, decide())
        // Closed once ("Später" or "Weiter"): never again.
        assertEquals(RegionUpgrade.None, decide(seen = true))
    }

    @Test
    fun aNewInstallSeesItOnlyInTheSetup() {
        // The setup is still to come: it has the step itself.
        assertEquals(RegionUpgrade.None, decide(setupDone = false))
        // Finished with the step in it (the setup marks it seen): not a second time.
        assertEquals(RegionUpgrade.None, decide(setupDone = true, seen = true))
    }

    @Test
    fun aBuildWithoutPackServerShowsNothingAndKeepsItForLater() {
        // Nothing to load: no screen, and nothing marked, so a build with a server still asks.
        assertEquals(RegionUpgrade.None, decide(packServer = false))
        assertEquals(RegionUpgrade.None, decide(packServer = false, regionOnPhone = true))
    }

    @Test
    fun aRegionAlreadyOnThePhoneSettlesItWithoutAScreen() {
        // A pack was loaded before (the card "Hier", the page "Regionen"): marked seen, nothing shown,
        // so deleting that pack later does not bring the screen.
        assertEquals(RegionUpgrade.Settle, decide(regionOnPhone = true))
        assertEquals(RegionUpgrade.None, decide(seen = true, regionOnPhone = true))
    }
}
