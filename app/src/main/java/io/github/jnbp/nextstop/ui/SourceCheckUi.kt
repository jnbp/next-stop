package io.github.jnbp.nextstop.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.BuildConfig
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.DataSource
import io.github.jnbp.nextstop.data.DiagLog
import io.github.jnbp.nextstop.data.OverlaySource
import io.github.jnbp.nextstop.data.RealtimeOverlays
import io.github.jnbp.nextstop.data.SourceCheck
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TRANSITOUS_LIVE
import io.github.jnbp.nextstop.data.TransitousSource
import io.github.jnbp.nextstop.data.sourceCheckRound
import io.github.jnbp.nextstop.ui.theme.AppColors
import io.github.jnbp.nextstop.ui.theme.AppFont
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Developer options > "Datenquellen-Prüfung": for a stop picked here (or the stops of the trip
 * followed), Transitous and every realtime source of its region, round after round while this
 * window is open (no work once it is closed), with a summary per region to copy (see SourceCheck).
 */

// A round every this often: the feeds answer at most every 30 s (VBB) to 60 s anyway.
private const val CHECK_ROUND_MILLIS = 20_000L
private const val CHECK_TAG = "sourcecheck"

/** The source check as a window: pick a stop, then it runs until closed. */
@Composable
internal fun SourceCheckDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val transitous = remember { TransitousSource(TransitousSource.userAgent(context)) }
    var query by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Stop>>(emptyList()) }
    var chosen by remember { mutableStateOf<List<Stop>>(emptyList()) }
    var report by remember { mutableStateOf("") }
    var round by remember { mutableIntStateOf(0) }
    // The stops of the trip followed, of Transitous (others are not overlaid).
    val tripStops = remember {
        TripState.journey.value?.legs.orEmpty()
            .filter { !it.walking && it.tripId?.startsWith(DataSource.Transitous.prefix) == true }
            .mapNotNull { it.fromPlace }
            .distinctBy { it.id }
            .take(3)
    }
    val check = remember(chosen) { SourceCheck() }
    val head = "Next Stop ${BuildConfig.VERSION_NAME} · " + stringResource(R.string.r30rt_check)
    LaunchedEffect(chosen) {
        if (chosen.isEmpty()) return@LaunchedEffect
        round = 0
        DiagLog.i(CHECK_TAG) { "started for ${chosen.size} stops" }
        while (true) {
            val rows = withContext(Dispatchers.IO) { sourceCheckRound(transitous, chosen) }
            check.record(rows, System.currentTimeMillis())
            round = check.rounds
            report = check.text(head + " · " + chosen.joinToString(", ") { it.name }, ::sourceName, RealtimeOverlays.statusLines())
            delay(CHECK_ROUND_MILLIS)
        }
    }
    fun search() {
        val text = query.trim()
        if (text.length < 2) return
        scope.launch {
            found = try {
                withContext(Dispatchers.IO) { transitous.searchStops(text, 6) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.r30rt_check)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it.take(80) },
                        singleLine = true,
                        textStyle = TextStyle(color = AppColors.Ink, fontSize = 14.sp, fontFamily = AppFont),
                        cursorBrush = SolidColor(AppColors.Blue),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { search() }),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(AppColors.Chip)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        decorationBox = { inner ->
                            Box {
                                if (query.isEmpty()) Text(text = stringResource(R.string.r30rt_check_stop), color = AppColors.Muted, fontSize = 14.sp)
                                inner()
                            }
                        },
                    )
                    TextButton(onClick = { search() }) { Text(stringResource(R.string.r30rt_check_search)) }
                }
                if (tripStops.isNotEmpty()) {
                    CheckChoice(text = stringResource(R.string.r30rt_check_trip)) {
                        found = emptyList()
                        chosen = tripStops
                    }
                }
                found.forEach { stop ->
                    CheckChoice(text = stop.name) {
                        found = emptyList()
                        chosen = listOf(stop)
                    }
                }
                Text(
                    text = if (chosen.isEmpty()) {
                        stringResource(R.string.r30rt_check_idle)
                    } else {
                        stringResource(R.string.r30rt_check_running, chosen.joinToString(", ") { it.name }, round)
                    },
                    color = AppColors.Muted,
                    fontSize = 12.sp,
                )
                if (report.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppColors.Chip)
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp),
                    ) {
                        Text(text = report, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp, color = AppColors.Ink)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = report.isNotEmpty(),
                onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Next Stop source check", report))
                    Toast.makeText(context, R.string.r30rt_check_copied, Toast.LENGTH_SHORT).show()
                },
            ) { Text(stringResource(R.string.r30rt_check_copy)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.r30rt_check_close)) } },
    )
}

/** A stop or the trip to check, as a tappable line. */
@Composable
private fun CheckChoice(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        color = AppColors.Blue,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        maxLines = 1,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

/** The short name of a source in the check's text. */
private fun sourceName(key: String): String =
    if (key == TRANSITOUS_LIVE) "Transitous" else OverlaySource.byKey(key)?.shortName ?: key
