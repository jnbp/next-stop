package io.github.jnbp.nextstop.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.DiagLog
import io.github.jnbp.nextstop.data.VbbHafasSource
import io.github.jnbp.nextstop.data.vbbAccessCheck
import io.github.jnbp.nextstop.ui.theme.AppColors

/*
 * Developer options > "VBB-Zugang prüfen": opening it asks the system of the official VBB API
 * this build is set up for twice (a search for a stop, its departure board) and shows what came
 * back: OK, or the HTTP status with the server's errorCode and errorText (see VbbAccessCheck).
 * Nothing runs once the window is closed, and nothing again unless "Erneut prüfen" is tapped.
 * The access id is never shown, logged or copied.
 */

private const val VBB_CHECK_TAG = "vbbcheck"

/** The check of the VBB access as a window; it runs once as it opens. */
@Composable
internal fun VbbCheckDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val choice = remember { AppPrefs(context).sourceChoice }
    val missing = stringResource(R.string.r56vbb_check_no_id)
    var report by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    // Counted up by "Erneut prüfen": each value is one run.
    var run by remember { mutableIntStateOf(0) }
    LaunchedEffect(run) {
        if (choice.vbbKey.isBlank()) {
            report = missing
            return@LaunchedEffect
        }
        running = true
        try {
            val result = vbbAccessCheck(VbbHafasSource(choice.vbbKey, choice.vbbBaseUrl), choice.vbbTestSystem)
            // The outcome alone goes to the log, never the texts of the server.
            DiagLog.i(VBB_CHECK_TAG) { "check " + (if (result.ok) "ok" else "failed") + ": " + result.steps.joinToString { it.status?.toString() ?: "none" } }
            report = result.text()
        } finally {
            running = false
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.r56vbb_check)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(if (running) R.string.r56vbb_check_running else R.string.r56vbb_check_note),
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
            Row {
                TextButton(enabled = !running && choice.vbbKey.isNotBlank(), onClick = { run++ }) {
                    Text(stringResource(R.string.r56vbb_check_again))
                }
                TextButton(
                    enabled = report.isNotEmpty() && !running,
                    onClick = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Next Stop VBB check", report))
                        Toast.makeText(context, R.string.r30rt_check_copied, Toast.LENGTH_SHORT).show()
                    },
                ) { Text(stringResource(R.string.r30rt_check_copy)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.r30rt_check_close)) } },
    )
}
