package io.github.jnbp.nextstop.ui

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import io.github.jnbp.nextstop.data.DiagLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Lets a station pack download that started while the app was on screen finish after the app
 * leaves the screen (docs/regions.md, "When the app downloads"). Battery rule: network only in
 * the foreground or during a live trip, so a download never STARTS in the background; one that
 * runs may end. Android's proper means for such a short transfer the user sees is a
 * user-initiated data transfer job (Android 14 and newer): scheduled while the app is on screen,
 * shown with the download notification (PackNotifier), ended as soon as no download runs. The
 * download itself stays on the thread of the download manager (RegionPacks, RegionPackQueue);
 * the job only keeps the app allowed to finish it ([keeping], read as
 * PackConditions.finishInBackground). Only for a download the user started (Play policy for
 * user-initiated jobs): one "Automatisch laden" queued by itself never gets the job, pauses off
 * screen and goes on when the app is back (RegionPacks.transferWanted, packTransferFor). Before
 * Android 14 there is no such job: a download that runs pauses when the app leaves the screen and
 * goes on when it comes back, as before.
 */
class PackTransferJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var watch: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            keeping = false
            return false
        }
        // Started late: the download it was for has ended (or is not the user's): nothing to keep.
        if (!RegionPacks.transferWanted()) {
            keeping = false
            jobFinished(params, false)
            return false
        }
        try {
            // A user-initiated job must show a notification: the download's own.
            setNotification(params, PackNotifier.ID, PackNotifier.current(this, RegionPacks.downloadingId(), RegionPacks::displayName), JOB_END_NOTIFICATION_POLICY_DETACH)
        } catch (e: Exception) {
            DiagLog.w(TAG, e) { "transfer notification not set" }
        }
        watch = scope.launch {
            // Until no download of the user's runs (it ends, fails or waits), at most as long as a slow pack may take.
            var waited = 0L
            while (RegionPacks.transferWanted() && waited < MAX_MILLIS) {
                delay(POLL_MILLIS)
                waited += POLL_MILLIS
            }
            keeping = false
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        // Stopped by the system: the download that runs pauses at its next block and goes on on screen.
        keeping = false
        watch?.cancel()
        RegionPacks.conditionsChangedNow()
        return false
    }

    companion object {
        private const val TAG = "PackTransferJob"
        private const val JOB_ID = 5100
        private const val POLL_MILLIS = 500L
        private const val MAX_MILLIS = 10L * 60 * 1000

        /** True from the job's scheduling until it ends: a download that runs may finish off screen. */
        @Volatile
        var keeping = false
            private set

        /** Ends the job (scheduled or running): no download of the user's runs any more. */
        fun stop(context: Context) {
            keeping = false
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
            try {
                context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
            } catch (e: Exception) {
                DiagLog.w(TAG, e) { "transfer job not cancelled" }
            }
        }

        /**
         * Schedules the job for a download that runs now, while the app is on screen ([bytes]: what
         * is left to load). Nothing before Android 14, or where it runs already.
         */
        fun start(context: Context, bytes: Long) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || keeping) return
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            try {
                val info = JobInfo.Builder(JOB_ID, ComponentName(context, PackTransferJob::class.java))
                    .setUserInitiated(true)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setEstimatedNetworkBytes(bytes.coerceAtLeast(0), 0)
                    .build()
                keeping = scheduler.schedule(info) == JobScheduler.RESULT_SUCCESS
            } catch (e: Exception) {
                // Not allowed now (not on screen after all, or the permission missing): the old rule holds.
                DiagLog.w(TAG, e) { "transfer job not scheduled" }
                keeping = false
            }
        }
    }
}
