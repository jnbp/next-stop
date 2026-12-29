package io.github.jnbp.nextstop.wear.walkthrough

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.jnbp.nextstop.wear.complication.tripGlyph
import io.github.jnbp.nextstop.wear.complication.tripState
import io.github.jnbp.nextstop.wear.data.CompanionAutoOpen
import io.github.jnbp.nextstop.wear.data.PhoneItems
import io.github.jnbp.nextstop.wear.data.PhoneLink
import io.github.jnbp.nextstop.wear.data.WakeInfo
import io.github.jnbp.nextstop.wear.data.WakeRing
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.ui.OpenRequest
import io.github.jnbp.nextstop.wear.ui.Routes
import io.github.jnbp.nextstop.wear.ui.WakeAlarmActivity
import io.github.jnbp.nextstop.wear.ui.WatchUiTags
import io.github.jnbp.nextstop.wear.walkthrough.WatchScenarios.Live
import java.io.File
import java.time.OffsetDateTime
import java.util.Locale
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

// The whole walkthrough ends within this; steps that would start later are noted as skipped.
private const val OVERALL_MILLIS = 6 * 60_000L

// JUnit's own limit, a little later: reached only if a call into the system itself never returns.
private const val HARD_MILLIS = 8 * 60_000L

// The pictures of both looks (looks): the walkthrough's pages twice, and the pages of the network.
private const val LOOKS_MILLIS = 13 * 60_000L

private const val LOG_TAG = "WatchWalkthrough"

// rv164: the store pictures of the watch (storeShots): two languages, each a short pass of the walkthrough.
private const val STORE_HARD_MILLIS = 16 * 60_000L

// The tiles of the app, as the manifest names them; each shown once through the debug surface of Wear OS.
private val TILES = listOf(
    "NextTileService", "LiveTripTileService", "FavoriteTileService", "HomeTileService",
    "NearbyTileService", "AppointmentTileService", "DisruptionTileService", "AutoTileService",
)

/** A step that needs something an earlier one did not reach, or that the device cannot do: noted as skipped, not as failed. */
private class StepSkip(message: String) : Exception(message)

/**
 * rv117: the UI walkthrough of the watch app, as the phone's (app/src/androidTest, UiWalkthroughTest):
 * it walks through the app on a Wear OS emulator as a user would, with the watch's gestures
 * (the swipe back from the edge, the swipe between the pages of the trip, the crown), and leaves
 * screenshots, the screens as text and a report (report.md, report.json); see docs/ui-walkthrough.md.
 *
 * [walkthrough] needs no phone: what the phone would send (favourites, a planned trip, the states
 * of a live trip) is made up (WatchScenarios) and fed through the watch's own path for the data
 * of the phone (PhoneItems.take, as WatchDataService does), so every page of the trip can be
 * shown at once and the same way on every run. [paired] (-Pnextstop.wear.paired=on) checks the
 * real way instead: the phone emulator starts its simulated trip and the watch has to show it.
 *
 * A step that fails is noted with a screenshot and the next one goes on; the test fails when
 * the app crashed or stopped responding during the run (the process is the test's own: a crash
 * ends the run, and the build reports it), or when no report could be written.
 */
@RunWith(AndroidJUnit4::class)
class WatchWalkthroughTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var ui: WatchDriver
    private lateinit var dir: File
    private lateinit var report: WalkReport
    private lateinit var step: WalkReport.Step
    private var pictures = 0

    // When the run began (epoch ms), for the device log read at the end.
    private var startedAt = 0L

    // True once a made-up trip was fed in: it is ended again at the end of the run.
    private var injected = false

    private fun mode(): String? = InstrumentationRegistry.getArguments().getString("nextstopMode")

    /**
     * rv185: in the store run the phone's last position is a public place (S+U Alexanderplatz, the
     * same as tools/store-shots.command gives the emulators), so the map finds its position at
     * once; the walkthrough keeps sending none.
     */
    private fun storePosition(): Pair<Double, Double>? = if (mode() == "store" || mode() == "looks") STORE_LATITUDE to STORE_LONGITUDE else null

    /** rv185: the store pictures asked for (nextstopStoreOnly, the keys of WATCH_STORE_SHOT_KEYS), all when empty. */
    private fun storeWants(label: String): Boolean {
        val only = InstrumentationRegistry.getArguments().getString("nextstopStoreOnly")
            ?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        return only.isEmpty() || label in only
    }

    @Test(timeout = HARD_MILLIS)
    fun walkthrough() {
        assumeFalse("the paired walkthrough runs instead (-Pnextstop.wear.paired=on)", mode() == "paired")
        assumeFalse("the store pictures run instead (:wear:storeShots)", mode() == "store")
        assumeFalse("the pictures of both looks run instead (-Pnextstop.wear.looks=on)", mode() == "looks")
        // rv128 review: without the phone. Its data items reached the watch anyway (a paired phone
        // with Next Stop answered every refresh of the app with its own places and trip state) and
        // replaced the made-up favourites; only the paired walkthrough below takes the phone's data.
        WatchStore.phoneIsolated = true
        try {
            walkWithoutPhone()
        } finally {
            WatchStore.phoneIsolated = false
            // The phone's own places and trip come back (nothing happens without a phone).
            runBlocking { withTimeoutOrNull(10_000L) { WatchStore.refresh(context) } }
        }
    }

    private fun walkWithoutPhone() {
        run("Watch walkthrough") {
            step("prepare") { prepare(feed = true) }
            step("launch: start page") { launch() }
            step("start page: crown and finger") { startScroll() }
            step("start page: planned trip") { planned() }
            step("settings") { settings() }
            step("settings: map brighter (rv142)") { mapBrightenSetting() }
            step("settings: swipe back") { swipeBackTo(Routes.START, "settings-back") }
            step("map (rv142)") { mapPage() }
            step("live trip: on the way to the start") { live(Live.ToStart, "trip-to-start", opensTrip = true) }
            step("live trip: boarding") { live(Live.Boarding, "trip-boarding") }
            step("live trip: on board") { live(Live.OnBoard, "trip-on-board") }
            step("live trip: overview (swipe)") { overview() }
            step("live trip: Plan B") { planB() }
            // rv144watchplanb: the phone's Plan B under the change ahead (made up: three ways from Ostkreuz).
            step("live trip: Plan B folded") { planBFolded(feed = true) }
            step("live trip: Plan B open") { planBUnfold() }
            step("live trip: Plan B detail") { planBDetail() }
            step("live trip: back to the step (swipe)") { backToAction() }
            step("live trip: tight change") { live(Live.Change, "trip-change") }
            step("live trip: delayed, estimated time") { delayed() }
            step("live trip: rescue offer") { rescue() }
            step("live trip: walk to the end") { live(Live.WalkToEnd, "trip-walk-to-end") }
            step("live trip: arrived") { live(Live.Arrived, "trip-arrived") }
            step("complications: what they show") { complications() }
            step("ambient mode") { ambient() }
            step("trip: swipe back") { tripSwipeBack() }
            step("tiles") { tiles() }
            step("trip ended") { ended() }
        }
    }

    // "new-" or "classic-" before the names of the pictures while [looks] runs.
    private var lookPrefix = ""

    /**
     * Every page in both looks of the app (ui/Look.kt), the same made-up data, to compare them:
     * "NN-new-label.png" and "NN-classic-label.png". Also the pages the walkthrough leaves out
     * because they need the network (a board, the connections) or ring (the wake-up alarm).
     */
    @Test(timeout = STORE_HARD_MILLIS)
    fun looks() {
        assumeTrue("only with -Pnextstop.wear.looks=on", mode() == "looks")
        WatchStore.phoneIsolated = true
        WatchStore.phoneShownConnected = true
        WatchStore.phone.value = PhoneLink.Connected
        try {
            run("Watch looks") {
                step("language") { step.facts["locale"] = setWatchAppLanguage(context, "de-DE") }
                step("prepare") { prepare(feed = true) }
                for (classic in listOf(false, true)) {
                    lookPrefix = if (classic) "classic-" else "new-"
                    val name = if (classic) "classic" else "new"
                    step("$name: chosen") {
                        instrumentation.runOnMainSync { WatchStore.chooseClassicDesign(context, classic) }
                        if (WatchStore.classicDesign.value != classic) throw StepFailure("the look was not chosen")
                    }
                    step("$name: start page") { launch() }
                    step("$name: the station nearby") { startStation() }
                    step("$name: planned trip") { planned() }
                    step("$name: settings") { settings() }
                    step("$name: settings, swipe back") { swipeBackTo(Routes.START, "settings-back") }
                    step("$name: map") { mapPage() }
                    step("$name: departures") { opened(OpenRequest.Departures(WatchScenarios.alexanderplatz), Routes.DEPARTURES, "board") }
                    step("$name: where to") { opened(OpenRequest.Search, Routes.ROUTE, "where-to") }
                    step("$name: connections") { opened(OpenRequest.Results(WatchScenarios.adlershof), Routes.RESULTS, "results") }
                    step("$name: to the start") { live(Live.ToStart, "trip-to-start", opensTrip = true) }
                    step("$name: boarding") { live(Live.Boarding, "trip-boarding") }
                    step("$name: on board") { live(Live.OnBoard, "trip-on-board") }
                    step("$name: get off") { live(Live.GetOff, "trip-get-off") }
                    step("$name: overview") { overview() }
                    step("$name: Plan B folded") { planBFolded(feed = true) }
                    step("$name: Plan B open") { planBUnfold() }
                    step("$name: Plan B detail") { planBDetail() }
                    step("$name: back to the step") { backToAction() }
                    step("$name: change") { live(Live.Change, "trip-change") }
                    step("$name: delayed") { delayed() }
                    step("$name: rescue") { rescue() }
                    step("$name: walk to the end") { live(Live.WalkToEnd, "trip-walk-to-end") }
                    step("$name: arrived") { live(Live.Arrived, "trip-arrived") }
                    step("$name: always-on") { ambient() }
                    step("$name: tiles") { tiles() }
                    step("$name: trip ended") { ended() }
                    step("$name: wake-up alarm") { wakeAlarm() }
                }
            }
        } finally {
            lookPrefix = ""
            instrumentation.runOnMainSync { WatchStore.chooseClassicDesign(context, false) }
            setWatchAppLanguage(context, null)
            WatchStore.phoneShownConnected = false
            WatchStore.phoneIsolated = false
        }
    }

    /** Opens [request] as a tile does and shoots its page once it has loaded (the network's part), and scrolled on. */
    private fun opened(request: OpenRequest, route: String, label: String) {
        instrumentation.runOnMainSync { OpenRequest.pending.value = request }
        waitPage(route)
        val loaded = ui.poll(25_000) {
            if (ui.first(WatchUiTags.DEPARTURES_LOADING) == null && DEPARTURES_LOADING_TEXTS.none { ui.textsContaining(it).isNotEmpty() }) true else null
        }
        step.facts["loaded"] = loaded == true
        ui.pause(2_500)
        shot(label)
        step.facts["crown"] = ui.rotary(4)
        ui.pause(600)
        shot("$label-crown")
        instrumentation.runOnMainSync { OpenRequest.pending.value = OpenRequest.StartPage }
        waitPage(Routes.START)
    }

    /** The page of the wake-up alarm with a made-up ring, quieted again afterwards. */
    private fun wakeAlarm() {
        val now = System.currentTimeMillis()
        instrumentation.runOnMainSync {
            WakeRing.ringing.value = WakeInfo("walk:wake", WatchScenarios.ostkreuz.name, "13:17", 1, now + 10 * 60_000L)
        }
        context.startActivity(Intent(context, WakeAlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        ui.pause(2_500)
        shot("wake-alarm")
        // The page closes by itself once nothing rings.
        instrumentation.runOnMainSync { WakeRing.ringing.value = null }
        ui.pause(1_000)
    }

    @Test(timeout = HARD_MILLIS)
    fun paired() {
        assumeTrue("only with -Pnextstop.wear.paired=on", mode() == "paired")
        run("Watch walkthrough (paired)") {
            step("prepare") { prepare(feed = false) }
            step("launch: start page") { launch() }
            step("paired: the phone's trip on the watch") { pairedTrip() }
            step("paired: overview (swipe)") { overview() }
            // rv144watchplanb: the phone's Plan B, where its Live-Fahrt had one for the simulated trip (skipped else).
            step("paired: Plan B folded") { planBFolded(feed = false) }
            step("paired: Plan B open") { planBUnfold() }
            step("paired: Plan B detail") { planBDetail() }
            step("paired: back to the step (swipe)") { backToAction() }
            step("paired: tile of the trip") { tiles(only = listOf("LiveTripTileService")) }
        }
    }

    // ---- The frame: steps, screenshots, the folder of the results ----

    private fun run(title: String, steps: () -> Unit) {
        val started = SystemClock.elapsedRealtime()
        startedAt = System.currentTimeMillis()
        dir = outputDir()
        ui = WatchDriver(instrumentation)
        ui.deadline = started + if (mode() == "looks") LOOKS_MILLIS else OVERALL_MILLIS
        report = WalkReport(dir, title)
        report.info["started"] = OffsetDateTime.now().toString()
        report.info["device"] = Build.MANUFACTURER + " " + Build.MODEL + ", API " + Build.VERSION.SDK_INT
        report.info["language"] = Locale.getDefault().toLanguageTag()
        report.info["app"] = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        report.info["screen"] = context.resources.configuration.let { (if (it.isScreenRound) "round " else "square ") + it.screenWidthDp + " dp" }
        report.info["clippedTexts"] = 0
        try {
            steps()
        } finally {
            if (injected) {
                try {
                    feed(WatchScenarios.ended(System.currentTimeMillis()))
                } catch (e: Exception) {
                    Log.w(LOG_TAG, "made-up trip not ended", e)
                }
            }
        }
        // Last: whether the app crashed or stopped responding meanwhile (fails the test).
        val health = health()
        report.info["seconds"] = (SystemClock.elapsedRealtime() - started) / 1000
        report.write()
        Log.i(LOG_TAG, "done: " + report.failed + " of " + report.steps.size + " steps failed; results in " + dir)
        assertTrue("no report in $dir", File(dir, "report.json").length() > 0)
        assertTrue("the app crashed or did not respond: $health", health.isEmpty())
    }

    /** Where the results go: as the phone's walkthrough (the folder the Android Gradle Plugin copies back). */
    @Suppress("DEPRECATION") // externalMediaDirs: the one folder both the app and the shell may write to.
    private fun outputDir(): File {
        val asked = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let { File(it) }
        val own = context.externalMediaDirs.firstOrNull()?.let { File(it, "additional_test_output") }
        val tried = listOfNotNull(asked, own)
        val folder = tried.firstOrNull { candidate ->
            candidate.mkdirs()
            try {
                File(candidate, "probe.tmp").apply { writeText("x") }.delete()
                true
            } catch (e: Exception) {
                false
            }
        } ?: throw AssertionError("no folder on the device to write the results to; tried $tried")
        folder.listFiles()?.forEach { file ->
            if (file.isFile && (file.name.endsWith(".png") || file.name.endsWith(".txt") || file.name.startsWith("report."))) file.delete()
        }
        return folder
    }

    private fun step(name: String, block: () -> Unit) {
        step = WalkReport.Step(report.steps.size + 1, name)
        report.steps += step
        val start = SystemClock.elapsedRealtime()
        if (start >= ui.deadline) {
            step.status = "skipped"
            step.message = "the time limit of the run (" + OVERALL_MILLIS / 60_000 + " min) was reached"
        } else {
            try {
                block()
                // An app that stopped responding shows the system's dialog over everything.
                ui.anrDialog()?.let { throw StepFailure("the system says an app does not respond: $it") }
            } catch (skip: StepSkip) {
                step.status = "skipped"
                step.message = skip.message
            } catch (failure: Throwable) {
                step.status = "failed"
                step.message = if (failure is StepFailure) failure.message else failure.toString() + " at " + failure.stackTrace.take(4).joinToString(" < ")
                Log.w(LOG_TAG, "step failed: $name", failure)
                try {
                    shot("FAILED-" + name.replace(' ', '-').replace(":", "").replace("(", "").replace(")", ""))
                } catch (e: Throwable) {
                    // The failure itself is in the report.
                }
            }
        }
        step.millis = SystemClock.elapsedRealtime() - start
        try {
            report.write()
        } catch (e: Exception) {
            Log.w(LOG_TAG, "report not written", e)
        }
    }

    /** A screenshot "NN-label.png" and, next to it, the screen as text ("NN-label.txt"). */
    private fun shot(label: String) {
        pictures++
        val name = String.format(Locale.ROOT, "%02d-%s", pictures, lookPrefix + label)
        // rv164: the store pictures (storeShots): the settled screen of this label, as the listing's picture.
        store?.take(label)?.let { step.facts["storeShot"] = it }
        if (ui.screenshot(File(dir, "$name.png"))) step.screenshots += "$name.png"
        // rv118: texts that reach past the round screen (WatchDriver.clippedTexts), as a hint.
        val clipped = try {
            ui.clippedTexts()
        } catch (e: Exception) {
            emptyList()
        }
        if (clipped.isNotEmpty()) {
            @Suppress("UNCHECKED_CAST")
            val all = step.facts.getOrPut("clipped") { ArrayList<String>() } as MutableList<String>
            clipped.forEach { all += "$name: $it" }
            report.info["clippedTexts"] = ((report.info["clippedTexts"] as? Int) ?: 0) + clipped.size
        }
        File(dir, "$name.txt").writeText(ui.dump() + clipped.joinToString("") { "# clipped: $it\n" })
    }

    // rv164: the store pictures of the pass that runs, null outside storeShots (see shot).
    private var store: WatchStoreShooter? = null

    /**
     * rv164: the watch's pictures for the store listing and the website (docs/store-shots.md): for
     * each language (nextstopStoreLocales, "de-DE,en-US") the steps of the walkthrough that show the
     * watch at its best, on the made-up data of the phone, without a phone. Pictures in
     * store-shots/<locale>/watch/NN-key.png beside index.json.
     */
    @Test(timeout = STORE_HARD_MILLIS)
    fun storeShots() {
        assumeTrue("only with :wear:storeShots", mode() == "store")
        WatchStore.phoneIsolated = true
        // rv173: the made-up data stands for a connected phone (no "Next Stop not found" note).
        WatchStore.phoneShownConnected = true
        // rv196: the picture of a stop keeps its lift notice, whatever the phone's choice.
        WatchStore.liftNoticesForced = true
        WatchStore.phone.value = PhoneLink.Connected
        val passes = ArrayList<Pair<String, Map<String, String>>>()
        var root: File? = null
        try {
            watchStoreLocales(InstrumentationRegistry.getArguments().getString("nextstopStoreLocales")).forEachIndexed { index, locale ->
                run("Watch store pictures $locale") {
                    val folder = File(dir, "store-shots").apply { if (index == 0) deleteRecursively(); mkdirs() }
                    root = folder
                    val shooter = WatchStoreShooter(folder, { ui.screenshot(it) }, { ui.dump() }, locale)
                    step("language") {
                        step.facts["locale"] = setWatchAppLanguage(context, locale)
                    }
                    store = shooter
                    try {
                        step("prepare") { prepare(feed = true) }
                        step("launch: start page") { launch() }
                        if (storeWants("start-station") || storeWants("start-scrolled")) step("start page: the station nearby") { startStation() }
                        if (storeWants("start-planned")) step("start page: planned trip") { planned() }
                        if (storeWants("map")) step("map (rv142)") { mapPage() }
                        val trip = listOf("trip-on-board", "trip-overview", "trip-plan-b-open", "trip-plan-b-detail").any { storeWants(it) }
                        if (trip) {
                            step("live trip: on the way to the start") { live(Live.ToStart, "trip-to-start", opensTrip = true) }
                            step("live trip: on board") { live(Live.OnBoard, "trip-on-board") }
                            step("live trip: overview (swipe)") { overview() }
                            step("live trip: Plan B folded") { planBFolded(feed = true) }
                            step("live trip: Plan B open") { planBUnfold() }
                            step("live trip: Plan B detail") { planBDetail() }
                        }
                        if (storeWants("tile-next") || storeWants("tile-livetrip")) step("tiles") { tiles(WATCH_STORE_TILES) }
                    } finally {
                        store = null
                    }
                    passes += locale to LinkedHashMap(shooter.taken)
                }
            }
        } finally {
            store = null
            WatchStore.phoneIsolated = false
            WatchStore.phoneShownConnected = false
            WatchStore.liftNoticesForced = null
            try {
                setWatchAppLanguage(context, null)
            } catch (e: Exception) {
                Log.w(LOG_TAG, "language not put back", e)
            }
            root?.let { WatchStoreShooter.writeIndex(it, passes) }
        }
        assertTrue("no store picture of the watch", passes.any { it.second.isNotEmpty() })
    }

    // ---- Feeding the made-up data of the phone ----

    /** One data item of the phone, through the watch's own path (PhoneItems.take, as WatchDataService). */
    private fun feed(item: WatchScenarios.Item) {
        WatchStore.load(context)
        val changed = PhoneItems.take(context, item.path, WatchScenarios.NODE, item.json)
        if (changed) PhoneItems.onChanged(context)
    }

    /** The state [state] of the made-up trip, written now (so it is fresh for the step, see TripSnapshot.stale). */
    private fun feedLive(state: Live) {
        feed(WatchScenarios.live(state, System.currentTimeMillis()))
        injected = true
        step.facts["fed"] = state.name
    }

    private fun page(route: String) = ui.first(WatchUiTags.page(route))

    private fun waitPage(route: String, timeoutMillis: Long = 8_000L) =
        ui.waitFor(WatchUiTags.page(route), timeoutMillis, "the page \"$route\"")

    /** The texts of the node with [tag] (the page of the trip shown, a card), for the report. */
    private fun textsOf(tag: String): List<String> = ui.first(tag)?.let { ui.textsOf(it) }.orEmpty()

    // ---- The steps ----

    private fun prepare(feed: Boolean) {
        val granted = ArrayList<String>()
        listOf(
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.POST_NOTIFICATIONS",
        ).forEach { permission ->
            val said = ui.shell("pm grant " + context.packageName + " " + permission).trim()
            granted += if (said.isEmpty()) permission.substringAfterLast('.') else permission.substringAfterLast('.') + ": " + said
        }
        step.facts["granted"] = granted
        step.facts["results"] = dir.path
        WatchStore.load(context)
        if (feed) forgetMadeUpEnd()
        step.facts["phone"] = WatchStore.phone.value.name
        step.facts["tripBefore"] = WatchStore.trip.value.let { if (it.active) "running (" + (if (it.fromPhone) "phone" else "watch") + ")" else "none" }
        if (feed) {
            // No trip, and the favourites the phone would send.
            feed(WatchScenarios.ended(System.currentTimeMillis()))
            feed(WatchScenarios.places(System.currentTimeMillis(), location = storePosition()))
            step.facts["fed"] = "places (2 favourites, 1 saved, 1 recent), no trip"
        }
    }

    /**
     * rv128 review: a made-up trip ended by hand on the watch ("End trip") in an earlier run leaves
     * its key as ended (WatchStore.endedOnWatch); the same made-up trip of this run, begun "2 minutes
     * ago", would then be dropped without a word if that end came less than 2 minutes before. Only
     * the mark of a made-up trip (KEY_PREFIX) goes; one of a real trip stays and is not named.
     */
    private fun forgetMadeUpEnd() {
        val store = context.getSharedPreferences("wear-store", Context.MODE_PRIVATE)
        val key = store.getString("ended-trip", null)
        val madeUp = key?.startsWith(WatchScenarios.KEY_PREFIX) == true
        step.facts["endedOnWatchBefore"] = when {
            key == null -> "none"
            madeUp -> "$key (made up; forgotten)"
            else -> "a real trip (kept)"
        }
        if (madeUp) store.edit().remove("ended-trip").remove("ended-at").commit()
    }

    private fun launch() {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: throw StepFailure("the app has no page to start")
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        if (ui.poll(8_000) { page(Routes.START) ?: page(Routes.TRIP) } == null) {
            val component = intent.component?.flattenToShortString() ?: throw StepFailure("the start page is not known")
            step.facts["startedOverShell"] = ui.shell("am start -n $component").trim()
        }
        ui.poll(20_000) { page(Routes.START) ?: page(Routes.TRIP) } ?: throw StepFailure("neither the start page nor the trip came up within 28 s")
        // The entrance of the rows and the first load of the departures nearby.
        ui.pause(2_500)
        step.facts["page"] = if (page(Routes.TRIP) != null) "trip" else "start"
        shot("start")
    }

    private fun startScroll() {
        waitPage(Routes.START)
        step.facts["crownDown"] = ui.rotary(4)
        shot("start-crown-down")
        step.facts["fingerDown"] = ui.scrollForward(waitPage(Routes.START))
        shot("start-finger-down")
        step.facts["crownUp"] = ui.rotary(-12)
        if (step.facts["crownDown"] == "none") step.facts["note"] = "the crown did not move the list (rotary input not taken)"
    }

    /**
     * rv190: the start page with the station nearby (the store run's position, S+U
     * Alexanderplatz: one place with all its products) and its live departures, then scrolled
     * down a bit to the departures below; then back to the top.
     */
    private fun startStation() {
        val list = waitPage(Routes.START)
        ui.poll(30_000) { ui.first(WatchUiTags.START_NEARBY_HEADER) }
            ?: throw StepFailure("the station nearby did not show on the start page within 30 s")
        // The departures settle under the header (their entrance, live times).
        ui.pause(2_500)
        step.facts["station"] = ui.first(WatchUiTags.START_NEARBY_HEADER)?.let { ui.textOf(it) } ?: ""
        shot("start-station")
        step.facts["crownDown"] = ui.rotary(3)
        if (step.facts["crownDown"] == "none") step.facts["fingerDown"] = ui.scrollForward(list)
        ui.pause(1_200)
        shot("start-scrolled")
        step.facts["crownUp"] = ui.rotary(-12)
        ui.pause(600)
    }

    private fun planned() {
        waitPage(Routes.START)
        feed(WatchScenarios.places(System.currentTimeMillis(), planned = true, plannedInMinutes = 42, location = storePosition()))
        step.facts["fed"] = "places with a planned trip, leaving in 42 min"
        val entry = ui.poll(5_000) { ui.first(WatchUiTags.START_PLANNED) }
            ?: ui.findByScrolling(WatchUiTags.page(Routes.START), WatchUiTags.START_PLANNED, screens = 10)
            ?: throw StepFailure("the planned trip did not show on the start page")
        step.facts["planned"] = ui.textOf(entry)
        shot("start-planned")
        // Back to no planned trip for the rest of the run.
        feed(WatchScenarios.places(System.currentTimeMillis(), location = storePosition()))
        step.facts["plannedGone"] = ui.poll(5_000) { if (ui.first(WatchUiTags.START_PLANNED) == null) true else null } == true
    }

    private fun settings() {
        waitPage(Routes.START)
        val button = ui.findByScrolling(WatchUiTags.page(Routes.START), WatchUiTags.START_SETTINGS, screens = 20)
            ?: throw StepFailure("no settings button on the start page")
        step.facts["pressedBy"] = ui.click(button)
        waitPage(Routes.SETTINGS)
        ui.pause(800)
        shot("settings")
        step.facts["crown"] = ui.rotary(5)
        shot("settings-crown")
        step.facts["finger"] = ui.scrollForward(waitPage(Routes.SETTINGS))
        shot("settings-end")
        step.facts["texts"] = ui.first(WatchUiTags.page(Routes.SETTINGS))?.let { ui.textsOf(it).take(30) }
    }

    /** rv142: the switch "Karte heller anzeigen" in the settings, as it is (off by default; not switched). */
    private fun mapBrightenSetting() {
        val list = WatchUiTags.page(Routes.SETTINGS)
        val switch = ui.findByScrolling(list, WatchUiTags.SETTINGS_MAP_BRIGHTEN, screens = 20)
            ?: throw StepSkip("no switch \"Karte heller anzeigen\" in the settings")
        step.facts["checked"] = switch.isChecked
        step.facts["stored"] = WatchStore.mapBrighten.value
        ui.pause(400)
        shot("settings-map-brighten")
    }

    /**
     * rv142: the map of the start page, its picture as far as it comes (without a paired phone
     * the sketch with "No phone connected"), and the credit of the map data at the bottom edge;
     * then back to the start page. Skipped where the start page has no map button.
     */
    private fun mapPage() {
        waitPage(Routes.START)
        val button = ui.findByScrolling(WatchUiTags.page(Routes.START), WatchUiTags.START_MAP, screens = 20)
            ?: throw StepSkip("no map button on the start page")
        step.facts["pressedBy"] = ui.click(button)
        if (ui.poll(6_000) { page(Routes.MAP) } == null) throw StepSkip("the map did not open")
        if (mode() == "store") {
            // rv185: the store picture shows the map itself: the position and the stops (BVG, else
            // Transitous) first, not "Suche Standort…" / "Lade Haltestellen…".
            val ready = ui.poll(25_000) { if (MAP_LOADING_TEXTS.none { ui.textsContaining(it).isNotEmpty() }) true else null }
            step.facts["mapReady"] = ready == true
            // rv186: no phone in this run: the watch draws the map picture itself; its status line
            // ("Lade Karte…", or a problem) is gone once the picture is there.
            val picture = ui.poll(40_000) { if (MAP_PICTURE_TEXTS.none { ui.textsContaining(it).isNotEmpty() }) true else null }
            step.facts["mapPicture"] = picture == true
            ui.pause(2_000)
        } else {
            ui.pause(2_500)
        }
        shot("map")
        // A question of the system over the map (the location) is closed first.
        step.facts["dialog"] = ui.closeDialog()
        // rv188: the stop picture is a bonus; when it fails the map picture stands and the run goes on.
        if (mode() == "store") runCatching { mapStop() }.onFailure { step.facts["mapStop"] = it.message ?: it.toString() }
        ui.swipeBack()
        if (ui.poll(4_000) { page(Routes.START) } == null) {
            ui.swipeBack()
            ui.poll(4_000) { page(Routes.START) }
        }
    }

    /**
     * rv188: the store picture of a stop opened from the map: the map chooses a stop as a first tap
     * would (WatchStore.mapStorePick), its name below is tapped, and once its departures are loaded
     * (no placeholder rows, no "Lädt…") the page is shot; then back to the map.
     */
    private fun mapStop() {
        WatchStore.mapStorePick.value = true
        try {
            val chosen = ui.poll(8_000) { ui.first(WatchUiTags.MAP_STOP_CHOSEN) }
                ?: throw StepSkip("the map chose no stop")
            step.facts["stop"] = ui.textsOf(chosen).take(3)
            step.facts["stopPressedBy"] = ui.click(chosen)
            if (ui.poll(6_000) { page(Routes.DEPARTURES) } == null) throw StepSkip("the departures did not open")
            val loaded = ui.poll(30_000) {
                if (ui.first(WatchUiTags.DEPARTURES_LOADING) == null && DEPARTURES_LOADING_TEXTS.none { ui.textsContaining(it).isNotEmpty() }) true else null
            }
            step.facts["departuresLoaded"] = loaded == true
            ui.pause(1_500)
            shot("map-stop")
            ui.swipeBack()
            if (ui.poll(4_000) { page(Routes.MAP) } == null) {
                ui.swipeBack()
                ui.poll(4_000) { page(Routes.MAP) }
            }
        } finally {
            WatchStore.mapStorePick.value = false
        }
    }

    /** The swipe back from the left edge, until [route] is on screen. */
    private fun swipeBackTo(route: String, label: String) {
        ui.swipeBack()
        if (ui.poll(4_000) { page(route) } == null) {
            // Once more: the first may have been taken as a scroll.
            ui.swipeBack()
            ui.poll(4_000) { page(route) } ?: throw StepFailure("the swipe back did not lead to \"$route\"")
            step.facts["swipes"] = 2
        } else {
            step.facts["swipes"] = 1
        }
        ui.pause(600)
        shot(label)
    }

    /** Feeds [state], waits for the trip page ([opensTrip]: the app has to open it by itself) and shoots its step. */
    private fun live(state: Live, label: String, opensTrip: Boolean = false) {
        if (!opensTrip && page(Routes.TRIP) == null) throw StepSkip("the trip page is not open")
        feedLive(state)
        if (opensTrip) {
            opensByItself()
        } else {
            waitPage(Routes.TRIP, 4_000L)
        }
        ui.waitFor(WatchUiTags.TRIP_ACTION, 6_000, "the page of the step")
        // The step changes softly (the label, the minutes).
        ui.pause(1_500)
        step.facts["shown"] = textsOf(WatchUiTags.TRIP_ACTION).take(20)
        shot(label)
    }

    /**
     * rv122: the trip just fed has to open its page by itself (WearApp: a trip that starts opens
     * its page wherever the app is). Where it does not, the facts say what the watch holds (the
     * trip in WatchStore right after the feed and after the wait, what the auto-open decided),
     * and the page is opened as a tap on the trip's ongoing activity does (OpenRequest.Trip),
     * so the steps of the trip after this one still run; the step itself fails.
     */
    private fun opensByItself() {
        step.facts["storeAfterFeed"] = tripFacts()
        val opened = ui.poll(10_000L) { page(Routes.TRIP) }
        step.facts["openedByItself"] = opened != null
        if (opened != null) return
        step.facts["storeAfterWait"] = tripFacts()
        step.facts["lastPhoneTrip"] = WatchStore.lastPhoneTrip.value.toString()
        step.facts["autoOpen"] = CompanionAutoOpen.last.value?.outcome?.name ?: "none"
        instrumentation.runOnMainSync { OpenRequest.pending.value = OpenRequest.Trip }
        val byRequest = ui.poll(6_000L) { page(Routes.TRIP) } != null
        step.facts["openedByRequest"] = byRequest
        throw StepFailure(
            "the app did not open the trip page by itself within 10 s (trip in the store: " + tripFacts() + "); " +
                if (byRequest) "opened as from the ongoing activity, the next steps go on" else "it did not open as from the ongoing activity either",
        )
    }

    /** The trip the watch holds now, in a few words (active, kind, from the phone, its node, stale). */
    private fun tripFacts(): String = WatchStore.trip.value.let { trip ->
        "active=" + trip.active + " kind=" + trip.kind + " fromPhone=" + trip.fromPhone + " node=" + trip.node +
            " stale=" + trip.stale(System.currentTimeMillis())
    }

    private fun overview() {
        waitPage(Routes.TRIP)
        if (ui.first(WatchUiTags.TRIP_ACTION) == null) throw StepSkip("the page of the step is not on screen")
        ui.swipeToNextPage()
        ui.poll(4_000) { ui.first(WatchUiTags.TRIP_OVERVIEW)?.takeIf { ui.first(WatchUiTags.TRIP_ACTION) == null } }
            ?: throw StepFailure("the swipe to the left did not open the overview")
        ui.pause(800)
        shot("trip-overview")
        step.facts["shown"] = textsOf(WatchUiTags.TRIP_OVERVIEW).take(30)
        // The crown scrolls the list of the overview (the pager takes none: rotaryScrollableBehavior = null).
        step.facts["crown"] = ui.rotary(4)
        shot("trip-overview-crown")
    }

    private fun planB() {
        if (ui.first(WatchUiTags.TRIP_OVERVIEW) == null) throw StepSkip("the overview is not on screen")
        val button = ui.findByScrolling(WatchUiTags.TRIP_OVERVIEW, WatchUiTags.TRIP_PLAN_B, screens = 16)
            ?: throw StepFailure("no Plan B at the end of the overview")
        step.facts["pressedBy"] = ui.click(button)
        val menu = ui.waitFor(WatchUiTags.TRIP_PLAN_B_MENU, 4_000, "the menu of Plan B")
        ui.pause(600)
        step.facts["choices"] = ui.textsOf(menu).take(10)
        shot("trip-plan-b")
        // Closed with the swipe back (its BackHandler), not picked: a pick searches the network.
        ui.swipeBack()
        step.facts["closedBySwipe"] = ui.poll(4_000) { if (ui.first(WatchUiTags.TRIP_PLAN_B_MENU) == null) true else null } == true
        if (step.facts["closedBySwipe"] != true) {
            ui.back()
            ui.poll(3_000) { if (ui.first(WatchUiTags.TRIP_PLAN_B_MENU) == null) true else null }
                ?: throw StepFailure("the menu of Plan B did not close")
        }
        if (page(Routes.TRIP) == null) throw StepFailure("closing Plan B left the trip page")
    }

    /**
     * rv144watchplanb: the phone's Plan B folded under the change ahead of the overview ([feed]: the
     * made-up state with it; else the phone's own, skipped where it sent none).
     */
    private fun planBFolded(feed: Boolean) {
        if (ui.first(WatchUiTags.TRIP_OVERVIEW) == null) throw StepSkip("the overview is not on screen")
        if (feed) feedLive(Live.PlanB)
        val sent = ui.poll(if (feed) 4_000L else 1_000L) { WatchStore.trip.value.planB }
        step.facts["planBSent"] = sent != null
        if (sent == null) throw StepSkip("the trip has no Plan B (the phone's Live-Fahrt showed none)")
        val row = ui.findByScrolling(WatchUiTags.TRIP_OVERVIEW, WatchUiTags.TRIP_PLAN_B_ROW, screens = 12)
            ?: throw StepFailure("no Plan B under the change ahead")
        step.facts["row"] = ui.textsOf(row).take(6)
        step.facts["waysShownFolded"] = ui.all(WatchUiTags.TRIP_PLAN_B_WAY).size
        ui.pause(500)
        shot("trip-plan-b-folded")
    }

    /** rv144watchplanb: a tap unfolds Plan B in place: the plan's dashed card and a card per way; the crown scrolls through them. */
    private fun planBUnfold() {
        val row = ui.first(WatchUiTags.TRIP_PLAN_B_ROW) ?: throw StepSkip("Plan B is not on screen")
        // rr144 review: where the phone's setting unfolds the change by itself it is open already; a tap would fold it.
        val openAlready = ui.all(WatchUiTags.TRIP_PLAN_B_WAY).isNotEmpty()
        step.facts["openAlready"] = openAlready
        if (!openAlready) step.facts["pressedBy"] = ui.click(row)
        // rv167 (the owner's run: the head of Plan B at the foot of the round screen): the ways
        // unfold below it, out of sight; the list is scrolled on until the first is on screen.
        ui.pause(600)
        ui.findByScrolling(WatchUiTags.TRIP_OVERVIEW, WatchUiTags.TRIP_PLAN_B_WAY, screens = 4)
            ?: ui.waitFor(WatchUiTags.TRIP_PLAN_B_WAY, 4_000, "the ways of Plan B")
        // The unfolding takes 250 ms.
        ui.pause(700)
        step.facts["own"] = ui.first(WatchUiTags.TRIP_PLAN_B_OWN)?.let { ui.textsOf(it) }.orEmpty()
        step.facts["ways"] = ui.all(WatchUiTags.TRIP_PLAN_B_WAY).map { ui.textsOf(it).joinToString(" ") }
        shot("trip-plan-b-open")
        step.facts["crown"] = ui.rotary(3)
        ui.pause(400)
        shot("trip-plan-b-open-crown")
    }

    /** rv144watchplanb: a way's page ("Diesen nehmen", "Zurück"), left with "Zurück": taking it would message the phone. */
    private fun planBDetail() {
        val way = ui.findByScrolling(WatchUiTags.TRIP_OVERVIEW, WatchUiTags.TRIP_PLAN_B_WAY, screens = 6)
            ?: throw StepSkip("no way of Plan B on screen")
        step.facts["pressedBy"] = ui.click(way)
        val page = ui.waitFor(WatchUiTags.TRIP_PLAN_B_DETAIL, 4_000, "the page of the way")
        ui.pause(700)
        step.facts["shown"] = ui.textsOf(page).take(15)
        step.facts["take"] = ui.first(WatchUiTags.TRIP_PLAN_B_TAKE) != null
        shot("trip-plan-b-detail")
        val back = ui.findByScrolling(WatchUiTags.TRIP_PLAN_B_DETAIL, WatchUiTags.TRIP_PLAN_B_BACK, screens = 4)
        if (back != null) {
            ui.pause(300)
            shot("trip-plan-b-detail-buttons")
            ui.click(back)
            step.facts["closedBy"] = "Zurück"
        } else {
            ui.swipeBack()
            step.facts["closedBy"] = "swipe"
        }
        ui.poll(4_000) { if (ui.first(WatchUiTags.TRIP_PLAN_B_DETAIL) == null) true else null }
            ?: throw StepFailure("the page of the way did not close")
        if (page(Routes.TRIP) == null) throw StepFailure("closing the way's page left the trip page")
    }

    private fun backToAction() {
        waitPage(Routes.TRIP)
        if (ui.first(WatchUiTags.TRIP_ACTION) == null) {
            // rv135: flaky on the emulator right after Plan B closed (11.12.: the same binary passed
            // earlier): the page settles first, and a swipe the pager did not take is tried once
            // more, longer and slower, before the step fails (and the next ones with it).
            // (The page's own way back, HOLD_MILLIS, takes a minute: far longer than these tries, so
            // they cannot hide a swipe that never leads back.)
            var swipes = 0
            var back: android.view.accessibility.AccessibilityNodeInfo? = null
            while (back == null && swipes < 2) {
                ui.settle(if (swipes == 0) 400 else 900)
                if (ui.first(WatchUiTags.TRIP_ACTION) != null) break
                swipes++
                ui.swipeToPreviousPage(slow = swipes > 1)
                back = ui.poll(4_000) { ui.first(WatchUiTags.TRIP_ACTION) }
            }
            // rv135 review: the swipes done (0 where the page was back after settling, before any swipe).
            step.facts["swipes"] = swipes
            if (ui.first(WatchUiTags.TRIP_ACTION) == null) {
                // The page also goes back by itself after a while (HOLD_MILLIS); the swipes did not do it.
                throw StepFailure("the swipe to the right did not lead back to the page of the step")
            }
            step.facts["by"] = if (swipes > 0) "swipe" else "settling (no swipe needed)"
        } else {
            step.facts["by"] = "already there (the page went back by itself)"
        }
        if (page(Routes.TRIP) == null) throw StepFailure("the swipe left the trip page")
        ui.pause(500)
        shot("trip-action-again")
    }

    private fun delayed() {
        live(Live.Delayed, "trip-delayed")
        val texts = textsOf(WatchUiTags.TRIP_ACTION)
        step.facts["delayShown"] = texts.any { it.contains("+6") }
        // The phone's estimate is marked "ca." (German) or "~"/"approx." (English).
        step.facts["estimateMarked"] = texts.any { it.contains("ca.", ignoreCase = true) || it.contains('~') || it.contains("approx", ignoreCase = true) }
    }

    private fun rescue() {
        if (page(Routes.TRIP) == null) throw StepSkip("the trip page is not open")
        feedLive(Live.Rescue)
        val card = ui.waitFor(WatchUiTags.TRIP_RESCUE, 5_000, "the rescue card")
        ui.pause(800)
        step.facts["shown"] = ui.textsOf(card).take(15)
        shot("trip-rescue")
        // Put aside with the swipe back (its BackHandler), not switched: that would message the phone.
        ui.swipeBack()
        if (ui.poll(4_000) { if (ui.first(WatchUiTags.TRIP_RESCUE) == null) true else null } == null) {
            ui.back()
            ui.poll(3_000) { if (ui.first(WatchUiTags.TRIP_RESCUE) == null) true else null } ?: throw StepFailure("the rescue card did not go")
            step.facts["closedBy"] = "back"
        } else {
            step.facts["closedBy"] = "swipe"
        }
        if (page(Routes.TRIP) == null) throw StepFailure("putting the card aside left the trip page")
    }

    private fun complications() {
        // The complications are drawn by the watch face, which the run does not set up: what the
        // app would hand them for the trip of now, from the same functions as its data sources.
        val trip = WatchStore.trip.value
        if (!trip.active) throw StepSkip("no trip running")
        val state = tripState(trip)
        step.facts["tripState"] = state.name
        step.facts["glyph"] = tripGlyph(state, trip.product).name
        step.facts["providers"] = ui.shell("dumpsys package " + context.packageName + " | grep -c COMPLICATION_UPDATE_REQUEST").trim()
    }

    private fun ambient() {
        if (page(Routes.TRIP) == null) throw StepSkip("the trip page is not open")
        feedLive(Live.OnBoard)
        ui.pause(1_000)
        // Wear OS goes to always-on with the screen's sleep key where always-on is enabled.
        val before = ui.shell("settings get global always_on_display_enabled").trim()
        step.facts["alwaysOnBefore"] = before
        ui.shell("input keyevent KEYCODE_SLEEP")
        ui.pause(3_000)
        step.facts["power"] = ui.shell("dumpsys power | grep -m1 mWakefulness=").trim()
        val pictured = ui.screenshot(File(dir, String.format(Locale.ROOT, "%02d-ambient.png", ++pictures)))
        if (pictured) step.screenshots += String.format(Locale.ROOT, "%02d-ambient.png", pictures)
        File(dir, String.format(Locale.ROOT, "%02d-ambient.txt", pictures)).writeText(ui.dump())
        ui.shell("input keyevent KEYCODE_WAKEUP")
        ui.pause(1_500)
        step.facts["backOnTrip"] = ui.poll(4_000) { page(Routes.TRIP) } != null
        if (!pictured) throw StepSkip("no screenshot in ambient mode on this device (the screen was off)")
    }

    private fun tripSwipeBack() {
        waitPage(Routes.TRIP)
        if (ui.first(WatchUiTags.TRIP_ACTION) == null) ui.swipeToPreviousPage()
        swipeBackTo(Routes.START, "trip-swipe-back")
        // The trip goes on: its card is on the start page.
        step.facts["tripCard"] = ui.poll(3_000) { ui.first(WatchUiTags.START_TRIP_CARD) } != null
    }

    /**
     * Each tile of the app on the tile carousel of the watch, through the debug surface of Wear
     * OS (as Android Studio does it): added, shown, shot and removed again.
     */
    private fun tiles(only: List<String> = TILES) {
        if (WatchStore.trip.value.active.not() && mode() != "paired") feedLive(Live.OnBoard)
        val results = LinkedHashMap<String, String>()
        var shown = 0
        for (name in only) {
            if (ui.deadline - SystemClock.elapsedRealtime() < 15_000) {
                results[name] = "skipped: time"
                continue
            }
            val component = context.packageName + "/io.github.jnbp.nextstop.wear.tile." + name
            val added = ui.shell("am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE --es operation add-tile --ecn component $component").trim()
            val index = Regex("Index=\\[(\\d+)]").find(added)?.groupValues?.get(1)
            if (index == null) {
                results[name] = "not added: " + added.lineSequence().lastOrNull().orEmpty()
                continue
            }
            ui.shell("am broadcast -a com.google.android.wearable.app.DEBUG_SYSUI --es operation show-tile --ei index $index")
            ui.pause(3_000)
            shot("tile-" + name.removeSuffix("TileService").lowercase())
            shown++
            results[name] = "shown at index $index"
            ui.shell("am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE --es operation remove-tile --ecn component $component")
        }
        step.facts["tiles"] = results
        // Back to the app.
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        ui.poll(8_000) { page(Routes.START) ?: page(Routes.TRIP) }
        if (shown == 0) throw StepSkip("the debug surface of Wear OS took no tile on this device: " + results.values.firstOrNull())
    }

    private fun ended() {
        feed(WatchScenarios.ended(System.currentTimeMillis()))
        injected = false
        step.facts["fed"] = "the end of the trip"
        step.facts["tripActive"] = WatchStore.trip.value.active
        if (WatchStore.trip.value.active) throw StepFailure("the made-up trip did not end")
        ui.poll(5_000) { page(Routes.START) }
        ui.pause(800)
        step.facts["tripCardGone"] = ui.first(WatchUiTags.START_TRIP_CARD) == null
        shot("trip-ended")
    }

    /** The paired part: the build asked the phone emulator to start its simulated trip (PairedContract). */
    private fun pairedTrip() {
        val status = PairedContract.parse(ui.shell("cat " + PairedContract.STATUS_FILE + " 2>/dev/null"))
        step.facts["status"] = status.toString()
        if (status is PairedContract.Status.Skipped) throw StepSkip(status.reason)
        val started = status as PairedContract.Status.Started
        step.facts["phoneLink"] = WatchStore.phone.value.name
        val seconds = InstrumentationRegistry.getArguments().getString("nextstopPairedWait")?.toIntOrNull() ?: PairedContract.DEFAULT_WAIT_SECONDS
        val begin = SystemClock.elapsedRealtime()
        val trip = ui.poll(seconds * 1_000L) {
            WatchStore.trip.value.takeIf { PairedContract.isPhoneTrip(it, started.at, System.currentTimeMillis()) }
        } ?: throw StepFailure(
            "the phone's trip did not reach the watch within $seconds s (phone: " + WatchStore.phone.value.name +
                ", last state of the phone's trip: " + WatchStore.lastPhoneTrip.value + ")",
        )
        step.facts["seconds"] = (SystemClock.elapsedRealtime() - begin) / 1000.0
        step.facts["kind"] = trip.kind.name
        step.facts["line"] = trip.line
        step.facts["delayMinutes"] = trip.delayMinutes
        step.facts["planRides"] = trip.plan.size
        step.facts["simulated"] = trip.simulated
        waitPage(Routes.TRIP, 10_000)
        ui.waitFor(WatchUiTags.TRIP_ACTION, 6_000, "the page of the step")
        ui.pause(1_500)
        step.facts["shown"] = textsOf(WatchUiTags.TRIP_ACTION).take(20)
        shot("paired-trip")
    }

    /**
     * Whether the app crashed or stopped responding since the run began, from the device log
     * (the crash buffer, and the ActivityManager's "ANR in"); empty when neither. Noted in the report.
     */
    private fun health(): String {
        val since = String.format(Locale.ROOT, "%d.%03d", startedAt / 1000, startedAt % 1000)
        val pkg = context.packageName
        val crashes = try {
            ui.shell("logcat -d -b crash -T $since").lineSequence().filter { it.contains(pkg) && (it.contains("FATAL") || it.contains("Process:")) }.toList()
        } catch (e: Exception) {
            listOf("crash log not readable: $e")
        }
        val anrs = try {
            ui.shell("logcat -d -b main -b system -s ActivityManager:E -T $since").lineSequence().filter { it.contains("ANR in $pkg") }.toList()
        } catch (e: Exception) {
            emptyList()
        }
        report.info["crashes"] = crashes.size
        report.info["anrs"] = anrs.size
        return (crashes + anrs).take(5).joinToString(" | ")
    }
}

/** rv185: the public place of the store pictures (S+U Alexanderplatz), as DEMO_LAT/DEMO_LON of tools/store-shots.command. */
private const val STORE_LATITUDE = 52.521512
private const val STORE_LONGITUDE = 13.411267

/** rv185: the notes of the map while it still looks for the position or loads the stops (German and English). */
private val MAP_LOADING_TEXTS = listOf("Suche Standort", "Lade Haltestellen", "Finding your position", "Loading stops")

/** rv188: the departures still loading (German and English, R.string.loading). */
private val DEPARTURES_LOADING_TEXTS = listOf("Lädt", "Loading")

/** rv186: the status line of the map picture while it is not there (German and English, see MapImageStatusLine). */
private val MAP_PICTURE_TEXTS = listOf(
    "Lade Karte", "Loading map", "Karte vom Handy", "Map from phone",
    "Kein Handy verbunden", "No phone connected", "Karte nicht geladen", "Map not loaded",
)
