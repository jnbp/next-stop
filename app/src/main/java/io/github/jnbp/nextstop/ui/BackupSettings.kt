package io.github.jnbp.nextstop.ui

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.BackupNote
import io.github.jnbp.nextstop.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Google-Backup" in the settings: what Android's backup takes of the app, what not, and when it
 * last ran as far as the app saw (see BackupNote). A tap opens the backup page of the system.
 */
@Composable
internal fun BackupSettingsGroup() {
    val context = LocalContext.current
    var last by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) { last = withContext(Dispatchers.IO) { BackupNote.of(context).last(System.currentTimeMillis()) } }
    // Without a screen lock Android cannot encrypt the backup, and the app's rules then send nothing.
    val locked = remember { context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure != false }
    val state = when (val at = last) {
        null -> stringResource(if (locked) R.string.backup_none_yet else R.string.backup_no_lock)
        else -> stringResource(R.string.backup_last, backupTimeText(context, at)) + if (locked) "" else "\n" + stringResource(R.string.backup_no_lock)
    }
    SettingsGroup(label = stringResource(R.string.backup_group)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(groupShape(0, 0))
                .background(AppColors.Card)
                .settingAnchor(stringResource(R.string.backup_title))
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.backup_open)) { openBackupSettings(context) }
                .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
        ) {
            SettingText(title = stringResource(R.string.backup_title), text = stringResource(R.string.backup_text))
            Text(text = state, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
            Text(text = stringResource(R.string.backup_open), color = AppColors.Blue, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

private fun backupTimeText(context: Context, at: Long): String = DateUtils.formatDateTime(
    context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL,
)

// The backup page of the system settings; not in the SDK, so the settings themselves are the way out.
private const val BACKUP_SETTINGS = "android.settings.BACKUP_AND_RESET_SETTINGS"

private fun openBackupSettings(context: Context) {
    for (action in listOf(BACKUP_SETTINGS, Settings.ACTION_SETTINGS)) {
        // Not there, or not for other apps on this device: the next one.
        if (runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
}
