package io.github.jnbp.nextstop.update

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jnbp.nextstop.BuildConfig
import io.github.jnbp.nextstop.data.AppPrefs

/*
 * rv145: the update check of the two builds of the phone app (product flavours, see
 * app/build.gradle.kts): "play" (the store) and "github" (the APK of a GitHub release). Each
 * flavour has its own StoreBuild (src/play, src/github) that names its [UpdateChecker]; the rest
 * of the app only knows this file and UpdateNoticeUi.kt.
 *
 * Both only look while the app is in front (MainActivity.onStart; the battery rule), never
 * download or install anything themselves and never force an update.
 */

/** What a build does to find out about a newer version. */
interface UpdateChecker {
    /** Whether the settings show the switch "Nach Updates suchen" (the GitHub build; Play has its own setting). */
    val hasSetting: Boolean

    /** Once per page, in MainActivity.onCreate (Play registers its result launcher there). */
    fun created(activity: ComponentActivity) {}

    /** Every time the app comes to the front (MainActivity.onStart): checks if one is due. */
    fun inFront(activity: ComponentActivity)

    /** The app went to the back (MainActivity.onStop). */
    fun inBack(activity: ComponentActivity) {}

    /** The user tapped the action of [notice] ("Ansehen" or "Neu starten"). */
    fun act(activity: ComponentActivity, notice: UpdateNotice)
}

/** The calm notice shown over the app (UpdateNoticeHost). */
sealed class UpdateNotice {
    /** GitHub build: [release] is newer than this build; the action opens its page in the browser. */
    data class Available(val release: ReleaseInfo) : UpdateNotice()

    /** Play build: Google Play has downloaded the update; the action restarts the app into it. */
    data object Downloaded : UpdateNotice()
}

/** The notice shown right now, if any (one at a time, set on the main thread). */
object UpdateNotices {
    var shown by mutableStateOf<UpdateNotice?>(null)
}

/**
 * What the update check stores. The switch "Nach Updates suchen" is a setting (in the settings
 * file, reset with the others, see SETTINGS_RESET_KEYS); when it last looked, the ETag and the
 * release GitHub named, and the version whose notice was put away live in a file of their own
 * ([CACHE_NAME]), left out of the backup: they belong to this install.
 */
class UpdatePrefs(context: Context) {
    private val settings = context.getSharedPreferences(AppPrefs.PREFS_NAME, Context.MODE_PRIVATE)
    private val cache = context.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)

    /** "Nach Updates suchen" (GitHub build): on by default. */
    var checkEnabled: Boolean
        get() = settings.getBoolean(KEY_CHECK, true)
        set(value) = settings.edit().putBoolean(KEY_CHECK, value).apply()

    /** When the last check was started (wall clock, ms; 0: never), successful or not. */
    var lastAttemptMillis: Long
        get() = cache.getLong(KEY_LAST_ATTEMPT, 0L)
        set(value) = cache.edit().putLong(KEY_LAST_ATTEMPT, value).apply()

    /** The version whose notice the user put away ("Später"); its notice does not come again. */
    var dismissedVersion: String?
        get() = cache.getString(KEY_DISMISSED, null)
        set(value) = cache.edit().putString(KEY_DISMISSED, value).apply()

    /** The answer of the last successful check (GitHub build). */
    var release: ReleaseCache
        get() {
            val version = cache.getString(KEY_VERSION, null)
            val tag = cache.getString(KEY_TAG, null)
            val page = cache.getString(KEY_PAGE, null)
            val latest = if (version != null && tag != null && page != null) ReleaseInfo(version, tag, page) else null
            return ReleaseCache(cache.getString(KEY_ETAG, null), latest)
        }
        set(value) {
            cache.edit()
                .putString(KEY_ETAG, value.etag)
                .putString(KEY_VERSION, value.latest?.version)
                .putString(KEY_TAG, value.latest?.tag)
                .putString(KEY_PAGE, value.latest?.pageUrl)
                .apply()
        }

    /** Play build: the version code whose flexible update the user was asked about, so it is asked once. */
    var playAskedVersionCode: Int
        get() = cache.getInt(KEY_PLAY_ASKED, 0)
        set(value) = cache.edit().putInt(KEY_PLAY_ASKED, value).apply()

    companion object {
        /** The file of the cache (shared_prefs/update-check.xml), excluded from the backup. */
        const val CACHE_NAME = "update-check"

        /** The key of the switch in the settings file; listed in SETTINGS_RESET_KEYS. */
        const val KEY_CHECK = "updateCheck"
        private const val KEY_LAST_ATTEMPT = "lastAttempt"
        private const val KEY_DISMISSED = "dismissedVersion"
        private const val KEY_ETAG = "etag"
        private const val KEY_VERSION = "version"
        private const val KEY_TAG = "tag"
        private const val KEY_PAGE = "page"
        private const val KEY_PLAY_ASKED = "playAskedVersionCode"
    }
}

/** The switch "Nach Updates suchen" while the app runs (read once, written by the settings row). */
object UpdateCheckSetting {
    var enabled by mutableStateOf(true)
        private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        enabled = UpdatePrefs(context).checkEnabled
    }

    fun update(context: Context, value: Boolean) {
        enabled = value
        UpdatePrefs(context).checkEnabled = value
        // Switched off: a notice already shown goes too.
        if (!value && UpdateNotices.shown is UpdateNotice.Available) UpdateNotices.shown = null
    }

    /** After "Alle Einstellungen zurücksetzen": reads the stored (default) value again. */
    fun reload(context: Context) {
        loaded = true
        enabled = UpdatePrefs(context).checkEnabled
    }
}

/** The user put [notice] away: an available version is not shown again (a downloaded Play update comes back on the next start). */
fun dismissUpdateNotice(context: Context, notice: UpdateNotice) {
    if (notice is UpdateNotice.Available) UpdatePrefs(context).dismissedVersion = notice.release.version
    if (UpdateNotices.shown == notice) UpdateNotices.shown = null
}

/** The newer version the last check found (for the line under the switch), or null. */
fun knownNewerVersion(context: Context): String? =
    UpdatePrefs(context).release.latest?.version?.takeIf { isNewerVersion(it, BuildConfig.VERSION_NAME) }
