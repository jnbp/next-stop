package io.github.jnbp.nextstop.ui

import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.DiagLog
import io.github.jnbp.nextstop.data.ImportMatch
import io.github.jnbp.nextstop.data.ImportPick
import io.github.jnbp.nextstop.data.ImportedTrip
import io.github.jnbp.nextstop.data.MAX_IMPORT_TEXT
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.PdfTextResult
import io.github.jnbp.nextstop.data.PlaceKind
import io.github.jnbp.nextstop.data.SearchOptions
import io.github.jnbp.nextstop.data.SharedPlace
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransitSource
import io.github.jnbp.nextstop.data.TripImportKind
import io.github.jnbp.nextstop.data.bestImportMatch
import io.github.jnbp.nextstop.data.importArrival
import io.github.jnbp.nextstop.data.importDeparture
import io.github.jnbp.nextstop.data.importLiveNow
import io.github.jnbp.nextstop.data.ImportTakeState
import io.github.jnbp.nextstop.data.PlannedTrips
import io.github.jnbp.nextstop.data.importTakeState
import io.github.jnbp.nextstop.data.importSearchTime
import io.github.jnbp.nextstop.data.journeyKey
import io.github.jnbp.nextstop.data.parseTripIcs
import io.github.jnbp.nextstop.data.parseTripText
import io.github.jnbp.nextstop.data.pdfText
import io.github.jnbp.nextstop.data.shortStopName
import io.github.jnbp.nextstop.data.stationNameScore
import io.github.jnbp.nextstop.ui.theme.AppColors
import io.github.jnbp.nextstop.widget.WidgetJourneys
import io.github.jnbp.nextstop.widget.WidgetLaunch
import io.github.jnbp.nextstop.widget.WidgetTripRequest
import java.time.Duration
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What another app shared for an import: a text, or files (a calendar entry, a ticket PDF) with a text beside them. */
sealed interface TripImportInput {
    data class Text(val text: String) : TripImportInput

    data class Files(val uris: List<Uri>, val types: List<String?>, val text: String?) : TripImportInput
}

/**
 * Takes a trip that another app shares (see the manifest: "Teilen" of a text, a calendar entry
 * or a PDF, and "Öffnen mit" for .ics and .pdf) and hands it to [TripImportHost]. A shared text
 * that reads as no trip stays a shared place (see AppLinks). Nothing of what was shared is
 * stored or logged; files are read only by the host, on the device.
 */
object TripImportIntake {
    val pending = MutableStateFlow<TripImportInput?>(null)

    /** True where [intent] is a trip to import (then it is taken), false for anything else. */
    fun follow(intent: Intent?): Boolean {
        intent ?: return false
        // The app opened again from the recent apps hands over its first intent once more: an
        // import is not asked for a second time (and the file is mostly no longer readable).
        val replay = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        fun take(input: TripImportInput): Boolean {
            if (!replay) pending.value = input
            return true
        }
        val type = intent.type?.lowercase()
        val text = sharedTextOf(intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT), intent.getCharSequenceExtra(Intent.EXTRA_TEXT), MAX_IMPORT_TEXT)
        val streams = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(streamOf(intent))
            Intent.ACTION_SEND_MULTIPLE -> streamsOf(intent)
            else -> emptyList()
        }
        val data = intent.data
        // rv129share: which part is a trip, by the pure rules of ShareForward.kt. A text is read
        // on the main thread while the app opens: a long one only by its beginning.
        val kind = importIntakeKind(intent.action, type, streams.size, data?.scheme, data?.lastPathSegment, text) {
            parseTripText(it.take(DETECT_TEXT), LocalDate.now()).looksLikeTrip
        }
        return when (kind) {
            ImportIntakeKind.None -> false
            ImportIntakeKind.Text -> take(TripImportInput.Text(text!!))
            ImportIntakeKind.Files -> if (intent.action == Intent.ACTION_VIEW) {
                take(TripImportInput.Files(listOf(data!!), listOf(type), null))
            } else {
                take(TripImportInput.Files(streams, streams.map { type }, text))
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun streamOf(intent: Intent): Uri? = if (Build.VERSION.SDK_INT >= 33) {
        intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
    } else {
        intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
    }

    @Suppress("DEPRECATION")
    private fun streamsOf(intent: Intent): List<Uri> = (
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
        }
        ).orEmpty().take(MAX_FILES)

    private const val MAX_FILES = 6
    private const val DETECT_TEXT = 8_000
}

/** Why an import shows no connection. */
enum class ImportProblem {
    NothingFound,
    PdfEncrypted,
    PdfNoText,

    /** rv133import: a PDF with text, but no trip in it (two stops) could be recognised. */
    PdfNoTrip,

    /** rv133import: a file that begins as a PDF but is broken, or asks too much of the reader. */
    PdfBroken,

    /** rv133import: a file larger than an import reads. */
    TooLarge,
    Unreadable,
    PlaceMissing,
    NoConnection,
    SearchFailed,
}

/** Where an import stands, for its sheet. */
sealed interface ImportStage {
    data object Reading : ImportStage

    data class Searching(val trip: ImportedTrip) : ImportStage

    data class Found(val trip: ImportedTrip, val from: Stop, val to: Stop, val pick: ImportPick, val searchAt: OffsetDateTime) : ImportStage

    /** No connection to show: what was read (if anything), the places found, why. */
    data class Missing(
        val trip: ImportedTrip?,
        val problem: ImportProblem,
        val from: Stop? = null,
        val to: Stop? = null,
        val missingName: String? = null,
        val searchAt: OffsetDateTime? = null,
    ) : ImportStage
}

private const val MAX_FILE_BYTES = 12 * 1024 * 1024
private const val MAX_TEXT_FILE_BYTES = 1024 * 1024
private const val IMPORT_READ_WAIT_MILLIS = 15_000L

/**
 * The zone of the times a share gives: those of a ticket or a booking are local to the trip,
 * and the trips of this app run in Germany and its neighbours (Europe/Berlin), also where the
 * phone is set to another zone abroad. A calendar entry carries its own zone and is turned into
 * this one first, so its moment stays the same.
 */
internal val IMPORT_TRIP_ZONE: ZoneId = ZoneId.of("Europe/Berlin")
private const val IMPORT_SEARCH_WAIT_MILLIS = 25_000L
private const val TAG = "TripImport"

/** A file read for an import: the trip it holds, or why none could be read. */
private class FileRead(val trip: ImportedTrip?, val problem: ImportProblem?)

private fun readFile(context: Context, uri: Uri, today: LocalDate, zone: ZoneId): FileRead {
    // Only content another app shares: never a file path, never a provider of this app itself.
    if (uri.scheme != "content" || uri.authority.orEmpty().startsWith(context.packageName)) return FileRead(null, ImportProblem.Unreadable)
    val bytes = try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > MAX_FILE_BYTES) return FileRead(null, ImportProblem.TooLarge)
            }
            out.toByteArray()
        }
    } catch (e: Exception) {
        // A file the sharing app no longer lets the app read, or gone: said as such, without its name.
        null
    } ?: return FileRead(null, ImportProblem.Unreadable)
    val head = String(bytes, 0, minOf(bytes.size, 1024), Charsets.ISO_8859_1)
    if (head.contains("%PDF-")) return readPdfImport(bytes, today).let { (trip, problem) -> FileRead(trip, problem) }
    if (bytes.size > MAX_TEXT_FILE_BYTES) return FileRead(null, ImportProblem.TooLarge)
    val text = String(bytes, Charsets.UTF_8)
    if (text.contains("BEGIN:VCALENDAR", ignoreCase = true) || text.contains("BEGIN:VEVENT", ignoreCase = true)) {
        return FileRead(parseTripIcs(text, today, zone), null)
    }
    return FileRead(parseTripText(text, today), null)
}

/**
 * The trip of a ticket PDF, or why there is none: encrypted, no text (a scan), text without a
 * trip, or a broken file. A trip read only in part comes with its problem ([ImportProblem.PdfNoTrip]).
 */
internal fun readPdfImport(bytes: ByteArray, today: LocalDate): Pair<ImportedTrip?, ImportProblem?> = when (val read = pdfText(bytes)) {
    is PdfTextResult.Text -> parseTripText(read.text, today, TripImportKind.Pdf).let { trip -> trip to (if (trip.complete) null else ImportProblem.PdfNoTrip) }
    PdfTextResult.Encrypted -> null to ImportProblem.PdfEncrypted
    PdfTextResult.NoText -> null to ImportProblem.PdfNoText
    PdfTextResult.NotPdf -> null to ImportProblem.PdfBroken
}

/** The trip of [input]: the first complete one of its files and text, else the one that says most; or why there is none. */
internal fun readImport(context: Context, input: TripImportInput, today: LocalDate, zone: ZoneId): Pair<ImportedTrip?, ImportProblem?> {
    val reads = when (input) {
        is TripImportInput.Text -> listOf(FileRead(parseTripText(input.text, today), null))
        is TripImportInput.Files -> input.uris.map { readFile(context, it, today, zone) } +
            listOfNotNull(input.text?.let { FileRead(parseTripText(it, today), null) })
    }
    val trips = reads.mapNotNull { it.trip }
    val complete = trips.firstOrNull { it.complete }
    if (complete != null) return complete to null
    val partial = trips.filter { !it.empty }.maxByOrNull { listOfNotNull(it.from, it.to, it.date, it.departure).size + it.lines.size }
    return partial to (reads.firstNotNullOfOrNull { it.problem } ?: ImportProblem.NothingFound)
}

/**
 * The stop a share names, by the app's usual search (it ranks places near the user first and
 * finds far towns named in full): the stop whose name is most like it; for a weak match also
 * the stations of the town with long-distance trains. Null where nothing alike was found.
 */
internal suspend fun resolveImportStation(source: TransitSource, name: String): Stop? {
    fun best(found: List<Stop>): Pair<Stop, Int>? = found
        .filter { it.kind == PlaceKind.Stop }
        .map { it to stationNameScore(name, it.name) }
        .maxByOrNull { it.second }
    val local = best(source.searchStops(name, 8))
    if (local != null && local.second >= STRONG_NAME_SCORE) return local.first
    val far = try {
        best(source.searchLongDistance(name.substringBefore(',').trim(), 10))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
    val pick = listOfNotNull(local, far).maxByOrNull { it.second } ?: return null
    return pick.first.takeIf { pick.second >= WEAK_NAME_SCORE }
}

private const val STRONG_NAME_SCORE = 70
private const val WEAK_NAME_SCORE = 30

/** Reads [input], finds its two stops and searches the connection; where the import ends. */
internal suspend fun runImport(context: Context, source: TransitSource, options: SearchOptions, input: TripImportInput, onSearching: (ImportedTrip) -> Unit): ImportStage {
    val zone = IMPORT_TRIP_ZONE
    val now = OffsetDateTime.now()
    // "heute"/"morgen" and a day without a year by the phone's own date.
    val today = LocalDate.now()
    // Off the main thread, in a bounded time; a file that breaks the reader is said to be unreadable.
    val (trip, problem) = withTimeoutOrNull(IMPORT_READ_WAIT_MILLIS) {
        withContext(Dispatchers.IO) {
            try {
                readImport(context, input, today, zone)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null to ImportProblem.Unreadable
            } catch (e: OutOfMemoryError) {
                null to ImportProblem.Unreadable
            } catch (e: StackOverflowError) {
                null to ImportProblem.Unreadable
            }
        }
    } ?: (null to ImportProblem.Unreadable)
    // Only what was recognised, never the shared text itself.
    DiagLog.i(TAG) { "read: kind=${trip?.kind} complete=${trip?.complete} lines=${trip?.lines?.size} problem=$problem" }
    if (trip == null || !trip.complete) return ImportStage.Missing(trip, problem ?: ImportProblem.NothingFound)
    onSearching(trip)
    return try {
        val from = resolveImportStation(source, trip.from!!)
            ?: return ImportStage.Missing(trip, ImportProblem.PlaceMissing, missingName = trip.from)
        val to = resolveImportStation(source, trip.to!!)
            ?: return ImportStage.Missing(trip, ImportProblem.PlaceMissing, from = from, missingName = trip.to)
        val searchAt = importSearchTime(trip, now, zone)
        val byArrival = trip.departure == null && trip.arrival != null
        val arrival = importArrival(trip, today, zone)
        val page = withTimeoutOrNull(IMPORT_SEARCH_WAIT_MILLIS) {
            source.journeys(
                from = from,
                to = to,
                options = options,
                results = 6,
                departure = if (byArrival) null else searchAt,
                arrival = if (byArrival) arrival else null,
            )
        } ?: return ImportStage.Missing(trip, ImportProblem.SearchFailed, from, to, searchAt = searchAt)
        val pick = bestImportMatch(trip, page.journeys, importDeparture(trip, today, zone), arrival)
            ?: return ImportStage.Missing(trip, ImportProblem.NoConnection, from, to, searchAt = searchAt)
        DiagLog.i(TAG) { "matched: ${pick.match}" }
        ImportStage.Found(trip, from, to, pick, searchAt)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ImportStage.Missing(trip, ImportProblem.SearchFailed, searchAt = importSearchTime(trip, now, zone))
    }
}

/**
 * The import of a shared trip: takes what [TripImportIntake] got, reads and searches it, and
 * shows the sheet. Its actions go through what the app has already: a planned trip opens on
 * its page (PlannedTripActions), a live trip and "another connection" go as the widgets ask
 * for them (WidgetLaunch), a search of one's own as a shared place (AppLinks).
 */
@Composable
internal fun TripImportHost(source: TransitSource, options: SearchOptions) {
    val context = LocalContext.current
    var stage by remember { mutableStateOf<ImportStage?>(null) }
    // Each import its own number: a sheet closed while it reads or searches stays closed.
    var current by remember { mutableIntStateOf(0) }
    // rv129share: taken only by the page in front. A page of the app that is still there but no
    // longer in front (paused while a new one opens, or in another task) must not take it: its
    // sheet would never be seen (the walkthrough's "import: a shared trip", 11.12.).
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        TripImportIntake.pending.filterNotNull().collectLatest { input ->
            lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
            // Taken once: by this page, unless another one was quicker.
            if (!TripImportIntake.pending.compareAndSet(input, null)) return@collectLatest
            // rv135: the import is used: its tip on the start page retires.
            TripImportTip.finish(context)
            val mine = ++current
            stage = ImportStage.Reading
            val end = runImport(context, source, options, input) { if (current == mine) stage = ImportStage.Searching(it) }
            if (current == mine) stage = end
        }
    }
    // rv135: the page opened from wherever (the search, "Meine Wege", the tip): the tip retires.
    LaunchedEffect(TripImportPage.open) { if (TripImportPage.open) TripImportTip.finish(context) }
    if (TripImportPage.open) TripImportPageSheet(onClose = { TripImportPage.open = false })
    val shown = stage ?: return
    TripImportSheet(shown, onDismiss = {
        current++
        stage = null
    }, onAction = { action ->
        current++
        stage = null
        takeImportAction(context, shown, action)
    })
}

/**
 * rv119: the page "Reise importieren" inside the app (from the search's round buttons and the
 * tip): a file chosen in the system's picker (a ticket PDF, a calendar entry) or a pasted text,
 * fed to the same import as a share. The clipboard is read only on a tap of "Einfügen".
 */
object TripImportPage {
    var open by mutableStateOf(false)
}

/** The MIME types offered in the picker of [TripImportPageSheet]. */
internal val IMPORT_PICK_TYPES = arrayOf("application/pdf", "text/calendar", "text/x-vcalendar", "application/ics", "application/octet-stream")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripImportPageSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            onClose()
            TripImportIntake.pending.value = TripImportInput.Files(listOf(uri), listOf(null), null)
        }
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheetState, containerColor = AppColors.PlainGround, contentColor = AppColors.Ink) {
        CompositionLocalProvider(LocalBackdrop provides null) {
            Column(
                modifier = Modifier
                    .uiTagsAsIds()
                    .testTag(UiTags.TRIP_IMPORT_PAGE)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Title(R.string.trip_import_title)
                Text(text = stringResource(R.string.trip_import_page_text), fontSize = 14.sp, lineHeight = 20.sp, color = AppColors.Muted)
                PrimaryButton(R.string.trip_import_pick_file, UiTags.TRIP_IMPORT_PICK) {
                    try {
                        picker.launch(IMPORT_PICK_TYPES)
                    } catch (e: android.content.ActivityNotFoundException) {
                        Toast.makeText(context, R.string.trip_import_unreadable, Toast.LENGTH_SHORT).show()
                    }
                }
                Text(text = stringResource(R.string.trip_import_paste_label), fontSize = 13.sp, color = AppColors.Muted, modifier = Modifier.padding(top = 4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(AppColors.Card)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    if (text.isEmpty()) Text(text = stringResource(R.string.trip_import_paste_hint), fontSize = 15.sp, color = AppColors.Muted)
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it.take(MAX_IMPORT_TEXT) },
                        textStyle = TextStyle(color = AppColors.Ink, fontSize = 15.sp, lineHeight = 21.sp),
                        cursorBrush = SolidColor(AppColors.Blue),
                        minLines = 3,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth().testTag(UiTags.TRIP_IMPORT_TEXT),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            // Only on this tap: the text on the clipboard, if it holds one.
                            val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                            val pasted = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            if (pasted.isNotBlank()) text = pasted.take(MAX_IMPORT_TEXT)
                        },
                        modifier = Modifier.testTag(UiTags.TRIP_IMPORT_PASTE),
                    ) { Text(text = stringResource(R.string.trip_import_paste), fontSize = 15.sp) }
                    Box(modifier = Modifier.weight(1f))
                    Button(
                        onClick = {
                            val given = text.trim()
                            onClose()
                            TripImportIntake.pending.value = TripImportInput.Text(given)
                        },
                        enabled = text.isNotBlank(),
                        modifier = Modifier.testTag(UiTags.TRIP_IMPORT_READ),
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.Blue, contentColor = AppColors.OnBlue),
                    ) { Text(text = stringResource(R.string.trip_import_read), fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
                }
                Text(text = stringResource(R.string.trip_import_private), fontSize = 13.sp, color = AppColors.Muted, lineHeight = 18.sp)
            }
        }
    }
}

/**
 * rv119: the one-time tip that trips can come from other apps (on the start page, above the
 * planned trips); gone for good once closed, once the page was opened from it or once a trip
 * was imported. rv135: also once the import was used in any other way: the page "Reise
 * importieren" opened from the search or "Meine Wege", or a trip shared to the app (see
 * TripImportHost), taken or not. Who has used it needs no tip about it.
 */
object TripImportTip {
    private const val STORE = "trip_import"
    private const val KEY_DONE = "tip_done"
    var done by mutableStateOf<Boolean?>(null)
        private set

    // Written to the store in this run already.
    private var finished = false

    fun load(context: Context): Boolean = done ?: context.getSharedPreferences(STORE, Context.MODE_PRIVATE).getBoolean(KEY_DONE, false).also { done = it }

    /** rv135: done for this run of the app (the store follows in [finish]). */
    internal fun markDone() {
        done = true
    }

    fun finish(context: Context) {
        if (done == true && finished) return
        markDone()
        finished = true
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().putBoolean(KEY_DONE, true).apply()
    }
}

/** What the sheet asks for. */
enum class ImportAction {
    Take, Live, Other, Manual,

    /** rv155: the same rides are planned already: open that planned trip. */
    OpenPlanned,

    /** rv155: plan it in place of the planned trip it overlaps (that one can come back with "Undo"). */
    Replace,

    /** rv155: the shared trip is over: the same way from now on. */
    Later,
}

private fun takeImportAction(context: Context, stage: ImportStage, action: ImportAction) {
    when (action) {
        ImportAction.OpenPlanned -> {
            val found = stage as? ImportStage.Found ?: return
            val planned = importTakeState(found.pick.journey, PlannedTrips.load(context), OffsetDateTime.now()) as? ImportTakeState.Planned
            if (planned != null) PlannedTripActions.open(planned.trip) else PlannedTripActions.toOpen = found.pick.journey
            TripImportTip.finish(context)
        }
        ImportAction.Replace -> {
            val found = stage as? ImportStage.Found ?: return
            val overlaps = importTakeState(found.pick.journey, PlannedTrips.load(context), OffsetDateTime.now()) as? ImportTakeState.Overlaps
            // The other one goes as a cancel from a card does: AppRoot offers "Undo" for it.
            if (overlaps != null) PlannedTripActions.cancel(context, overlaps.trip)
            takeImportAction(context, stage, ImportAction.Take)
        }
        ImportAction.Later -> {
            val (from, to) = when (stage) {
                is ImportStage.Found -> stage.from to stage.to
                is ImportStage.Missing -> (stage.from ?: return) to (stage.to ?: return)
                else -> return
            }
            WidgetLaunch.startTrip.value = WidgetTripRequest(from, to, "", System.currentTimeMillis(), waysOnly = true, at = null)
        }
        ImportAction.Take -> {
            val found = stage as? ImportStage.Found ?: return
            val journey = found.pick.journey
            val trip = PlannedTripAlarms.plan(context, journey, found.from.name.shortStopName(), found.to.name.shortStopName())
            Toast.makeText(context, context.getString(R.string.planned_toast, trip.remindAt.clock(), trip.leaveAt.clock()), Toast.LENGTH_LONG).show()
            PlannedTripActions.toOpen = journey
            TripImportTip.finish(context)
        }
        ImportAction.Live -> {
            val found = stage as? ImportStage.Found ?: return
            val journey = found.pick.journey
            WidgetJourneys.put(journey)
            WidgetLaunch.startTrip.value = WidgetTripRequest(found.from, found.to, journeyKey(journey), journey.departure.toInstant().toEpochMilli())
            TripImportTip.finish(context)
        }
        ImportAction.Other -> {
            val (from, to, at) = when (stage) {
                is ImportStage.Found -> Triple(stage.from, stage.to, stage.searchAt)
                is ImportStage.Missing -> Triple(stage.from ?: return, stage.to ?: return, stage.searchAt)
                else -> return
            }
            val millis = (at ?: OffsetDateTime.now()).toInstant().toEpochMilli()
            WidgetLaunch.startTrip.value = WidgetTripRequest(from, to, "", millis, waysOnly = true, at = at?.toInstant()?.toEpochMilli())
        }
        ImportAction.Manual -> {
            val trip = (stage as? ImportStage.Missing)?.trip
            val query = trip?.to ?: trip?.from ?: ""
            AppLinks.sharedPlace.value = SharedPlace(query, null, null)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TripImportSheet(stage: ImportStage, onDismiss: () -> Unit, onAction: (ImportAction) -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AppColors.PlainGround,
        contentColor = AppColors.Ink,
    ) {
        CompositionLocalProvider(LocalBackdrop provides null) {
            Column(
                modifier = Modifier
                    .uiTagsAsIds()
                    .testTag(UiTags.TRIP_IMPORT_SHEET)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            ) {
                // rv155: reading, searching and the result follow each other calmly: the sheet
                // grows to its new height, the new part rises in a little while the old one fades.
                // Compose follows the system's animation scale (off: at once).
                AnimatedContent(
                    targetState = stage,
                    contentKey = { importStageStep(it) },
                    transitionSpec = {
                        (fadeIn(tween(220, delayMillis = 60)) + slideInVertically(tween(260)) { it / 14 })
                            .togetherWith(fadeOut(tween(110)))
                            .using(SizeTransform(clip = false) { _, _ -> tween(260) })
                    },
                    label = "importStage",
                ) { shownStage ->
                    Column(
                        modifier = Modifier.fillMaxWidth().animateContentSize(tween(220)),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (shownStage) {
                            ImportStage.Reading -> Waiting(stringResource(R.string.trip_import_reading))
                            is ImportStage.Searching -> {
                                Title(R.string.trip_import_title)
                                Recognised(shownStage.trip)
                                Waiting(stringResource(R.string.trip_import_searching))
                            }
                            is ImportStage.Found -> FoundPart(shownStage, onAction)
                            is ImportStage.Missing -> MissingPart(shownStage, onAction, onDismiss)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Title(res: Int) {
    Text(text = stringResource(res), fontWeight = FontWeight.Bold, fontSize = 20.sp)
}

@Composable
private fun Waiting(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag(UiTags.TRIP_IMPORT_STATUS),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = AppColors.Blue)
        Text(text = text, fontSize = 15.sp, color = AppColors.Muted)
    }
}

/** What was read from the share: where from and to, when, which trains, where it changes. */
@Composable
private fun Recognised(trip: ImportedTrip) {
    val muted = AppColors.Muted
    Column(modifier = Modifier.testTag(UiTags.TRIP_IMPORT_RECOGNISED), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = stringResource(
                when (trip.kind) {
                    TripImportKind.Text -> R.string.trip_import_from_text
                    TripImportKind.Calendar -> R.string.trip_import_from_calendar
                    TripImportKind.Pdf -> R.string.trip_import_from_pdf
                },
            ),
            fontSize = 13.sp,
            color = muted,
        )
        if (trip.from != null || trip.to != null) {
            Text(text = listOfNotNull(trip.from, trip.to).joinToString(" → "), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        val day = trip.date?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        val dep = trip.departure?.let { stringResource(R.string.trip_import_dep, it.toString()) }
        val arr = trip.arrival?.let { stringResource(R.string.trip_import_arr, it.toString()) + if (trip.arrivalDays > 0) " " + stringResource(R.string.trip_import_next_day, trip.arrivalDays) else "" }
        val whenText = listOfNotNull(day, dep, arr).joinToString(" · ")
        if (whenText.isNotEmpty()) Text(text = whenText, fontSize = 15.sp)
        if (trip.departure == null && trip.arrival == null && trip.complete) Text(text = stringResource(R.string.trip_import_no_time), fontSize = 14.sp, color = muted)
        if (trip.lines.isNotEmpty()) Text(text = stringResource(R.string.trip_import_trains, trip.lines.joinToString(", ")), fontSize = 14.sp, color = muted)
        if (trip.changes.isNotEmpty()) Text(text = stringResource(R.string.trip_import_changes, trip.changes.joinToString(", ")), fontSize = 14.sp, color = muted)
    }
}

@Composable
private fun FoundPart(stage: ImportStage.Found, onAction: (ImportAction) -> Unit) {
    val journey = stage.pick.journey
    val context = LocalContext.current
    // Read once (the start page has usually done it already); then the flow follows every change.
    remember { PlannedTrips.load(context) }
    val planned by PlannedTrips.trips.collectAsState()
    // A tick every half minute: a trip about to depart gets "Live" while the sheet is open.
    var now by remember { mutableStateOf(OffsetDateTime.now()) }
    LaunchedEffect(journey) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            now = OffsetDateTime.now()
        }
    }
    val take = remember(journey, planned, now) { importTakeState(journey, planned, now) }
    Title(R.string.trip_import_title)
    Recognised(stage.trip)
    // The names of long-distance trains as they come in (see importShownJourney), as the list and the trip show them.
    val kindsVersion by io.github.jnbp.nextstop.data.RideKindFixes.version.collectAsState()
    val shown = remember(journey, stage.trip.lines, kindsVersion) { io.github.jnbp.nextstop.data.importShownJourney(journey, stage.trip.lines) }
    MatchedCard(shown, stage.pick.match, stage.trip.lines.size)
    TakeHint(take, journey)
    Text(text = stringResource(R.string.trip_import_private), fontSize = 13.sp, color = AppColors.Muted, lineHeight = 18.sp)
    importOffers(take, now.isBefore(journey.departure)).forEach { offer ->
        val (res, tag) = when (offer.action) {
            ImportAction.Live -> R.string.trip_import_live to UiTags.TRIP_IMPORT_LIVE
            ImportAction.Take -> (if (take is ImportTakeState.Overlaps) R.string.trip_import_take_too else R.string.trip_import_take) to UiTags.TRIP_IMPORT_TAKE
            ImportAction.OpenPlanned -> R.string.trip_import_open_planned to UiTags.TRIP_IMPORT_OPEN_PLANNED
            ImportAction.Replace -> R.string.trip_import_replace to UiTags.TRIP_IMPORT_REPLACE
            ImportAction.Later -> R.string.trip_import_later to UiTags.TRIP_IMPORT_LATER
            ImportAction.Other -> R.string.trip_import_other to UiTags.TRIP_IMPORT_OTHER
            ImportAction.Manual -> R.string.trip_import_manual to UiTags.TRIP_IMPORT_MANUAL
        }
        if (offer.primary) PrimaryButton(res, tag) { onAction(offer.action) } else SecondaryButton(res, tag) { onAction(offer.action) }
    }
    TextButton(onClick = { onAction(ImportAction.Other) }, modifier = Modifier.fillMaxWidth().testTag(UiTags.TRIP_IMPORT_OTHER)) {
        Text(text = stringResource(R.string.trip_import_other), fontSize = 15.sp)
    }
}

/** rv155: one button of the found connection; at most one is [primary] (filled), the rest outlined. */
internal data class ImportOffer(val action: ImportAction, val primary: Boolean)

/**
 * rv155: the buttons above "Andere Verbindung wählen" for [take], with [beforeDeparture] whether
 * the connection has still to leave. Never empty: the sheet always has a way on besides another
 * connection (before rv155 a trip that was over had none).
 */
internal fun importOffers(take: ImportTakeState, beforeDeparture: Boolean): List<ImportOffer> {
    val live = when (take) {
        is ImportTakeState.Free -> take.live
        is ImportTakeState.Planned -> take.live
        is ImportTakeState.Overlaps -> take.live
        ImportTakeState.Over -> false
    }
    val rest = when (take) {
        ImportTakeState.Over -> listOf(ImportAction.Later)
        is ImportTakeState.Planned -> listOf(ImportAction.OpenPlanned)
        is ImportTakeState.Free -> if (beforeDeparture) listOf(ImportAction.Take) else emptyList()
        is ImportTakeState.Overlaps -> if (beforeDeparture) listOf(ImportAction.Replace, ImportAction.Take) else emptyList()
    }
    val all = (if (live) listOf(ImportAction.Live) else emptyList()) + rest
    return all.mapIndexed { index, action -> ImportOffer(action, primary = index == 0) }
}

/** rv155: why the sheet offers what it offers, in one calm line (nothing when nothing is in the way). */
@Composable
private fun TakeHint(take: ImportTakeState, journey: Journey) {
    val text = when (take) {
        is ImportTakeState.Free -> return
        ImportTakeState.Over -> stringResource(R.string.trip_import_over, journey.arrival.importDay(), journey.arrival.clock())
        is ImportTakeState.Planned -> stringResource(R.string.trip_import_already_planned)
        is ImportTakeState.Overlaps -> stringResource(R.string.trip_import_overlaps, take.trip.journey.departure.importDay(), take.trip.journey.departure.clock(), take.trip.toName)
    }
    Text(
        text = text,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = AppColors.Ink,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AppColors.Card)
            .testTag(UiTags.TRIP_IMPORT_HINT)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

/** "12.12." style day of [this] in the phone's zone. */
private fun OffsetDateTime.importDay(): String =
    atZoneSameInstant(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d.M."))

@Composable
private fun SecondaryButton(res: Int, tag: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().testTag(tag),
        shape = RoundedCornerShape(24.dp),
    ) { Text(text = stringResource(res), fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
}

@Composable
private fun PrimaryButton(res: Int, tag: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().testTag(tag),
        shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.buttonColors(containerColor = AppColors.Blue, contentColor = AppColors.OnBlue),
    ) { Text(text = stringResource(res), fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
}

/** The connection found, as a calm card: its times and length, its lines, its changes and how well it matches. */
@Composable
private fun MatchedCard(journey: Journey, match: ImportMatch, named: Int) {
    val minutes = Duration.between(journey.departure, journey.arrival).toMinutes().coerceAtLeast(0)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Card)
            .testTag(UiTags.TRIP_IMPORT_CARD)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text = journey.departure.clock() + " – " + journey.arrival.clock(), fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(text = stringResource(R.string.trip_import_duration, (minutes / 60).toInt(), (minutes % 60).toInt()), fontSize = 15.sp, color = AppColors.Muted)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // rv155: each badge pops in, and again when its train's kind comes in (grey "1009" to red "ICE 1009").
            journey.rides.take(MAX_BADGES).forEachIndexed { index, ride ->
                key(index) { PopIn(ride, index) { LineBadge(ride, minWidth = 40.dp) } }
            }
            val changes = journey.transfers
            Text(
                text = if (changes == 0) stringResource(R.string.trip_import_direct) else pluralStringResource(R.plurals.trip_import_change_count, changes, changes),
                fontSize = 14.sp,
                color = AppColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = stringResource(
                when (match) {
                    ImportMatch.SameTrains -> if (named > 1) R.string.trip_import_match_same_many else R.string.trip_import_match_same
                    ImportMatch.SomeTrains -> R.string.trip_import_match_some
                    ImportMatch.Closest -> R.string.trip_import_match_closest
                },
            ),
            fontSize = 14.sp,
            color = if (match == ImportMatch.SameTrains) AppColors.CalmInk else AppColors.Muted,
            fontWeight = if (match == ImportMatch.SameTrains) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

private const val MAX_BADGES = 5

/** rv155: the step of the import an [ImportStage] is, so the sheet animates between steps, not within one. */
internal fun importStageStep(stage: ImportStage): Int = when (stage) {
    ImportStage.Reading -> 0
    is ImportStage.Searching -> 1
    is ImportStage.Found -> 2
    is ImportStage.Missing -> 3
}

/**
 * rv155: [content] pops in as the app's signs do (0.6 to 1.08 to 1, about 200 ms), once when it
 * appears and again whenever [trigger] changes; [order] staggers a row of them a little.
 */
@Composable
private fun PopIn(trigger: Any?, order: Int, content: @Composable () -> Unit) {
    val scale = remember { Animatable(POP_FROM) }
    LaunchedEffect(trigger) {
        scale.snapTo(POP_FROM)
        kotlinx.coroutines.delay(SystemAnimation.millis(order * POP_STAGGER_MILLIS + POP_DELAY_MILLIS))
        scale.animateTo(POP_PEAK, tween(POP_UP_MILLIS))
        scale.animateTo(1f, tween(POP_SETTLE_MILLIS))
    }
    Box(modifier = Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }) { content() }
}

private const val POP_FROM = 0.6f
private const val POP_PEAK = 1.08f
private const val POP_UP_MILLIS = 130
private const val POP_SETTLE_MILLIS = 70
private const val POP_STAGGER_MILLIS = 40L
private const val POP_DELAY_MILLIS = 120L

@Composable
private fun MissingPart(stage: ImportStage.Missing, onAction: (ImportAction) -> Unit, onDismiss: () -> Unit) {
    val nothing = stage.problem in setOf(
        ImportProblem.NothingFound,
        ImportProblem.PdfEncrypted,
        ImportProblem.PdfNoText,
        ImportProblem.PdfNoTrip,
        ImportProblem.PdfBroken,
        ImportProblem.TooLarge,
        ImportProblem.Unreadable,
    )
    Title(if (nothing) R.string.trip_import_nothing_title else R.string.trip_import_title)
    val message = when (stage.problem) {
        ImportProblem.NothingFound -> stringResource(R.string.trip_import_nothing_text)
        ImportProblem.PdfEncrypted -> stringResource(R.string.trip_import_pdf_encrypted)
        ImportProblem.PdfNoText -> stringResource(R.string.trip_import_pdf_no_text)
        ImportProblem.PdfNoTrip -> stringResource(R.string.trip_import_pdf_no_trip)
        ImportProblem.PdfBroken -> stringResource(R.string.trip_import_pdf_broken)
        ImportProblem.TooLarge -> stringResource(R.string.trip_import_too_large)
        ImportProblem.Unreadable -> stringResource(R.string.trip_import_unreadable)
        ImportProblem.PlaceMissing -> stringResource(R.string.trip_import_place_missing, stage.missingName.orEmpty())
        ImportProblem.NoConnection -> stringResource(R.string.trip_import_no_connection)
        ImportProblem.SearchFailed -> stringResource(R.string.trip_import_search_failed)
    }
    Text(text = message, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.testTag(UiTags.TRIP_IMPORT_STATUS))
    stage.trip?.takeIf { !it.empty }?.let { Recognised(it) }
    if (stage.from != null && stage.to != null) {
        PrimaryButton(R.string.trip_import_other, UiTags.TRIP_IMPORT_OTHER) { onAction(ImportAction.Other) }
    } else {
        PrimaryButton(R.string.trip_import_manual, UiTags.TRIP_IMPORT_MANUAL) { onAction(ImportAction.Manual) }
    }
    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
        Text(text = stringResource(R.string.trip_import_close), fontSize = 15.sp)
    }
}
