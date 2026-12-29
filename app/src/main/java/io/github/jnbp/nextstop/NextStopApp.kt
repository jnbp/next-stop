package io.github.jnbp.nextstop

import android.app.Application
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.BikePace
import io.github.jnbp.nextstop.data.ChangeRatings
import io.github.jnbp.nextstop.data.AppUserAgent
import io.github.jnbp.nextstop.data.PteEfa
import io.github.jnbp.nextstop.data.RealtimeOverlays
import io.github.jnbp.nextstop.data.TransitousSource
import io.github.jnbp.nextstop.data.TripProgressPin
import io.github.jnbp.nextstop.data.overlayUserAgent
import io.github.jnbp.nextstop.data.UxPrefs
import io.github.jnbp.nextstop.data.stepFreeSetting
import io.github.jnbp.nextstop.ui.AppVisibility
import io.github.jnbp.nextstop.ui.BatterySaver
import io.github.jnbp.nextstop.ui.DiagCapture
import io.github.jnbp.nextstop.ui.MapVehicleCache
import io.github.jnbp.nextstop.ui.SystemAnimation
import io.github.jnbp.nextstop.ui.TripState
import io.github.jnbp.nextstop.ui.PerfLab
import io.github.jnbp.nextstop.ui.PlannedTripAlarms
import io.github.jnbp.nextstop.ui.retireOldChannels
import io.github.jnbp.nextstop.ui.companion.CompanionLayout
import io.github.jnbp.nextstop.wear.WatchSettingKeys
import io.github.jnbp.nextstop.wear.WatchSettings
import io.github.jnbp.nextstop.wear.phoneLiftNoticesValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The process of the app: whatever starts it (the launcher, a widget, the trip service, the
 * bridge to the watch, a worker), the settings the rating of changes depends on are in use
 * from the start (see AppPrefs.applyRatingSettings), so phone and watch never rate the same
 * change differently because the app itself was not opened. The diagnostic log and the crash
 * handler are installed here too (see DiagCapture).
 */
class NextStopApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // The diagnostic log and the crash file first, so they see everything after (see DiagCapture).
        DiagCapture.install(this)
        // The system's animator duration scale for every page, also one opened without MainActivity.
        SystemAnimation.read(this)
        val prefs = AppPrefs(this)
        prefs.applyRatingSettings()
        // Unlocked developer options open the performance lab in every build.
        PerfLab.unlock(prefs.developerOptions)
        // The battery saver follows the system's from the start (see BatterySaver).
        BatterySaver.install(this)
        // The companion view (calm, with map, classic) and its remembered map button.
        CompanionLayout.install(this)
        // rv120: the notices the traveller acknowledged, for the app and the workers behind it alike.
        io.github.jnbp.nextstop.data.NoticeAcks.install(this)
        // The realtime overlays (see RealtimeOverlays): asked only while the app is in front or a
        // Live-Fahrt runs, with the sources switched on, the EFA servers of the library where included.
        AppUserAgent.value = TransitousSource.userAgent(this)
        RealtimeOverlays.userAgent = overlayUserAgent(AppUserAgent.value)
        RealtimeOverlays.disabled = prefs.overlaysDisabled
        RealtimeOverlays.allowed = { AppVisibility.visible.value || TripState.serviceRunning.value }
        RealtimeOverlays.efaClient = PteEfa::client
        val connectivity = getSystemService(android.net.ConnectivityManager::class.java)
        // The large feeds only over Wi-Fi (or a cable) that is not metered: no mobile data, also no unmetered plan.
        RealtimeOverlays.unmetered = {
            try {
                val capabilities = connectivity?.let { it.getNetworkCapabilities(it.activeNetwork) }
                connectivity?.isActiveNetworkMetered == false && capabilities != null &&
                    (
                        capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
                            capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
                        )
            } catch (e: SecurityException) {
                false
            }
        }
        // What the app downloads, counted by kind on the phone only (see NetCount): in the developer options and the bug report.
        io.github.jnbp.nextstop.data.NetCount.metered = { !RealtimeOverlays.unmetered() }
        io.github.jnbp.nextstop.data.NetCount.systemBytes = {
            val uid = android.os.Process.myUid()
            val received = android.net.TrafficStats.getUidRxBytes(uid)
            if (received < 0) -1L else received + android.net.TrafficStats.getUidTxBytes(uid).coerceAtLeast(0)
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            io.github.jnbp.nextstop.data.NetCount.install(java.io.File(noBackupFilesDir, "net-count.txt"))
        }
        // The pace by bicycle of the bike combo, for every search (see BikePace).
        BikePace.kmh = UxPrefs(this).bikeSpeedKmh
        // The notification channels from before the five of today go (see ChannelKind).
        retireOldChannels(this)
        // The alarm of the planned trips, set again on every start (an alarm lost after a
        // force stop, exact alarms allowed meanwhile). Reads its file, so off the main thread.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { PlannedTripAlarms.schedule(this@NextStopApp) }
        // rv96: "Wo bin ich?" goes along when a suggestion, Plan B or a repair is taken, where the
        // pinned ride is part of the new way (see carriedPin); dropped where it is not.
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { TripState.journey.collect { TripProgressPin.follow(it) } }
        // rv196: the watch shows notices about lifts and step-free access as the phone does for it
        // (only for step-free travel, see watchNoticeTable): its choice goes along whenever it changes.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            stepFreeSetting.collect { WatchSettings.set(this@NextStopApp, WatchSettingKeys.PHONE_LIFT_NOTICES, phoneLiftNoticesValue(it)) }
        }
    }

    // Memory runs short: the kept ratings of changes are worked out again when asked for, and
    // the vehicles kept for the map (see VehicleSnapshots) go; they come with the next refresh.
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        ChangeRatings.clear()
        // Only leaving the screen is no shortage: kept, so coming back soon shows them at once.
        if (level != android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) MapVehicleCache.clear()
    }
}
