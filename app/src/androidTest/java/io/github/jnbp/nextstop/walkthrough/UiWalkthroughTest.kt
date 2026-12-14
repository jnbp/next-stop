package io.github.jnbp.nextstop.walkthrough

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.PlannedRepeats
import io.github.jnbp.nextstop.data.PlannedTrips
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.routeId
import io.github.jnbp.nextstop.ui.PlannedTripAlarms
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.ui.CoverageMapPick
import io.github.jnbp.nextstop.ui.JourneyRefreshPace
import io.github.jnbp.nextstop.ui.RegionPacks
import io.github.jnbp.nextstop.ui.RegionUpgradeState
import io.github.jnbp.nextstop.ui.SelectionCaptureLatest
import io.github.jnbp.nextstop.ui.SetupState
import io.github.jnbp.nextstop.ui.UiTags
import io.github.jnbp.nextstop.update.RELEASES_PAGE
import io.github.jnbp.nextstop.update.ReleaseInfo
import io.github.jnbp.nextstop.update.StoreBuild
import io.github.jnbp.nextstop.update.UpdateNotice
import io.github.jnbp.nextstop.update.UpdateNotices
import io.github.jnbp.nextstop.update.UpdatePrefs
import java.io.File
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

// The whole walkthrough ends within this; steps that would start later are noted as skipped.
// rv128: 9 minutes (was 7): the run of 11 Dec took 429 s and its last step (the map tab's search)
// started after the limit, so its waits ended at once although the app answered within 2 s.
// rv169: 13 minutes (was 9): the run of 14 Dec took 541 s and skipped its last five steps; the
// import tip's "Mehr" and a second journey for the walk on both maps add up to about two more.
private const val OVERALL_MILLIS = 13 * 60_000L

// JUnit's own limit, a little later: reached only if a call into the system itself never returns.
private const val HARD_MILLIS = 15 * 60_000L

// rv169: at most this many other journeys of the chart tried for a change with a walk.
private const val WALK_JOURNEY_TRIES = 6

// The search of the walkthrough: two stations of Berlin that no line links at any hour (an
// underground terminus in the north-west, an S-Bahn station in the south-east; by night other
// buses serve each), so every journey has a change whatever the clock says, and the chart has
// level words, the journey page a change with its chips. Each query is the name of the station
// as the search lists it; the word is what a result has to hold to count at all.
private const val FROM_QUERY = "U Alt-Tegel"

/**
 * rv132 review: the texts of the app that are cut on purpose (see UiWalkthroughTest.shot), by test tag,
 * each with its reason. Texts in something that scrolls (the lists, the chip rows, the Plan B chart's
 * row of columns) and fields one types in are never new clips (UiDriver.ClippedText.scrolling) and need
 * no entry here. Add an entry only with the reason why the cut is meant.
 */
private val CLIPS_ALLOWED: List<Pair<String, String>> = listOf(
    // A cut meant by design goes here as UiTags.SOME_TAG to "why it is cut"; the runs on the device
    // show what is cut (fact "clipped").
    // rv139 review: the line under getting off is read out whole (its own words, no text of its own
    // for the check); should a text of it ever be asked, its GPS part is cut on purpose first.
    UiTags.ARRIVAL_LINE to "rv139: the GPS part after the main time is cut first at a narrow width or a large font; the main time stays whole",
)
private const val FROM_WORD = "Alt-Tegel"
private const val TO_QUERY = "S Adlershof"
private const val TO_WORD = "Adlershof"

// Typed into the search of the settings: a keyword of the transfer times in both languages' index, and a word nothing has.
private const val SETTINGS_QUERY = "puffer"
private const val SETTINGS_QUERY_NOTHING = "qqzz"

// How long after the chart came up the hint of the answering source is looked for again.
private const val SOURCE_HINT_AFTER_MILLIS = 8_000L

private const val LOG_TAG = "UiWalkthrough"

// r66, part 2 (the selection check, see selectionCheck): its own limits. Ten pairs at about two and a
// half minutes each; with every level held ("-Pnextstop.selection.full=true") about eight each.
// rv72: 27 (was 25) for the eleventh pair (11dresden); a stalled search an hour later now gives up after 25 s, not 60.
// rv78: 30, the run of 9 Dec cut the last pair (10sev) off at 27.
// rv115: the limit grows with the pairs of the run (selectionLimitMillis in SelectionPool.kt: 30 min
// for the eleven fixed ones as before, about 38 with the three of the pool, 96 "wide").
// The test's own timeout: above a wide run; a wide run with every level held is cut at 145 min.
private const val SELECTION_HARD_MILLIS = 150 * 60_000L

// A pair begins only with this much time left (ms): one that is cut short leaves no stability to judge.
private const val SELECTION_PAIR_MILLIS = 140_000L

// rv86: how often a capture and the level bar are read at most while the journeys noted keep changing.
private const val SELECTION_CAPTURE_READS = 3
private const val SELECTION_PAIR_FULL_MILLIS = 440_000L

// rv164: the store pictures (storeShots): a pass (one language, one theme) ends within this; the
// whole run within the hard limit (four passes and the region data at the start).
// rv173: 7 min cut the English passes of the first real run short (no pictures after the journey page).
// rv174: 15 min with the pictures of the list, the options, the sun side and the boarding hint.
private const val STORE_PASS_MILLIS = 15 * 60_000L
private const val STORE_HARD_MILLIS = 70 * 60_000L

// rv164: the search of the store pictures: public stations, a change at Zoologischer Garten (S-Bahn to U9)
// whose way through the station is measured, so the pictures show the small and the big walk map.
private const val STORE_FROM_QUERY = "S+U Hauptbahnhof"
private const val STORE_FROM_WORD = "Hauptbahnhof"
private const val STORE_TO_QUERY = "U Rathaus Steglitz"
private const val STORE_TO_WORD = "Rathaus Steglitz"

// rv180: the sun side needs a ride of 20 minutes or more above ground; the main search rides in
// tunnels (the north-south tunnel, the U9). Its picture comes from a search of its own along the
// Stadtbahn and out to the east, public stations only.
private const val STORE_SUN_FROM_QUERY = "S+U Zoologischer Garten"
private const val STORE_SUN_FROM_WORD = "Zoologischer Garten"
private const val STORE_SUN_TO_QUERY = "S Erkner"
private const val STORE_SUN_TO_WORD = "Erkner"

/** A step that needs something an earlier one did not reach: noted as skipped, not as failed. */
private class StepSkip(message: String) : Exception(message)

/**
 * Walks through the app on a device as a user would and leaves screenshots and a report
 * (report.md, report.json): see docs/ui-walkthrough.md for how to run it and where they end up.
 *
 * It works on live data, so it notes what it sees (how many columns, which words, which chips)
 * and judges only the structure: a page came up, a control was there. A step that fails is
 * noted with a screenshot and the next one goes on; the test itself fails only when no report
 * could be written. Before the app starts, it marks the setup as done and unlocks the developer
 * options in the app's own settings, and it grants the position and notification permissions.
 */
@RunWith(AndroidJUnit4::class)
class UiWalkthroughTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var ui: UiDriver
    private lateinit var dir: File
    private lateinit var report: WalkReport

    // The time limit of this run (part 1 or the selection check), for the message of a step past it.
    private var runLimitMillis = OVERALL_MILLIS
    private lateinit var step: WalkReport.Step
    private var pictures = 0

    // When the chart came up (SystemClock.elapsedRealtime), 0 while it has not.
    private var chartAt = 0L

    // True when the journey page was on screen beside the chart already (a wide screen).
    private var detailBeside = false

    // Whether the chart came up with the level bar; null while the chart has not come up.
    private var levelBar: Boolean? = null

    // rv59: the setting "choose transfer times" as it was before prepare switched it on; put back at the end.
    private var transferChoiceBefore: Boolean? = null

    // rv99: the setting of the appointment card as it was before "Nein danke" was pressed at the start; put back at the end.
    private var startCalendarBefore: Boolean? = null

    // rv69: true once the screen "Deine Region" after an update was shot (at the start, or opened by the walkthrough).
    private var upgradeShot = false

    @Test(timeout = HARD_MILLIS)
    fun walkthrough() {
        // r66: the run of part 2 (the selection check) does only that.
        assumeFalse("the selection check runs instead (-Pnextstop.walkthrough=selection)", selectionMode())
        assumeFalse("the store pictures run instead (:app:storeShots)", storeMode())
        val started = SystemClock.elapsedRealtime()
        dir = outputDir()
        ui = UiDriver(instrumentation)
        ui.deadline = started + OVERALL_MILLIS
        report = WalkReport(dir)
        report.info["started"] = OffsetDateTime.now().toString()
        report.info["device"] = Build.MANUFACTURER + " " + Build.MODEL + ", API " + Build.VERSION.SDK_INT
        report.info["language"] = Locale.getDefault().toLanguageTag()
        report.info["app"] = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        report.info["search"] = "$FROM_QUERY -> $TO_QUERY"

        try {
            walkSteps()
        } finally {
            restoreSettings()
        }

        report.info["seconds"] = (SystemClock.elapsedRealtime() - started) / 1000
        report.write()
        Log.i(LOG_TAG, "done: " + report.failed + " of " + report.steps.size + " steps failed; results in " + dir)
        assertTrue("no report in $dir", File(dir, "report.json").length() > 0)
    }

    private fun walkSteps() {
        step("prepare") { prepare() }
        step("launch") { launch() }
        step("update: your region") { regionUpgrade() }
        step("setup: your region") { setupRegion() }
        step("Berlin's station data") { ensureBerlin() }
        step("start page: start hint") { startHint() }
        // rv145: the calm notice of a newer version (both builds draw it; shown here with a made-up release).
        step("update notice") { updateNotice() }
        step("origin") { pickPlace(FROM_QUERY, FROM_WORD, "origin", openWith = UiTags.START_FROM) }
        step("destination") { pickPlace(TO_QUERY, TO_WORD, "destination", openWith = UiTags.START_TO) }
        step("chart") { awaitChart() }
        step("chart after 8 s") { chartLater() }
        step("chart: a column to hurry for") { hurryColumn() }
        var levelAtStart: TransferComfort? = null
        TransferComfort.entries.forEach { level ->
            step("level " + level.name) {
                needChart()
                needLevelBar()
                if (levelAtStart == null) levelAtStart = selectedLevel()
                pickLevel(level)
                shot("level-" + level.name.lowercase())
                // The first pick of a level may explain it in a dialog (it is in the screenshot).
                ui.closeDialog()?.let { step.facts["dialogClosed"] = it }
            }
        }
        step("level as before") {
            needChart()
            needLevelBar()
            val level = levelAtStart ?: throw StepSkip("the level picked at the start is not known")
            pickLevel(level)
            ui.closeDialog()?.let { step.facts["dialogClosed"] = it }
        }
        step("journey page") { openJourney() }
        step("journey page: hide a notice") { hideNotice() }
        step("change: Plan B") { changePlanB() }
        step("change: the same walk on both maps") { walkSameOnBothMaps() }
        step("journey foot") { journeyFoot() }
        step("live trip: where am I and a suggestion") { liveTripCorrections() }
        step("live trip: simulated") { simulatedLiveTrip() }
        step("line route and its sheet") { lineRoute() }
        step("back to the chart") { closeJourney() }
        step("planned: countdown and repeat") { plannedCountdown() }
        // rv122: before the long part of the settings and the regions, so the time limit never cuts it.
        step("map tab: search at the bottom") { mapTabSearch() }
        step("import: a shared trip") { sharedTripImport() }
        step("import: the page") { tripImportPage() }
        step("settings") { openSettings() }
        step("settings search") { searchSettings() }
        // rv145: "Nach Updates suchen", only in the GitHub build (-Pnextstop.walkthrough.store=github).
        step("settings: update check") { updateCheckRow() }
        step("advanced") { openAdvanced() }
        step("regions") { openRegions() }
        step("regions: a country") { unfoldCountry() }
        step("regions: its operators") { unfoldOperators() }
        step("regions: data sets counted") { unfoldCountedCountry() }
        step("regions: search") { searchCountries() }
        step("regions closed") { closeRegions() }
        step("here card") { hereCard() }
        step("search: a far main station") { farMainStation() }
        step("search: a station on another continent") { stationAbroad() }
    }

    // ---- The frame: steps, screenshots, the folder of the results ----

    /**
     * Where the results go: the folder the Android Gradle Plugin names (it copies what is in it
     * to the build folder after the run), which is the app's media folder on shared storage.
     * Results of an earlier walkthrough are removed ([clean]); the selection check (rv98) leaves
     * them and empties only its own folder "selection" (see selectionCheck).
     */
    @Suppress("DEPRECATION") // externalMediaDirs: the one folder both the app and the shell may write to.
    private fun outputDir(clean: Boolean = true): File {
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
        if (clean) folder.listFiles()?.forEach { file ->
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
            // rv72: the limit of this run (the selection check has its own, see selectionLimitMillis), not always that of part 1.
            step.message = "the time limit of the run (" + runLimitMillis / 60_000 + " min) was reached"
        } else {
            newClips.clear()
            try {
                block()
                // rv132 review: a text cut that is new fails the step (-Pnextstop.walkthrough.clips=report: only told).
                if (newClips.isNotEmpty() && argument("nextstopWalkthroughClips") != "report") {
                    step.status = "failed"
                    step.message = "texts cut by what holds them or by the screen (new; allow one in CLIPS_ALLOWED with its reason): " + newClips.take(6).joinToString("; ")
                }
            } catch (skip: StepSkip) {
                step.status = "skipped"
                step.message = skip.message
            } catch (failure: Throwable) {
                step.status = "failed"
                step.message = if (failure is StepFailure) failure.message else failure.toString() + " at " + failure.stackTrace.take(4).joinToString(" < ")
                // rv122: past the limit every wait ends at once (UiDriver.poll), so a "did not appear" then
                // may say nothing about the app. rv128 review: it stays a failure (a real one must never
                // read as skipped); the message only adds that the limit came during the step.
                if (SystemClock.elapsedRealtime() >= ui.deadline) {
                    step.message = step.message + " (the time limit of the run, " + runLimitMillis / 60_000 + " min, was reached during this step: its waits ended early)"
                }
                Log.w(LOG_TAG, "step failed: $name", failure)
                try {
                    shot("FAILED-" + name.replace(' ', '-'))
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
        val name = String.format(Locale.ROOT, "%02d-%s", pictures, label)
        // rv164: the store pictures (storeShots): the screen of this label, settled, as the listing's picture.
        store?.take(label)?.let { picture ->
            @Suppress("UNCHECKED_CAST")
            (step.facts.getOrPut("storeShots") { ArrayList<String>() } as MutableList<String>) += picture
        }
        if (ui.screenshot(File(dir, "$name.png"))) step.screenshots += "$name.png"
        // rv180: the store run keeps only its pictures. The cut texts ask the app for the box of every
        // character (refreshWithExtraData) of up to 60 texts, which on the busy page of a journey (its
        // small map live) took minutes; the store pictures need none of it.
        if (store != null) return
        // rv132 review: texts cut by what holds them or by the screen (UiDriver.clippedTexts), as facts;
        // a new one (not in a scrolling container, not allowed in CLIPS_ALLOWED) fails the step at its end.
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
            clipped.filter { !it.scrolling && clipAllowed(it) == null }.forEach { newClips += "$name: $it" }
        }
        File(dir, "$name.txt").writeText(ui.dump() + clipped.joinToString("") { "# clipped: $it\n" })
    }

    /** rv132 review: the cut texts of this step that are new (see [shot]); they fail it at its end. */
    private val newClips = ArrayList<String>()

    /** rv132 review: why [clip] is cut on purpose, where it is (see CLIPS_ALLOWED); null: it is not. */
    private fun clipAllowed(clip: UiDriver.ClippedText): String? =
        CLIPS_ALLOWED.firstOrNull { (tag, _) -> clip.tag == tag }?.second

    // ---- The steps ----

    private fun prepare() {
        // The app as after its setup, with the developer options unlocked (the page "Advanced" shows them).
        // And with the setting "choose transfer times" on (off by default): only then the page of
        // the connections has the level bar the level steps press.
        AppPrefs(context).apply {
            if (transferChoiceBefore == null) transferChoiceBefore = transferChoice
            setupDone = true
            developerOptions = true
            transferChoice = true
        }
        step.facts["transferChoice"] = true
        step.facts["transferChoiceBefore"] = transferChoiceBefore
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
    }

    /**
     * rv59: the setting "choose transfer times" back to what it was before the walkthrough (prepare
     * switched it on); rv99: and the appointment card (launch pressed "Nein danke"). The settings
     * are written to disk before the run ends (an empty commit waits for the writes of apply), and
     * read back: "transferChoiceRestored" says whether the setting is as before, "…RestoredTo" to what.
     * Before rv99 "transferChoiceRestored" held the value put back, so "false" read as "not restored".
     */
    private fun restoreSettings() {
        val before = transferChoiceBefore
        val calendarBefore = startCalendarBefore
        if (before == null && calendarBefore == null) return
        try {
            val prefs = AppPrefs(context)
            if (before != null) prefs.transferChoice = before
            if (calendarBefore != null) prefs.startCalendar = calendarBefore
            context.getSharedPreferences(AppPrefs.PREFS_NAME, android.content.Context.MODE_PRIVATE).edit().commit()
            val again = AppPrefs(context)
            if (before != null) {
                report.info["transferChoiceRestoredTo"] = before
                report.info["transferChoiceRestored"] = again.transferChoice == before
            }
            if (calendarBefore != null) {
                report.info["startCalendarRestoredTo"] = calendarBefore
                report.info["startCalendarRestored"] = again.startCalendar == calendarBefore
            }
        } catch (e: Exception) {
            Log.w(LOG_TAG, "transferChoice not restored", e)
        }
    }

    private fun launch() {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: throw StepFailure("the app has no page to start")
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        if (ui.poll(8_000) { ui.first(UiTags.START_TO) ?: ui.first(UiTags.REGION_UPGRADE) } == null) {
            // Not on screen yet: asked for once more over the shell, which may always start a page.
            val component = intent.component?.flattenToShortString() ?: throw StepFailure("the start page is not known")
            step.facts["startedOverShell"] = ui.shell("am start -n $component").trim()
        }
        // rv69: set up before every region was a download and no pack on the phone: the step
        // "Deine Region" comes once in place of the start page; shot and closed with "Später".
        if (ui.first(UiTags.START_TO) == null && ui.poll(1_500) { ui.first(UiTags.REGION_UPGRADE) } != null) {
            step.facts["regionUpgradeAtStart"] = true
            closeRegionUpgrade("region-upgrade")
        }
        // rv180: a store pass right after the app was installed again waited out its first start
        // (the start page did not come within 30 s): once more, over whatever stood in front.
        if (ui.poll(30_000) { ui.first(UiTags.START_TO) } == null) {
            step.facts["secondStart"] = true
            ui.back()
            val component = intent.component?.flattenToShortString() ?: throw StepFailure("the start page is not known")
            ui.shell("am start -n $component")
            if (ui.poll(4_000) { ui.first(UiTags.START_TO) ?: ui.first(UiTags.REGION_UPGRADE) }?.let { ui.first(UiTags.REGION_UPGRADE) } != null) {
                closeRegionUpgrade("region-upgrade")
            }
        }
        ui.waitFor(UiTags.START_TO, 30_000, "the start page")
        // The map and the cards of the start page come in.
        ui.pause(2_500)
        shot("start")
        // rv89: the card that asks for the calendar has "Nein danke". rv99: pressed, and the card must
        // stay away for the rest of the run (checked again in the step "here card"); the setting is
        // put back at the end (restoreSettings), so the card comes again on the next run.
        val noThanks = ui.first(UiTags.APPOINTMENT_NO_THANKS)
        step.facts["appointmentNoThanks"] = noThanks != null
        if (noThanks != null) {
            if (startCalendarBefore == null) startCalendarBefore = AppPrefs(context).startCalendar
            step.facts["appointmentNoThanksPressedBy"] = ui.click(noThanks)
            step.facts["appointmentCardGone"] = ui.poll(3_000) { if (ui.first(UiTags.APPOINTMENT_NO_THANKS) == null) true else null } == true
            step.facts["startCalendarAfterNoThanks"] = AppPrefs(context).startCalendar
        }
    }

    /**
     * The result to pick for [query] among those on screen: a stop or station whose name is
     * exactly the query, before a stop that only holds [word], before an address or a place
     * that holds it (the shop or the street named after the station, which starts every
     * journey with a walk). Of stops with exactly that name the main stop before a sub-stop of it
     * (rv59: "U Alt-Tegel" before "U Alt-Tegel [Bus …]", which carries its part in brackets).
     * With what kind it is: "stop, exact name", "sub-stop, exact name", "stop, all words", "stop" or "address or place".
     */
    private fun resultFor(query: String, word: String): Pair<android.view.accessibility.AccessibilityNodeInfo, String>? {
        val stops = searchRows(UiTags.SEARCH_RESULT_STOP).filter { ui.textOf(it).contains(word, ignoreCase = true) }
        val exact = stops.filter { row -> ui.textsOf(row).any { it.equals(query, ignoreCase = true) } }
        exact.firstOrNull { row -> !isSubStop(row) }?.let { return it to "stop, exact name" }
        exact.firstOrNull()?.let { return it to "sub-stop, exact name" }
        // rv78: a stop whose row holds every word of the query ("Dresden Postplatz": the Postplatz
        // of Dresden, not that of another town listed first) before any stop that holds the word.
        val words = query.split(' ').filter { it.length > 3 }
        stops.firstOrNull { row -> !isSubStop(row) && words.all { w -> ui.textOf(row).contains(w, ignoreCase = true) } }?.let { return it to "stop, all words" }
        stops.firstOrNull()?.let { return it to "stop" }
        return searchRows(UiTags.SEARCH_RESULT).firstOrNull { ui.textOf(it).contains(word, ignoreCase = true) }?.let { it to "address or place" }
    }

    /**
     * rv91: the rows of the search with [tag], the best first. The search is built from below:
     * the best row sits right above the field at the bottom, the others go upwards, so the rows
     * are taken from the bottom of the screen up (not top down, as [UiDriver.all] gives them).
     */
    private fun searchRows(tag: String): List<android.view.accessibility.AccessibilityNodeInfo> =
        ui.all(tag).sortedByDescending { ui.bounds(it).bottom }

    /** A sub-stop of a station: a row with a part in brackets ("[Bus …]") beside or in its name. */
    private fun isSubStop(row: android.view.accessibility.AccessibilityNodeInfo): Boolean =
        ui.textsOf(row).any { it.contains('[') && it.contains(']') }

    private fun resultTexts(): List<String> =
        (ui.all(UiTags.SEARCH_RESULT_STOP) + ui.all(UiTags.SEARCH_RESULT)).sortedByDescending { ui.bounds(it).bottom }.map { ui.textOf(it) }

    /**
     * Types [query] into the search and picks the result that holds [word]. The search is opened
     * with the control [openWith] of the start page, unless the app has opened it by itself (it
     * asks for the destination right after the start was picked).
     */
    private fun pickPlace(query: String, word: String, label: String, openWith: String) {
        // The search of the place picked before closes, or gives way to the next one with an empty field.
        val ready = ui.poll(8_000) {
            val field = ui.first(UiTags.SEARCH_FIELD)
            when {
                field != null && field.text.isNullOrEmpty() -> "field"
                field == null && ui.first(openWith) != null -> "start"
                else -> null
            }
        } ?: run {
            // Something else is open (a search left over from a step that failed): from the start page then.
            goToStart()
            "start"
        }
        step.facts["searchOpenedBy"] = if (ready == "field") "the app" else "a tap"
        if (ready == "start") ui.click(ui.waitFor(openWith, 2_000, "the field of the start page"))
        val field = ui.waitFor(UiTags.SEARCH_FIELD, 8_000, "the search field")
        ui.setText(field, query)
        // The station itself: the stops come in a moment after the first places, so the best
        // result is waited for a little before anything less is taken.
        var found = ui.poll(25_000) { resultFor(query, word) }
        if (found != null && found.second != "stop, exact name") {
            // The main stop may come a moment after a sub-stop or a stop that only holds the word.
            found = ui.poll(4_000) { resultFor(query, word)?.takeIf { it.second == "stop, exact name" } } ?: resultFor(query, word) ?: found
        }
        if (found == null) {
            throw StepFailure("no result with \"$word\" within 25 s (no network?); results on screen: " + resultTexts())
        }
        val row = found.first
        step.facts["picked"] = ui.textOf(row)
        step.facts["pickedKind"] = found.second
        step.facts["results"] = resultTexts().size
        step.facts["stopRows"] = ui.all(UiTags.SEARCH_RESULT_STOP).size
        // rv91: the field at the bottom, the rows above it (noted, not a failure).
        ui.first(UiTags.SEARCH_FIELD)?.let { at -> step.facts["fieldBelowRows"] = ui.bounds(at).top >= ui.bounds(row).bottom }
        // r62: a place taken for a station is worth a look (the journey then ends with a walk to it):
        // said in the step and at the top of the report.
        if (found.second == "address or place") {
            step.facts["placeTaken"] = "no stop row with \"$word\" was listed within 25 s; took an address or place"
            report.info[label + "TookPlace"] = ui.textOf(row)
        }
        shot("$label-results")
        ui.click(row)
    }

    /**
     * r64: for every ride head on screen (top to bottom), what stands between the ends of the ride
     * below it: "stops" (listed), "count" ("5 Zwischenhalte"), "loading", "unavailable", "none",
     * or "nothing" where no such row is on screen (the bug of a ride with only its two ends, or
     * its rows scrolled out of view). As "S25: loading".
     */
    private fun rideStopsSeen(): List<String> {
        val heads = ui.all(UiTags.RIDE_HEAD).sortedBy { ui.bounds(it).top }
        val kinds = listOf(
            UiTags.RIDE_STOP_BETWEEN to "stops",
            UiTags.RIDE_STOPS_COUNT to "count",
            UiTags.RIDE_STOPS_LOADING to "loading",
            UiTags.RIDE_STOPS_UNAVAILABLE to "unavailable",
            UiTags.RIDE_STOPS_NONE to "none",
        )
        val rows = kinds.flatMap { (tag, kind) -> ui.all(tag).map { ui.bounds(it).centerY() to kind } }
        return heads.mapIndexed { index, head ->
            val top = ui.bounds(head).bottom
            val bottom = heads.getOrNull(index + 1)?.let { ui.bounds(it).top } ?: Int.MAX_VALUE
            val seen = rows.filter { it.first in top until bottom }.map { it.second }.distinct()
            ui.textOf(head).substringBefore(" | ") + ": " + seen.joinToString("+").ifEmpty { "nothing" }
        }
    }

    private fun levelWords(): List<String> = ui.all(UiTags.CHART_LEVEL_WORD).map { ui.textOf(it) }

    private fun selectedLevel(): TransferComfort? =
        TransferComfort.entries.firstOrNull { level -> ui.first(UiTags.level(level))?.let { it.isSelected || it.isChecked } == true }

    /** What the chart shows right now, into the facts of the step. */
    private fun noteChart() {
        step.facts["columns"] = ui.all(UiTags.CHART_COLUMN).size
        step.facts["levelWords"] = levelWords()
        step.facts["levelPicked"] = selectedLevel()?.name
        step.facts["levelNames"] = TransferComfort.entries.map { level -> ui.first(UiTags.level(level))?.let { ui.textOf(it) } }
        step.facts["earlierStartHints"] = ui.all(UiTags.CHART_EARLIER_START).map { ui.textOf(it) }
        // rv87: "now" above the hours shown (the axis starts shortly before the first departure).
        step.facts["nowAbove"] = ui.first(UiTags.CHART_NOW_ABOVE)?.let { ui.textOf(it) }
        step.facts["freshnessChip"] = ui.first(UiTags.FRESHNESS_CHIP)?.let { ui.textOf(it) }
        val hint = ui.first(UiTags.SOURCE_HINT)
        step.facts["sourceHintVisible"] = hint != null
        step.facts["sourceHint"] = hint?.let { ui.textOf(it) }
        step.facts["textsWithTransitous"] = ui.textsContaining("Transitous")
    }

    private fun needChart() {
        if (chartAt == 0L) throw StepSkip("needs the chart, which did not come up")
    }

    /**
     * The level steps need the level bar. The page of the connections shows it only with the
     * setting "choose transfer times" (AppPrefs.transferChoice, ConnectionsScreen levelChoice;
     * off by default, switched on in prepare); it does not depend on the journeys found. rv59:
     * with the setting on and no bar, the steps fail (the bar went missing); skipped only where
     * the setting is off after all.
     */
    private fun needLevelBar() {
        if (levelBar != false) return
        if (!AppPrefs(context).transferChoice) throw StepSkip("levelBar: hidden (the setting \"choose transfer times\" is off: AppPrefs.transferChoice)")
        throw StepFailure("levelBar: missing although the setting \"choose transfer times\" is on (AppPrefs.transferChoice)")
    }

    private fun awaitChart() {
        // With "map with the options first" (the default) the plan page comes before the chart.
        var planSeen = false
        ui.poll(60_000) {
            if (ui.first(UiTags.CHART_COLUMN) != null) return@poll true
            if (!planSeen) {
                ui.first(UiTags.PLAN_SHOW)?.let { first ->
                    planSeen = true
                    // rv99: the journeys still come in when the button first shows (more levels,
                    // made-up tighter ones): read and shoot the page once its count has held for 2 s.
                    var text = ui.textOf(first)
                    var since = SystemClock.elapsedRealtime()
                    val until = since + 8_000
                    while (SystemClock.elapsedRealtime() < until && SystemClock.elapsedRealtime() - since < 2_000) {
                        ui.pause(400)
                        val now = ui.first(UiTags.PLAN_SHOW)?.let { ui.textOf(it) } ?: break
                        if (now != text) {
                            text = now
                            since = SystemClock.elapsedRealtime()
                        }
                    }
                    step.facts["planButton"] = text
                    shot("plan")
                    ui.first(UiTags.PLAN_SHOW)?.let { ui.click(it) }
                }
            }
            null
        } ?: throw StepFailure(
            "no column of the chart within 60 s (no connections, no network, or the list view is on); plan page seen: $planSeen",
        )
        chartAt = SystemClock.elapsedRealtime()
        step.facts["planPageFirst"] = planSeen
        // The chart opens with an animation.
        ui.pause(1_500)
        levelBar = TransferComfort.entries.any { ui.first(UiTags.level(it)) != null }
        step.facts["levelBar"] = when {
            levelBar == true -> "shown"
            AppPrefs(context).transferChoice -> "MISSING although the setting \"choose transfer times\" is on"
            else -> "hidden (the setting \"choose transfer times\" is off: AppPrefs.transferChoice)"
        }
        noteChart()
        shot("chart")
    }

    private fun chartLater() {
        needChart()
        ui.pause(chartAt + SOURCE_HINT_AFTER_MILLIS - SystemClock.elapsedRealtime())
        step.facts["secondsAfterChart"] = (SystemClock.elapsedRealtime() - chartAt) / 1000.0
        noteChart()
        shot("chart-after-8s")
    }

    /**
     * rv134: "Frühere Verbindungen zeigen". Where the search from now has a column whose walk was
     * due already but that can still be made by hurrying, its word ("jetzt los", "hopp hopp") is
     * noted and the chart shot. Whether there is one depends on the minute: else a skip.
     */
    private fun hurryColumn() {
        needChart()
        step.facts["setting"] = AppPrefs(context).hurryEarlierMinutes
        val words = ui.all(UiTags.CHART_HURRY)
        if (words.isEmpty()) throw StepSkip("no column to hurry for at this minute")
        step.facts["hurryColumns"] = words.size
        step.facts["hurryWord"] = ui.textOf(words.first())
        shot("chart-hurry")
    }

    private fun pickLevel(level: TransferComfort) {
        val segment = ui.waitFor(UiTags.level(level), 4_000, "the level " + level.name + " on the level bar")
        step.facts["pressedBy"] = ui.click(segment)
        // The columns of the level take their places.
        ui.pause(1_800)
        noteChart()
    }

    private fun openJourney() {
        needChart()
        detailBeside = ui.first(UiTags.JOURNEY_DETAIL) != null
        step.facts["journeyBesideChart"] = detailBeside
        ui.waitFor(UiTags.CHART_COLUMN, 4_000, "a column of the chart")
        // A journey with a change (its column has a level word), so its page has a change to show; else the first.
        val columns = ui.all(UiTags.CHART_COLUMN)
        // rv180 (store pictures): a journey that changes between S-Bahn and U-Bahn first, the kind of
        // change whose way through the station is measured (where to board, the walk on the big map).
        val railChange = if (store != null) columns.firstOrNull { storeRailChange(ui.textOf(it)) } else null
        step.facts["columnWithRailChange"] = railChange != null
        val withChange = railChange ?: columns.firstOrNull { ui.holds(it, UiTags.CHART_LEVEL_WORD) }
        step.facts["columnWithChange"] = withChange != null
        val column = withChange ?: columns.first()
        step.facts["pressedBy"] = ui.click(column)
        var page = ui.poll(6_000) { ui.first(UiTags.JOURNEY_DETAIL) }
        if (page == null) {
            // The first tap may only have picked the column.
            step.facts["secondTap"] = true
            (ui.all(UiTags.CHART_COLUMN).firstOrNull { ui.holds(it, UiTags.CHART_LEVEL_WORD) } ?: ui.first(UiTags.CHART_COLUMN))?.let { ui.click(it) }
            page = ui.poll(6_000) { ui.first(UiTags.JOURNEY_DETAIL) }
        }
        if (page == null) throw StepFailure("the page of the journey did not open after two taps on the first column")
        // r64: right after the page opened, every ride shows its stops between, their count or the
        // row that they load (never only its two ends); again once the page has settled.
        // rv180: not in the store run, which only takes pictures (each look walks the whole page).
        if (store == null) step.facts["rideStopsAtOpen"] = rideStopsSeen()
        ui.pause(1_800)
        if (store == null) step.facts["rideStops"] = rideStopsSeen()
        step.facts["journey"] = (ui.first(UiTags.JOURNEY_DETAIL)?.let { ui.textOf(it) } ?: "").take(800)
        // rv74: the main button reads "Start", or "Planen" / "Geplant" more than an hour ahead.
        step.facts["startButton"] = ui.first(UiTags.DETAIL_START)?.let { ui.textOf(it) } ?: ""
        shot("journey")
    }

    /**
     * rv120: a notice of the journey on the page taken note of: unfolded, "Ausblenden"; then the
     * calm line "1 ausgeblendete Meldung" with "Ausgeblendet · Rückgängig" (a screenshot), the line
     * unfolded (a screenshot), and "Wieder anzeigen", which brings the notice back so the next steps
     * see the page as before. Where the journey has no notice that raises the sign, a skip.
     */
    private fun hideNotice() {
        if (ui.first(UiTags.JOURNEY_DETAIL) == null) throw StepSkip("the page of the journey is not open")
        // rv130: without a real notice on the journey, the made-up one of the walkthrough (NoticeDrill), so the step always runs.
        var summary = ui.first(UiTags.NOTICE_SUMMARY)
        step.facts["noticeSource"] = if (summary != null) "the journey" else "NoticeDrill"
        // rv135: the made-up notice is taken away again whatever happens, also when it never showed.
        try {
            if (summary == null) {
                instrumentation.runOnMainSync {
                    io.github.jnbp.nextstop.ui.NoticeDrill.notice = io.github.jnbp.nextstop.data.Warning(
                        summary = "Bauarbeiten (Rundgang)",
                        text = "Diese Meldung zeigt nur der automatische Rundgang, um das Ausblenden zu prüfen.",
                    )
                }
                summary = ui.poll(4_000) { ui.first(UiTags.NOTICE_SUMMARY) }
                    ?: throw StepFailure("the made-up notice of the walkthrough did not show on the page")
            }
            hideNoticeOn(summary)
        } finally {
            instrumentation.runOnMainSync { io.github.jnbp.nextstop.ui.NoticeDrill.notice = null }
        }
    }

    /**
     * rv136: the hint under "Von" ("Start: [stop · 120 m] [Mein Standort] ✕"), shown with a made-up
     * stop whose chips only note the tap (the start of the next steps stays as it is): a screenshot
     * of the row, the chips' TalkBack labels, one tap on the stop chip (the row goes at once, no
     * "Nehmen"); then the row with a long stop name (a screenshot: the name ends in "…" or the chips
     * wrap, nothing cut) put away with "✕".
     */
    private fun startHint() {
        if (ui.first(UiTags.START_FROM) == null) throw StepSkip("the start page with \"Von\" is not in sight")
        val taps = java.util.Collections.synchronizedList(ArrayList<String>())
        val closedBefore = io.github.jnbp.nextstop.ui.StartOpen.hintClosed
        fun show(name: String) = instrumentation.runOnMainSync {
            io.github.jnbp.nextstop.ui.StartOpen.notice.value = io.github.jnbp.nextstop.ui.StartNotice.Far(
                stop = io.github.jnbp.nextstop.data.Stop(id = "walk-hint", name = name, latitude = 52.52, longitude = 13.41, distanceMeters = 120),
                takeStop = { taps += "stop" },
                takeHere = { taps += "here" },
            )
        }
        try {
            show("Rundgang-Halt")
            val stopChip = ui.poll(3_000) { ui.first(UiTags.START_HINT_STOP) }
                ?: throw StepFailure("the hint under \"Von\" did not show its stop chip")
            val hereChip = ui.first(UiTags.START_HINT_HERE) ?: throw StepFailure("the hint has no chip \"Mein Standort\"")
            step.facts["stopChip"] = ui.textOf(stopChip)
            step.facts["hereChip"] = ui.textOf(hereChip)
            step.facts["close"] = ui.first(UiTags.START_HINT_CLOSE)?.let { ui.textOf(it) }
            ui.pause(400)
            shot("start-hint")
            ui.click(stopChip)
            val gone = ui.poll(3_000) { true.takeIf { ui.first(UiTags.START_HINT_STOP) == null } }
            step.facts["tapped"] = taps.joinToString()
            if (gone == null || taps.toList() != listOf("stop")) throw StepFailure("one tap on the stop chip did not take it and hide the row")
            show("Rundgang-Halt mit einem sehr langen Namen am Bahnhofsvorplatz, Ausgang Nord")
            ui.poll(3_000) { ui.first(UiTags.START_HINT_HERE) } ?: throw StepFailure("the hint with a long name did not show")
            ui.pause(400)
            shot("start-hint-long")
            val close = ui.first(UiTags.START_HINT_CLOSE) ?: throw StepFailure("the hint has no \"✕\"")
            ui.click(close)
            val closed = ui.poll(3_000) { true.takeIf { ui.first(UiTags.START_HINT_HERE) == null } }
            step.facts["tappedAfterClose"] = taps.joinToString()
            if (closed == null || taps.size != 1) throw StepFailure("\"✕\" did not put the hint away without taking a start")
        } finally {
            instrumentation.runOnMainSync {
                io.github.jnbp.nextstop.ui.StartOpen.notice.value = null
                // rv136 review: its "✕" must not keep the real hint away.
                io.github.jnbp.nextstop.ui.StartOpen.hintClosed = closedBefore
            }
        }
    }

    /**
     * rv145: the notice "Neue Version verfügbar" at the top of the start page, set from here with
     * a made-up release (no request to GitHub): a screenshot, then "Später" must put it away. The
     * version put away before the step is restored, so the step leaves nothing behind.
     */
    private fun updateNotice() {
        if (ui.first(UiTags.START_FROM) == null) throw StepSkip("the start page with \"Von\" is not in sight")
        val prefs = UpdatePrefs(context)
        val dismissedBefore = prefs.dismissedVersion
        try {
            instrumentation.runOnMainSync {
                UpdateNotices.shown = UpdateNotice.Available(ReleaseInfo("9.9.9", "v9.9.9", RELEASES_PAGE + "/tag/v9.9.9"))
            }
            val card = ui.poll(3_000) { ui.first(UiTags.UPDATE_NOTICE) }
                ?: throw StepFailure("the notice of a newer version did not show")
            step.facts["notice"] = ui.textOf(card)
            step.facts["action"] = ui.first(UiTags.UPDATE_NOTICE_ACTION)?.let { ui.textOf(it) }
            ui.pause(400)
            shot("update-notice")
            val later = ui.first(UiTags.UPDATE_NOTICE_LATER) ?: throw StepFailure("the notice has no \"Später\"")
            ui.click(later)
            val gone = ui.poll(3_000) { true.takeIf { ui.first(UiTags.UPDATE_NOTICE) == null } }
            if (gone == null) throw StepFailure("\"Später\" did not put the notice away")
        } finally {
            instrumentation.runOnMainSync { UpdateNotices.shown = null }
            prefs.dismissedVersion = dismissedBefore
        }
    }

    /**
     * rv145: the switch "Nach Updates suchen" in "About Next Stop", found by the search of the
     * settings (its title in the app's language). Only the GitHub build has it; the Play build
     * skips the step.
     */
    private fun updateCheckRow() {
        if (!StoreBuild.UPDATE_SETTING) throw StepSkip("the Play build has no switch: Google Play looks for updates (run with -Pnextstop.walkthrough.store=github)")
        fun field() = ui.first(UiTags.SETTINGS_SEARCH) ?: throw StepSkip("needs the settings, which are not open")
        ui.setText(field(), context.getString(io.github.jnbp.nextstop.R.string.update_check_title))
        val hit = ui.poll(5_000) { ui.first(UiTags.SETTINGS_HIT) }
            ?: throw StepFailure("the search of the settings does not find \"Nach Updates suchen\"")
        step.facts["hit"] = ui.textOf(hit)
        ui.click(hit)
        ui.waitFor(UiTags.SETTINGS_LIST, 5_000, "the settings after the jump")
        ui.pause(1_300)
        val row = ui.first(UiTags.SETTINGS_UPDATE_CHECK) ?: throw StepFailure("the switch \"Nach Updates suchen\" is not in sight after the jump")
        step.facts["row"] = ui.textOf(row)
        shot("settings-update-check")
        ui.setText(field(), "")
        ui.waitFor(UiTags.SETTINGS_LIST, 5_000, "the settings after the search")
    }

    private fun hideNoticeOn(summary: android.view.accessibility.AccessibilityNodeInfo) {
        step.facts["notice"] = ui.textOf(summary).take(200)
        // rv160: the summary row at the top, and the flags of the rides that carry a notice.
        step.facts["summaryShown"] = true
        step.facts["legFlags"] = ui.all(UiTags.LEG_NOTICE_FLAG).size
        // A notice at a ride: the row leads there and unfolds its text, which has "Ausblenden".
        ui.click(summary)
        val hide = ui.poll(3_000) { ui.first(UiTags.NOTICE_HIDE) }
            ?: throw StepFailure("the unfolded notice offers no \"Ausblenden\"")
        ui.click(hide)
        // rv160: hidden at a ride further down, the line of hidden notices is at the top of the page.
        val hidden = ui.poll(3_000) { ui.first(UiTags.NOTICES_HIDDEN) }
            ?: ui.findByScrolling(UiTags.JOURNEY_DETAIL, UiTags.NOTICES_HIDDEN, screens = 8)
            ?: throw StepFailure("after \"Ausblenden\" the line of hidden notices did not show")
        step.facts["hiddenLine"] = ui.textOf(hidden)
        step.facts["undoRow"] = ui.first(UiTags.NOTICE_UNDO)?.let { ui.textOf(it) }
        // Several notices: the others stay in the row with the sign.
        step.facts["summaryAfter"] = ui.first(UiTags.NOTICE_SUMMARY)?.let { ui.textOf(it) }
        shot("journey-notice-hidden")
        ui.click(hidden)
        val again = ui.poll(3_000) { ui.first(UiTags.NOTICE_SHOW_AGAIN) }
            ?: throw StepFailure("the unfolded line of hidden notices offers no \"Wieder anzeigen\"")
        ui.pause(500)
        shot("journey-notice-hidden-open")
        ui.click(again)
        val back = ui.poll(3_000) { ui.first(UiTags.NOTICE_SUMMARY)?.takeIf { ui.first(UiTags.NOTICES_HIDDEN) == null } }
        step.facts["shownAgain"] = back?.let { ui.textOf(it) }
        if (back == null) throw StepFailure("after \"Wieder anzeigen\" the notice did not come back to its row")
    }

    /**
     * rv90: under a change of the journey page, Plan B (in place of the chips "Anschluss" and
     * "Andere Wege"): a screenshot of the folded row (it says the ways from the connections the
     * page loaded), then unfolded (the other ways are searched now; the bars or the small chart,
     * as the list or chart view is set), then folded again so the page reads on as before.
     * Nothing is taken.
     */
    private fun changePlanB() {
        needChart()
        if (ui.first(UiTags.JOURNEY_DETAIL) == null) throw StepSkip("the page of the journey is not open")
        // The connecting departures are asked for a moment after the journey was picked.
        ui.pause(3_000)
        val found = ui.findByScrolling(UiTags.JOURNEY_DETAIL, UiTags.PLAN_B_ROW, screens = 8)
            ?: throw StepSkip("the journey on the page has no change with Plan B under it (a direct ride, or the change is over)")
        // rv167: with the walks' small maps open the head of Plan B lies at the foot of the page, its
        // ways unfold below the screen (and a long press at its middle hits the bar): brought up first.
        val row = ui.bringUp(UiTags.JOURNEY_DETAIL, UiTags.PLAN_B_ROW) ?: found
        step.facts["planBFolded"] = ui.textOf(row)
        // rv124: the age at the right of the head row, folded and unfolded (null: nothing in yet);
        // rv132: plain text, read out with the head ("Stand vor 8 Sekunden").
        step.facts["planBFoldedAge"] = planBAgeSaid()
        shot("change-plan-b")
        ui.click(row)
        // The other ways search on the first unfold; the list of ways (or "keine") follows.
        ui.pause(800)
        ui.bringUp(UiTags.JOURNEY_DETAIL, UiTags.PLAN_B_ROW)
        ui.poll(15_000) { ui.first(UiTags.PLAN_B_ALL) ?: ui.first(UiTags.PLAN_B_OPTION) ?: ui.first(UiTags.PLAN_B_CHART) }
        ui.pause(1_500)
        step.facts["planBOpen"] = ui.first(UiTags.PLAN_B_ROW)?.let { ui.textOf(it) }
        // rv103: the ways shown in the form unfolded: the columns of the small chart without the
        // dashed one of the plan; rv148: or the rows of the list (the default), the plan's row left out too.
        step.facts["planBOptions"] = ui.first(UiTags.PLAN_B_CHART)?.let { chart ->
            val box = ui.bounds(chart)
            (ui.all(UiTags.CHART_COLUMN).count { column -> ui.bounds(column).let { box.contains(it.centerX(), it.centerY()) } } - 1).coerceAtLeast(0)
        } ?: (ui.all(UiTags.PLAN_B_OPTION).size - 1).coerceAtLeast(0)
        // rv156: the compact rows of the list: the tallest in dp (two lines, about half the old cards);
        // clipped texts in them are caught by the check after every step (clippedTexts).
        if (ui.first(UiTags.PLAN_B_LIST) != null) {
            val density = instrumentation.targetContext.resources.displayMetrics.density
            val tallest = ui.all(UiTags.PLAN_B_OPTION).maxOfOrNull { ui.bounds(it).height() } ?: 0
            step.facts["planBRowMaxDp"] = Math.round(tallest / density)
            if (tallest / density > PLAN_B_ROW_MAX_DP) throw StepFailure("a Plan B row is ${Math.round(tallest / density)} dp tall, compact rows stay under $PLAN_B_ROW_MAX_DP dp")
        }
        // rv99: the form unfolded; rv148: the list unless "Plan B anzeigen als" says otherwise.
        step.facts["planBForm"] = when {
            ui.first(UiTags.PLAN_B_CHART) != null -> "chart"
            ui.first(UiTags.PLAN_B_LIST) != null -> "list"
            else -> "none"
        }
        // rv99 review: a tighter level standing in for the chosen one, as the block names it.
        step.facts["planBStandIn"] = ui.first(UiTags.PLAN_B_STAND_IN)?.let { ui.textOf(it) }
        step.facts["planBAll"] = ui.first(UiTags.PLAN_B_ALL) != null
        shot("change-plan-b-open")
        // rv124: the age in the head; rv132: a long press on the head reloads. A failure there is told after folding again.
        val freshProblem = try {
            planBFresh()
            null
        } catch (e: StepFailure) {
            e
        }
        ui.first(UiTags.PLAN_B_ROW)?.let { folding ->
            ui.click(folding)
            ui.pause(600)
            // rv103: folded again it counts what the open block showed.
            step.facts["planBFoldedAgain"] = ui.first(UiTags.PLAN_B_ROW)?.let { ui.textOf(it) }
            step.facts["planBFoldedAgeAgain"] = planBAgeSaid()
        }
        freshProblem?.let { throw it }
    }

    /**
     * rv124 (design A), rv132 (no refresh button any more): the age at the right of the head row of
     * Plan B ("vor 40 s", plain text, read out with the head "Stand vor 40 Sekunden"): it shows an age
     * that goes on; once a few seconds old (past the guard of 5 s) a screenshot, then a long press in
     * the middle of the head (a real touch, held) reloads Plan B (", lädt" read out while it searches)
     * and the age starts again from a small one, while Plan B stays unfolded. Whether the head offers
     * the reload to TalkBack ("Neu laden") is noted.
     */
    private fun planBFresh() {
        ui.poll(10_000) { planBFreshSeconds() }
            ?: throw StepFailure("the head of Plan B says no age")
        ui.poll(12_000) { planBFreshSeconds()?.takeIf { it >= 8 } }
        val before = planBFreshSeconds()
        step.facts["planBFreshBefore"] = planBAgeSaid()
        val head = (ui.bringUp(UiTags.JOURNEY_DETAIL, UiTags.PLAN_B_ROW) ?: ui.first(UiTags.PLAN_B_ROW))
            ?: throw StepFailure("the head of Plan B is gone")
        step.facts["planBReloadAction"] = ui.actionLabels(head).any { it == "Neu laden" || it == "Reload" }
        shot("change-plan-b-fresh")
        val at = ui.bounds(head)
        ui.longPress(at.exactCenterX(), at.exactCenterY())
        ui.pause(300)
        step.facts["planBFreshPressed"] = planBAgeSaid()
        // The long press reloads only: Plan B stays unfolded.
        val stillOpen = ui.first(UiTags.PLAN_B_ALL) ?: ui.first(UiTags.PLAN_B_OPTION) ?: ui.first(UiTags.PLAN_B_CHART)
        step.facts["planBFreshKeptOpen"] = stillOpen != null
        if (stillOpen == null) throw StepFailure("a long press on the head of Plan B folded it (it should only reload)")
        // rv112 review: the age is that of the oldest part shown, so it comes back to a small one
        // only once every part answered; a part whose search failed (the network) keeps its age.
        // A failure only where the long press started nothing at all; a part that did not answer is told.
        var sawLoading = planBFreshLoading()
        val after = ui.poll(20_000) {
            if (planBFreshLoading()) sawLoading = true
            planBFreshSeconds()?.takeIf { age -> age <= 5 && (before == null || age < before) && !planBFreshLoading() }
        }
        step.facts["planBFreshAfter"] = planBAgeSaid()
        step.facts["planBFreshSawLoading"] = sawLoading
        if (after == null && !sawLoading) throw StepFailure("a long press on the head of Plan B started no search and did not bring the age back to a small one (before: $before s)")
        if (after == null) step.facts["planBFreshNote"] = "reloaded, but not every part answered within 20 s (the age stays that of the oldest part)"
    }

    /** rv132: the age as the head of Plan B reads it out ("Stand vor 40 Sekunden", ", lädt"); null where it says none. */
    private fun planBAgeSaid(): String? {
        val text = ui.first(UiTags.PLAN_B_ROW)?.let { ui.textOf(it) } ?: return null
        return Regex("(Stand vor|updated) [^|,]*(, (lädt|loading))?").find(text)?.value
    }

    /** rv112: the age of Plan B (rv132: as its head reads it out), in seconds; null where none is said. */
    private fun planBFreshSeconds(): Long? {
        val text = planBAgeSaid() ?: return null
        val number = Regex("(\\d+)").find(text)?.value?.toLongOrNull() ?: return null
        return if (text.contains("minute", ignoreCase = true)) number * 60 else number
    }

    /** rv112: whether the age of Plan B (rv132: in what its head reads out) says that a search runs. */
    private fun planBFreshLoading(): Boolean {
        val text = planBAgeSaid() ?: return false
        return text.contains("lädt", ignoreCase = true) || text.contains("loading", ignoreCase = true)
    }

    /** The end of the page of the journey: the legend of the times (no row of it ends with a loose dot) and the sources. */
    private fun journeyFoot() {
        if (ui.first(UiTags.JOURNEY_DETAIL) == null) throw StepSkip("the page of the journey is not open")
        ui.findByScrolling(UiTags.JOURNEY_DETAIL, UiTags.TIMES_LEGEND, screens = 8)
            ?: throw StepFailure("the legend of the times was not found at the end of the page of the journey")
        // rv99: found while only its top showed at the edge (the step after Plan B): on to the end of the page.
        var scrolled = 0
        while (scrolled < 6 && ui.first(UiTags.JOURNEY_DETAIL)?.let { ui.scrollForward(it) } == true) {
            scrolled++
            ui.pause(500)
        }
        step.facts["footScrolls"] = scrolled
        val legend = ui.first(UiTags.TIMES_LEGEND) ?: throw StepFailure("the legend of the times went out of view at the end of the page")
        step.facts["legend"] = ui.textOf(legend).take(300)
        step.facts["legendHeight"] = ui.bounds(legend).height()
        // r62: the link to an earlier start fades whole beneath a pinned ride head: where it is on screen and how it reads.
        step.facts["earlierStartLink"] = ui.first(UiTags.DETAIL_EARLIER_START)?.let { ui.textOf(it) + " at " + ui.bounds(it).toShortString() } ?: "not on screen"
        shot("journey-foot")
        // rv110: the legend is one folded row; unfolded, the card of example times.
        legendUnfolded(UiTags.JOURNEY_DETAIL, "journey-foot-legend-open")
    }

    /**
     * rv111: taps the first estimated time ("~09:20") in the list [listTag], screenshots the sheet
     * "Why ~09:20?" as [label] with its words among the facts, and closes it. Where the list shows
     * no estimated time, only a fact says so: nothing to tap is no failure.
     */
    private fun estimateWhyShown(listTag: String, label: String, screens: Int = 6) {
        val time = ui.findByScrolling(listTag, UiTags.ESTIMATED_TIME, screens = screens)
        if (time == null) {
            step.facts[label] = "no estimated time on screen (skipped)"
            return
        }
        step.facts["$label time"] = ui.textOf(time)
        ui.click(time)
        val sheet = ui.poll(3_000) { ui.first(UiTags.WHY_SHEET) }
        if (sheet == null) {
            step.facts[label] = "the sheet did not open within 3 s"
            return
        }
        ui.pause(700)
        step.facts["$label text"] = ui.textOf(sheet).take(600)
        shot(label)
        ui.back()
        ui.pause(700)
        // Once more where the first Back only ended the sheet's animation: the steps after it need the list.
        if (ui.first(UiTags.WHY_SHEET) != null) {
            ui.back()
            ui.pause(700)
        }
        step.facts["$label closed"] = ui.first(UiTags.WHY_SHEET) == null
    }

    /**
     * rv110: unfolds the legend of the times at the end of the list [listTag], screenshots the
     * card as [label] (whether it has the line of the estimated time among the facts), and folds
     * it again.
     */
    private fun legendUnfolded(listTag: String, label: String) {
        val toggle = ui.findByScrolling(listTag, UiTags.TIMES_LEGEND_TOGGLE, screens = 8)
            ?: throw StepFailure("the row of the legend of the times was not found ($label)")
        step.facts["$label row"] = ui.textOf(toggle)
        ui.click(toggle)
        ui.poll(3_000) { ui.first(UiTags.TIMES_LEGEND_CARD) } ?: throw StepFailure("the legend of the times did not unfold within 3 s ($label)")
        ui.pause(700)
        // The unfolded card may reach below the end of the list: on to it.
        var scrolled = 0
        while (scrolled < 3 && ui.first(listTag)?.let { ui.scrollForward(it) } == true) {
            scrolled++
            ui.pause(400)
        }
        step.facts["$label card"] = ui.first(UiTags.TIMES_LEGEND_CARD)?.let { ui.textOf(it).take(600) } ?: "out of view"
        step.facts["$label estimated line"] = ui.first(UiTags.TIMES_LEGEND_ESTIMATED) != null
        // rv122: how the line reads out ("ca. 09:20, ..."; on screen "~09:20").
        step.facts["$label estimated line reads"] = ui.first(UiTags.TIMES_LEGEND_ESTIMATED)?.let { ui.textOf(it).take(120) } ?: "not found"
        shot(label)
        ui.first(UiTags.TIMES_LEGEND_TOGGLE)?.let {
            ui.click(it)
            ui.pause(500)
        }
        step.facts["$label folded again"] = ui.first(UiTags.TIMES_LEGEND_CARD) == null
    }

    /**
     * rv81: the live trip of the journey on the page, briefly: its ⋯ with "Wo bin ich?", that
     * sheet (the choices of where the traveller is), and the suggestion view of a faster way (a
     * made-up offer of the developer simulation, over the trip). Then the trip ends and back
     * leads to the page of the journey. Only where the page offers "Start" now.
     */
    private fun liveTripCorrections() {
        if (ui.first(UiTags.JOURNEY_DETAIL) == null) throw StepSkip("the page of the journey is not open")
        val start = ui.first(UiTags.DETAIL_START) ?: throw StepSkip("no start button on the page of the journey")
        val label = ui.textOf(start)
        if (!label.contains("Start", ignoreCase = true)) throw StepSkip("the journey is planned, not started now ($label)")
        ui.click(start)
        try {
            ui.closeDialog()?.let { step.facts["dialogClosed"] = it }
            val more = ui.poll(10_000) { ui.first(UiTags.TRIP_PROGRESS_MENU) }
                ?: throw StepSkip("the live trip shows no ⋯ of the bar within 10 s (another view of the companion)")
            ui.pause(1_500)
            shot("live-trip")
            ui.click(more)
            val entry = ui.poll(4_000) { ui.first(UiTags.TRIP_PROGRESS_ENTRY) } ?: throw StepFailure("the ⋯ of the live trip has no \"Wo bin ich?\"")
            shot("live-trip-more")
            ui.click(entry)
            ui.poll(4_000) { ui.first(UiTags.TRIP_PROGRESS_CHOICE) }
            ui.pause(600)
            step.facts["progressChoices"] = ui.all(UiTags.TRIP_PROGRESS_CHOICE).map { ui.textOf(it) }
            shot("live-trip-where-am-i")
            ui.back()
            ui.pause(800)
            // rv113: over the map the list lies in a sheet that starts put away (not composed then): bring it up first.
            if (ui.first(UiTags.TRIP_LIST) == null) {
                ui.first(UiTags.TRIP_SHEET_HANDLE)?.let { handle ->
                    ui.click(handle)
                    ui.poll(3_000) { ui.first(UiTags.TRIP_LIST) }
                    ui.pause(700)
                }
                step.facts["tripSheetBroughtUp"] = ui.first(UiTags.TRIP_LIST) != null
            }
            // rv110: the legend at the end of the live trip, unfolded (with the line of the estimate); then back to the top.
            try {
                legendUnfolded(UiTags.TRIP_LIST, "live-trip-legend-open")
            } catch (failure: StepFailure) {
                step.facts["liveTripLegend"] = failure.message
            }
            // rv111: a tap on an estimated time ("~09:20") opens why it is estimated; only where the trip shows one.
            // rv122: a real trip shows an estimate seldom (the simulated one in the next step always does):
            // only a short look, the long one cost most of a minute.
            estimateWhyShown(UiTags.TRIP_LIST, "live-trip-why", screens = 2)
            // Back to the top, one screen at a time until the list says it is at its start.
            var back = 0
            while (back < 10 && ui.first(UiTags.TRIP_LIST)?.let { ui.scrollBackward(it) } == true) {
                back++
                ui.pause(300)
            }
            ui.pause(400)
            // A faster way, made up as the developer simulation does, shown as a suggestion.
            var offered = false
            instrumentation.runOnMainSync {
                val journey = io.github.jnbp.nextstop.ui.TripState.journey.value
                val offer = journey?.let { io.github.jnbp.nextstop.ui.FasterWatch.simulatedOffer(it, OffsetDateTime.now()) }
                if (offer != null) {
                    io.github.jnbp.nextstop.ui.TripState.shortcutAlert.value = true
                    io.github.jnbp.nextstop.ui.TripState.faster.value = offer
                    io.github.jnbp.nextstop.ui.ShortcutPreview.open(offer.key)
                    offered = true
                }
            }
            if (!offered) throw StepSkip("no made-up faster way for this journey (its last ride is over or too short)")
            ui.poll(6_000) { ui.first(UiTags.SUGGESTION_VIEW) } ?: throw StepFailure("the suggestion view did not open within 6 s")
            ui.pause(900)
            step.facts["suggestion"] = ui.first(UiTags.SUGGESTION_VIEW)?.let { ui.textOf(it) }?.take(600)
            shot("suggestion")
            ui.first(UiTags.SUGGESTION_COMMON)?.let {
                ui.click(it)
                ui.pause(700)
                shot("suggestion-common-open")
            }
        } finally {
            instrumentation.runOnMainSync {
                io.github.jnbp.nextstop.ui.ShortcutPreview.close()
                io.github.jnbp.nextstop.ui.TripState.faster.value = null
                io.github.jnbp.nextstop.ui.endFollowedTrip(context)
            }
            ui.pause(1_000)
            if (ui.first(UiTags.JOURNEY_DETAIL) == null) {
                ui.back()
                ui.poll(6_000) { ui.first(UiTags.JOURNEY_DETAIL) }
            }
        }
    }

    /**
     * rv116: the live trip at any hour, by the simulated live trip of the developer options
     * (TripSimulation, docs/ui-walkthrough.md): "Keine Live-Daten" on board the S3 (the calm view
     * with the banner "Simulation", the map with its sheet, the legend, "Warum geschätzt?" on the
     * GPS estimate), then "Umstieg verpasst" after the broken change (Plan B) and the notification
     * shade. Off with "-Pnextstop.walkthrough.sim=off".
     */
    private fun simulatedLiveTrip() {
        if (argument("nextstopWalkthroughSim") == "off") throw StepSkip("off (-Pnextstop.walkthrough.sim=off)")
        val sim = io.github.jnbp.nextstop.ui.TripSimulation
        var started = false
        // rv132: a badge picture touching its edge is told once the rest of the step has run.
        var badgeProblem: StepFailure? = null
        try {
            instrumentation.runOnMainSync {
                // A trip still followed by an earlier step makes room (its end as "Beenden").
                started = sim.start(context, "no-live", speed = 1, replaceTrip = true)
                // On board the S3 without live data, half a minute before 09:20 of the scenario.
                if (started) sim.jump(context, 19 * 60 + 30)
            }
            if (!started) throw StepFailure("the simulation did not start")
            val banner = ui.poll(8_000) { ui.first(UiTags.SIM_BANNER) } ?: throw StepFailure("no banner \"Simulation\" within 8 s")
            // A few positions at 1x for the companion to place the traveller on board.
            ui.pause(4_000)
            step.facts["banner"] = ui.textOf(banner)
            step.facts["status"] = sim.status.value.toString()
            shot("sim-live-trip")
            // rv176 (store pictures): the shortcut alert as a faster way brings it, with the made-up
            // offer of the setup page (FasterWatch.demoOffer). rv180: the first run showed no card:
            // the watcher of faster ways clears the offer on its own rounds, so it is set again
            // until its card ("Ankunft … statt …", "Vorschau") is on screen, scrolled into view.
            if (store != null) {
                val offer = io.github.jnbp.nextstop.ui.FasterWatch.demoOffer(java.time.OffsetDateTime.now())
                val words = listOf("Vorschau", "Preview")
                var card: android.view.accessibility.AccessibilityNodeInfo? = null
                val until = SystemClock.elapsedRealtime() + 12_000
                while (card == null && SystemClock.elapsedRealtime() < until) {
                    instrumentation.runOnMainSync { io.github.jnbp.nextstop.ui.TripState.faster.value = offer }
                    ui.pause(400)
                    card = ui.nodesSaying(words).firstOrNull()
                    if (card == null) ui.first(UiTags.TRIP_LIST)?.let { ui.scrollForward(it) }
                }
                step.facts["shortcutCard"] = card != null
                if (card != null) {
                    instrumentation.runOnMainSync { io.github.jnbp.nextstop.ui.TripState.faster.value = offer }
                    ui.pause(1_200)
                    shot("store-shortcut")
                }
                instrumentation.runOnMainSync { io.github.jnbp.nextstop.ui.TripState.faster.value = null }
                ui.first(UiTags.TRIP_LIST)?.let { list -> repeat(4) { ui.scrollBackward(list) } }
                ui.pause(800)
            }
            // rv139: the line under getting off as read out, main time first ("an ca. 09:20, Fahrplan 09:20"); "none" off board.
            step.facts["arrivalLine"] = ui.first(UiTags.ARRIVAL_LINE)?.let { ui.textOf(it) } ?: "none"
            // The map with its sheet, for a moment (nothing stored), then the calm view again.
            instrumentation.runOnMainSync { io.github.jnbp.nextstop.ui.companion.CompanionLayout.peekMap(true) }
            ui.pause(2_500)
            ui.first(UiTags.TRIP_SHEET_HANDLE)?.let { handle ->
                ui.click(handle)
                ui.poll(3_000) { ui.first(UiTags.TRIP_LIST) }
                ui.pause(800)
            }
            shot("sim-map-sheet")
            // rv132: the badge pictures of the map, drawn here as the map gets them: nothing of them may
            // touch the edge of its picture (the owner's "RE54" with its live dot looked cut).
            try {
                step.facts["badgeEdges"] = badgeEdgesClear()
            } catch (failure: StepFailure) {
                step.facts["badgeEdges"] = failure.message
                badgeProblem = failure
            }
            instrumentation.runOnMainSync { io.github.jnbp.nextstop.ui.companion.CompanionLayout.peekMap(false) }
            ui.pause(1_200)
            try {
                legendUnfolded(UiTags.TRIP_LIST, "sim-legend-open")
            } catch (failure: StepFailure) {
                step.facts["simLegend"] = failure.message
            }
            estimateWhyShown(UiTags.TRIP_LIST, "sim-why")
            // The broken change: the S3 nine minutes late at 09:25, Plan B under the change.
            instrumentation.runOnMainSync {
                started = sim.start(context, "missed", speed = 1, replaceTrip = true)
                if (started) sim.jump(context, 25 * 60)
            }
            if (!started) throw StepFailure("the second simulation did not start")
            ui.poll(8_000) { ui.first(UiTags.SIM_BANNER) }
            ui.pause(5_000)
            shot("sim-change-broken")
            // rv139: the S3 late: its main time and delay before any GPS estimate ("an 09:25, 9 Minuten später").
            step.facts["arrivalLineLate"] = ui.first(UiTags.ARRIVAL_LINE)?.let { ui.textOf(it) } ?: "none"
            val planB = ui.first(UiTags.TRIP_LIST)?.let { ui.findByScrolling(UiTags.TRIP_LIST, UiTags.PLAN_B_ROW, screens = 6) }
            step.facts["planB"] = planB?.let { ui.textOf(it).take(400) } ?: "not found"
            if (planB != null) {
                // rv132: folded until opened by hand (the owner 11.12.: "Anschluss unterwegs wählen" is
                // "Immer eingeklappt" by default), also at a missed change; unfolded by a tap for the
                // screenshot, its chart brought clear above the bar. The setting in effect beside it.
                step.facts["pickersMode"] = io.github.jnbp.nextstop.ui.companion.CompanionLayout.pickers.name
                step.facts["planBFoldedAtFirst"] = ui.first(UiTags.PLAN_B_CHART) == null && ui.first(UiTags.PLAN_B_LIST) == null && ui.first(UiTags.PLAN_B_OPTION) == null && ui.first(UiTags.PLAN_B_ALL) == null
                ui.click(planB)
                ui.poll(15_000) { ui.first(UiTags.PLAN_B_CHART) ?: ui.first(UiTags.PLAN_B_LIST) ?: ui.first(UiTags.PLAN_B_OPTION) ?: ui.first(UiTags.PLAN_B_ALL) }
                ui.pause(1_500)
                step.facts["planBShown"] = clearAboveBar(
                    when {
                        ui.first(UiTags.PLAN_B_CHART) != null -> UiTags.PLAN_B_CHART
                        ui.first(UiTags.PLAN_B_LIST) != null -> UiTags.PLAN_B_LIST
                        else -> UiTags.PLAN_B_ALL
                    },
                )
                ui.pause(600)
                shot("sim-plan-b")
            }
            // The notification of the trip, marked "Simulation", in the shade.
            if (instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)) {
                ui.pause(1_800)
                shot("sim-notification")
                ui.back()
                ui.pause(800)
            }
        } finally {
            instrumentation.runOnMainSync {
                if (sim.active) sim.stop(context)
            }
            ui.pause(1_000)
            if (ui.first(UiTags.JOURNEY_DETAIL) == null) {
                ui.back()
                ui.poll(6_000) { ui.first(UiTags.JOURNEY_DETAIL) }
            }
        }
        badgeProblem?.let { throw it }
    }

    /**
     * rv132: scrolls the list of the Live-Fahrt until the element with [tag] lies wholly above the bar
     * of actions at its foot (a few short, slow pulls; not flung). Says how it ended: "clear", or
     * where it still lies; null where it is not on screen.
     */
    private fun clearAboveBar(tag: String): String? {
        repeat(6) {
            val node = ui.first(tag) ?: return null
            val box = ui.bounds(node)
            val barTop = ui.first(UiTags.COMPANION_BAR)?.let { ui.bounds(it).top }
                ?: instrumentation.targetContext.resources.displayMetrics.heightPixels
            if (box.bottom <= barTop - 8) return "clear ${box.toShortString()} above the bar at $barTop"
            val list = ui.first(UiTags.TRIP_LIST)?.let { ui.bounds(it) } ?: return "no list to scroll, ${box.toShortString()}, bar at $barTop"
            val pull = minOf(box.bottom - barTop + 48, list.height() / 2).coerceAtLeast(48)
            val x = list.exactCenterX()
            val from = minOf(barTop - 24, list.bottom - 24).toFloat()
            ui.swipe(x, from, x, from - pull, millis = 700)
            ui.pause(700)
        }
        return ui.first(tag)?.let { "still under the bar: ${ui.bounds(it).toShortString()}" }
    }

    /**
     * rv132: the badge pictures of the vehicles on the map (MapLayers.badgeBitmap), drawn at the
     * density of the device in a few line colours, with and without the live dot and the rim: the
     * outermost rows and columns of each must stay clear. The map itself draws them into MapLibre,
     * where no screen reader sees them, so this checks the pictures it is given, not the map.
     */
    private fun badgeEdgesClear(): String {
        val density = instrumentation.targetContext.resources.displayMetrics.density
        val colours = listOf(0xFFE3000F.toInt(), 0xFF008D4F.toInt(), 0xFF0664AB.toInt(), 0xFFFFD500.toInt())
        val touching = ArrayList<String>()
        var checked = 0
        for (argb in colours) for (live in listOf(false, true)) for (casing in listOf(0, 0xFF333333.toInt())) {
            val picture = io.github.jnbp.nextstop.ui.badgeBitmap(argb, live, density, casing)
            try {
                checked++
                val w = picture.width
                val h = picture.height
                val edge = (0 until w).any { x -> android.graphics.Color.alpha(picture.getPixel(x, 0)) != 0 || android.graphics.Color.alpha(picture.getPixel(x, h - 1)) != 0 } ||
                    (0 until h).any { y -> android.graphics.Color.alpha(picture.getPixel(0, y)) != 0 || android.graphics.Color.alpha(picture.getPixel(w - 1, y)) != 0 }
                if (edge) touching += "#" + Integer.toHexString(argb) + (if (live) " live" else "") + (if (casing != 0) " rim" else "")
            } finally {
                picture.recycle()
            }
        }
        // rv137: the signs of stop positions with their lines as one pill ("Pos. 4", "M48 | 101").
        val lineSets = listOf(
            listOf(io.github.jnbp.nextstop.data.OsmLine("M48", "bus"), io.github.jnbp.nextstop.data.OsmLine("101", "bus")),
            listOf(io.github.jnbp.nextstop.data.OsmLine("M10", "tram")),
            (1..8).map { io.github.jnbp.nextstop.data.OsmLine("1$it", "bus") },
        )
        for (lines in lineSets) for (pos in listOf(null, "4")) {
            val picture = io.github.jnbp.nextstop.ui.stopPositionBitmap(pos, lines, density)
            try {
                checked++
                val w = picture.width
                val h = picture.height
                val edge = (0 until w).any { x -> android.graphics.Color.alpha(picture.getPixel(x, 0)) != 0 || android.graphics.Color.alpha(picture.getPixel(x, h - 1)) != 0 } ||
                    (0 until h).any { y -> android.graphics.Color.alpha(picture.getPixel(0, y)) != 0 || android.graphics.Color.alpha(picture.getPixel(w - 1, y)) != 0 }
                if (edge) touching += "stop sign " + (pos ?: "-") + " " + lines.joinToString("|") { it.name }
            } finally {
                picture.recycle()
            }
        }
        // rv146: the pulse of a live train (a blob of over 100 dp on the owner's Pixel in rv137): its
        // picture is square, clear at its edge, and the ring at its widest at most three dots across.
        val pulse = io.github.jnbp.nextstop.ui.pulseBitmap(density)
        val pulseNote: String
        try {
            checked++
            val w = pulse.width
            val h = pulse.height
            val edge = (0 until w).any { x -> android.graphics.Color.alpha(pulse.getPixel(x, 0)) != 0 || android.graphics.Color.alpha(pulse.getPixel(x, h - 1)) != 0 } ||
                (0 until h).any { y -> android.graphics.Color.alpha(pulse.getPixel(0, y)) != 0 || android.graphics.Color.alpha(pulse.getPixel(w - 1, y)) != 0 }
            if (edge) touching += "pulse"
            val drawn = (0 until w).filter { x -> android.graphics.Color.alpha(pulse.getPixel(x, h / 2)) != 0 }
            val acrossDp = if (drawn.isEmpty()) 0f else (drawn.last() - drawn.first() + 1) / density
            val dotDp = 2 * (io.github.jnbp.nextstop.ui.LIVE_DOT_RADIUS_DP + io.github.jnbp.nextstop.ui.LIVE_DOT_OUTLINE_DP)
            if (w != h || acrossDp > 3 * dotDp) touching += "pulse ${w}x$h px, ring ${"%.1f".format(acrossDp)} dp across (dot $dotDp dp)"
            pulseNote = "pulse ring ${"%.1f".format(acrossDp)} dp across"
        } finally {
            pulse.recycle()
        }
        if (touching.isNotEmpty()) throw StepFailure("badge pictures touch their edge at density $density: ${touching.joinToString()}")
        return "clear: $checked pictures at density $density, $pulseNote"
    }

    /**
     * rv71: the line route of a ride: its sheet of stops with the handle at its top edge (it
     * moves with the sheet), then put away to its handle and brought back (rv137: a shot within
     * the move, and one once it is back).
     */
    private fun lineRoute() {
        if (ui.first(UiTags.JOURNEY_DETAIL) == null) throw StepSkip("the page of the journey is not open")
        var link = ui.first(UiTags.RIDE_COURSE_LINK)
        if (link == null) {
            // The link shows while a ride's stops are unfolded: unfold the first ride.
            val head = ui.findByScrolling(UiTags.JOURNEY_DETAIL, UiTags.RIDE_HEAD, screens = 4)
                ?: throw StepSkip("no ride head on the page of the journey")
            ui.click(head)
            link = ui.poll(2_000) { ui.first(UiTags.RIDE_COURSE_LINK) }
        }
        if (link == null) throw StepSkip("the ride has no line route (no handle of its run)")
        ui.click(link)
        val handle = ui.poll(8_000) { ui.first(UiTags.SHEET_HANDLE) }
            ?: throw StepFailure("the line route opened no sheet with a handle within 8 s")
        ui.pause(2_500)
        step.facts["handleOpen"] = ui.bounds(handle).toShortString()
        shot("line-route")
        ui.click(handle)
        // rv137: within the sheet's move (280 ms): the arrow to an end and the names follow it.
        ui.pause(120)
        shot("line-route-sheet-going")
        ui.pause(780)
        step.facts["handleAway"] = ui.first(UiTags.SHEET_HANDLE)?.let { ui.bounds(it).toShortString() } ?: "gone"
        shot("line-route-sheet-away")
        ui.first(UiTags.SHEET_HANDLE)?.let { ui.click(it) }
        ui.pause(600)
        // rv137: brought back, the camera framed along with it, the markers above the sheet again.
        step.facts["handleBack"] = ui.first(UiTags.SHEET_HANDLE)?.let { ui.bounds(it).toShortString() } ?: "gone"
        shot("line-route-sheet-back")
        ui.back()
        ui.poll(6_000) { ui.first(UiTags.JOURNEY_DETAIL) }
            ?: throw StepFailure("back did not lead from the line route to the page of the journey within 6 s")
        ui.pause(500)
    }

    private fun closeJourney() {
        needChart()
        if (detailBeside) throw StepSkip("the journey stands beside the chart on this screen: nothing to go back from")
        if (ui.first(UiTags.JOURNEY_DETAIL) == null) throw StepSkip("the page of the journey is not open")
        ui.back()
        ui.poll(8_000) { if (ui.first(UiTags.JOURNEY_DETAIL) == null && ui.first(UiTags.CHART_COLUMN) != null) true else null }
            ?: throw StepFailure("back did not lead from the page of the journey to the chart within 8 s")
        ui.pause(800)
        shot("chart-again")
    }

    /** True on the start page with no other page over it. */
    private fun onStart(): Boolean =
        ui.first(UiTags.START_TO) != null && listOf(
            UiTags.CHART_COLUMN, UiTags.PLAN_SHOW, UiTags.SEARCH_FIELD, UiTags.JOURNEY_DETAIL, UiTags.SETTINGS_LIST, UiTags.ADVANCED_LIST,
        ).none { ui.first(it) != null }

    /** Back to the start page: by the system's back, and by starting the app afresh where that does not lead there. */
    private fun goToStart() {
        repeat(6) {
            if (ui.poll(1_200) { if (onStart()) true else null } != null) {
                storeStartLate()
                return
            }
            ui.back()
        }
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        if (intent != null) context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        ui.poll(15_000) { if (onStart()) true else null } ?: throw StepFailure("the start page could not be reached again")
        storeStartLate()
    }

    /** rv180 (store pictures): the start page's picture where the launch did not give it (a slow first start). */
    private fun storeStartLate() {
        val shooter = store ?: return
        if ("01-start" in shooter.taken) return
        ui.pause(2_500)
        shot("start")
    }

    /** rv180: whether the text of a chart column names an S-Bahn and a U-Bahn line (a change between them). */
    private fun storeRailChange(text: String): Boolean =
        Regex("""\bS\d{1,2}\b""").containsMatchIn(text) && Regex("""\bU\d\b""").containsMatchIn(text)

    /**
     * A screenshot of every screenful of the list [listTag], from where it stands to its end; how
     * many there were. rv99regions: [seen] collects which of the tags [watch] were on any screenful
     * (read at the end, an element scrolled away above was told as missing).
     */
    private fun screenfuls(listTag: String, label: String, most: Int = 14, watch: List<String> = emptyList(), seen: MutableMap<String, String>? = null): Int {
        var count = 0
        while (count < most) {
            count++
            shot("$label-$count")
            if (seen != null) watch.forEach { tag -> if (tag !in seen) ui.first(tag)?.let { seen[tag] = ui.textOf(it) } }
            val list = ui.first(listTag) ?: break
            val before = ui.dump()
            if (!ui.scrollForward(list)) break
            ui.pause(700)
            if (ui.dump() == before) break
        }
        return count
    }

    private fun openSettings() {
        goToStart()
        step.facts["pressedBy"] = ui.click(ui.waitFor(UiTags.START_SETTINGS, 4_000, "the button of the settings"))
        ui.waitFor(UiTags.SETTINGS_LIST, 8_000, "the settings")
        ui.pause(1_000)
        step.facts["screenfuls"] = screenfuls(UiTags.SETTINGS_LIST, "settings")
    }

    /**
     * Types into the search of the settings: a screenshot of the hits, a tap on the first one and
     * screenshots of the row it jumps to (while its ground glows), then a word without any hit.
     */
    private fun searchSettings() {
        fun field() = ui.first(UiTags.SETTINGS_SEARCH) ?: throw StepSkip("needs the settings, which are not open")
        ui.setText(field(), SETTINGS_QUERY)
        val hit = ui.poll(5_000) { ui.first(UiTags.SETTINGS_HIT) }
            ?: throw StepFailure("no hit for \"$SETTINGS_QUERY\" in the search of the settings")
        step.facts["hits"] = ui.all(UiTags.SETTINGS_HIT).map { ui.textOf(it) }
        shot("settings-search")
        step.facts["picked"] = ui.textOf(hit)
        ui.click(hit)
        ui.waitFor(UiTags.SETTINGS_LIST, 5_000, "the settings after the jump")
        step.facts["fieldAfterJump"] = ui.textOf(field())
        // The category unfolds and the page scrolls there (about a second), then the row glows for about two.
        ui.pause(1_300)
        shot("settings-search-jump")
        ui.pause(500)
        shot("settings-search-jump-later")
        ui.pause(1_500)
        ui.setText(field(), SETTINGS_QUERY_NOTHING)
        ui.poll(3_000) { ui.first(UiTags.SETTINGS_RESULTS) }
        step.facts["hitsForNothing"] = ui.all(UiTags.SETTINGS_HIT).size
        shot("settings-search-nothing")
        ui.setText(field(), "")
        ui.waitFor(UiTags.SETTINGS_LIST, 5_000, "the settings after the search")
    }

    private fun openAdvanced() {
        if (ui.first(UiTags.SETTINGS_LIST) == null) throw StepSkip("needs the settings, which are not open")
        val row = ui.findByScrolling(UiTags.SETTINGS_LIST, UiTags.SETTINGS_ADVANCED)
            ?: throw StepFailure("the row \"Advanced\" was not found in the settings")
        step.facts["pressedBy"] = ui.click(row)
        ui.waitFor(UiTags.ADVANCED_LIST, 8_000, "the page Advanced")
        // The developer option that shows the regions in a build without a pack server, as its switch sets it.
        instrumentation.runOnMainSync { RegionPacks.setPreview(context, true) }
        ui.pause(1_200)
        step.facts["screenfuls"] = screenfuls(UiTags.ADVANCED_LIST, "advanced")
        step.facts["versionLine"] = ui.first(UiTags.VERSION)?.let { ui.textOf(it) }
    }

    /**
     * rv83: "Regionen & Daten" is an entry of the settings page itself (above "Advanced"): back
     * from "Advanced" to the settings, the entry, the page with the detected region, the coverage
     * map (Berlin selected on it, as a tap would), the switch, the downloaded regions.
     */
    private fun openRegions() {
        // The developer option that shows the regions in a build without a pack server (as in the step "advanced").
        instrumentation.runOnMainSync { RegionPacks.setPreview(context, true) }
        if (ui.first(UiTags.ADVANCED_LIST) != null) {
            ui.back()
            ui.waitFor(UiTags.SETTINGS_LIST, 5_000, "the settings after going back from Advanced")
        }
        if (ui.first(UiTags.SETTINGS_LIST) == null) throw StepSkip("needs the settings, which are not open")
        val entry = ui.findByScrolling(UiTags.SETTINGS_LIST, UiTags.REGIONS_ENTRY)
            ?: throw StepFailure("the entry \"Regionen & Daten\" was not found on the settings page")
        step.facts["entry"] = ui.textOf(entry)
        step.facts["pressedBy"] = ui.click(entry)
        val sheet = ui.waitFor(UiTags.REGIONS_SHEET, 8_000, "the page of the regions")
        ui.pause(1_500)
        step.facts["firstTexts"] = ui.textOf(sheet).take(800)
        step.facts["here"] = ui.first(UiTags.REGIONS_HERE)?.let { ui.textOf(it) }
        step.facts["level"] = ui.first(UiTags.REGION_LEVEL)?.let { ui.textOf(it) }
        step.facts["map"] = ui.first(UiTags.COVERAGE_MAP) != null
        // The top of the page: the detected region, the map, the switch, the downloaded regions (the countries are folded rows below).
        // rv99regions: the manager and "Alles löschen" are read on whichever screenful shows them.
        val seen = HashMap<String, String>()
        step.facts["screenfuls"] = screenfuls(UiTags.REGIONS_SHEET, "regions", most = 3, watch = listOf(UiTags.REGIONS_MANAGER, UiTags.REGIONS_DELETE_ALL), seen = seen)
        step.facts["manager"] = seen[UiTags.REGIONS_MANAGER]?.take(300)
        step.facts["deleteAllLink"] = UiTags.REGIONS_DELETE_ALL in seen
        // An area of the map selected, as a tap would: what it says (name, level, size, load or delete);
        // rv99regions: the map zooms gently there (0.7 s), "Ansicht zurücksetzen" comes.
        instrumentation.runOnMainSync { CoverageMapPick.asked = "berlin" }
        ui.pause(800)
        val map = ui.first(UiTags.COVERAGE_MAP) ?: ui.findByScrolling(UiTags.REGIONS_SHEET, UiTags.COVERAGE_MAP)
        if (map != null) {
            ui.pause(1_200)
            shot("regions-map-berlin")
            step.facts["mapInfo"] = ui.first(UiTags.COVERAGE_MAP_INFO)?.let { ui.textOf(it).take(300) }
            step.facts["resetAfterPick (expected true)"] = ui.first(UiTags.COVERAGE_MAP_RESET) != null
            // Back to the region, so the drag below starts from a map nobody moved.
            ui.first(UiTags.COVERAGE_MAP_RESET)?.let { ui.click(it) }
            ui.pause(1_000)
            // rv89 review: one finger does not move the map (it is the page's): the map says to use two fingers.
            val bounds = android.graphics.Rect().also { (ui.first(UiTags.COVERAGE_MAP) ?: map).getBoundsInScreen(it) }
            val y = bounds.top + bounds.height() * 0.4f
            ui.swipe(bounds.left + bounds.width() * 0.65f, y, bounds.left + bounds.width() * 0.35f, y)
            ui.pause(300)
            step.facts["twoFingersHint"] = ui.first(UiTags.COVERAGE_MAP_HINT) != null
            // Expected false: one finger leaves the map where it is, so there is no view to reset.
            step.facts["resetAfterOneFinger (expected false)"] = ui.first(UiTags.COVERAGE_MAP_RESET) != null
            shot("regions-map-two-fingers")
            // rv99regions: the hint goes after 2 s, fully (no faint ghost at the map's foot).
            step.facts["hintGoneAfter3s (expected true)"] = ui.poll(3_000) { if (ui.first(UiTags.COVERAGE_MAP_HINT) == null) true else null } != null
            // rv89: zoomed by a double tap, the map offers "Ansicht zurücksetzen".
            val x = bounds.left + bounds.width() * 0.5f
            ui.touch(x, y)
            SystemClock.sleep(90)
            ui.touch(x, y)
            ui.pause(600)
            step.facts["resetOffered"] = ui.first(UiTags.COVERAGE_MAP_RESET) != null
            shot("regions-map-moved")
            // rv105world: a country of many regions (the United States, once the host has the packs of the
            // world): its card counts them ("3 von 51 Regionen geladen") and lists only those that matter now.
            instrumentation.runOnMainSync { CoverageMapPick.asked = "US" }
            ui.pause(1_500)
            step.facts["mapInfoUS"] = ui.first(UiTags.COVERAGE_MAP_INFO)?.let { ui.textOf(it).take(300) }
            step.facts["areaCountUS (expected with the packs of the world)"] = ui.first(UiTags.COVERAGE_MAP_AREA_COUNT)?.let { ui.textOf(it) }
            shot("regions-map-us")
        }
    }

    // The country the page lists first (the user's own): its code, as the tags carry it.
    private val walkCountry = "de"

    /** Folds the first country out: its regions with their marks and packs. */
    private fun unfoldCountry() {
        if (ui.first(UiTags.REGIONS_SHEET) == null) throw StepSkip("needs the page of the regions, which is not open")
        val country = ui.findByScrolling(UiTags.REGIONS_SHEET, UiTags.regionCountry(walkCountry))
            ?: throw StepFailure("the country \"$walkCountry\" was not found on the page of the regions")
        step.facts["country"] = ui.textOf(country)
        // rv104: the legend of the marks stands at the top of the list, under its header.
        step.facts["legend (expected above the first country)"] = ui.first(UiTags.REGIONS_LEGEND)?.let { ui.textOf(it) + " at " + ui.bounds(it).toShortString() } ?: "not on screen"
        step.facts["pressedBy"] = ui.click(country)
        ui.pause(1_000)
        // rv104 review: the lines saying what is live (RealtimeOffer), as they read in the rows.
        step.facts["realtimeOffers"] = ui.all(UiTags.REGION_REALTIME_OFFER).map { ui.textOf(it) }.toString()
        shot("regions-country")
    }

    /**
     * Folds out France and its "Verkehrsunternehmen und Datenquellen": there the feed list names
     * mostly titles of data sets, so the page counts them ("459 Datensätze bei Transitous, davon
     * ... mit Echtzeit") instead of listing them.
     */
    private fun unfoldCountedCountry() {
        if (ui.first(UiTags.REGIONS_SHEET) == null) throw StepSkip("needs the page of the regions, which is not open")
        ui.findByScrolling(UiTags.REGIONS_SHEET, UiTags.regionCountry("fr"), screens = 30)
            ?: throw StepFailure("France was not found on the page of the regions")
        // rv103: found as its row's edge came into view, it read empty ("country: "): brought up first,
        // then read again until its words are there.
        val country = topNearPageTop(UiTags.REGIONS_SHEET, UiTags.regionCountry("fr"))
            ?: throw StepFailure("France was not found on the page of the regions")
        step.facts["country"] = ui.poll(2_000) { ui.first(UiTags.regionCountry("fr"))?.let { ui.textOf(it) }?.takeIf { it.isNotBlank() } }
            ?: ui.textOf(country)
        ui.click(ui.first(UiTags.regionCountry("fr")) ?: country)
        ui.pause(1_000)
        // rv122: the fold of the operators stands below all 27 regions just folded out: only downwards
        // (up first and then down from the top of the page did not reach it within 10 screens).
        val operators = ui.findByScrolling(UiTags.REGIONS_SHEET, UiTags.regionOperators("fr"), screens = 16, onlyForward = true)
            ?: throw StepFailure("the list of operators of France was not found (is the country folded out?)")
        ui.click(operators)
        ui.pause(1_000)
        val counted = ui.findByScrolling(UiTags.REGIONS_SHEET, UiTags.regionDatasets("fr"), screens = 3)
        step.facts["datasets"] = counted?.let { ui.textOf(it) } ?: "none"
        shot("regions-datasets")
    }

    /** Folds out "Verkehrsunternehmen und Datenquellen" of that country, below its regions. */
    private fun unfoldOperators() {
        if (ui.first(UiTags.REGIONS_SHEET) == null) throw StepSkip("needs the page of the regions, which is not open")
        val operators = ui.findByScrolling(UiTags.REGIONS_SHEET, UiTags.regionOperators(walkCountry), screens = 30)
            ?: throw StepFailure("the list of operators of \"$walkCountry\" was not found (is the country folded out?)")
        step.facts["pressedBy"] = ui.click(operators)
        ui.pause(1_000)
        // rv118map: it opens (the owner: under Germany a tap did nothing) and scrolls itself into view.
        val list = ui.first(UiTags.regionOperatorsList(walkCountry))
        step.facts["operatorsOpened (expected true)"] = list != null
        step.facts["operatorsListInView (expected true)"] = list?.let { node ->
            val sheet = ui.first(UiTags.REGIONS_SHEET)?.let { ui.bounds(it) }
            val box = ui.bounds(node)
            sheet != null && box.bottom <= sheet.bottom + 2 && box.height() > 0
        } ?: false
        // rv118map: Germany as a whole through DELFI, long-distance trains included.
        step.facts["germanyWide"] = ui.first(UiTags.REGIONS_GERMANY_WIDE)?.let { ui.textOf(it).take(300) } ?: "not shown"
        // The list opens below its header: one screenful on shows it.
        shot("regions-operators-1")
        // rv99regions: the link is read on either screenful (it was read only after scrolling it away).
        var sources = ui.first(UiTags.REGIONS_SOURCES_LINK)
        ui.first(UiTags.REGIONS_SHEET)?.let { if (ui.scrollForward(it)) ui.pause(700) }
        shot("regions-operators-2")
        if (sources == null) sources = ui.first(UiTags.REGIONS_SOURCES_LINK)
        step.facts["sourcesLink"] = sources?.let { ui.textOf(it) } ?: false
    }

    /**
     * rv118map: the search above the countries: "osterreich" (no umlaut) finds Austria, a region
     * ("bayern") its country, and nonsense says that nothing is found. Cleared at the end.
     */
    private fun searchCountries() {
        if (ui.first(UiTags.REGIONS_SHEET) == null) throw StepSkip("needs the page of the regions, which is not open")
        // Back up to the header of the countries, where the field stands.
        val sheet = ui.first(UiTags.REGIONS_SHEET)
        var field = ui.first(UiTags.REGIONS_SEARCH)
        var tries = 0
        while (field == null && sheet != null && tries < 40 && ui.scrollBackward(ui.first(UiTags.REGIONS_SHEET) ?: sheet)) {
            ui.pause(150)
            field = ui.first(UiTags.REGIONS_SEARCH)
            tries++
        }
        if (field == null) throw StepFailure("the search of the countries was not found")
        // rv122: both read when the page has come to rest, from one look (the legend was read a moment
        // after the field while the page still moved, and stood "below" its old place).
        ui.pause(700)
        field = ui.first(UiTags.REGIONS_SEARCH) ?: field
        val legend = ui.first(UiTags.REGIONS_LEGEND)?.let { ui.bounds(it) }
        val fieldBox = ui.bounds(field)
        step.facts["searchBelowLegend (expected true)"] = legend == null || legend.bottom <= fieldBox.top + 2
        step.facts["legendAndSearch"] = (legend?.toShortString() ?: "legend out of view") + " / " + fieldBox.toShortString()
        ui.setText(field, "osterreich")
        ui.pause(800)
        step.facts["osterreich (expected Austria)"] = ui.first(UiTags.regionCountry("at"))?.let { ui.textOf(it).take(120) } ?: "not shown"
        step.facts["osterreich shows Germany (expected false)"] = ui.first(UiTags.regionCountry("de")) != null
        shot("regions-search-austria")
        ui.setText(ui.first(UiTags.REGIONS_SEARCH) ?: field, "bayern")
        ui.pause(800)
        step.facts["bayern (expected Germany)"] = ui.first(UiTags.regionCountry("de")) != null
        ui.setText(ui.first(UiTags.REGIONS_SEARCH) ?: field, "xyzq")
        ui.pause(800)
        step.facts["nothingFound"] = ui.first(UiTags.REGIONS_SEARCH_NONE)?.let { ui.textOf(it) } ?: "not shown"
        shot("regions-search-none")
        ui.setText(ui.first(UiTags.REGIONS_SEARCH) ?: field, "")
        ui.pause(500)
        step.facts["clearedShowsAll (expected true)"] = ui.first(UiTags.REGIONS_SEARCH_NONE) == null
    }

    private fun closeRegions() {
        if (ui.first(UiTags.REGIONS_SHEET) == null) throw StepSkip("the page of the regions is not open")
        ui.back()
        ui.poll(5_000) { if (ui.first(UiTags.REGIONS_SHEET) == null) true else null }
            ?: throw StepFailure("back did not close the page of the regions within 5 s")
    }

    /**
     * rv99regions: scrolls the page [pageTag] (with one finger just above the element, as a user
     * would) until the element [tag] stands whole in view near the page's top; the element, or
     * null. The bounds the tree gives are clipped to what is in view: an element cut at the page's
     * foot ends where the page does.
     */
    private fun scrollIntoView(pageTag: String, tag: String, most: Int = 4): android.view.accessibility.AccessibilityNodeInfo? {
        repeat(most) {
            val page = ui.first(pageTag) ?: return ui.first(tag)
            val node = ui.first(tag) ?: ui.findByScrolling(pageTag, tag, screens = 4) ?: return null
            val area = ui.bounds(page)
            val box = ui.bounds(node)
            if (box.bottom < area.bottom - 4 && box.top > area.top + 4) return node
            val x = area.centerX().toFloat()
            if (box.top <= area.top + 4) {
                // Scrolled past its top: back down a little.
                ui.swipe(x, area.top + 60f, x, area.top + 460f, millis = 600)
            } else {
                // Its top up to near the page's top.
                ui.swipe(x, (box.top - 12).toFloat(), x, area.top + 60f, millis = 700)
            }
            ui.pause(450)
        }
        return ui.first(tag)
    }

    /**
     * rv103: the element [tag] of the page [pageTag] (scrolled to where needed), its top brought
     * near the page's top with one swipe where it stands in the lower half; the element, or null.
     * For an element taller than the page (the tiles of the countries), so as much of it shows.
     */
    private fun topNearPageTop(pageTag: String, tag: String): android.view.accessibility.AccessibilityNodeInfo? {
        val node = ui.first(tag) ?: ui.findByScrolling(pageTag, tag, screens = 4) ?: return null
        val page = ui.first(pageTag) ?: return node
        val area = ui.bounds(page)
        val box = ui.bounds(node)
        if (box.top < area.top + area.height() / 3) return node
        val x = area.centerX().toFloat()
        ui.swipe(x, (box.top - 12).toFloat(), x, area.top + 60f, millis = 700)
        ui.pause(450)
        return ui.first(tag) ?: node
    }

    /**
     * rv103: the coverage map of the setup for the shot of the world it holds (COVERAGE_HOLD_MILLIS
     * from the moment it is in view, see coverageInView): found (scrolled to where needed), and
     * where it is cut at the page's foot brought up with one swipe; no pause after it, so the shot
     * that follows falls into the hold.
     */
    private fun mapForTheWorldShot(): android.view.accessibility.AccessibilityNodeInfo? {
        val node = ui.first(UiTags.COVERAGE_MAP) ?: ui.findByScrolling(UiTags.SETUP_REGION, UiTags.COVERAGE_MAP, screens = 4) ?: return null
        val page = ui.first(UiTags.SETUP_REGION) ?: return node
        val area = ui.bounds(page)
        val box = ui.bounds(node)
        if (box.bottom < area.bottom - 4) return node
        val x = area.centerX().toFloat()
        ui.swipe(x, (box.top - 12).toFloat(), x, area.top + 60f, millis = 500)
        return node
    }

    /**
     * rv69/rv77: the step "Deine Region" of the setup (a build that names a pack server): the
     * setup is opened as from the settings, the quick path taken to that step, the page shot as
     * it comes (the box "Automatisch nachladen" ticked), the fold "Welche Daten sind das?" opened
     * (shot), the box unticked so the country tiles show (shot), Germany's sheet opened (shot)
     * and Berlin loaded there (its progress and the end shot too), and the setup closed with
     * "Skip" (which applies nothing). Berlin's station data is a download; the searches after
     * this need it (see ensureBerlin, which loads it where this step could not).
     */
    private fun setupRegion() {
        instrumentation.runOnMainSync { SetupState.open = true }
        ui.click(ui.waitFor(UiTags.SETUP_QUICK, 8_000, "the welcome page of the setup"))
        repeat(2) { page ->
            ui.pause(900)
            if (page == 0) {
                // rv95: the first quick page asks chart or list, as two tiles with pictures (shot; facts expected true, true).
                step.facts["viewChartTile"] = ui.first(UiTags.SETUP_VIEW_CHART) != null
                step.facts["viewListTile"] = ui.first(UiTags.SETUP_VIEW_LIST) != null
                // rv169: the plain pictures (departure, blocks, walk dots, arrival; cards with times and badges) that come in.
                step.facts["previewForm"] = "plain-animated"
                shot("setup-view-choice")
            }
            ui.click(ui.waitFor(UiTags.SETUP_NEXT, 5_000, "the button Next of the setup"))
        }
        try {
            val page = ui.poll(8_000) { ui.first(UiTags.SETUP_REGION) }
                ?: throw StepFailure("the step \"Deine Region\" did not come after the two quick pages (no pack server in this build?)")
            // The list of the host comes in.
            ui.pause(2_500)
            shot("setup-region")
            step.facts["page"] = ui.textOf(page).take(400)
            step.facts["status"] = ui.first(UiTags.SETUP_REGION_STATUS)?.let { ui.textOf(it) }
            // rv83: the level of the detected region in plain words, its download started at once (ticked), the compact map.
            step.facts["level"] = ui.first(UiTags.REGION_LEVEL)?.let { ui.textOf(it) }
            // rv99regions: what the region detected is doing: on the phone already (no download then), loading, or neither.
            step.facts["detectedLoading"] = RegionPacks.state.value.let { state ->
                val here = state.here?.takeIf { state.hereByPosition }
                when {
                    here == null -> "no region detected"
                    state.installed.any { it.id == here.id } -> "on the phone already"
                    else -> state.job(here.id)?.state?.name ?: "not loading"
                }
            }
            // Offered only where no region is known; the nearest regions only in a country without station data (Switzerland).
            step.facts["chooseOffered (expected false where a region is detected)"] = ui.first(UiTags.REGION_CHOOSE) != null
            step.facts["quality"] = ui.first(UiTags.SETUP_REGION_QUALITY)?.let { ui.textOf(it).take(300) }
            step.facts["nearest (expected none in Berlin)"] = ui.first(UiTags.REGION_NEAREST)?.let { ui.textOf(it).take(200) } ?: "none"
            // rv77/rv99regions: the switch comes on (expected true); in the setup the card has no buttons of its own (expected false, false).
            step.facts["autoChecked"] = ui.first(UiTags.SETUP_REGION_AUTO)?.isChecked
            step.facts["laterOnScreen"] = ui.first(UiTags.SETUP_REGION_LATER) != null
            step.facts["secondNextOnCard"] = ui.first(UiTags.SETUP_REGION_AUTO_GO) != null
            // rv99regions: the map lies below the fold and its flight waits until it is in view: scrolled
            // up into view, a shot while the world is held (1.2 s) and one after the 2.5 s flight.
            // rv103: the world was gone in the first shot (05 and 06 the same): the hold began while the map was
            // positioned in several steps with pauses. Now one swipe at most brings it up and the shot follows at once.
            val map = mapForTheWorldShot()
            step.facts["map"] = map != null
            if (map != null) {
                shot("setup-region-map-world")
                ui.pause(io.github.jnbp.nextstop.ui.COVERAGE_HOLD_MILLIS + io.github.jnbp.nextstop.ui.COVERAGE_FLY_MILLIS + 500L)
                shot("setup-region-map")
            }
            // Below the map: the line that says nothing more is to do while the switch is on (expected true).
            step.facts["doneLine"] = (ui.first(UiTags.SETUP_REGION_DONE) ?: ui.findByScrolling(UiTags.SETUP_REGION, UiTags.SETUP_REGION_DONE, screens = 3)) != null
            val what = ui.first(UiTags.SETUP_REGION_WHAT) ?: ui.findByScrolling(UiTags.SETUP_REGION, UiTags.SETUP_REGION_WHAT)
            if (what != null) {
                ui.click(what)
                ui.pause(1_000)
                step.facts["what"] = ui.first(UiTags.SETUP_REGION_WHAT_LIST)?.let { ui.textOf(it).take(400) }
                shot("setup-region-what")
                ui.first(UiTags.SETUP_REGION_WHAT)?.let { ui.click(it) }
                ui.pause(600)
            }
            step.facts["berlinBefore"] = berlinState()
            // rv77: the manual path is the switch off: the country tiles come.
            val box = ui.first(UiTags.SETUP_REGION_AUTO) ?: ui.findByScrolling(UiTags.SETUP_REGION, UiTags.SETUP_REGION_AUTO)
                ?: throw StepFailure("the switch \"Automatisch nachladen\" of the step \"Deine Region\" was not found")
            ui.click(box)
            ui.pause(1_500)
            // Expected false: the tap switched it off.
            step.facts["autoCheckedAfterTap (expected false)"] = ui.first(UiTags.SETUP_REGION_AUTO)?.isChecked
            shot("setup-region-manual")
            // rv99regions: the tiles come below the map: scrolled to (they were read off screen before, "grid: null").
            // rv103: brought up so its tiles show (the shot was cut below "Choose yourself").
            val grid = topNearPageTop(UiTags.SETUP_REGION, UiTags.SETUP_REGION_GRID)
            step.facts["grid"] = grid?.let { ui.textOf(it).take(400) }
            if (grid != null) shot("setup-region-grid")
            // rv130: the search of the countries above the tiles, as on "Regionen & Daten"; cleared again.
            val setupSearch = ui.first(UiTags.REGIONS_SEARCH) ?: ui.findByScrolling(UiTags.SETUP_REGION, UiTags.REGIONS_SEARCH, screens = 4)
            if (setupSearch != null) {
                ui.setText(setupSearch, "osterreich")
                ui.pause(800)
                step.facts["setupSearch osterreich (expected the tile of Austria)"] = ui.first(UiTags.setupRegionCountry("AT"))?.let { ui.textOf(it).take(80) } ?: "not shown"
                step.facts["setupSearch osterreich shows Germany (expected false)"] = ui.first(UiTags.setupRegionCountry("DE")) != null
                shot("setup-region-search")
                ui.setText(ui.first(UiTags.REGIONS_SEARCH) ?: setupSearch, "")
                ui.pause(600)
            } else {
                step.facts["setupSearch"] = "the field was not found"
            }
            // rv99regions: Germany's sheet is opened in every run (Berlin on the phone or not), for its row "Alle Regionen".
            val germany = ui.first(UiTags.setupRegionCountry("DE")) ?: ui.findByScrolling(UiTags.SETUP_REGION, UiTags.setupRegionCountry("DE"), screens = 4)
            step.facts["germanyTile"] = germany?.let { ui.textOf(it) }
            var picked = false
            var sheetOpen = false
            if (germany != null) {
                ui.click(germany)
                if (ui.poll(5_000) { ui.first(UiTags.SETUP_REGION_SHEET) } != null) {
                    sheetOpen = true
                    ui.pause(1_200)
                    shot("setup-region-sheet")
                    step.facts["sheet"] = ui.first(UiTags.SETUP_REGION_SHEET)?.let { ui.textOf(it).take(400) }
                    // rv97: the row "Alle Regionen" above the list, its box (checked / state description: partly ticked).
                    step.facts["sheetAll"] = ui.first(UiTags.SETUP_REGION_SHEET_ALL)?.let { "${ui.textOf(it)} | checked=${it.isChecked} | ${it.stateDescription}" } ?: "not found"
                    if (!berlinReady()) {
                        val pick = ui.first(UiTags.setupRegionPick("berlin")) ?: ui.findByScrolling(UiTags.SETUP_REGION_SHEET, UiTags.setupRegionPick("berlin"))
                        step.facts["berlinRowOnScreen"] = pick != null
                        if (pick != null && !pick.isChecked) {
                            ui.click(pick)
                            picked = true
                        }
                    }
                }
            }
            if (berlinReady()) {
                // Berlin on the phone already: the sheet only looked at, closed without a change.
                if (sheetOpen) {
                    (ui.first(UiTags.SETUP_REGION_SHEET_DONE) ?: ui.first(UiTags.SETUP_REGION_SHEET_CLOSE))?.let { ui.click(it) } ?: ui.back()
                    ui.poll(5_000) { if (ui.first(UiTags.SETUP_REGION_SHEET) == null) true else null }
                }
                return
            }
            // A host without Berlin's pack (packs-out-2 not uploaded yet): no 150 s wait for a download that cannot start.
            ui.poll(10_000) { RegionPacks.state.value.manifest?.region("berlin") }
                ?: throw StepFailure("the host offers no pack of Berlin (is packs-out-2 uploaded?): " + berlinState())
            // Berlin not reachable on screen: loaded as a tap would.
            if (!picked) RegionPacks.download("berlin")
            ui.pause(3_000)
            // rv130: the bar of the download (it glides, indeterminate until the size is known).
            step.facts["packProgressBar (expected true while loading)"] = ui.first(UiTags.PACK_PROGRESS) != null
            shot("setup-region-loading")
            val seconds = awaitBerlin(150_000)
            step.facts["berlinSeconds"] = seconds
            ui.pause(800)
            shot("setup-region-loaded")
            step.facts["sheetAllLoaded"] = ui.first(UiTags.SETUP_REGION_SHEET_ALL)?.let { "${ui.textOf(it)} | checked=${it.isChecked} | ${it.stateDescription}" }
            ui.first(UiTags.SETUP_REGION_SHEET_DONE)?.let { ui.click(it) }
            ui.pause(600)
            if (seconds == null) throw StepFailure("Berlin's pack was not on the phone within 150 s: " + berlinState())
        } finally {
            ui.first(UiTags.SETUP_SKIP)?.let { ui.click(it) }
            ui.poll(5_000) { if (ui.first(UiTags.SETUP_SKIP) == null) true else null }
            instrumentation.runOnMainSync { SetupState.open = false }
        }
    }

    /**
     * rv69: the screen "Deine Region" once after an update (RegionUpgradePage). Where it did not
     * come at the start by itself (seen before, or a pack on the phone), it is opened as the app
     * would open it, shot and closed with "Später"; the start page comes back.
     */
    private fun regionUpgrade() {
        if (upgradeShot) {
            step.facts["shownAtStart"] = true
            return
        }
        instrumentation.runOnMainSync { RegionUpgradeState.open = true }
        ui.waitFor(UiTags.REGION_UPGRADE, 5_000, "the screen \"Deine Region\" after an update")
        closeRegionUpgrade("region-upgrade")
        ui.waitFor(UiTags.START_TO, 30_000, "the start page after the screen \"Deine Region\"")
        ui.pause(1_000)
    }

    /** The screen "Deine Region" after an update on screen: the list comes in, a shot ([label]), then "Später". */
    private fun closeRegionUpgrade(label: String) {
        ui.pause(2_500)
        shot(label)
        upgradeShot = true
        ui.first(UiTags.REGION_UPGRADE)?.let { step.facts["regionUpgradePage"] = ui.textOf(it).take(400) }
        // rv77: the box comes ticked here too; "Später" applies nothing.
        step.facts["autoChecked"] = ui.first(UiTags.SETUP_REGION_AUTO)?.isChecked
        // "Später" is fixed under what scrolls; should it ever be out of sight, it is scrolled to, and
        // as a last way out the screen is closed with Back (it closes the same way), so the run goes on.
        val later = ui.poll(5_000) { ui.first(UiTags.SETUP_REGION_LATER) }
            ?: ui.findByScrolling(UiTags.REGION_UPGRADE, UiTags.SETUP_REGION_LATER)?.also { step.facts["laterReachedByScrolling"] = true }
        if (later != null) {
            ui.click(later)
        } else {
            step.facts["laterButton"] = "not found; closed with Back"
            ui.back()
        }
        if (ui.poll(5_000) { if (ui.first(UiTags.REGION_UPGRADE) == null) true else null } == null) {
            throw StepFailure("the screen \"Deine Region\" did not close with \"Später\"")
        }
        step.facts["regionStepSeen"] = AppPrefs(context).regionStepSeen
    }

    /** True where Berlin's station data is there: built into this build, or its pack on the phone. */
    private fun berlinReady(): Boolean = RegionPacks.state.value.let { state -> state.berlinBuiltIn || state.installed.any { it.id == "berlin" } }

    private fun berlinState(): String = RegionPacks.state.value.let { state ->
        when {
            state.berlinBuiltIn -> "built in"
            state.installed.any { it.id == "berlin" } -> "on the phone"
            else -> state.job("berlin")?.let { "loading: " + it.state + " " + it.loaded + "/" + it.total + (it.pause?.let { p -> " $p" } ?: "") + (it.failure?.let { f -> " $f" } ?: "") }
                ?: if (state.manifest?.region("berlin") == null) "not offered by the host" else "not loaded"
        }
    }

    /** Waits until Berlin's pack is on the phone: the seconds it took, or null after [millis]. */
    private fun awaitBerlin(millis: Long): Long? {
        val start = SystemClock.elapsedRealtime()
        // A download that failed (or never started) ends the wait: -1, told as null.
        return ui.poll(millis) {
            val job = RegionPacks.state.value.job("berlin")
            when {
                berlinReady() -> (SystemClock.elapsedRealtime() - start) / 1000
                job?.failure != null -> -1L
                job == null && SystemClock.elapsedRealtime() - start > 5_000 -> -1L
                else -> null
            }
        }?.takeIf { it >= 0 }
    }

    /**
     * rv69: Berlin's station data, which the searches of the walkthrough and of the selection
     * check rate their changes with: nothing to do where it is built in or on the phone, else
     * its pack is loaded from the host (over any network, rv77) while the app is on screen.
     */
    private fun ensureBerlin() {
        instrumentation.runOnMainSync { RegionPacks.init(context) }
        ui.pause(1_000)
        step.facts["before"] = berlinState()
        if (berlinReady()) return
        RegionPacks.refreshManifest()
        ui.poll(20_000) { RegionPacks.state.value.manifest?.region("berlin") }
            ?: throw StepFailure("the host offers no pack of Berlin (is packs-out-2 uploaded?): " + berlinState())
        RegionPacks.download("berlin")
        val seconds = awaitBerlin(150_000) ?: throw StepFailure("Berlin's pack was not on the phone within 150 s: " + berlinState())
        step.facts["seconds"] = seconds
    }

    /**
     * The card "Hier" of the start page. An emulator in Berlin may not show it (Berlin's pack
     * is on the phone by now), so the app is told to stand in Luxembourg (RegionPacks.debugHere, debug
     * builds only); afterwards it stands where it is again.
     */
    private fun hereCard() {
        goToStart()
        // rv83: no card any more, one quiet line; it says that data is missing only with "Automatisch" off.
        val autoBefore = RegionPacks.state.value.settings.autoDownload
        instrumentation.runOnMainSync {
            // The regions are on (as in the step "advanced", should that not have run), and the app stands in Luxembourg.
            RegionPacks.setPreview(context, true)
            RegionPacks.chooseAutomatic(false)
            RegionPacks.debugHere("LU")
        }
        try {
            val card = ui.poll(8_000) { ui.first(UiTags.HERE_CARD) }
            ui.pause(800)
            // rv99regions: the position is made up for this shot (the map behind still shows the real one): the name says so.
            step.facts["position"] = "simulated: Luxembourg (RegionPacks.debugHere), only for this step"
            shot("here-card-simulated-luxembourg")
            // rv99: "Nein danke" was pressed at the start: the card asking for the calendar stays away.
            step.facts["appointmentCardBack"] = ui.first(UiTags.APPOINTMENT_NO_THANKS) != null
            step.facts["autoBefore"] = autoBefore
            step.facts["luxembourgOnPhone"] = RegionPacks.state.value.installed.any { it.id == "luxembourg" }
            if (card == null) {
                // Luxembourg already on the phone (an earlier run) leaves nothing to say: no line is right then.
                if (RegionPacks.state.value.installed.any { it.id == "luxembourg" }) throw StepSkip("Luxembourg's data is on the phone: no line to show")
                throw StepFailure("the line about the station data did not show on the start page within 8 s (is the sheet of the start page folded?)")
            }
            step.facts["line"] = ui.textOf(card)
        } finally {
            instrumentation.runOnMainSync {
                RegionPacks.debugHere(null)
                RegionPacks.chooseAutomatic(autoBefore)
            }
            // rv99regions: the real position is back (expected: not Luxembourg), and "Automatisch" as it was.
            // rv103: debugHere(null) works it out anew in the background: read once it did (it said "luxembourg" at once).
            step.facts["restoredHere"] = ui.poll(5_000) { RegionPacks.state.value.here.let { here -> if (here?.id == "luxembourg") null else here?.id ?: "none" } }
                ?: "still luxembourg after 5 s"
            step.facts["restoredAuto"] = RegionPacks.state.value.settings.autoDownload == autoBefore
        }
    }

    /**
     * rv88plan: a planned trip 50 minutes ahead (put in directly, public stations, checked just
     * now): the card of the next planned trip on the start page with its countdown, state and
     * "Starten"; its page, the menu with "Wiederholen" and the sheet of the repeat. The trip
     * and any repeat of its route go again at the end; nothing is saved. rv153: then a second
     * trip tomorrow: one card and the edges under it (`nextCards`, shot `planned-stack`), and both
     * along the line on "Meine Wege" (`timelineRows`, shot `planned-timeline`).
     */
    private fun plannedCountdown() {
        goToStart()
        // rv103: the page of the planned trip makes its start the start page's "From" ("Berlin Hbf" stayed
        // there into the later steps): what it said before is put back at the end.
        val fromBefore = ui.first(UiTags.START_FROM)?.let { ui.textOf(it) }
        val hbf = Stop("de-DELFI_de:11000:900003201", "Berlin Hbf", 52.5251, 13.3694, null)
        val potsdam = Stop("de-DELFI_de:12054:900230999", "Potsdam Hbf", 52.3917, 13.0668, null)
        val leave = OffsetDateTime.now().plusMinutes(50).withSecond(0).withNano(0)
        val ride = Leg(
            "RE1", "regional", false, hbf.name, potsdam.name, leave, leave, leave.plusMinutes(25), leave.plusMinutes(25),
            "13", null, potsdam.name, false, fromPlace = hbf, toPlace = potsdam, tripId = "walkthrough-re1", realtime = true,
        )
        val trip = PlannedTrips.add(context, Journey(listOf(ride)), hbf.name, potsdam.name, 10)
        PlannedTrips.update(context, trip.id) { it.copy(checkedAt = OffsetDateTime.now()) }
        var second: io.github.jnbp.nextstop.data.PlannedTrip? = null
        try {
            val card = ui.poll(8_000) { ui.first(UiTags.PLANNED_NEXT) }
                ?: throw StepFailure("the card of the next planned trip did not show on the start page within 8 s (is the sheet folded?)")
            ui.pause(600)
            step.facts["card"] = ui.textOf(card)
            step.facts["start"] = ui.first(UiTags.PLANNED_NEXT_START) != null
            // rv119: the one-time tip under the planned trips that a trip can be shared into the app.
            step.facts["importTip"] = ui.first(UiTags.TRIP_IMPORT_TIP)?.let { ui.textOf(it) } ?: "none"
            // rv169: the tip is a slim band; "Mehr" unfolds its sentence and "Ausprobieren" (folded again after).
            ui.first(UiTags.TRIP_IMPORT_TIP_MORE)?.let { more ->
                ui.click(more)
                step.facts["hintExpanded"] = ui.poll(3_000) { ui.first(UiTags.TRIP_IMPORT_TIP_OPEN) } != null
                shot("import-tip-open")
                ui.first(UiTags.TRIP_IMPORT_TIP_MORE)?.let { ui.click(it) }
                ui.pause(500)
            }
            shot("planned-countdown")
            ui.click(card)
            ui.waitFor(UiTags.JOURNEY_DETAIL, 8_000, "the page of the planned trip")
            ui.click(ui.waitFor(UiTags.JOURNEY_MORE, 4_000, "the menu of the journey"))
            ui.click(ui.waitFor(UiTags.JOURNEY_REPEAT, 4_000, "\"Wiederholen\" in the menu"))
            ui.waitFor(UiTags.REPEAT_SHEET, 4_000, "the sheet of the repeat")
            ui.pause(500)
            shot("repeat-sheet")
            // rv99: the sheet has "Abbrechen"; closed with it, else with the back key as before.
            val cancel = ui.first(UiTags.REPEAT_CANCEL)
            step.facts["repeatCancel"] = cancel != null
            if (cancel != null) ui.click(cancel) else ui.back()
            step.facts["repeatClosed"] = ui.poll(3_000) { if (ui.first(UiTags.REPEAT_SHEET) == null) true else null } == true
            // rv153: a second trip, tomorrow the other way: the start page keeps one card and
            // shows thin edges under it; they open "Meine Wege" with both along the line.
            val back = leave.plusDays(1)
            val backRide = Leg(
                "RE1", "regional", false, potsdam.name, hbf.name, back, back, back.plusMinutes(25), back.plusMinutes(25),
                "4", null, hbf.name, false, fromPlace = potsdam, toPlace = hbf, tripId = "walkthrough-re1-back", realtime = true,
            )
            second = PlannedTrips.add(context, Journey(listOf(backRide)), potsdam.name, hbf.name, 10)
            goToStart()
            val stack = ui.poll(8_000) { ui.first(UiTags.PLANNED_STACK) }
                ?: throw StepFailure("no edges under the next planned trip with two trips planned (rv153)")
            ui.pause(500)
            step.facts["nextCards"] = ui.all(UiTags.PLANNED_NEXT).size
            shot("planned-stack")
            ui.click(stack)
            ui.waitFor(UiTags.PLANNED_TIMELINE, 8_000, "the planned trips along a line on \"Meine Wege\"")
            ui.pause(600)
            step.facts["timelineRows"] = ui.all(UiTags.PLANNED_TIMELINE_ROW).size
            shot("planned-timeline")
        } finally {
            second?.let { PlannedTripAlarms.cancel(context, it.id) }
            PlannedTripAlarms.cancel(context, trip.id)
            PlannedRepeats.remove(context, routeId(hbf, potsdam))
            step.facts["fromRestored"] = restoreStartFrom(fromBefore)
        }
    }

    /**
     * rv119: a trip shared by another app as a text in the form of DB Navigator's "Reise teilen"
     * (synthetic: Berlin Hbf → Potsdam Hbf, RE 1, in about an hour), sent to the app as a share
     * would be. The sheet "Reise übernehmen" with what it recognised (shot while it searches, and
     * with the connection found); nothing is taken over: the sheet is closed with Back.
     * rv129share: sent through the entry of other apps (ShareReceiverActivity) as a share sheet
     * does, with a new document and task; the facts `tasks`/`tasksAtEnd` list the first page of
     * each of the app's tasks: exactly one MainActivity, no second card.
     */
    private fun sharedTripImport() {
        val leave = OffsetDateTime.now().plusMinutes(60).withSecond(0).withNano(0)
        val clock = { t: OffsetDateTime -> "%02d:%02d".format(Locale.ROOT, t.hour, t.minute) }
        val text = "Meine Reise: Berlin Hbf → Potsdam Hbf\n" +
            "%02d.%02d.%04d\n".format(Locale.ROOT, leave.dayOfMonth, leave.monthValue, leave.year) +
            "ab ${clock(leave)} Berlin Hbf, Gl. 13\nRE 1\nan ${clock(leave.plusMinutes(25))} Potsdam Hbf, Gl. 4"
        // rv129share: the way a share sheet sends it: to the entry of other apps
        // (ShareReceiverActivity), while the app is open, as a document of its own and a further
        // task, the worst a share sheet does. The import must come up in front, in the app's one task.
        val intent = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text)
            .setClassName(context.packageName, "io.github.jnbp.nextstop.ShareReceiverActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        context.startActivity(intent)
        ui.waitFor(UiTags.TRIP_IMPORT_SHEET, 15_000, "the sheet \"Reise übernehmen\"")
        val tasks = appTaskBases()
        step.facts["tasks"] = tasks
        if (tasks.count { it.endsWith(".MainActivity") } != 1 || tasks.any { it.endsWith(".ShareReceiverActivity") }) {
            // Let the entry finish (it ends in its onCreate) before telling of a second card.
            ui.pause(1_000)
            step.facts["tasksAfter1s"] = appTaskBases()
        }
        ui.first(UiTags.TRIP_IMPORT_STATUS)?.let { shot("trip-import-searching") }
        val ended = ui.poll(30_000) { ui.first(UiTags.TRIP_IMPORT_CARD) ?: ui.first(UiTags.TRIP_IMPORT_OTHER) ?: ui.first(UiTags.TRIP_IMPORT_MANUAL) }
        ui.pause(600)
        shot("trip-import-sheet")
        step.facts["recognised"] = ui.first(UiTags.TRIP_IMPORT_RECOGNISED)?.let { ui.textOf(it) } ?: "none"
        step.facts["card"] = ui.first(UiTags.TRIP_IMPORT_CARD)?.let { ui.textOf(it) } ?: "none"
        step.facts["status"] = ui.first(UiTags.TRIP_IMPORT_STATUS)?.let { ui.textOf(it) } ?: "none"
        step.facts["take"] = ui.first(UiTags.TRIP_IMPORT_TAKE) != null
        step.facts["live"] = ui.first(UiTags.TRIP_IMPORT_LIVE) != null
        step.facts["other"] = ui.first(UiTags.TRIP_IMPORT_OTHER) != null
        // rv155: why a connection cannot simply be taken (over, planned already, overlapping), and the way on.
        step.facts["hint"] = ui.first(UiTags.TRIP_IMPORT_HINT)?.let { ui.textOf(it) } ?: "none"
        step.facts["wayOn"] = listOf(UiTags.TRIP_IMPORT_TAKE, UiTags.TRIP_IMPORT_LIVE, UiTags.TRIP_IMPORT_LATER, UiTags.TRIP_IMPORT_OPEN_PLANNED, UiTags.TRIP_IMPORT_REPLACE)
            .filter { ui.first(it) != null }
        ui.back()
        step.facts["closed"] = ui.poll(4_000) { if (ui.first(UiTags.TRIP_IMPORT_SHEET) == null) true else null } == true
        goToStart()
        if (ended == null) throw StepFailure("the sheet showed neither a connection nor a way on within 30 s")
        val after = appTaskBases()
        step.facts["tasksAtEnd"] = after
        val pages = after.count { it.endsWith(".MainActivity") }
        if (pages != 1 || after.any { it.endsWith(".ShareReceiverActivity") }) {
            throw StepFailure("after a share the app has $pages tasks of its page (one card in the recent apps expected): $after")
        }
    }

    /** rv129share: the first page of each of the app's tasks (one card each in the recent apps). */
    private fun appTaskBases(): List<String> =
        context.getSystemService(android.app.ActivityManager::class.java).appTasks.mapNotNull { task ->
            try {
                task.taskInfo?.baseActivity?.className
            } catch (e: IllegalArgumentException) {
                // The task ended while being read.
                null
            }
        }

    /**
     * rv119 review: the page "Reise importieren" inside the app: the round button of the search
     * (`ns_trip_import_search`) opens it (`ns_trip_import_page`, shot `trip-import-page`) with
     * "Datei wählen", the field for a text, "Einfügen" and "Lesen". Nothing is picked, pasted or
     * read (the clipboard stays untouched): Back closes it. rv129share: then the same page from
     * the row "Reise importieren" under the planned trips of "Meine Wege" (`ns_trip_import_planned`,
     * shot `trip-import-planned-row`).
     */
    private fun tripImportPage() {
        step.facts["tip"] = ui.first(UiTags.TRIP_IMPORT_TIP)?.let { ui.textOf(it) } ?: "none"
        ui.click(ui.waitFor(UiTags.START_TO, 8_000, "the start page"))
        ui.waitFor(UiTags.SEARCH_FIELD, 8_000, "the search")
        val button = ui.poll(3_000) { ui.first(UiTags.TRIP_IMPORT_SEARCH) }
            ?: throw StepFailure("the search offers no round button \"Reise importieren\"")
        ui.click(button)
        ui.waitFor(UiTags.TRIP_IMPORT_PAGE, 8_000, "the page \"Reise importieren\"")
        ui.pause(600)
        shot("trip-import-page")
        step.facts["pick"] = ui.first(UiTags.TRIP_IMPORT_PICK) != null
        step.facts["text"] = ui.first(UiTags.TRIP_IMPORT_TEXT) != null
        step.facts["paste"] = ui.first(UiTags.TRIP_IMPORT_PASTE) != null
        step.facts["read"] = ui.first(UiTags.TRIP_IMPORT_READ) != null
        ui.back()
        step.facts["closed"] = ui.poll(4_000) { if (ui.first(UiTags.TRIP_IMPORT_PAGE) == null) true else null } == true
        goToStart()
        // rv129share: the row "Reise importieren" under the planned trips of "Meine Wege" (there also without any).
        ui.click(ui.waitFor(UiTags.NAV_WAYS, 4_000, "the tab Meine Wege"))
        val row = ui.poll(8_000) { ui.first(UiTags.TRIP_IMPORT_PLANNED) }
            ?: throw StepFailure("\"Meine Wege\" shows no row \"Reise importieren\"")
        ui.pause(500)
        step.facts["plannedRow"] = ui.textOf(row)
        shot("trip-import-planned-row")
        ui.click(row)
        ui.waitFor(UiTags.TRIP_IMPORT_PAGE, 8_000, "the page \"Reise importieren\" from \"Meine Wege\"")
        step.facts["fromPlanned"] = true
        ui.back()
        step.facts["closedFromPlanned"] = ui.poll(4_000) { if (ui.first(UiTags.TRIP_IMPORT_PAGE) == null) true else null } == true
        goToStart()
        // rv135: the import was used (a share, the page): the tip "Neu in 0.4" on the start page has retired.
        ui.pause(600)
        val tipAfter = ui.first(UiTags.TRIP_IMPORT_TIP)?.let { ui.textOf(it) }
        step.facts["tipAfterUse"] = tipAfter ?: "none"
        if (tipAfter != null) throw StepFailure("the import tip still shows on the start page after the import was used")
    }

    /**
     * rv103: puts the walkthrough's own start ([FROM_QUERY]) back into the start page's "From"
     * where it said so before ([before], the field's text) and says something else now: picked
     * again in the search, which is closed again. Gives what the field says afterwards.
     */
    private fun restoreStartFrom(before: String?): String {
        goToStart()
        val now = ui.first(UiTags.START_FROM)?.let { ui.textOf(it) }
        if (before == null || !before.contains(FROM_WORD) || now == before) return "unchanged: " + (now ?: "no field")
        ui.click(ui.waitFor(UiTags.START_FROM, 2_000, "the field \"From\" of the start page"))
        val field = ui.waitFor(UiTags.SEARCH_FIELD, 8_000, "the search field")
        ui.setText(field, FROM_QUERY)
        val found = ui.poll(25_000) { resultFor(FROM_QUERY, FROM_WORD)?.takeIf { it.second == "stop, exact name" } }
            ?: return "not restored: no stop row for $FROM_QUERY within 25 s"
        ui.click(found.first)
        ui.pause(800)
        goToStart()
        return ui.first(UiTags.START_FROM)?.let { ui.textOf(it) } ?: "no field"
    }

    /**
     * rv75: "Leipzig Hauptbahnhof" typed on the start page: the station is listed (a provider's
     * "Leipzig Hbf" counts as it), or, with nothing found, the search says so ("Keine Treffer" or
     * why it failed), never an empty list. Nothing is picked; the search is closed again.
     */
    private fun farMainStation() {
        goToStart()
        ui.click(ui.waitFor(UiTags.START_TO, 4_000, "the field of the start page"))
        val field = ui.waitFor(UiTags.SEARCH_FIELD, 8_000, "the search field")
        ui.setText(field, "Leipzig Hauptbahnhof")
        val shown = ui.poll(25_000) {
            resultTexts().takeIf { texts -> texts.any { it.contains("Leipzig", ignoreCase = true) } }
                ?: ui.first(UiTags.SEARCH_NONE)?.let { listOf("none: " + ui.textOf(it)) }
        }
        ui.pause(600)
        shot("search-far-main-station")
        step.facts["shown"] = shown ?: "nothing within 25 s: " + resultTexts()
        ui.back()
        if (shown == null) throw StepFailure("neither a result with \"Leipzig\" nor a message within 25 s")
    }

    /**
     * rv109: the map tab with its search docked at the bottom (shot), the search opened from it
     * with its results above the field (shot), a stop picked: its card opens and the search goes
     * to the top (shot). Back to the start page.
     */
    private fun mapTabSearch() {
        goToStart()
        ui.click(ui.waitFor(UiTags.NAV_MAP, 4_000, "the tab Karte"))
        val pill = ui.waitFor(UiTags.MAP_SEARCH, 8_000, "the search of the map tab")
        ui.pause(1_200)
        val height = context.resources.displayMetrics.heightPixels
        val docked = ui.bounds(ui.first(UiTags.MAP_SEARCH) ?: pill)
        shot("map-tab-search-bottom")
        step.facts["screenHeight"] = height
        step.facts["searchTop"] = docked.top
        step.facts["dockedAtBottom"] = docked.top > height / 2
        // rv163: how the map animates on this phone and why (placement fade, pops of the vehicles).
        step.facts["mapMotion"] = io.github.jnbp.nextstop.ui.MapMotion.reason
        step.facts["mapMotionInstant"] = io.github.jnbp.nextstop.ui.MapMotion.slowSeen || !io.github.jnbp.nextstop.ui.MapMotion.capable
        try {
            ui.click(ui.first(UiTags.MAP_SEARCH) ?: pill)
            val field = ui.waitFor(UiTags.SEARCH_FIELD, 6_000, "the search field")
            ui.setText(field, "Alexanderplatz")
            val shown = ui.poll(20_000) { resultTexts().takeIf { it.isNotEmpty() } }
            ui.pause(600)
            shot("map-tab-search-results")
            step.facts["results"] = shown ?: "none within 20 s"
            step.facts["fieldBelowResults"] = ui.first(UiTags.SEARCH_FIELD)?.let { f ->
                val fieldTop = ui.bounds(f).top
                (ui.all(UiTags.SEARCH_RESULT_STOP) + ui.all(UiTags.SEARCH_RESULT)).all { ui.bounds(it).bottom <= fieldTop }
            }
            val best = ui.all(UiTags.SEARCH_RESULT_STOP).maxByOrNull { ui.bounds(it).bottom }
                ?: throw StepFailure("no stop among the results within 20 s")
            ui.click(best)
            // The stop card opens; the search slides to the top.
            val top = ui.poll(6_000) { ui.first(UiTags.MAP_SEARCH)?.let { ui.bounds(it) }?.takeIf { it.top < height / 3 } }
            ui.pause(700)
            shot("map-tab-search-top")
            step.facts["searchTopWithCard"] = top?.top ?: "not at the top within 6 s"
            if (top == null) throw StepFailure("the search did not go to the top while the stop card was open")
        } finally {
            goToStart()
        }
    }

    /**
     * rv106: "Tokyo Station" typed in Berlin finds the station in Tokyo (Transitous worldwide),
     * while the Berlin search keeps its own results first (WorldSearchTest). Shot of the list.
     */
    private fun stationAbroad() {
        goToStart()
        ui.click(ui.waitFor(UiTags.START_TO, 4_000, "the field of the start page"))
        val field = ui.waitFor(UiTags.SEARCH_FIELD, 8_000, "the search field")
        ui.setText(field, "Tokyo Station")
        val shown = ui.poll(25_000) {
            resultTexts().takeIf { texts -> texts.any { it.contains("Tokyo", ignoreCase = true) } }
                ?: ui.first(UiTags.SEARCH_NONE)?.let { listOf("none: " + ui.textOf(it)) }
        }
        ui.pause(600)
        shot("search-station-abroad")
        step.facts["shown"] = shown ?: "nothing within 25 s: " + resultTexts()
        ui.back()
        if (shown == null) throw StepFailure("neither a result with \"Tokyo\" nor a message within 25 s")
    }

    // ---- Part 2: the selection check (r66; docs/ui-walkthrough.md, "Selection check") ----

    private fun argument(name: String): String? = InstrumentationRegistry.getArguments().getString(name)

    /** True in the run of part 2 ("-Pnextstop.walkthrough=selection" sets the argument nextstopMode). */
    private fun selectionMode(): Boolean = argument("nextstopMode") == "selection"

    /** rv164: true in the run of the store pictures (":app:storeShots" sets the argument nextstopMode to "store"). */
    private fun storeMode(): Boolean = argument("nextstopMode") == "store"

    // rv164: the store pictures of the pass that runs, null outside storeShots (see shot).
    private var store: StoreShooter? = null

    // rv164: the language of the pass that runs ("de", "en"): the words of the made-up notice follow it.
    private var storeLanguage = "de"

    /**
     * rv164: the pictures for the store listing and the website (docs/store-shots.md). For each
     * language (nextstopStoreLocales, "de-DE,en-US") and theme (nextstopStoreThemes, "light,dark")
     * one pass over the steps of the walkthrough that show what Next Stop is about, on demo data
     * only: a search between two public stations of Berlin (nextstopStoreFrom / nextstopStoreTo,
     * by default Hauptbahnhof and Rathaus Steglitz, a change at Zoologischer Garten with its
     * measured way), the made-up planned trips, shared text and simulated live trip of the
     * walkthrough. The status bar is in demo mode (12:00, full battery). The pictures go to
     * store-shots/<locale>/<theme>/NN-key.png beside index.json; a picture whose screen did not
     * come (no connection at this minute) is listed under "missing", the others are taken anyway.
     */
    @Test(timeout = STORE_HARD_MILLIS)
    fun storeShots() {
        assumeTrue("only with :app:storeShots", storeMode())
        val started = SystemClock.elapsedRealtime()
        dir = outputDir(clean = false)
        // rv176: "-Pnextstop.store.only=regions,shortcut" takes only those pictures (and the steps that lead
        // to them); the other pictures of a run before stay.
        val only = argument("nextstopStoreOnly")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet().orEmpty()
        fun want(vararg of: String) = only.isEmpty() || of.any { it in only }
        // rv177: the double-click helper runs each pass in a process of its own (a long run in one
        // process ended in a crash of the map renderer's finalizer); a pass clears only its own folder.
        val root = File(dir, "store-shots").apply { mkdirs() }
        ui = UiDriver(instrumentation)
        runLimitMillis = STORE_PASS_MILLIS
        instrumentation.runOnMainSync { io.github.jnbp.nextstop.ui.CoverageMapPick.holdWorld = true }
        report = WalkReport(root)
        report.info["started"] = OffsetDateTime.now().toString()
        report.info["device"] = Build.MANUFACTURER + " " + Build.MODEL + ", API " + Build.VERSION.SDK_INT
        report.info["app"] = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        val from = argument("nextstopStoreFrom") ?: STORE_FROM_QUERY
        val to = argument("nextstopStoreTo") ?: STORE_TO_QUERY
        val fromWord = argument("nextstopStoreFromWord") ?: if (from == STORE_FROM_QUERY) STORE_FROM_WORD else from.substringAfter(' ')
        val toWord = argument("nextstopStoreToWord") ?: if (to == STORE_TO_QUERY) STORE_TO_WORD else to.substringAfter(' ')
        report.info["search"] = "$from -> $to"
        val darkBefore = AppPrefs(context).darkChoice
        val passes = ArrayList<Triple<String, String, Map<String, String>>>()
        StatusBarDemo.enter { ui.shell(it) }
        // rv174: the sun side shows on every ride above ground (the developer test), for its picture;
        // its one-time explanation counts as seen. Both put back at the end.
        var sunTestBefore = false
        var sunIntroSeenBefore = true
        var sunOnBefore = true
        instrumentation.runOnMainSync {
            io.github.jnbp.nextstop.ui.SunSideSetting.load(context)
            sunTestBefore = io.github.jnbp.nextstop.ui.SunSideSetting.test
            // rv180: the test shows nothing while the sun side itself is switched off.
            sunOnBefore = io.github.jnbp.nextstop.ui.SunSideSetting.on
            if (!sunOnBefore) io.github.jnbp.nextstop.ui.SunSideSetting.update(context, true)
            sunIntroSeenBefore = io.github.jnbp.nextstop.ui.SunSideSetting.introSeen
            if (!sunIntroSeenBefore) io.github.jnbp.nextstop.ui.SunSideSetting.finishIntro(context)
            io.github.jnbp.nextstop.ui.SunSideSetting.updateTest(context, true)
            io.github.jnbp.nextstop.ui.SunSideSetting.quietTest = true
        }
        val listBefore = AppPrefs(context).connectionsList
        try {
            val locales = storeLocales(argument("nextstopStoreLocales"))
            val themes = storeThemes(argument("nextstopStoreThemes"))
            var first = true
            for (locale in locales) for (theme in themes) {
                ui.deadline = SystemClock.elapsedRealtime() + STORE_PASS_MILLIS
                if (only.isEmpty()) File(root, "$locale/$theme").deleteRecursively()
                val shooter = StoreShooter(root, locale, theme, { ui.screenshot(it) }, { ui.dump() })
                store = shooter
                storeLanguage = locale.substringBefore('-')
                step("pass $locale $theme: language and theme") {
                    step.facts["locale"] = setAppLanguage(context, locale)
                    // rv173: through Appearance, which the running app reads; the stored choice alone
                    // is read once per process, and the first run's "dark" pictures came out light.
                    val choice = if (theme == "dark") io.github.jnbp.nextstop.ui.theme.DarkChoice.Dark else io.github.jnbp.nextstop.ui.theme.DarkChoice.Light
                    instrumentation.runOnMainSync { io.github.jnbp.nextstop.ui.theme.Appearance.changeDarkChoice(context, choice) }
                }
                if (first) step("prepare") { prepare() }
                step("launch") { launch() }
                if (first) step("Berlin's station data") { ensureBerlin() }
                // rv180: "features" takes the pictures of the search options, the list, the sun side, where
                // to board and the walk on the big map alone (with the steps that lead to them).
                if (want("shortcut", "features")) step("origin") { pickPlace(from, fromWord, "origin", openWith = UiTags.START_FROM) }
                if (want("shortcut", "features")) step("destination") { pickPlace(to, toWord, "destination", openWith = UiTags.START_TO) }
                if (want("shortcut", "features")) step("chart") { awaitChart() }
                if (only.isEmpty()) step("chart: a column to hurry for") { hurryColumn() }
                if (want("features")) step("search options and the list") { storeOptionsAndList() }
                if (want("shortcut", "features")) step("journey page") { openJourney() }
                if (want("features")) step("journey page: sun side") { storeSunSide() }
                if (want("features")) step("journey page: where to board") { storeBoarding() }
                if (only.isEmpty()) step("journey page: notice at its line") { noticeAtLine() }
                if (only.isEmpty()) step("change: Plan B") { changePlanB() }
                if (want("features")) step("change: the walk's big map") { walkMapFull() }
                if (want("shortcut")) step("live trip: simulated") { simulatedLiveTrip() }
                if (want("shortcut", "features")) step("back to the chart") { closeJourney() }
                if (only.isEmpty()) step("planned: countdown and repeat") { plannedCountdown() }
                if (only.isEmpty()) step("map tab: search at the bottom") { mapTabSearch() }
                if (only.isEmpty()) step("import: a shared trip") { sharedTripImport() }
                if (want("features")) step("sun side: a ride above ground") { storeSunSearch() }
                if (want("regions")) step("settings") { openSettings() }
                if (want("regions")) step("regions") { openRegions() }
                if (want("regions")) step("regions closed") { closeRegions() }
                step("back to the start") { goToStart() }
                passes += Triple(locale, theme, LinkedHashMap(shooter.taken))
                store = null
                first = false
            }
        } finally {
            store = null
            instrumentation.runOnMainSync { io.github.jnbp.nextstop.ui.CoverageMapPick.holdWorld = false }
            StatusBarDemo.exit { ui.shell(it) }
            try {
                instrumentation.runOnMainSync {
                    io.github.jnbp.nextstop.ui.SunSideSetting.updateTest(context, sunTestBefore)
                    io.github.jnbp.nextstop.ui.SunSideSetting.quietTest = false
                    if (!sunOnBefore) io.github.jnbp.nextstop.ui.SunSideSetting.update(context, false)
                    if (!sunIntroSeenBefore) io.github.jnbp.nextstop.ui.SunSideSetting.resetIntro(context)
                }
                AppPrefs(context).connectionsList = listBefore
            } catch (e: Exception) {
                Log.w(LOG_TAG, "sun side or list view not put back", e)
            }
            try {
                instrumentation.runOnMainSync { io.github.jnbp.nextstop.ui.theme.Appearance.changeDarkChoice(context, darkBefore) }
                setAppLanguage(context, null)
            } catch (e: Exception) {
                Log.w(LOG_TAG, "language or theme not put back", e)
            }
            restoreSettings()
            StoreShooter.writeIndex(root, passes)
        }
        report.info["pictures"] = passes.sumOf { it.third.size }
        report.info["seconds"] = (SystemClock.elapsedRealtime() - started) / 1000
        report.write()
        assertTrue("no store picture in $root", passes.any { it.third.isNotEmpty() })
    }

    /**
     * rv164 (store pictures): a notice of the journey at its line (rv160): the calm row at the top
     * tapped, which jumps to the ride and unfolds the text there. Without a real notice on the
     * journey, the made-up one of the walkthrough (NoticeDrill, without a line: it unfolds at the top).
     */
    private fun noticeAtLine() {
        if (ui.first(UiTags.JOURNEY_DETAIL) == null) throw StepSkip("the page of the journey is not open")
        var summary = ui.first(UiTags.NOTICE_SUMMARY)
        step.facts["noticeSource"] = if (summary != null) "the journey" else "NoticeDrill"
        try {
            if (summary == null) {
                instrumentation.runOnMainSync {
                    io.github.jnbp.nextstop.ui.NoticeDrill.notice = io.github.jnbp.nextstop.data.Warning(
                        summary = if (storeLanguage == "de") "Bauarbeiten" else "Engineering works",
                        text = if (storeLanguage == "de") "Am Wochenende fahren einzelne Züge zu geänderten Zeiten." else "At the weekend some trains run at changed times.",
                    )
                }
                summary = ui.poll(4_000) { ui.first(UiTags.NOTICE_SUMMARY) } ?: throw StepSkip("no notice on the page")
            }
            ui.click(summary)
            step.facts["atLine"] = ui.poll(3_000) { ui.first(UiTags.LEG_NOTICE_BODY) } != null
            ui.pause(900)
            shot("store-notice-at-line")
        } finally {
            instrumentation.runOnMainSync { io.github.jnbp.nextstop.ui.NoticeDrill.notice = null }
        }
    }

    /**
     * rv174 (store pictures): the search options open ("Optionen" in the chips of the search), and
     * the overview switched there to the list, shot, and back to the chart. Each change goes through
     * the options' own row (list or chart), as a person would; the stored choice is put back at the end.
     */
    private fun storeOptionsAndList() {
        needChart()
        openSearchOptions()
        ui.pause(900)
        shot("store-options")
        val entry = viewEntry() ?: throw StepSkip("the options have no row for list or chart")
        step.facts["listPickedBy"] = pickViewIn(entry, list = true)
        ui.back()
        if (ui.poll(6_000) { if (ui.first(UiTags.CHART_COLUMN) == null) true else null } == null) {
            throw StepFailure("the overview did not turn into the list")
        }
        ui.pause(2_000)
        shot("store-list")
        openSearchOptions()
        ui.pause(600)
        val again = viewEntry() ?: throw StepFailure("the options did not open again to switch back to the chart")
        step.facts["chartPickedBy"] = pickViewIn(again, list = false)
        ui.back()
        ui.waitFor(UiTags.CHART_COLUMN, 8_000, "the chart again after the list")
        ui.pause(1_200)
    }

    private fun openSearchOptions() {
        val chip = ui.poll(2_000) { ui.first(UiTags.SEARCH_OPTIONS_CHIP) } ?: chipScrolledIn(UiTags.SEARCH_OPTIONS_CHIP)
            ?: throw StepSkip("no chip \"Optionen\" over the overview")
        step.facts["optionsOpenedBy"] = ui.click(chip)
        ui.poll(5_000) { ui.firstAnywhere(UiTags.OVERVIEW_FORM_ENTRY) } ?: throw StepFailure("the search options did not open")
    }

    /**
     * rv180: a chip of the scrolling row over the chart that lies out of sight to the right. Compose
     * leaves a chip scrolled fully out of the row out of what accessibility sees, so it is scrolled
     * in first (the row is the scrolling node around the time chip), else swiped.
     */
    private fun chipScrolledIn(tag: String): android.view.accessibility.AccessibilityNodeInfo? {
        val anchor = ui.first(UiTags.TIME_CHIP) ?: return ui.firstAnywhere(tag)
        val row = generateSequence(anchor) { it.parent }.firstOrNull { it.isScrollable }
        repeat(4) {
            if (row != null) ui.scrollForward(row) else {
                val box = ui.bounds(anchor)
                ui.swipe(box.right.toFloat(), box.exactCenterY(), box.left.toFloat(), box.exactCenterY())
            }
            ui.pause(500)
            ui.first(tag)?.let { return it }
        }
        return ui.firstAnywhere(tag)
    }

    /** The options' row of the view (list or chart), brought into view in the sheet where it lies below. */
    private fun viewEntry(): android.view.accessibility.AccessibilityNodeInfo? {
        ui.first(UiTags.OVERVIEW_FORM_ENTRY)?.let { return it }
        val hidden = ui.firstAnywhere(UiTags.OVERVIEW_FORM_ENTRY) ?: return null
        hidden.performAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
        ui.pause(700)
        return ui.first(UiTags.OVERVIEW_FORM_ENTRY) ?: ui.firstAnywhere(UiTags.OVERVIEW_FORM_ENTRY)
    }

    /** Presses "Liste" / "List" ([list]) or "Grafik" / "Chart" in the options' row of the view. */
    private fun pickViewIn(entry: android.view.accessibility.AccessibilityNodeInfo, list: Boolean): String {
        val words = if (list) listOf("Liste", "List") else listOf("Grafik", "Chart")
        val node = words.asSequence().flatMap { entry.findAccessibilityNodeInfosByText(it).asSequence() }
            .lastOrNull { it.text?.toString() in words }
            ?: throw StepFailure("no button \"" + words.first() + "\" in the options' row of the view")
        val said = ui.click(node)
        ui.pause(900)
        return said
    }

    /**
     * rv174 (store pictures): the sun side of a ride ("Sonne eher links – Schattenseite: rechts") in
     * view on the page of the journey (the developer test shows it on every ride above ground), then
     * the page back at its top for the steps after it.
     */
    private fun storeSunSide() {
        if (ui.first(UiTags.JOURNEY_DETAIL) == null) throw StepSkip("the page of the journey is not open")
        val hint = findTextByScrolling(listOf("Schattenseite", "shady side"))
        step.facts["sunSide"] = hint != null
        if (hint == null) {
            scrollToTop()
            throw StepSkip("no ride with a sun side on the page (underground, or no ride long enough)")
        }
        bringIntoMiddle(hint)
        ui.pause(900)
        shot("store-sun-side")
        scrollToTop()
    }

    /**
     * rv180 (store pictures): the sun side from a search of its own (see STORE_SUN_FROM_QUERY), where
     * the first search had no ride long enough above ground; back on the start page afterwards.
     */
    private fun storeSunSearch() {
        val shooter = store ?: throw StepSkip("only in the store run")
        if ("17-sun-side" in shooter.taken) throw StepSkip("the sun side came with the first search")
        try {
            goToStart()
            pickPlace(STORE_SUN_FROM_QUERY, STORE_SUN_FROM_WORD, "origin", openWith = UiTags.START_FROM)
            pickPlace(STORE_SUN_TO_QUERY, STORE_SUN_TO_WORD, "destination", openWith = UiTags.START_TO)
            awaitChart()
            val column = ui.poll(8_000) { ui.first(UiTags.CHART_COLUMN) } ?: throw StepSkip("no connection for the sun side")
            ui.click(column)
            if (ui.poll(8_000) { ui.first(UiTags.JOURNEY_DETAIL) } == null) {
                ui.first(UiTags.CHART_COLUMN)?.let { ui.click(it) }
                ui.poll(6_000) { ui.first(UiTags.JOURNEY_DETAIL) } ?: throw StepSkip("the page of the journey did not open")
            }
            // The rail tunnels are read in the background; the hint waits for them.
            ui.pause(2_500)
            storeSunSide()
        } finally {
            goToStart()
        }
    }

    /** rv174 (store pictures): the hint where to board ("Vorne einsteigen – kurzer Weg zur U5") in view on the page of the journey. */
    private fun storeBoarding() {
        if (ui.first(UiTags.JOURNEY_DETAIL) == null) throw StepSkip("the page of the journey is not open")
        val hint = ui.findByScrolling(UiTags.JOURNEY_DETAIL, UiTags.BOARD_ZONE_HINT, screens = 10)
        if (hint == null) {
            scrollToTop()
            throw StepSkip("no hint where to board on the page (no change with a measured way)")
        }
        step.facts["boarding"] = ui.textOf(hint).take(200)
        bringIntoMiddle(hint)
        ui.pause(900)
        shot("store-boarding")
        scrollToTop()
    }

    /** The first node on the page of the journey whose text holds one of [words], scrolled to; null when none. */
    private fun findTextByScrolling(words: List<String>): android.view.accessibility.AccessibilityNodeInfo? {
        // rv180: walked by hand (UiDriver.nodesSaying); Compose does not answer a search by text.
        fun look(): android.view.accessibility.AccessibilityNodeInfo? = ui.nodesSaying(words, partial = true).firstOrNull()
        look()?.let { return it }
        for (forward in listOf(false, true)) {
            for (screen in 0 until 10) {
                val list = ui.first(UiTags.JOURNEY_DETAIL) ?: return null
                val moved = if (forward) ui.scrollForward(list) else ui.scrollBackward(list)
                ui.pause(500)
                look()?.let { return it }
                if (!moved) break
            }
        }
        return null
    }

    /** Scrolls the page of the journey a step further while [node] sits in the lower third of the screen. */
    private fun bringIntoMiddle(node: android.view.accessibility.AccessibilityNodeInfo) {
        val height = context.resources.displayMetrics.heightPixels
        val list = ui.first(UiTags.JOURNEY_DETAIL) ?: return
        node.refresh()
        if (ui.bounds(node).centerY() > height * 2 / 3) {
            ui.scrollForward(list)
            ui.pause(600)
        }
    }

    private fun scrollToTop() {
        for (screen in 0 until 12) {
            val list = ui.first(UiTags.JOURNEY_DETAIL) ?: return
            if (!ui.scrollBackward(list)) return
            ui.pause(300)
        }
    }

    /**
     * rv164 (store pictures): the walk of a change on the big map (rv159: the same way as its small
     * map), opened by its button "Karte öffnen" / the round icon read "Karte im Vollbild", then closed.
     */
    private fun walkMapFull() {
        if (ui.first(UiTags.JOURNEY_DETAIL) == null) throw StepSkip("the page of the journey is not open")
        val opener = findWalkMapOpener()
        if (opener == null) {
            if (changeOnPage()) throw StepFailure("the page shows a walk with a small map, but its big map could not be opened")
            throw StepSkip("no button to open a walk on the big map on the page")
        }
        step.facts["openedBy"] = ui.click(opener)
        ui.pause(3_500)
        shot("store-walk-map")
        ui.back()
        ui.poll(6_000) { ui.first(UiTags.JOURNEY_DETAIL) } ?: throw StepFailure("back from the big map did not lead to the page of the journey")
    }

    /**
     * rv166: a walk's small map and the big map opened from it draw the same way (the hash of its
     * points, handed and drawn, see WalkDrawProbe), and the big map no dotted link to its ends.
     */
    private fun walkSameOnBothMaps() {
        if (ui.first(UiTags.JOURNEY_DETAIL) == null) throw StepSkip("the page of the journey is not open")
        var opener = findWalkMapOpener()
        step.facts["journeyHasChange"] = opener != null || changeOnPage()
        if (opener == null && changeOnPage()) throw StepFailure("the page shows a walk with a small map, but its big map could not be opened")
        step.facts["picked"] = "the open journey"
        if (opener == null) opener = journeyWithWalk()
        io.github.jnbp.nextstop.ui.WalkDrawProbe.clear()
        ui.click(opener)
        ui.pause(3_500)
        val probe = io.github.jnbp.nextstop.ui.WalkDrawProbe
        step.facts["miniWalkHash"] = probe.handed
        step.facts["bigWalkHash"] = probe.drawn
        step.facts["extraWalkSegments"] = probe.extraWalkSegments
        shot("walk-both-maps")
        ui.back()
        ui.poll(6_000) { ui.first(UiTags.JOURNEY_DETAIL) } ?: throw StepFailure("back from the big map did not lead to the page of the journey")
        if (probe.handed == null || probe.drawn == null) throw StepSkip("the big map drew no walk of its own (a walk re-routed from where the traveller is)")
        if (probe.handed != probe.drawn) throw StepFailure("the big map drew another way than its small map")
        if (probe.extraWalkSegments != 0) throw StepFailure("the big map drew ${probe.extraWalkSegments} dotted link(s) to the walk's ends")
    }

    /**
     * rv169: the open journey has no change with a walk (a change on the same platform, or a night
     * journey without one): the other journeys of the chart in turn, those with a change (a level
     * word on the column) first, until one shows a walk with a small map; its button to the big
     * map, the page of that journey left open for the next steps. Where none of them has one, the
     * first journey with a change is opened again and the step skipped, saying exactly why.
     */
    private fun journeyWithWalk(): android.view.accessibility.AccessibilityNodeInfo {
        fun toChart(): Boolean {
            if (detailBeside) return ui.first(UiTags.CHART_COLUMN) != null
            ui.back()
            return ui.poll(8_000) { if (ui.first(UiTags.JOURNEY_DETAIL) == null && ui.first(UiTags.CHART_COLUMN) != null) true else null } != null
        }
        fun open(column: android.view.accessibility.AccessibilityNodeInfo): Boolean {
            ui.click(column)
            if (ui.poll(6_000) { ui.first(UiTags.JOURNEY_DETAIL) } != null) return true
            ui.click(column)
            return ui.poll(6_000) { ui.first(UiTags.JOURNEY_DETAIL) } != null
        }
        fun columnsInOrder(): List<android.view.accessibility.AccessibilityNodeInfo> {
            val columns = ui.all(UiTags.CHART_COLUMN)
            return columns.filter { ui.holds(it, UiTags.CHART_LEVEL_WORD) } + columns.filterNot { ui.holds(it, UiTags.CHART_LEVEL_WORD) }
        }
        val before = ui.first(UiTags.JOURNEY_DETAIL)?.let { ui.textOf(it) } ?: ""
        if (!toChart()) throw StepFailure("back did not lead from the page of the journey to the chart within 8 s")
        val first = columnsInOrder()
        val withChange = first.count { ui.holds(it, UiTags.CHART_LEVEL_WORD) }
        step.facts["journeysWithChange"] = withChange
        if (withChange == 0) {
            first.firstOrNull()?.let { open(it) }
            throw StepSkip("no journey in the results has a change")
        }
        var tried = 0
        for (i in 0 until minOf(first.size, WALK_JOURNEY_TRIES + 1)) {
            if (SystemClock.elapsedRealtime() >= ui.deadline) break
            val column = columnsInOrder().getOrNull(i) ?: break
            if (!open(column)) {
                if (!toChart()) break
                continue
            }
            val text = ui.first(UiTags.JOURNEY_DETAIL)?.let { ui.textOf(it) } ?: ""
            if (text == before) {
                if (!toChart()) break
                continue
            }
            tried++
            val opener = findWalkMapOpener()
            if (opener != null) {
                step.facts["picked"] = "journey " + (i + 1) + " of " + first.size + " on the chart"
                step.facts["journeysTried"] = tried
                step.facts["journeyHasChange"] = true
                return opener
            }
            if (changeOnPage()) throw StepFailure("the page shows a walk with a small map, but its big map could not be opened")
            if (!toChart()) break
        }
        step.facts["journeysTried"] = tried
        step.facts["picked"] = "none"
        if (ui.first(UiTags.JOURNEY_DETAIL) == null) {
            (columnsInOrder().firstOrNull())?.let { open(it) }
        }
        throw StepSkip("no journey in the results has a change with a walk (" + withChange + " with a change, " + (tried + 1) + " opened)")
    }

    /**
     * rv167: the button to a walk's big map anywhere on the page of the journey: back to the top
     * first, then down (a step before may have left the page below the walks), a folded small map
     * unfolded on the way ("Karte zeigen"). Null where the page has none; [changeOnPage] tells
     * whether the page shows a walk with a small map at all (its "Karte zeigen" or "Karte
     * ausblenden"): then a missing button is a failure, not a skip.
     */
    private fun findWalkMapOpener(): android.view.accessibility.AccessibilityNodeInfo? {
        for (forward in listOf(false, true)) {
            for (screen in 0 until 10) {
                unfoldWalkMap()
                walkMapOpener()?.let { return it }
                val list = ui.first(UiTags.JOURNEY_DETAIL) ?: return null
                val moved = if (forward) ui.scrollForward(list) else ui.scrollBackward(list)
                ui.pause(500)
                if (!moved) break
            }
        }
        unfoldWalkMap()
        return walkMapOpener()
    }

    private fun unfoldWalkMap() {
        val folded = ui.nodesSaying(WALK_MAP_FOLDED).asSequence()
            .map { node -> generateSequence(node) { it.parent }.firstOrNull { it.isClickable } ?: node }
            .firstOrNull { it.isVisibleToUser } ?: return
        ui.click(folded)
        ui.pause(1_500)
    }

    private fun changeOnPage(): Boolean = ui.nodesSaying(CHANGE_MARKS).isNotEmpty()

    private fun walkMapOpener(): android.view.accessibility.AccessibilityNodeInfo? {
        // rv173: by its tag first; Compose does not always answer a search by text for a description.
        ui.all(UiTags.WALK_MAP_FULL).firstOrNull { it.isVisibleToUser }?.let { return it }
        return ui.nodesSaying(WALK_MAP_OPENERS).asSequence()
            .map { node -> generateSequence(node) { it.parent }.firstOrNull { it.isClickable } ?: node }
            .firstOrNull { it.isVisibleToUser }
    }

    private lateinit var manifest: SelectionManifest

    /**
     * Part 2: for each pair of [SELECTION_PAIRS] the chart of the connections, and on it the
     * selection as the app made it, captured in the app's own process as "Diagramm-Auswahl
     * kopieren" makes it (SelectionCaptureLatest, at full detail) into a file per capture: the
     * level of the pair held over [SELECTION_HELD_ROUNDS] refresh rounds of the connections
     * (rv138: the rounds at their shortest pace, a capture right after each and one between
     * them, six in all; about 50 s, before a fixed 100 s), the other levels once each, and the
     * held level once more an hour later (the quick choice "+1 h" of the time sheet).
     * Screenshots of the chart at the first and the last capture of a level. Everything in the
     * folder "selection" of the results, with manifest.tsv and a report of its own; the analysis
     * runs afterwards on a computer (SelectionCheck in the unit tests).
     */
    @Test(timeout = SELECTION_HARD_MILLIS)
    fun selectionCheck() {
        assumeTrue("only with -Pnextstop.walkthrough=selection", selectionMode())
        val started = SystemClock.elapsedRealtime()
        val full = argument("nextstopSelectionFull") == "true"
        // rv115: which pairs (-Pnextstop.selection: the day's run, "fixed", "wide" or "pairs:<id>,<id>";
        // SelectionPool.kt): the fixed ones always as before, and three of the pool by the date.
        val choice = selectionChoice(argument("nextstopSelection"), argument("nextstopSelectionPairs"))
        assertTrue("-Pnextstop.selection=" + argument("nextstopSelection") + " (with -Pnextstop.selection.pairs=" + argument("nextstopSelectionPairs") + "): not day, fixed, wide or pairs:<id>,<id>", choice != null)
        val runDate = LocalDate.now(ZoneId.of("Europe/Berlin"))
        val run = selectionRun(choice!!, runDate, SELECTION_PAIRS) { heldLevel(it) }
        assertTrue("no such pairs: " + run.unknown + " (fixed: " + SELECTION_PAIRS.map { it.id } + ", pool: " + SELECTION_POOL.map { it.id } + ")", run.unknown.isEmpty())
        val pairs = run.pairs
        dir = File(outputDir(clean = false), "selection").apply {
            mkdirs()
            listFiles()?.forEach { if (it.isFile) it.delete() }
        }
        ui = UiDriver(instrumentation)
        val limit = selectionLimitMillis(pairs.size, full, SELECTION_HARD_MILLIS)
        ui.deadline = started + limit
        runLimitMillis = limit
        report = WalkReport(dir)
        manifest = SelectionManifest(File(dir, "manifest.tsv"))
        report.info["part"] = "selection check" + if (full) " (every level held)" else ""
        report.info["started"] = OffsetDateTime.now().toString()
        report.info["device"] = Build.MANUFACTURER + " " + Build.MODEL + ", API " + Build.VERSION.SDK_INT
        report.info["language"] = Locale.getDefault().toLanguageTag()
        report.info["app"] = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        report.info["pairs"] = pairs.map { it.id }
        // rv115: how the pairs were picked, for the analysis (pool pairs apart, world pairs as notes).
        report.info["mode"] = run.mode
        report.info["runDate"] = runDate.toString()
        report.info["poolPick"] = run.poolPick
        report.info["worldPairs"] = pairs.filter { it.world }.map { it.id }
        report.info["held"] = run.held.mapValues { it.value.name }
        report.info["limitMinutes"] = limit / 60_000
        var levelAtStart: TransferComfort? = null
        // rv138: the refresh rounds of the connections at their shortest pace (debug builds; see JourneyRefreshPace).
        JourneyRefreshPace.walkthrough(SELECTION_REFRESH_MILLIS)
        report.info["refreshMillis"] = JourneyRefreshPace.millis(SELECTION_APP_REFRESH_MILLIS)
        try {
            step("prepare") { prepare() }
            step("launch") { launch() }
            step("Berlin's station data") { ensureBerlin() }
            pairs.forEachIndexed { index, pair ->
                val need = if (full) SELECTION_PAIR_FULL_MILLIS else SELECTION_PAIR_MILLIS
                if (ui.deadline - SystemClock.elapsedRealtime() < need) {
                    step(pair.id + ": search") { throw StepSkip("less than " + need / 1000 + " s of the " + limit / 60_000 + " min left") }
                    return@forEachIndexed
                }
                step(pair.id + ": search") {
                    selectionSearch(pair)
                    if (levelAtStart == null) levelAtStart = selectedLevel()
                }
                val held = if (full) TransferComfort.entries else listOf(run.held.getValue(pair.id))
                step(pair.id + ": levels") { selectionLevels(pair, held) }
                step(pair.id + ": an hour later") { selectionLater(pair, held.first()) }
            }
            step("level as before") {
                val level = levelAtStart ?: throw StepSkip("the level picked at the start is not known")
                // rv86: the bar may still be coming back with the chart, so it is waited for (the run of 9 Dec
                // looked once, after 16 ms). rv138: the chart is that of the last "an hour later".
                if (ui.poll(6_000) { ui.first(UiTags.level(level)) } == null) throw StepSkip("no level bar on screen within 6 s")
                pickLevel(level)
                ui.closeDialog()
            }
        } finally {
            JourneyRefreshPace.walkthrough(null)
            restoreSettings()
        }
        report.info["seconds"] = (SystemClock.elapsedRealtime() - started) / 1000
        report.write()
        Log.i(LOG_TAG, "selection check done: " + report.failed + " of " + report.steps.size + " steps failed; results in " + dir)
        assertTrue("no report in $dir", File(dir, "report.json").length() > 0)
    }

    /** The search of [pair] from the start page, up to its chart with the level bar. */
    private fun selectionSearch(pair: SelectionPair) {
        chartAt = 0L
        levelBar = null
        goToStart()
        pickPlace(pair.fromQuery, pair.fromWord, pair.id + "-origin", openWith = UiTags.START_FROM)
        pickPlace(pair.toQuery, pair.toWord, pair.id + "-destination", openWith = UiTags.START_TO)
        awaitChart()
        if (levelBar != true) throw StepFailure("levelBar: missing on the chart (the setting \"choose transfer times\" is " + AppPrefs(context).transferChoice + ")")
        // The selection noted is the one of this search: its places hold the words typed.
        val places = ui.poll(15_000) { SelectionCaptureLatest.places()?.takeIf { (from, to) -> holdsWord(from, pair.fromWord) && holdsWord(to, pair.toWord) } }
            // rv66: never the places of the selection noted: it may be of a search before the walkthrough (the owner's own).
            ?: throw StepFailure("no selection of this search within 15 s" + if (SelectionCaptureLatest.places() != null) " (one of another search is noted)" else "")
        step.facts["places"] = places.first + " -> " + places.second
    }

    private fun holdsWord(name: String?, word: String): Boolean = name?.contains(word, ignoreCase = true) == true

    /**
     * The levels of [pair]: those not in [held] once each (a capture and a screenshot), then each
     * of [held] for [SELECTION_CAPTURES] captures, with a screenshot at the first and the last.
     * rv138: no longer at fixed times 20 s apart (the rounds came every 30 s, so captures repeated
     * the same data), but by the refresh rounds of the connections (JourneyRefreshPace): the
     * first at once, then one right after each of [SELECTION_HELD_ROUNDS] rounds and one between
     * two rounds (see heldCaptureAfterRound). Where no round ends within
     * [SELECTION_ROUND_WAIT_MILLIS] (no refresh runs), the rest come [SELECTION_UNPACED_EVERY_MILLIS] apart.
     */
    private fun selectionLevels(pair: SelectionPair, held: List<TransferComfort>) {
        needChart()
        val captured = ArrayList<String>()
        for (level in TransferComfort.entries.filter { it !in held }) {
            val since = selectLevelForCapture(level)
            captured += captureSelection(pair, level, "1", "single", since, screenshot = true)
        }
        for (level in held) {
            val since = selectLevelForCapture(level)
            val roundsAtLevel = JourneyRefreshPace.rounds
            var round = roundsAtLevel
            var paced = true
            for (n in 1..SELECTION_CAPTURES) {
                if (n > 1) {
                    if (!paced) {
                        ui.pause(SELECTION_UNPACED_EVERY_MILLIS)
                    } else if (heldCaptureAfterRound(n)) {
                        val next = ui.poll(SELECTION_ROUND_WAIT_MILLIS) { JourneyRefreshPace.rounds.takeIf { it > round } }
                        if (next == null) {
                            paced = false
                            step.facts["noRefreshRound"] = "none within " + SELECTION_ROUND_WAIT_MILLIS / 1000 + " s before capture " + n + " at " + level.name
                        } else {
                            round = next
                            // What the round loaded is worked into the selection first.
                            awaitSelectionSettled(SELECTION_SETTLE_QUIET_MILLIS, SELECTION_SETTLE_MOST_MILLIS, boards = false)
                        }
                    } else {
                        ui.pause(SELECTION_BETWEEN_ROUNDS_MILLIS)
                    }
                }
                if (SystemClock.elapsedRealtime() >= ui.deadline) throw StepFailure("the time limit came after " + (n - 1) + " captures at " + level.name)
                captured += captureSelection(pair, level, n.toString(), "held", since, screenshot = n == 1 || n == SELECTION_CAPTURES, rounds = JourneyRefreshPace.rounds - roundsAtLevel)
            }
            step.facts["heldSeconds"] = (SystemClock.elapsedRealtime() - since) / 1000
        }
        step.facts["captures"] = captured
    }

    /**
     * rv138: waits until the selection noted has not changed for [quietMillis] ([boards]: and the
     * departures boards of rule 3 are in), [mostMillis] at most; how long it waited (ms).
     */
    private fun awaitSelectionSettled(quietMillis: Long, mostMillis: Long, boards: Boolean): Long {
        val start = SystemClock.elapsedRealtime()
        var last = SelectionCaptureLatest.notes
        var changed = start
        while (true) {
            val now = SystemClock.elapsedRealtime()
            if (now - start >= mostMillis || now >= ui.deadline) return now - start
            val notes = SelectionCaptureLatest.notes
            if (notes != last) {
                last = notes
                changed = now
            } else if (now - changed >= quietMillis && !(boards && SelectionCaptureLatest.boardsLoading())) {
                return now - start
            }
            ui.pause(150)
        }
    }

    /** Picks [level] on the level bar (a dialog that explains it is closed); when it was picked (SystemClock.elapsedRealtime). */
    private fun selectLevelForCapture(level: TransferComfort): Long {
        pickLevel(level)
        ui.closeDialog()?.let { step.facts["dialogClosed"] = it }
        val since = SystemClock.elapsedRealtime()
        if (selectedLevel() != level) throw StepFailure("the level " + level.name + " is not picked on the level bar (" + selectedLevel() + ")")
        return since
    }

    /**
     * The capture of the selection on screen at [level] into "<name>.nsgz" (see captureName), its
     * line in manifest.tsv and, with [screenshot], the chart as "<name>.png"; the name of the file.
     */
    private fun captureSelection(pair: SelectionPair, level: TransferComfort, n: String, kind: String, since: Long, screenshot: Boolean, rounds: Long? = null): String {
        // The screen stays on through a long run.
        ui.shell("input keyevent KEYCODE_WAKEUP")
        // The selection noted is of the level on screen once the chart has worked it out.
        ui.poll(6_000) { if (SelectionCaptureLatest.level() == level) true else null }
            ?: throw StepFailure("the selection noted is of " + SelectionCaptureLatest.level() + ", not of " + level.name + ", 6 s after the level was picked")
        // rv86: the capture and the "+N" of the level bar of one moment. While a search still pages in
        // journeys, the bar read after the capture could show the selection of a longer list (9 Dec,
        // 03two: bar +6, capture +5). Read again while the journeys noted changed around the reading.
        var json: String
        var offers: String
        var journeysAtRead: Int
        var reads = 0
        while (true) {
            reads++
            val before = SelectionCaptureLatest.departures()
            json = SelectionCaptureLatest.full() ?: throw StepFailure("no selection noted")
            offers = levelOffers()
            val after = SelectionCaptureLatest.departures()
            journeysAtRead = after.size
            if ((after == before && SelectionCaptureLatest.level() == level) || reads >= SELECTION_CAPTURE_READS) break
            ui.pause(300)
        }
        val name = captureName(pair, level, n)
        File(dir, "$name.nsgz").writeText(zippedCapture(json))
        var picture = ""
        if (screenshot) {
            if (ui.screenshot(File(dir, "$name.png"))) {
                picture = "$name.png"
                step.screenshots += picture
            }
            File(dir, "$name.txt").writeText(ui.dump())
        }
        val places = SelectionCaptureLatest.places()
        manifest.add(
            mapOf(
                "file" to "$name.nsgz",
                "pair" to pair.id,
                "what" to pair.what,
                "level" to level.name,
                "n" to n,
                "kind" to kind,
                "at" to OffsetDateTime.now().toString(),
                "secondsSinceLevel" to (SystemClock.elapsedRealtime() - since) / 1000,
                "columns" to ui.all(UiTags.CHART_COLUMN).size,
                "levelTexts" to TransferComfort.entries.joinToString(" | ") { entry -> entry.name + "=" + (ui.first(UiTags.level(entry))?.let { ui.textOf(it) } ?: "") },
                "levelOffers" to offers,
                "earlierStartHints" to ui.all(UiTags.CHART_EARLIER_START).size,
                "screenshot" to picture,
                "from" to places?.first,
                "to" to places?.second,
                // rv86: the journeys noted when the bar was read, and how often it was read (SelectionCheck: a bar of a
                // longer list than the capture's is a note, not a violation).
                "journeysAtRead" to journeysAtRead,
                "barReads" to reads,
                // rv138: the refresh rounds of the connections since the level was picked (held captures).
                "refreshRounds" to rounds,
            ),
        )
        return "$name.nsgz (" + json.length / 1000 + " kB)"
    }

    /**
     * The "+N" of each segment of the level bar, "Normal= | Risky=+3 | …". r68: the blue "+N" is drawn
     * only (its text has no semantics); the segment says it as its state ("3 more connections").
     * Written as "+3", as the analysis reads it.
     */
    private fun levelOffers(): String = TransferComfort.entries.joinToString(" | ") { entry ->
        entry.name + "=" + (ui.first(UiTags.level(entry))?.stateDescription?.let { Regex("\\d+").find(it)?.value }?.let { "+$it" } ?: "")
    }

    /**
     * The same search an hour later (the quick choice "+1 h" of the time sheet) at [level]: one
     * capture with a screenshot. rv138: the time is no longer set back to "now" afterwards: that
     * started a search of its own that nobody looked at, whose requests (Transitous, one per
     * level) still ran when the next pair searched (429 in the run of 11 Dec). The next pair
     * leaves the page of the connections, which sets the time back (closeConnections), and the
     * step "level as before" finds the level bar on this chart.
     */
    private fun selectionLater(pair: SelectionPair, level: TransferComfort) {
        needChart()
        val before = SelectionCaptureLatest.notes
        val tapped = OffsetDateTime.now()
        ui.click(ui.waitFor(UiTags.TIME_CHIP, 4_000, "the chip of the time on the page of the connections"))
        ui.click(ui.waitFor(UiTags.TIME_PLUS_HOUR, 6_000, "the quick choice +1 h in the time sheet"))
        // rv72 review: what was noted until the search was asked (a selection of the old list then is no answer).
        val notedAtAsk = SelectionCaptureLatest.notes
        step.facts["timeChip"] = ui.poll(4_000) { ui.first(UiTags.TIME_CHIP)?.let { ui.textOf(it) } }
        try {
            // The new search: a selection noted after the tap whose journeys leave an hour later
            // (half of them at least 40 minutes after the tap), and columns on screen.
            // rv72: no answer at all within SELECTION_LATER_ANSWER_MILLIS is the network, not the app (see laterWait).
            val asked = SystemClock.elapsedRealtime()
            val verdict = ui.poll(SELECTION_LATER_CHART_MILLIS) {
                val departures = SelectionCaptureLatest.departures().sorted()
                val later = departures.isNotEmpty() && departures[departures.size / 2].isAfter(tapped.plusMinutes(40))
                // rv72 review: any selection noted since the tap is an answer; only none at all is the network. One
                // whose journeys do not leave an hour later (the time not taken over) is the app's and fails below.
                val answered = SelectionCaptureLatest.notes > notedAtAsk
                val ready = SelectionCaptureLatest.notes > before && later && ui.first(UiTags.TIME_PLUS_HOUR) == null && ui.first(UiTags.CHART_COLUMN) != null
                laterWait(SystemClock.elapsedRealtime() - asked, answered, ready).takeIf { it != LaterWait.Wait }
            } ?: LaterWait.NoChart
            when (verdict) {
                LaterWait.Network -> throw StepSkip("network: no answer to the search an hour later within " + SELECTION_LATER_ANSWER_MILLIS / 1000 + " s (the provider or the connection stalled; not judged)")
                LaterWait.NoChart -> throw StepFailure("no chart of the search an hour later within " + SELECTION_LATER_CHART_MILLIS / 1000 + " s, though it was answered (journeys an hour later: " + SelectionCaptureLatest.departures().sorted().let { d -> d.isNotEmpty() && d[d.size / 2].isAfter(tapped.plusMinutes(40)) } + ")")
                else -> Unit
            }
            // The departures boards of rule 3 come in during the first seconds. rv138: waited for until the
            // selection noted has them and rests (before, a fixed 6 s), at most as long as before.
            if (selectedLevel() != level) selectLevelForCapture(level)
            step.facts["settledMillis"] = awaitSelectionSettled(SELECTION_LATER_QUIET_MILLIS, SELECTION_LATER_SETTLE_MILLIS, boards = true)
            step.facts["capture"] = captureSelection(pair, level, "later", "later", SystemClock.elapsedRealtime(), screenshot = true)
        } finally {
            // A time sheet left open by a failure is closed; the time goes back to "now" with the next search page.
            if (ui.first(UiTags.TIME_PLUS_HOUR) != null) ui.back()
        }
    }
}

/** rv156: the most a compact Plan B row may measure (two lines, the chips wrapping once at most). */
private const val PLAN_B_ROW_MAX_DP = 96
