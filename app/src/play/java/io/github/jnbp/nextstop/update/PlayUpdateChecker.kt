package io.github.jnbp.nextstop.update

import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import io.github.jnbp.nextstop.BuildConfig

/**
 * rv145: Google Play's In-App Updates in the Play build, the flexible kind only (never the
 * "immediate" one that blocks the app). While the app is in front:
 * - an update Play has already downloaded shows the calm notice "Update geladen" with
 *   "Neu starten" (completeUpdate: Play installs it and starts the app again);
 * - at most once a day, an update that has been on Play for [PLAY_ASK_AFTER_DAYS] days and was
 *   not asked about before (playShouldAsk) starts Google's own flow: Play's dialog asks, and if
 *   the user agrees Play downloads in the background while the app goes on. "No thanks" is not
 *   asked again for that version.
 * A debug build is never installed by Play: it asks Play nothing.
 */
internal object PlayUpdateChecker : UpdateChecker {
    override val hasSetting: Boolean get() = StoreBuild.UPDATE_SETTING

    private var manager: AppUpdateManager? = null
    private var launcher: ActivityResultLauncher<IntentSenderRequest>? = null

    // Play tells the progress of the download; only its end matters here.
    private val listener = InstallStateUpdatedListener { state ->
        if (state.installStatus() == InstallStatus.DOWNLOADED) UpdateNotices.shown = UpdateNotice.Downloaded
    }

    override fun created(activity: ComponentActivity) {
        if (BuildConfig.DEBUG) return
        // Registered before the page starts, as the Activity Result API asks. Its result is not
        // needed: a "No thanks" or a failure is remembered by the version asked about.
        launcher = activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }
    }

    override fun inFront(activity: ComponentActivity) {
        if (BuildConfig.DEBUG) return
        val app = activity.applicationContext
        val updates = manager ?: AppUpdateManagerFactory.create(app).also { manager = it }
        updates.registerListener(listener)
        val prefs = UpdatePrefs(app)
        updates.appUpdateInfo
            .addOnSuccessListener { info ->
                if (info.installStatus() == InstallStatus.DOWNLOADED) {
                    UpdateNotices.shown = UpdateNotice.Downloaded
                    return@addOnSuccessListener
                }
                val now = System.currentTimeMillis()
                if (!updateCheckDue(true, prefs.lastAttemptMillis, now)) return@addOnSuccessListener
                prefs.lastAttemptMillis = now
                val ask = playShouldAsk(
                    available = info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE,
                    flexibleAllowed = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE),
                    stalenessDays = info.clientVersionStalenessDays(),
                    availableVersionCode = info.availableVersionCode(),
                    askedVersionCode = prefs.playAskedVersionCode,
                )
                val flow = launcher
                // Only while the page is still in front (the answer may come after it left).
                if (ask && flow != null && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    prefs.playAskedVersionCode = info.availableVersionCode()
                    updates.startUpdateFlowForResult(info, flow, AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build())
                }
            }
            // No Play Store, not installed from Play, offline: nothing to do, nothing shown.
            .addOnFailureListener { }
    }

    override fun inBack(activity: ComponentActivity) {
        manager?.unregisterListener(listener)
    }

    override fun act(activity: ComponentActivity, notice: UpdateNotice) {
        if (notice != UpdateNotice.Downloaded) return
        UpdateNotices.shown = null
        // Play shows its own short screen, installs and starts the app again.
        manager?.completeUpdate()
    }
}
