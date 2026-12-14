package io.github.jnbp.nextstop.ui

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import io.github.jnbp.nextstop.data.Disruption
import io.github.jnbp.nextstop.data.NoticeAcks
import io.github.jnbp.nextstop.data.disruptionHideRequest

/**
 * rv149: "Ausblenden" in a notification of the disruption watch: hides its notices as the app
 * does (see NoticeAcks), until they change, and takes the notification away. Works from the lock
 * screen without opening the app; a second tap hides nothing new (see noticeAcksWithHidden).
 * The notices travel in the intent as keys and ends, so nothing has to be looked up again.
 */
class DisruptionHideReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_HIDE) return
        val keys = intent.getStringArrayExtra(EXTRA_KEYS)?.toList().orEmpty()
        val ends = intent.getLongArrayExtra(EXTRA_ENDS)?.toList().orEmpty()
        NoticeAcks.hideAll(context.applicationContext, keys.zip(ends))
        val id = intent.getIntExtra(EXTRA_NOTIFICATION, -1)
        if (id >= 0) NotificationManagerCompat.from(context).cancel(id)
    }

    companion object {
        private const val ACTION_HIDE = "io.github.jnbp.nextstop.action.HIDE_NOTICES"
        private const val EXTRA_KEYS = "keys"
        private const val EXTRA_ENDS = "ends"
        private const val EXTRA_NOTIFICATION = "notification"

        /** The action's intent for the notification [notificationId] of [items]; null when none of them can be hidden. */
        fun pendingIntent(context: Context, notificationId: Int, items: List<Disruption>): PendingIntent? {
            val request = disruptionHideRequest(items, System.currentTimeMillis())
            if (request.isEmpty()) return null
            val intent = Intent(context, DisruptionHideReceiver::class.java)
                .setAction(ACTION_HIDE)
                .putExtra(EXTRA_KEYS, request.map { it.first }.toTypedArray())
                .putExtra(EXTRA_ENDS, request.map { it.second }.toLongArray())
                .putExtra(EXTRA_NOTIFICATION, notificationId)
            return PendingIntent.getBroadcast(
                context,
                notificationId,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
