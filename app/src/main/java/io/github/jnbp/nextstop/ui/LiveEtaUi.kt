package io.github.jnbp.nextstop.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.EtaExtra
import io.github.jnbp.nextstop.data.EtaExtraKind
import io.github.jnbp.nextstop.ui.theme.AppColors

/*
 * r65, variant A of the live trip's arrival: the small extra line under it on the phone (see
 * etaExtra): the GPS estimate beside the provider's time, or why the GPS estimate leads.
 * Notification, widget and watch show only the main time.
 */

/** The words of [extra]: "laut GPS ca. 17:06", "Fahrplan 17:02", "Echtzeit 17:12 hängt hinterher" … */
@Composable
internal fun etaExtraText(extra: EtaExtra): String {
    val time = extra.time?.clock().orEmpty()
    return when (extra.kind) {
        EtaExtraKind.ByGps -> stringResource(R.string.r65_eta_by_gps, time)
        EtaExtraKind.Timetable -> stringResource(R.string.r65_eta_timetable, time)
        EtaExtraKind.LiveLags -> stringResource(R.string.r65_eta_live_lags, time)
        EtaExtraKind.LiveOff -> stringResource(R.string.r65_eta_live_off, time)
        EtaExtraKind.Diversion -> stringResource(R.string.r65_eta_diversion)
        EtaExtraKind.Live -> stringResource(R.string.r65_eta_live, time)
    }
}

/**
 * The extra line in the blue box of the live trip: small and quiet under the step, cross-fading
 * as it changes, gone without anything to say.
 */
@Composable
internal fun EtaExtraLine(extra: EtaExtra?, modifier: Modifier = Modifier) {
    val text = extra?.let { etaExtraText(it) }.orEmpty()
    FadeSwap(target = text, modifier = modifier) { line ->
        if (line.isNotEmpty()) {
            Text(
                text = line,
                color = AppColors.OnBlue.copy(alpha = 0.75f),
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag(UiTags.ETA_EXTRA_LINE),
            )
        }
    }
}
