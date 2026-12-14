package io.github.jnbp.nextstop

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import io.github.jnbp.nextstop.ui.ShareForward
import io.github.jnbp.nextstop.ui.ShareRoute

/**
 * rv129share: the one entry of other apps into Next Stop: a shared trip or place ("Teilen"), a
 * calendar entry ("Öffnen mit"), a link of the app or a "navigate here" link (see the manifest).
 * It shows nothing and stays nowhere (translucent, no history, not in the recent apps): it hands
 * what came on to the app's one page, in the app's own task, brought to the front, and ends.
 *
 * Before (rv119) the filters sat on MainActivity itself (launchMode standard): a share sheet that
 * starts its target in a task or document of its own, or in the task of the sharing app, made a
 * second page of the app beside the one already open (two cards in the recent apps), and the
 * import could land in the one not in front.
 */
class ShareReceiverActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only a fresh start hands something on; a page rebuilt after the end of the process has nothing left to do.
        if (savedInstanceState == null) forward(intent)
        finish()
        // No animation of its own: only the app coming to the front is seen.
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun forward(source: Intent?) {
        val page = Intent(this, MainActivity::class.java)
        val fromHistory = source != null && source.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (source != null && ShareForward.route(source.action, fromHistory) == ShareRoute.Forward) {
            page.action = source.action
            // The data and its type together (setData alone would clear the type).
            page.setDataAndType(source.data, source.type)
            // Only what a share or a link of another app may bring: its text and subject and its
            // files. Never the caller's other extras (they could ask the page for what only the
            // app's own notifications and widgets may), nor which page it names or the way it was started.
            val streams = streamsOf(source)
            copySharedExtras(source, page, streams)
            // The shared files may be read by the page too: passed on with the right to read them.
            val grants = ShareForward.grants(source.data, streams, clipUris(source.clipData)) { it.scheme == "content" }
            if (grants.isNotEmpty()) {
                val clip = ClipData.newRawUri(null, grants.first())
                grants.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
                page.clipData = clip
                page.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        page.addFlags(ShareForward.FORWARD_FLAGS)
        page.flags = page.flags and ShareForward.DROPPED_FLAGS.inv()
        try {
            startActivity(page)
        } catch (e: RuntimeException) {
            // A share the page cannot take (too large, no longer allowed): the app opens without it.
            startActivity(Intent(this, MainActivity::class.java).addFlags(ShareForward.FORWARD_FLAGS))
        }
    }

    private fun copySharedExtras(source: Intent, page: Intent, streams: List<Uri>) {
        try {
            for (key in ShareForward.TEXT_EXTRAS) source.getCharSequenceExtra(key)?.let { page.putExtra(key, it.toString()) }
        } catch (e: RuntimeException) {
            // Extras another app made unreadable: no text.
        }
        when (source.action) {
            Intent.ACTION_SEND -> streams.firstOrNull()?.let { page.putExtra(Intent.EXTRA_STREAM, it) }
            Intent.ACTION_SEND_MULTIPLE -> if (streams.isNotEmpty()) page.putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(streams))
        }
    }

    @Suppress("DEPRECATION")
    private fun streamsOf(intent: Intent): List<Uri> = try {
        when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(
                if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri,
            )
            Intent.ACTION_SEND_MULTIPLE -> (
                if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                }
                ).orEmpty()
            else -> emptyList()
        }
    } catch (e: RuntimeException) {
        // Extras another app made unreadable (a class unknown here): no files.
        emptyList()
    }

    private fun clipUris(clip: ClipData?): List<Uri> =
        if (clip == null) emptyList() else (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
}
