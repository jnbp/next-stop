package io.github.jnbp.nextstop.ui

import androidx.compose.ui.platform.testTag
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.BuildConfig
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.DiagLog
import io.github.jnbp.nextstop.data.NetCount
import io.github.jnbp.nextstop.data.DiagReportInput
import io.github.jnbp.nextstop.ui.theme.AppColors
import io.github.jnbp.nextstop.ui.theme.AppFont
import io.github.jnbp.nextstop.wear.PhoneBridge
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * The end of Settings > Advanced: the version of the app, and above it the developer options
 * once the version was tapped [DEVELOPER_TAPS] times. They hold aids for testing and for bug
 * reports: the detailed recording, the bug report with the log of what happened before (see
 * DiagCapture), the last crash, the performance lab, the test of the sunny side and the
 * simulated faster connection.
 */

// Taps on the version that unlock the developer options.
private const val DEVELOPER_TAPS = 7

// From this many taps left, each tap says how many are left, as Android does.
private const val TAPS_TOLD = 3

// The longest text of "What happened?".
private const val NOTE_LENGTH = 2000

private const val LOG_TAG = "Developer"

// The numbers of the jank meter are read again this often while the options show them (ms).
private const val JANK_REFRESH_MILLIS = 1_000L

// The developer options show the data used on this many days; the copy has all kept.
private const val NET_DAYS_SHOWN = 2

/** What the app downloaded on the last [days] days it counted, by kind (see NetCount), the newest first. */
internal fun netCountText(days: Int): String {
    NetCount.save()
    return NetCount.tally.days().take(days).joinToString("\n") { day ->
        (listOf(day) + NetCount.tally.lines(day)).joinToString("\n")
    }
}

/** The version of the app, and above it the developer options once they are unlocked. */
@Composable
internal fun DeveloperSection() {
    val context = LocalContext.current
    val prefs = remember(context) { AppPrefs(context) }
    var unlocked by remember { mutableStateOf(prefs.developerOptions) }
    // The probes follow what this page shows, whatever the start of the app read.
    LaunchedEffect(unlocked) { if (unlocked && !ChartPerf.on) PerfLab.unlock(true) }
    var taps by remember { mutableIntStateOf(0) }
    // The toast shown last, replaced by the next one so quick taps do not queue them.
    val toast = remember { arrayOfNulls<Toast>(1) }
    SettingReveal(visible = unlocked) {
        DeveloperOptions(
            prefs = prefs,
            onHide = {
                unlocked = false
                taps = 0
                prefs.developerOptions = false
                PerfLab.unlock(false)
                DiagCapture.setVerbose(context, false)
                SunSideSetting.updateTest(context, false)
                RegionPacks.setPreview(context, false)
                DiagLog.i(LOG_TAG) { "developer options hidden" }
            },
        )
    }
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(R.string.about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
            color = AppColors.Muted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .testTag(UiTags.VERSION)
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                    val text = if (unlocked) {
                        context.getString(R.string.developer_already)
                    } else {
                        taps++
                        val left = DEVELOPER_TAPS - taps
                        when {
                            left <= 0 -> {
                                unlocked = true
                                prefs.developerOptions = true
                                PerfLab.unlock(true)
                                DiagLog.i(LOG_TAG) { "developer options unlocked" }
                                context.getString(R.string.developer_unlocked)
                            }
                            left <= TAPS_TOLD -> context.resources.getQuantityString(R.plurals.developer_taps_left, left, left)
                            else -> null
                        }
                    }
                    if (text != null) {
                        toast[0]?.cancel()
                        toast[0] = Toast.makeText(context, text, Toast.LENGTH_SHORT).also { it.show() }
                    }
                }
                .padding(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}

/** The developer options as one group of rows. */
@Composable
private fun DeveloperOptions(prefs: AppPrefs, onHide: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var simulate by remember { mutableStateOf(prefs.simulateFaster) }
    val regionPreview = RegionPacks.state.collectAsState().value.preview
    val regionHost = RegionPacks.state.collectAsState().value.hostSet
    var verboseUntil by remember { mutableLongStateOf(DiagCapture.verboseUntil) }
    var crashTime by remember { mutableStateOf<Long?>(null) }
    var events by remember { mutableIntStateOf(DiagLog.size) }
    var reportOpen by remember { mutableStateOf(false) }
    var sourceCheckOpen by remember { mutableStateOf(false) }
    var vbbCheckOpen by remember { mutableStateOf(false) }
    var netDays by remember { mutableStateOf("") }
    var crashShown by remember { mutableStateOf<String?>(null) }
    var sunIntroShown by remember { mutableStateOf(false) }
    // rv116: the dialog of the simulated live trip (see TripSimulationUi.kt).
    var simulationOpen by remember { mutableStateOf(false) }
    // The files are read off the main thread as the options open.
    LaunchedEffect(Unit) {
        val (crash, count) = withContext(Dispatchers.IO) { DiagCapture.lastCrashTime(context) to DiagCapture.eventCount(context) }
        crashTime = crash
        events = count
        netDays = withContext(Dispatchers.IO) { netCountText(NET_DAYS_SHOWN) }
    }
    SunSideSetting.load(context)
    // Shown from here it stays due: the next hint of a ride opens it again.
    if (sunIntroShown) SunSideIntroSheet(side = io.github.jnbp.nextstop.data.SunSide.Left, onDone = { sunIntroShown = false })
    // The jank meter's numbers, read again every second while it counts (see JankMeter).
    val jankOn = JankMeter.enabled
    var jankLines by remember { mutableStateOf(JankMeter.lines()) }
    var jankMap by remember { mutableStateOf(JankMeter.mapText(context)) }
    var jankTransitions by remember { mutableStateOf(JankMeter.transitionsText(context)) }
    LaunchedEffect(jankOn) {
        while (jankOn) {
            jankLines = JankMeter.lines()
            jankMap = JankMeter.mapText(context)
            jankTransitions = JankMeter.transitionsText(context)
            delay(JANK_REFRESH_MILLIS)
        }
    }
    // The switch of the jank meter; while on, a row per screen (or one saying there are none
    // yet), the map in rest, reset and copy.
    val jankRows = 1 + if (jankOn) jankLines.size.coerceAtLeast(1) + 4 else 0
    // One more for the copy of the chart's measurement (see ChartPerf), one for its selection (r47).
    // One more for the preview of the regions (r53), unless the build names a pack server (r61).
    // One more for the data used by kind of request (see NetCount).
    // One more for the check of the VBB access (r56); one for the simulated live trip (rv116).
    val rows = (if (crashTime != null) 18 else 17) + jankRows - (if (regionHost) 1 else 0)
    val last = rows - 1
    SettingsGroup(label = stringResource(R.string.developer_options)) {
        // Counted afresh each time the rows are composed.
        var index = 0
        val verbose = verboseUntil > System.currentTimeMillis()
        SwitchRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.developer_verbose),
            text = if (verbose) {
                stringResource(R.string.developer_verbose_until, formatTime(verboseUntil))
            } else {
                stringResource(R.string.developer_verbose_text)
            },
            checked = verbose,
            onChange = { value ->
                DiagCapture.setVerbose(context, value)
                verboseUntil = DiagCapture.verboseUntil
            },
        )
        DevActionRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.developer_report),
            text = stringResource(R.string.developer_report_text),
            onClick = { reportOpen = true },
        )
        val crash = crashTime
        if (crash != null) {
            CrashRow(
                shape = groupShape(index++, last),
                time = crash,
                onView = {
                    scope.launch {
                        crashShown = withContext(Dispatchers.IO) { DiagCapture.lastCrash(context) }
                    }
                },
                onShare = {
                    scope.launch {
                        val text = withContext(Dispatchers.IO) {
                            DiagCapture.lastCrash(context)?.let { DiagCapture.redaction(context).redact(it) }
                        } ?: return@launch
                        DiagCapture.share(context, text, context.getString(R.string.developer_crash_subject, BuildConfig.VERSION_NAME))
                    }
                },
                onDelete = {
                    DiagCapture.deleteCrash(context)
                    crashTime = null
                },
            )
        }
        DevActionRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.developer_clear_logs),
            text = stringResource(R.string.developer_clear_logs_text, events),
            onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) { DiagCapture.clearLog(context) }
                    events = 0
                    Toast.makeText(context, R.string.developer_logs_cleared, Toast.LENGTH_SHORT).show()
                }
            },
        )
        DevActionRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.developer_perf_lab),
            text = stringResource(R.string.developer_perf_lab_text),
            onClick = { PerfLab.shown = true },
        )
        // What the app downloaded, by day and kind (see NetCount); a tap copies all days.
        DevActionRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.net_count_title),
            text = netDays.ifEmpty { stringResource(R.string.net_count_none) } + "\n" + stringResource(R.string.net_count_text),
            onClick = {
                scope.launch {
                    val text = withContext(Dispatchers.IO) { netCountText(days = Int.MAX_VALUE) }
                    netDays = withContext(Dispatchers.IO) { netCountText(NET_DAYS_SHOWN) }
                    context.getSystemService(android.content.ClipboardManager::class.java)
                        ?.setPrimaryClip(android.content.ClipData.newPlainText("Next Stop", text))
                    Toast.makeText(context, R.string.r5perf_jank_copied, Toast.LENGTH_SHORT).show()
                }
            },
        )
        // Transitous against the realtime sources of a stop, while the window is open (see SourceCheck).
        DevActionRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.r30rt_check),
            text = stringResource(R.string.r30rt_check_text),
            onClick = { sourceCheckOpen = true },
        )
        // One search and one board against the official VBB API of this build (see VbbAccessCheck).
        DevActionRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.r56vbb_check),
            text = stringResource(R.string.r56vbb_check_text),
            onClick = { vbbCheckOpen = true },
        )
        SwitchRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.r5perf_jank_meter),
            text = stringResource(R.string.r5perf_jank_meter_text),
            checked = jankOn,
            onChange = { value -> JankMeter.enabled = value },
        )
        if (jankOn) {
            if (jankLines.isEmpty()) {
                DevInfoRow(shape = groupShape(index++, last), title = stringResource(R.string.r5perf_jank_meter), text = stringResource(R.string.r5perf_jank_empty))
            } else {
                val framesWord = stringResource(R.string.r5perf_jank_frames)
                val jankyWord = stringResource(R.string.r5perf_jank_janky)
                val lateWord = stringResource(R.string.r6perf_jank_late)
                for (line in jankLines) {
                    DevInfoRow(shape = groupShape(index++, last), title = line.screen, text = jankText(line, framesWord, jankyWord, lateWord))
                }
            }
            DevInfoRow(shape = groupShape(index++, last), title = stringResource(R.string.r5perf_jank_map), text = jankMap)
            DevInfoRow(shape = groupShape(index++, last), title = stringResource(R.string.r6perf_jank_transitions), text = jankTransitions)
            DevActionRow(
                shape = groupShape(index++, last),
                title = stringResource(R.string.r5perf_jank_reset),
                text = stringResource(R.string.r5perf_jank_reset_text),
                onClick = {
                    JankMeter.reset()
                    jankLines = JankMeter.lines()
                    jankMap = JankMeter.mapText(context)
                    jankTransitions = JankMeter.transitionsText(context)
                },
            )
            DevActionRow(
                shape = groupShape(index++, last),
                title = stringResource(R.string.r5perf_jank_copy),
                text = stringResource(R.string.r5perf_jank_copy_text),
                onClick = {
                    JankMeter.copy(context)
                    Toast.makeText(context, R.string.r5perf_jank_copied, Toast.LENGTH_SHORT).show()
                },
            )
        }
        // What the connections chart cost on this phone, logged under "ChartPerf" (see ChartPerf).
        DevActionRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.r41chart_perf_copy),
            text = stringResource(R.string.r41chart_perf_copy_text),
            onClick = {
                // Nothing counted says so: the chart is only measured while these options are unlocked.
                val measured = ChartPerf.copy(context)
                Toast.makeText(context, if (measured) R.string.r41chart_perf_copied else R.string.r54fb_chart_perf_empty, Toast.LENGTH_LONG).show()
            },
        )
        // r47: what the chart selection of the open search was made from and what it decided, as
        // JSON for the clipboard (see SelectionCapture.kt); nothing is logged or sent.
        DevActionRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.r47fix_selection_copy),
            text = stringResource(R.string.r47fix_selection_copy_text),
            onClick = { scope.launch { copySelectionCapture(context) } },
        )
        // The regions (their card and page) in a build that names no pack server; with one they are on for everyone and need no switch.
        if (!regionHost) {
            SwitchRow(
                shape = groupShape(index++, last),
                title = stringResource(R.string.r53_dev_preview),
                text = stringResource(R.string.r53_dev_preview_text),
                checked = regionPreview,
                onChange = { value -> RegionPacks.setPreview(context, value) },
            )
        }
        DevActionRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.developer_wake_test),
            text = stringResource(R.string.developer_wake_test_text),
            onClick = { WakeAlarm.test(context) },
        )
        // Asks the watch to open its companion now, as for a trip started here.
        DevActionRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.developer_companion_test),
            text = stringResource(R.string.developer_companion_test_text),
            onClick = {
                scope.launch {
                    val result = PhoneBridge.testCompanionOnWatch(context)
                    val text = when (result) {
                        PhoneBridge.CompanionTest.Sent -> R.string.developer_companion_test_sent
                        PhoneBridge.CompanionTest.NoWatch -> R.string.developer_companion_test_no_watch
                        PhoneBridge.CompanionTest.NoAppOnWatch -> R.string.developer_companion_test_no_app
                        PhoneBridge.CompanionTest.Failed -> R.string.developer_companion_test_failed
                    }
                    Toast.makeText(context, text, Toast.LENGTH_LONG).show()
                }
            },
        )
        // Forces the hint of the sunny side on every ride, whatever the sun and the weather.
        SwitchRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.developer_sun_test),
            text = stringResource(R.string.developer_sun_test_text),
            checked = SunSideSetting.test,
            onChange = { value -> SunSideSetting.updateTest(context, value) },
        )
        // Opens the explanation of the sunny side now, and lets it open again with the next hint.
        DevActionRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.r5_developer_sun_intro),
            text = stringResource(R.string.r5_developer_sun_intro_text),
            onClick = {
                SunSideSetting.resetIntro(context)
                sunIntroShown = true
            },
        )
        // rv116: a made-up live trip with scripted delays, at any time of day (see TripSimulationDriver.kt).
        DevActionRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.rv116_sim_title),
            text = simulationRowText(),
            onClick = { simulationOpen = true },
            tag = UiTags.DEV_SIMULATION,
        )
        SwitchRow(
            shape = groupShape(index++, last),
            title = stringResource(R.string.developer_simulate_faster),
            text = stringResource(R.string.developer_simulate_faster_text),
            checked = simulate,
            onChange = { value ->
                simulate = value
                prefs.simulateFaster = value
            },
        )
        DevActionRow(
            shape = groupShape(index, last),
            title = stringResource(R.string.developer_hide),
            text = stringResource(R.string.developer_hide_text),
            onClick = onHide,
        )
    }
    if (reportOpen) ReportDialog(onDismiss = { reportOpen = false })
    if (sourceCheckOpen) SourceCheckDialog(onDismiss = { sourceCheckOpen = false })
    if (vbbCheckOpen) VbbCheckDialog(onDismiss = { vbbCheckOpen = false })
    if (simulationOpen) TripSimulationDialog(onDismiss = { simulationOpen = false })
    crashShown?.let { text -> CrashDialog(text = text, onDismiss = { crashShown = null }) }
}

/** A short date and time in the format of the phone. */
/**
 * "Diagramm-Auswahl kopieren": the capture is made off the main thread (it rates and writes every
 * journey of the search), kept within what the clipboard takes (see selectionCaptureClip), and a
 * clipboard that refuses it is no crash.
 */
private suspend fun copySelectionCapture(context: Context) {
    val clip = try {
        withContext(Dispatchers.Default) { SelectionCaptureLatest.clip() }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        DiagLog.w("SelectionCapture", e) { "capture failed" }
        Toast.makeText(context, R.string.r47fix_selection_failed, Toast.LENGTH_SHORT).show()
        return
    } catch (e: OutOfMemoryError) {
        Toast.makeText(context, R.string.r47fix_selection_too_large, Toast.LENGTH_LONG).show()
        return
    }
    val text = clip?.text
    val message = when {
        clip == null -> R.string.r47fix_selection_none
        text == null -> R.string.r47fix_selection_too_large
        else -> try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Next Stop selection", text))
            if (clip.detail == SELECTION_CAPTURE_FULL) R.string.r47fix_selection_copied else R.string.r47fix_selection_copied_less
        } catch (e: Exception) {
            // TransactionTooLargeException (as a RuntimeException) or a clipboard that is not there.
            DiagLog.w("SelectionCapture", e) { "clipboard refused ${text.length} characters" }
            R.string.r47fix_selection_failed
        }
    }
    Toast.makeText(context, message, if (message == R.string.r47fix_selection_copied) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
}

private fun formatTime(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(millis))

/** A row that only tells something (the numbers of the jank meter). */
@Composable
private fun DevInfoRow(shape: Shape, title: String, text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AppColors.Card)
            .settingAnchor(title)
            .defaultMinSize(minHeight = 56.dp)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingText(title, text, modifier = Modifier.weight(1f))
    }
}

/** A row that does something on a tap, like the rows of the notification channels. */
@Composable
private fun DevActionRow(shape: Shape, title: String, text: String, onClick: () -> Unit, tag: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .clip(shape)
            .background(AppColors.Card)
            .settingAnchor(title)
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 56.dp)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingText(title, text, modifier = Modifier.weight(1f))
        Text(text = "›", color = AppColors.Muted, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

/** The last crash: its time, and buttons to view, share and delete it. */
@Composable
private fun CrashRow(shape: Shape, time: Long, onView: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AppColors.Card)
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
    ) {
        SettingText(
            title = stringResource(R.string.developer_crash, formatTime(time)),
            text = stringResource(R.string.developer_crash_text),
            modifier = Modifier.padding(end = 8.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onView) { Text(text = stringResource(R.string.developer_crash_view)) }
            TextButton(onClick = onShare) { Text(text = stringResource(R.string.developer_crash_share)) }
            TextButton(onClick = onDelete) { Text(text = stringResource(R.string.developer_crash_delete)) }
        }
    }
}

/** The last crash as written, to read on the phone. */
@Composable
private fun CrashDialog(text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.developer_crash_view)) },
        text = {
            Text(
                text = text,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.developer_close)) }
        },
    )
}

/**
 * "Share bug report": what the report holds, a field for what happened, and Share, which
 * opens the share sheet with the redacted report. The log is taken as the dialog opens.
 */
@Composable
private fun ReportDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf("") }
    var input by remember { mutableStateOf<DiagReportInput?>(null) }
    var sharing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        DiagLog.i(LOG_TAG) { "bug report opened" }
        input = withContext(Dispatchers.IO) { DiagCapture.reportInput(context, "") }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.developer_report)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val ready = input
                Text(
                    text = if (ready == null) {
                        stringResource(R.string.developer_report_preparing)
                    } else {
                        reportSummary(context, ready)
                    },
                    color = AppColors.Muted,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                BasicTextField(
                    value = note,
                    onValueChange = { value -> note = value.take(NOTE_LENGTH) },
                    textStyle = TextStyle(color = AppColors.Ink, fontSize = 14.sp, fontFamily = AppFont),
                    cursorBrush = SolidColor(AppColors.Blue),
                    minLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(AppColors.Chip)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    decorationBox = { innerTextField ->
                        Box {
                            if (note.isEmpty()) {
                                Text(text = stringResource(R.string.developer_report_note), color = AppColors.Muted, fontSize = 14.sp)
                            }
                            innerTextField()
                        }
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = input != null && !sharing,
                onClick = {
                    val base = input ?: return@TextButton
                    sharing = true
                    scope.launch {
                        val withNote = DiagReportInput(base.time, note, base.about, base.settings, base.crash, base.log)
                        val text = withContext(Dispatchers.IO) { DiagCapture.reportText(context, withNote) }
                        DiagCapture.share(context, text, context.getString(R.string.developer_report_subject, BuildConfig.VERSION_NAME))
                        onDismiss()
                    }
                },
            ) { Text(text = stringResource(R.string.developer_report_share)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.cancel)) }
        },
    )
}

/** What a report holds, in a sentence: the events and since when, and whether a crash is in it. */
private fun reportSummary(context: Context, input: DiagReportInput): String {
    // A log line starts with "2026-11-17 01:02:03.456": the date and minute of the first one.
    val since = input.log.firstOrNull()?.take(16) ?: "–"
    val crash = context.getString(if (input.crash != null) R.string.developer_report_with_crash else R.string.developer_report_no_crash)
    return context.getString(R.string.developer_report_summary, input.log.size, since, crash)
}
