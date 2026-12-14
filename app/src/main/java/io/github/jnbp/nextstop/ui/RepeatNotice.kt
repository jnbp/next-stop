package io.github.jnbp.nextstop.ui

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.jnbp.nextstop.MainActivity
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.PlannedRepeat
import io.github.jnbp.nextstop.data.shortStopName
import io.github.jnbp.nextstop.ui.theme.storedPalette
import java.time.ZonedDateTime

/**
 * rv88plan review: the quiet notice that no journey was found for the next trip of a recurring
 * trip ("Keine passende Verbindung"), so its day does not go by without a word. One per
 * recurring trip (tag), posted again without a sound on a retry, taken back once that day is
 * planned or the recurring trip changes or stops.
 */
object RepeatNotice {
    private const val TAG_PREFIX = "repeat-none-"
    private const val ID = 0x52EE

    @SuppressLint("MissingPermission")
    fun none(context: Context, repeat: PlannedRepeat, occurrence: ZonedDateTime) {
        val channel = AppChannel.of(NotifyFeature.PlannedCheck)
        ensureChannel(context, channel)
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val route = context.getString(R.string.route_pair, repeat.from.name.shortStopName(), repeat.to.name.shortStopName())
        val text = context.getString(R.string.rv88_repeat_none_text, route, dayTime(context, occurrence.toLocalDate(), occurrence.toLocalTime()))
        val open = PendingIntent.getActivity(
            context,
            ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, channel.id)
            .setSmallIcon(R.drawable.ic_stat_trip)
            .setColor(storedPalette(context).blue.toArgb())
            .setContentTitle(context.getString(R.string.rv88_repeat_none_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOnlyAlertOnce(true)
            // Gone by itself once that trip's time has passed.
            .setTimeoutAfter((occurrence.toInstant().toEpochMilli() - System.currentTimeMillis()).coerceAtLeast(60_000L))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(TAG_PREFIX + repeat.id, ID, notification)
        } catch (e: SecurityException) {
            // The permission was taken away in the meantime.
        }
    }

    fun clear(context: Context, id: String) {
        context.getSystemService(NotificationManager::class.java)?.cancel(TAG_PREFIX + id, ID)
    }

    fun clearAll(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val shown = try {
            manager.activeNotifications.filter { it.tag?.startsWith(TAG_PREFIX) == true }
        } catch (e: Exception) {
            return
        }
        shown.forEach { manager.cancel(it.tag, it.id) }
    }
}
