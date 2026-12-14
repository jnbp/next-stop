package io.github.jnbp.nextstop.walkthrough

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import android.os.SystemClock
import java.io.File
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * rv164: the pictures for the store listing and the website ("./gradlew :app:storeShots",
 * docs/store-shots.md). The run walks the same steps as the UI walkthrough, on demo data only;
 * where a step takes its screenshot under one of the labels of [STORE_SHOT_KEYS], the screen is
 * also kept, once settled, as store-shots/<locale>/<theme>/NN-key.png. index.json lists every
 * picture with the key of its caption (the captions themselves are written for the listing).
 */
internal val STORE_SHOT_KEYS: Map<String, String> = linkedMapOf(
    "start" to "01-start",
    "chart" to "02-chart",
    "chart-hurry" to "03-chart-hurry",
    "journey" to "04-journey",
    "store-notice-at-line" to "05-notice-at-line",
    "change-plan-b-open" to "06-plan-b",
    "store-walk-map" to "07-walk-map",
    "sim-live-trip" to "08-live-trip",
    "sim-plan-b" to "09-live-plan-b",
    "planned-stack" to "10-planned-stack",
    "planned-timeline" to "11-planned-timeline",
    "map-tab-search-bottom" to "12-map",
    "trip-import-sheet" to "13-import",
    "regions-1" to "14-regions",
    // rv174: the key features the listing shows besides.
    "store-list" to "15-list",
    "store-options" to "16-options",
    "store-sun-side" to "17-sun-side",
    "store-boarding" to "18-boarding",
    // rv176: the shortcut alert during the live trip.
    "store-shortcut" to "19-shortcut",
)

/** The texts the full-screen map of a walk is opened by, as the button reads or is read out (DE and EN). */
// rv180: "Auf großer Karte öffnen" / "Open on the big map" is the round icon a blue walk card shows
// where its three buttons do not fit side by side (BlueWalkActions), the usual case on a phone.
internal val WALK_MAP_OPENERS = listOf("Karte im Vollbild", "Map in full screen", "Karte öffnen", "Open map", "Auf großer Karte öffnen", "Open on the big map")

/** rv167: the button of a folded small map of a walk, and the buttons that tell a walk with a small map on the page. */
internal val WALK_MAP_FOLDED = listOf("Karte zeigen", "Show map")
internal val CHANGE_MARKS = listOf("Karte zeigen", "Show map", "Karte ausblenden", "Hide map")

/**
 * Keeps the store pictures of one pass (one language, one theme) under [root]/[locale]/[theme].
 * [screenshot] and [dump] are the driver's; a picture is taken once the screen read as text has
 * held still for [quietMillis] (no spinner turning, no list still filling), at most [mostMillis].
 */
internal class StoreShooter(
    private val root: File,
    private val locale: String,
    private val theme: String,
    private val screenshot: (File) -> Boolean,
    private val dump: () -> String,
    private val quietMillis: Long = 1_200,
    private val mostMillis: Long = 8_000,
) {
    val taken = LinkedHashMap<String, String>()
    private val folder = File(File(root, locale), theme).apply { mkdirs() }

    /** Keeps the screen as the store picture of [label] if it is one and not taken in this pass yet; its file name, else null. */
    fun take(label: String): String? {
        val key = STORE_SHOT_KEYS[label] ?: return null
        if (key in taken) return null
        settle()
        val file = File(folder, "$key.png")
        if (!screenshot(file)) return null
        taken[key] = file.name
        return file.name
    }

    private fun settle() {
        val until = SystemClock.elapsedRealtime() + mostMillis
        var last = dump()
        var since = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() < until) {
            SystemClock.sleep(300)
            val now = dump()
            if (now != last || BUSY.containsMatchIn(now)) {
                last = now
                since = SystemClock.elapsedRealtime()
            } else if (SystemClock.elapsedRealtime() - since >= quietMillis) {
                return
            }
        }
    }

    companion object {
        // What a screen still busy reads as (the driver's dump of the window as text).
        private val BUSY = Regex("ProgressBar|Suche Verbindungen|Searching connections|Lädt|Loading", RegexOption.IGNORE_CASE)

        /** index.json under [root]: every pass's pictures with their caption key, for the listing and the website. */
        fun writeIndex(root: File, passes: List<Triple<String, String, Map<String, String>>>) {
            val list = JSONArray()
            passes.forEach { (locale, theme, taken) ->
                taken.forEach { (key, file) ->
                    list.put(
                        JSONObject()
                            .put("locale", locale)
                            .put("theme", theme)
                            .put("file", "$locale/$theme/$file")
                            .put("caption", "store_caption_" + key.substringAfter('-').replace('-', '_')),
                    )
                }
            }
            val missing = JSONObject()
            passes.forEach { (locale, theme, taken) ->
                missing.put("$locale/$theme", JSONArray(STORE_SHOT_KEYS.values.filter { it !in taken }))
            }
            File(root, "index.json").writeText(JSONObject().put("shots", list).put("missing", missing).toString(2))
        }
    }
}

/**
 * The status bar as a store picture wants it, through the System UI demo mode: 12:00, full
 * battery, full signal, no notification icons. [shell] runs a command as the shell user.
 */
internal object StatusBarDemo {
    fun enter(shell: (String) -> String) {
        shell("settings put global sysui_demo_allowed 1")
        val demo = "am broadcast -a com.android.systemui.demo -e command"
        shell("$demo enter")
        shell("$demo clock -e hhmm 1200")
        shell("$demo battery -e level 100 -e plugged false")
        shell("$demo network -e wifi show -e level 4 -e fully true")
        shell("$demo network -e mobile show -e datatype none -e level 4 -e fully true")
        shell("$demo notifications -e visible false")
    }

    fun exit(shell: (String) -> String) {
        shell("am broadcast -a com.android.systemui.demo -e command exit")
    }
}

/** The language tags of a pass list such as "de-DE,en-US", cleaned; the default both. */
internal fun storeLocales(asked: String?): List<String> =
    asked?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() } ?: listOf("de-DE", "en-US")

/** The themes of a pass list such as "light,dark"; the default both. */
internal fun storeThemes(asked: String?): List<String> =
    asked?.split(',')?.map { it.trim().lowercase(Locale.ROOT) }?.filter { it == "light" || it == "dark" }?.takeIf { it.isNotEmpty() } ?: listOf("light", "dark")

/**
 * The app's own language for a pass ([tag], "de-DE"), or back to the system's (null), through the
 * per-app language of Android 13 and later: the test runs in the app's process, which may set its
 * own. Started afresh (launch), the app's pages take it. What it is afterwards, as a fact.
 */
internal fun setAppLanguage(context: Context, tag: String?): String {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return "per-app language needs API 33"
    val manager = context.getSystemService(LocaleManager::class.java) ?: return "no LocaleManager"
    manager.applicationLocales = if (tag == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
    return manager.applicationLocales.toLanguageTags().ifEmpty { "system" }
}
