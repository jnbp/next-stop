package io.github.jnbp.nextstop.ui

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.jnbp.nextstop.MainActivity
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.PackJob
import io.github.jnbp.nextstop.data.PackNotice
import io.github.jnbp.nextstop.data.nextPackNotice
import io.github.jnbp.nextstop.ui.theme.storedPalette

/*
 * The quiet notification of the station pack downloads (docs/regions.md, "The notification"):
 * "Stationsdaten für Berlin werden geladen" with a bar, then "... geladen" or "... nicht
 * geladen". Its own channel "Stationsdaten" (low importance: no sound, no vibration, no pop-up).
 * Without the permission to post notifications nothing is shown; the downloads are the same.
 * What it shows when is the pure rule nextPackNotice (data/PackNotice.kt); RegionPacks tells it
 * every change of the download manager. The user-initiated transfer job (PackTransferJob) shows
 * the same notification under the same id while it keeps a download going.
 */
object PackNotifier {
    const val CHANNEL = "station_packs"
    const val ID = 5100

    @Volatile
    private var shown: PackNotice? = null

    /** The jobs of the download manager changed ([installed]: the region installed just now); [name] names a region. */
    @Synchronized
    fun update(context: Context, jobs: List<PackJob>, installed: String?, name: (String) -> String) {
        val next = nextPackNotice(shown, jobs, installed)
        if (next == shown) return
        shown = next
        val manager = NotificationManagerCompat.from(context)
        if (next == null) {
            manager.cancel(ID)
            return
        }
        if (!allowed(context)) return
        try {
            manager.notify(ID, build(context, next, name))
        } catch (e: SecurityException) {
            // The permission was taken away in the meantime.
        }
    }

    /** What the notification shows now, for the transfer job (which must show one): the running download where there is none yet. */
    fun current(context: Context, fallbackId: String?, name: (String) -> String): Notification =
        build(context, shown ?: PackNotice.Progress(fallbackId.orEmpty(), 0), name)

    /** True where the app may post notifications: always before Android 13, after that with the permission; and not switched off. */
    fun allowed(context: Context): Boolean =
        (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            ) && NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(CHANNEL, context.getString(R.string.rv70_chan_packs), NotificationManager.IMPORTANCE_LOW).apply {
            description = context.getString(R.string.rv70_chan_packs_text)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun build(context: Context, notice: PackNotice, name: (String) -> String): Notification {
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context,
            51,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_trip)
            .setColor(storedPalette(context).blue.toArgb())
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(open)
        when (notice) {
            is PackNotice.Progress -> builder
                .setContentTitle(context.getString(R.string.rv70_pack_loading, name(notice.id)))
                .setProgress(100, notice.percent.coerceAtLeast(0), notice.percent < 0)
                .setOngoing(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            is PackNotice.Done -> builder
                .setContentTitle(context.getString(R.string.rv70_pack_done, name(notice.id)))
                .setContentText(context.getString(R.string.rv70_pack_done_text))
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
            is PackNotice.Failed -> builder
                .setContentTitle(context.getString(R.string.rv70_pack_failed, name(notice.id)))
                .setContentText(context.getString(R.string.rv70_pack_failed_text))
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_ERROR)
        }
        return builder.build()
    }
}
