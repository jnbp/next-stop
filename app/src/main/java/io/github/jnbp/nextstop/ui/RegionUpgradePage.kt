package io.github.jnbp.nextstop.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.RegionUpgrade
import io.github.jnbp.nextstop.data.regionUpgrade
import io.github.jnbp.nextstop.ui.theme.AppColors

/*
 * The step "Deine Region" once on its own screen after an update (rv69): those who finished the
 * setup when Berlin and the German states were built in never saw the step, and that data is a
 * download now. On the first start of a build that names a pack server, without a region on the
 * phone, the app shows the step's page (SetupRegionContent, with one line on what changed) in
 * its place, with the same two choices "Automatisch" (picked) and "Selbst auswählen" (rv70);
 * "Später" or "Weiter" (or Back) closes it for good. A region already on the phone
 * only marks it as seen. The rule: regionUpgrade (data/RegionSetup.kt). The list of the host is
 * asked for only while this screen is shown (SetupRegionContent), never for the decision.
 */
object RegionUpgradeState {
    /** True while the screen is shown in place of the app (MainActivity). */
    var open by mutableStateOf(false)

    private var decided = false

    /**
     * At the start of the app, once per process: whether the screen comes. Reads the preferences
     * and, only where they let it come, the note of the packs on the phone (a small file, no network).
     */
    fun decide(context: Context, prefs: AppPrefs) {
        if (decided) return
        decided = true
        val packServer = setupRegionsOn()
        // Without the file first: most starts end here.
        if (regionUpgrade(prefs.setupDone, prefs.regionStepSeen, packServer, regionOnPhone = false) == RegionUpgrade.None) return
        when (regionUpgrade(prefs.setupDone, prefs.regionStepSeen, packServer, regionOnPhone = RegionPacks.regionsOnPhone(context))) {
            RegionUpgrade.Show -> open = true
            RegionUpgrade.Settle -> prefs.regionStepSeen = true
            RegionUpgrade.None -> Unit
        }
    }
}

/** The screen: the page of the step on the ground of the setup; closing it marks the step as seen. */
@Composable
fun RegionUpgradePage() {
    val context = LocalContext.current
    val prefs = remember { AppPrefs(context) }
    fun close() {
        prefs.regionStepSeen = true
        RegionUpgradeState.open = false
    }
    BackHandler { close() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.PlainGround)
            .testTag(UiTags.REGION_UPGRADE)
            .systemBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        SetupRegionContent(active = true, onLater = ::close, upgrade = true)
    }
}
