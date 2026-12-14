package io.github.jnbp.nextstop.wear.walkthrough

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import android.os.SystemClock
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * rv164: the watch's pictures for the store listing and the website (":wear:storeShots",
 * docs/store-shots.md), as the phone's (app/src/androidTest, StoreShots.kt): where a step of the
 * watch walkthrough takes its screenshot under one of these labels, the settled screen is also
 * kept as store-shots/<locale>/watch/NN-key.png. All data of the run is made up (WatchScenarios).
 */
internal val WATCH_STORE_SHOT_KEYS: Map<String, String> = linkedMapOf(
    // rv190: the start page with the station nearby and its departures, then scrolled down a bit.
    "start-station" to "01-start",
    "start-scrolled" to "01b-start-scrolled",
    "start-planned" to "01c-start-planned",
    "map" to "02-map",
    "map-stop" to "02b-map-stop",
    "trip-on-board" to "03-trip",
    "trip-overview" to "04-overview",
    "trip-plan-b-open" to "05-plan-b",
    "trip-plan-b-detail" to "06-plan-b-detail",
    "tile-next" to "07-tile-next",
    "tile-livetrip" to "08-tile-live",
)

/** The tiles the store pictures show (the others stay with the walkthrough). */
internal val WATCH_STORE_TILES = listOf("NextTileService", "LiveTripTileService")

/** Keeps the watch's store pictures of one language under [root]/[locale]/watch, once the screen has held still. */
internal class WatchStoreShooter(
    root: File,
    private val screenshot: (File) -> Boolean,
    private val dump: () -> String,
    locale: String,
) {
    val taken = LinkedHashMap<String, String>()
    private val folder = File(File(root, locale), "watch").apply { mkdirs() }

    fun take(label: String): String? {
        val key = WATCH_STORE_SHOT_KEYS[label] ?: return null
        if (key in taken) return null
        val until = SystemClock.elapsedRealtime() + 6_000
        var last = dump()
        var since = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() < until && SystemClock.elapsedRealtime() - since < 1_000) {
            SystemClock.sleep(250)
            val now = dump()
            if (now != last) {
                last = now
                since = SystemClock.elapsedRealtime()
            }
        }
        val file = File(folder, "$key.png")
        if (!screenshot(file)) return null
        taken[key] = file.name
        return file.name
    }

    companion object {
        fun writeIndex(root: File, passes: List<Pair<String, Map<String, String>>>) {
            val list = JSONArray()
            passes.forEach { (locale, taken) ->
                taken.forEach { (key, file) ->
                    list.put(
                        JSONObject().put("locale", locale).put("theme", "watch").put("file", "$locale/watch/$file")
                            .put("caption", "store_caption_watch_" + key.substringAfter('-').replace('-', '_')),
                    )
                }
            }
            val missing = JSONObject()
            passes.forEach { (locale, taken) -> missing.put("$locale/watch", JSONArray(WATCH_STORE_SHOT_KEYS.values.filter { it !in taken })) }
            File(root, "index.json").writeText(JSONObject().put("shots", list).put("missing", missing).toString(2))
        }
    }
}

/** The language tags of the watch's passes ("de-DE,en-US" by default). */
internal fun watchStoreLocales(asked: String?): List<String> =
    asked?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() } ?: listOf("de-DE", "en-US")

/** The app's own language for a pass, or back to the system's (null): as the phone's (StoreShots.kt). */
internal fun setWatchAppLanguage(context: Context, tag: String?): String {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return "per-app language needs API 33"
    val manager = context.getSystemService(LocaleManager::class.java) ?: return "no LocaleManager"
    manager.applicationLocales = if (tag == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
    return manager.applicationLocales.toLanguageTags().ifEmpty { "system" }
}
