package io.github.jnbp.nextstop.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.WakeSoundChoice
import io.github.jnbp.nextstop.ui.theme.AppColors

/**
 * "Weckton" in the settings of the alarms on the way: the sound the wake-up alarm rings with
 * after its first 15 s of vibration (see WakeSound). Chosen in the sound picker of Android
 * among the alarm sounds; "Lautlos" there means only vibration. Unchosen: the device's alarm sound.
 */
@Composable
internal fun WakeSoundRow(shape: Shape) {
    val context = LocalContext.current
    val prefs = remember(context) { AppPrefs(context) }
    var stored by remember { mutableStateOf(prefs.wakeAlarmSound) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val picked: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        }
        val defaultAlarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        // The picker's "default" entry is the device's alarm sound, which follows the device.
        val value = when {
            picked == null -> ""
            picked == defaultAlarm -> null
            else -> picked.toString()
        }
        prefs.wakeAlarmSound = value
        stored = value
    }
    SettingsRow(
        shape = shape,
        title = stringResource(R.string.wake_sound_title),
        text = stringResource(R.string.wake_sound_text),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The title of a chosen sound is read from the media store: once per choice, not per frame.
            val shownName = remember(stored) { wakeSoundName(context, WakeSoundChoice.of(stored)) }
            Text(
                text = shownName,
                color = AppColors.Ink,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                modifier = Modifier.weight(1f),
            )
            SecondaryButton(
                text = stringResource(R.string.wake_sound_pick),
                onClick = {
                    try {
                        picker.launch(pickerIntent(context, WakeSoundChoice.of(stored)))
                    } catch (e: ActivityNotFoundException) {
                        // A device without the sound picker of Android: the device's alarm sound stays.
                    }
                },
                modifier = Modifier.testTag(UiTags.WAKE_SOUND_PICK),
                ground = AppColors.Chip,
                minHeight = 40.dp,
            )
        }
    }
}

private fun pickerIntent(context: Context, choice: WakeSoundChoice): Intent {
    val defaultAlarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    val current: Uri? = when (choice) {
        WakeSoundChoice.DeviceAlarm -> defaultAlarm
        WakeSoundChoice.VibrateOnly -> null
        is WakeSoundChoice.Chosen -> Uri.parse(choice.uri)
    }
    return Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, context.getString(R.string.wake_sound_title))
        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, defaultAlarm)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current)
}

/** The name of the sound shown in the settings. */
private fun wakeSoundName(context: Context, choice: WakeSoundChoice): String = when (choice) {
    WakeSoundChoice.DeviceAlarm -> context.getString(R.string.wake_sound_device)
    WakeSoundChoice.VibrateOnly -> context.getString(R.string.wake_sound_vibrate_only)
    is WakeSoundChoice.Chosen -> try {
        RingtoneManager.getRingtone(context, Uri.parse(choice.uri))?.getTitle(context)
    } catch (e: Exception) {
        null
    } ?: context.getString(R.string.wake_sound_device)
}
