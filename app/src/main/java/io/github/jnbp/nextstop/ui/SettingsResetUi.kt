package io.github.jnbp.nextstop.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.CompanionLayoutPrefs
import io.github.jnbp.nextstop.data.RealtimeOverlays
import io.github.jnbp.nextstop.data.SourceHealth
import io.github.jnbp.nextstop.data.UxPrefs
import io.github.jnbp.nextstop.ui.companion.CompanionLayout
import io.github.jnbp.nextstop.ui.theme.AppColors
import io.github.jnbp.nextstop.ui.theme.Appearance
import io.github.jnbp.nextstop.widget.WidgetUpdates

/*
 * "Alle Einstellungen zurücksetzen" at the bottom of the settings: after a dialog asks, every
 * setting goes back to its default (see AppPrefs.resetSettings and settingsKeysToReset);
 * favourites, places, routes, history and access keys stay; the data sources and the own server
 * too, unless the dialog's checkbox includes them. What runs follows at once: the
 * settings held process-wide are set anew here, the ones AppRoot holds read again when
 * [SettingsReset.generation] moves, and the settings page builds its rows afresh.
 */

/** The reset of all settings and its counter, read by AppRoot and the settings page. */
object SettingsReset {
    /** Moves by one with every reset; 0 until the first one in this process. */
    var generation by mutableIntStateOf(0)
        private set

    /**
     * Resets the stored settings and brings everything that runs to the defaults; with
     * [withSources] the data sources and the own server as well (never the access keys).
     */
    fun resetAll(context: Context, withSources: Boolean = false) {
        val app = context.applicationContext
        val prefs = AppPrefs(app)
        prefs.resetSettings(withSources)
        if (withSources) {
            // The realtime overlays as every request reads them, and every backend gets a fresh
            // chance; the source choice and the own server AppRoot reads again (generation).
            RealtimeOverlays.disabled = prefs.overlaysDisabled
            SourceHealth.shared.reset()
        }
        val ux = UxPrefs(app)
        // The settings held process-wide: each takes its default again (and stores it, as it is).
        Appearance.changeColorChoice(app, prefs.colorChoice)
        Appearance.changeDarkChoice(app, prefs.darkChoice)
        Appearance.changeAccent(app, prefs.accentColor)
        Appearance.changeMapStyle(app, prefs.mapStyle)
        Appearance.changeMapStyleAutoLight(app, prefs.mapStyleAutoLight)
        Appearance.changeMapStyleAutoDark(app, prefs.mapStyleAutoDark)
        Appearance.changeVehicleDirection(app, prefs.vehicleDirection)
        Appearance.changeNotificationLook(app, prefs.notificationLook)
        Appearance.changeMapVehicles(app, prefs.mapVehicles)
        HapticSetting.update(app, ux.haptics)
        SunSideSetting.update(app, ux.sunSide)
        // The developer options are locked again: no forced "Test" chips until the next start.
        SunSideSetting.updateTest(app, false)
        BatterySaver.change(app, ux.batterySaver)
        BatterySaver.changeLevel(app, ux.batterySaverLevel)
        StopNameSetting.update(app, prefs.stopNames)
        StationDetailSetting.update(app, prefs.stationDetails)
        EntranceSetting.update(app, EntranceMode.of(prefs.entranceMode))
        MapNoticeSetting.update(app, prefs.mapNotices)
        NightLineSetting.update(app, prefs.nightLinesOnlyAtNight)
        // rv145: "Nach Updates suchen" (GitHub build) back to on.
        io.github.jnbp.nextstop.update.UpdateCheckSetting.reload(app)
        WalkMapSetting.update(app, prefs.walkMapsMode)
        VehicleHintSetting.update(app, prefs.vehicleHint)
        ApproachSetting.update(app, prefs.showApproaches)
        StartFromSetting.update(app, prefs.startFrom)
        PreselectStopSetting.update(app, prefs.preselectStop)
        ChartShortLegsSetting.update(app, prefs.chartShortLegs)
        DetailStyleSetting.change(app, DetailStyle.fromStored(null))
        val companion = CompanionLayoutPrefs(app)
        CompanionLayout.change(app, companion.mode)
        CompanionLayout.changePickers(app, companion.pickers)
        trainFormationOn.value = prefs.trainFormation
        // The buffers of the transfer rating and the walking pace, as every search reads them.
        prefs.applyRatingSettings()
        // rv134: "Frühere Verbindungen zeigen" as the chart and the search read it.
        hurryEarlierAfterReset(prefs)
        // The notification of a trip and the widgets show times and colours as well.
        refreshTripNotification(app)
        WidgetUpdates.redrawAll(app)
        generation++
    }
}

/** The last group of the settings: one row that asks, then resets every setting. */
@Composable
internal fun SettingsResetGroup() {
    var asking by remember { mutableStateOf(false) }
    // "Datenquellen und eigenen Server auch zurücksetzen": off each time the dialog opens.
    var withSources by remember(asking) { mutableStateOf(false) }
    val ticks = rememberTicks()
    SettingsGroup(label = stringResource(R.string.r36set_reset_group)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(groupShape(0, 0))
                .background(AppColors.Card)
                .settingAnchor(stringResource(R.string.r36set_reset_title))
                .clickable(role = Role.Button) { asking = true }
                .defaultMinSize(minHeight = 56.dp)
                .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingText(
                title = stringResource(R.string.r36set_reset_title),
                text = stringResource(R.string.r36set_reset_text),
                modifier = Modifier.weight(1f),
            )
        }
    }
    if (asking) {
        val context = LocalContext.current
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(text = stringResource(R.string.r36set_reset_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(text = stringResource(R.string.r36set_reset_confirm))
                    // The whole row is the checkbox: one touch target, read as one.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .toggleable(value = withSources, role = Role.Checkbox) { withSources = it },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Checkbox(checked = withSources, onCheckedChange = null, modifier = Modifier.minimumInteractiveComponentSize())
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = stringResource(R.string.r36reset_sources), fontSize = 15.sp)
                            Text(
                                text = stringResource(R.string.r36reset_sources_hint),
                                color = AppColors.Muted,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = false
                        ticks.tick()
                        SettingsReset.resetAll(context, withSources)
                    },
                ) { Text(text = stringResource(R.string.r36set_reset_yes)) }
            },
            dismissButton = {
                TextButton(onClick = { asking = false }) { Text(text = stringResource(R.string.cancel)) }
            },
        )
    }
}
