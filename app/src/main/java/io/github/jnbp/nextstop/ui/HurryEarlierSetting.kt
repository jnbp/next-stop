package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.HURRY_EARLIER_DEFAULT_MINUTES
import io.github.jnbp.nextstop.data.HURRY_EARLIER_MAX_MINUTES
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.hurryEarlierOf
import io.github.jnbp.nextstop.ui.theme.AppColors
import kotlin.math.roundToInt

/*
 * rv134: the setting "Frühere Verbindungen zeigen" with the other settings of the connections
 * (a slider of 0 to HURRY_EARLIER_MAX_MINUTES minutes, 0 is off; see HurryEarlier.kt), and the
 * words of the columns and rows it brings: "jetzt los" (Knapp: a brisk pace makes it) and
 * "hopp hopp" (Sprint: it only just works; owner, rv143) in the colours of those levels. rv143 (owner): the same
 * words in every mode, never "rennen"; with "Langsamer unterwegs" or step-free walks there is no
 * Sprint at all (see hurryMayRun).
 */

/**
 * The stored setting as state of the interface, read by the chart's selection and the search
 * (AppRoot) and changed by the settings; NOT_READ until it was read from the preferences.
 */
internal val hurryEarlierShown = mutableIntStateOf(HURRY_EARLIER_NOT_READ)

private const val HURRY_EARLIER_NOT_READ = -1

/** Stores [minutes] as the setting and shows what was stored (clamped, see hurryEarlierOf). */
internal fun storeHurryEarlier(prefs: AppPrefs, minutes: Int) {
    prefs.hurryEarlierMinutes = minutes
    hurryEarlierShown.intValue = prefs.hurryEarlierMinutes
}

/** The setting now; read from [prefs] where nothing has read it yet. */
internal fun hurryEarlierNow(prefs: AppPrefs): Int {
    if (hurryEarlierShown.intValue == HURRY_EARLIER_NOT_READ) hurryEarlierShown.intValue = prefs.hurryEarlierMinutes
    return hurryEarlierShown.intValue
}

/** The setting now, for a composable (read again when the settings change it or a reset does). */
@Composable
internal fun rememberHurryEarlier(): Int {
    val value = hurryEarlierShown.intValue
    if (value != HURRY_EARLIER_NOT_READ) return value
    return hurryEarlierNow(AppPrefs(LocalContext.current))
}

/** After "Alle Einstellungen zurücksetzen": the setting as stored again (its default). */
internal fun hurryEarlierAfterReset(prefs: AppPrefs) {
    hurryEarlierShown.intValue = prefs.hurryEarlierMinutes
}

/** The short word of a column to hurry for in the chart: "jetzt los" at a brisk pace (Knapp), "hopp hopp" for Sprint ("go now", "quick!"). */
internal fun hurryWordRes(pace: TransferComfort): Int =
    if (pace == TransferComfort.VeryRisky) R.string.rv134_hurry_word_run else R.string.rv134_hurry_word_brisk

/**
 * The line of a row of the list to hurry for: with the level's name while the levels are a choice
 * ([levelsShown], "jetzt los · Knapp", "hopp hopp · Sprint"), else the same words alone
 * ("jetzt los", "hopp hopp"; rv143, see LevelsShown.kt).
 */
@Composable
internal fun hurryRowText(pace: TransferComfort, levelsShown: Boolean): String {
    val run = pace == TransferComfort.VeryRisky
    return if (levelsShown) {
        stringResource(if (run) R.string.rv134_hurry_row_level_run else R.string.rv134_hurry_row_level_brisk, stringResource(levelTagRes(pace)))
    } else {
        stringResource(if (run) R.string.rv134_hurry_row_run else R.string.rv134_hurry_row_brisk)
    }
}

/** The line of a row of the list to hurry for, in the strong colour of its level, small, at the end under its times. */
@Composable
internal fun HurryRowLine(pace: TransferComfort) {
    Text(
        text = hurryRowText(pace, LocalLevelsShown.current),
        color = levelStrongColor(pace),
        fontSize = 12.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 2,
        textAlign = TextAlign.End,
        modifier = Modifier.fillMaxWidth().testTag(UiTags.LIST_HURRY),
    )
}

/** The row of the setting in the settings of the connections. */
@Composable
internal fun HurryEarlierRow(shape: Shape) {
    val prefs = AppPrefs(LocalContext.current)
    val minutes = rememberHurryEarlier()
    // While the thumb moves: the minutes under it; null while it rests on [minutes].
    var dragging by remember { mutableStateOf<Int?>(null) }
    val shown = dragging ?: minutes
    val ticks = rememberTicks()
    val lastTick = remember { longArrayOf(Long.MIN_VALUE) }
    val title = stringResource(R.string.rv134_hurry_title)
    val last = HURRY_EARLIER_MAX_MINUTES
    val valueText = if (shown > 0) stringResource(R.string.rv134_hurry_value, shown) else stringResource(R.string.rv134_hurry_off)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AppColors.Card)
            .settingAnchor(stringResource(R.string.rv134_hurry_title))
            .testTag(UiTags.SETTINGS_HURRY)
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(
                text = valueText,
                color = if (shown > 0) AppColors.Ink else AppColors.Muted,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
        }
        Text(
            text = if (shown > 0) stringResource(R.string.rv134_hurry_text, shown) else stringResource(R.string.rv134_hurry_off_text),
            color = AppColors.Muted,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
        Slider(
            value = shown.coerceIn(0, last).toFloat(),
            onValueChange = { moved ->
                val step = moved.roundToInt().coerceIn(0, last)
                val before = shown.coerceIn(0, last)
                val now = System.nanoTime() / 1_000_000
                val tick = sliderTick(before, step, last, now, lastTick[0].takeIf { it != Long.MIN_VALUE })
                if (tick != SliderTick.None) {
                    lastTick[0] = now
                    ticks.slide(tick)
                }
                dragging = step
            },
            onValueChangeFinished = {
                dragging?.let { step -> if (step != minutes) storeHurryEarlier(prefs, hurryEarlierOf(step)) }
                dragging = null
            },
            valueRange = 0f..last.toFloat(),
            steps = last - 1,
            colors = SliderDefaults.colors(
                thumbColor = AppColors.Blue,
                activeTrackColor = AppColors.Blue,
                inactiveTrackColor = AppColors.Chip,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
            // rv134 review: TalkBack says the minutes ("3 Min.", "Aus"), not the slider's share of its range.
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = valueText
            },
        )
        // "Standard (3 Min.)": only with a stored value away from the default, as the relaxed buffer's.
        SettingReveal(visible = minutes != HURRY_EARLIER_DEFAULT_MINUTES) {
            Text(
                text = stringResource(R.string.rv134_hurry_default, HURRY_EARLIER_DEFAULT_MINUTES),
                color = AppColors.Blue,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) {
                        ticks.tick()
                        storeHurryEarlier(prefs, HURRY_EARLIER_DEFAULT_MINUTES)
                    }
                    .padding(vertical = 4.dp),
            )
        }
    }
}
