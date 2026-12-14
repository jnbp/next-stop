package io.github.jnbp.nextstop.update

import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import io.github.jnbp.nextstop.BuildConfig
import io.github.jnbp.nextstop.data.AppUserAgent
import io.github.jnbp.nextstop.ui.openInBrowser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * rv145: the update check of the GitHub build. When the app comes to the front and the switch
 * "Nach Updates suchen" is on, and the last check is a day or more ago (updateCheckDue), one
 * GET of GitHub's "latest release" ([LATEST_RELEASE_API]): no account, no token, the app's
 * User-Agent, the ETag of the last answer as If-None-Match (an unchanged release costs GitHub a
 * "304" and no body), 10 seconds at most to connect and to read. GitHub sees the device's IP
 * address and the app's name and version (see the privacy policy). A newer version than
 * BuildConfig.VERSION_NAME shows the notice "Neue Version verfügbar" (UpdateNoticeHost);
 * "Ansehen" opens the release page in the browser. Nothing is downloaded or installed here,
 * and the app asks for no permission to install packages.
 */
internal object GithubUpdateChecker : UpdateChecker {
    override val hasSetting: Boolean get() = StoreBuild.UPDATE_SETTING

    // One check at a time (a page created again starts no second one).
    @Volatile
    private var running = false

    override fun inFront(activity: ComponentActivity) {
        val app = activity.applicationContext
        UpdateCheckSetting.load(app)
        if (!UpdateCheckSetting.enabled) return
        val prefs = UpdatePrefs(app)
        // A newer version known from an earlier check is shown again without asking anyone.
        showKnown(prefs)
        val now = System.currentTimeMillis()
        if (running || !updateCheckDue(true, prefs.lastAttemptMillis, now)) return
        running = true
        // Counted as an attempt before it runs: a failing check is tried again the next day, not at every start.
        prefs.lastAttemptMillis = now
        activity.lifecycleScope.launch {
            try {
                val cached = prefs.release
                val next = withContext(Dispatchers.IO) { fetch(cached) }
                if (next != null) prefs.release = next
                if (UpdateCheckSetting.enabled) showKnown(prefs)
            } finally {
                running = false
            }
        }
    }

    override fun act(activity: ComponentActivity, notice: UpdateNotice) {
        if (notice !is UpdateNotice.Available) return
        openInBrowser(activity, notice.release.pageUrl)
        // Seen: the notice of this version does not come again (the settings still name it).
        dismissUpdateNotice(activity, notice)
    }

    private fun showKnown(prefs: UpdatePrefs) {
        val newer = noticeFor(prefs.release.latest, BuildConfig.VERSION_NAME, prefs.dismissedVersion) ?: return
        if (UpdateNotices.shown == null) UpdateNotices.shown = UpdateNotice.Available(newer)
    }

    /** The cache after one request (see releaseCacheAfter); null when it failed. */
    private fun fetch(cached: ReleaseCache): ReleaseCache? = try {
        val connection = URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            connection.setRequestProperty("User-Agent", AppUserAgent.value)
            // Only with a release to fall back on: a "304" means "the one you have".
            if (cached.etag != null && cached.latest != null) connection.setRequestProperty("If-None-Match", cached.etag)
            val code = connection.responseCode
            val body = if (code == HttpURLConnection.HTTP_OK) connection.inputStream.use(::readAtMost) else null
            releaseCacheAfter(code, body, connection.getHeaderField("ETag"), cached)
        } finally {
            connection.disconnect()
        }
    } catch (e: IOException) {
        null
    } catch (e: RuntimeException) {
        // A broken answer (or a refused one, SecurityException) never reaches the app.
        null
    }

    /** The body as text, at most [MAX_BYTES] (a release with long notes is far below); null when longer. */
    private fun readAtMost(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_BYTES) return null
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private const val TIMEOUT_MILLIS = 10_000
    private const val MAX_BYTES = 512 * 1024
}
