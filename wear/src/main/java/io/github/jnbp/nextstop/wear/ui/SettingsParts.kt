package io.github.jnbp.nextstop.wear.ui

import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.SwitchButtonDefaults
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.AccentChoice
import io.github.jnbp.nextstop.wear.data.WATCH_ACCENT_PRESETS
import io.github.jnbp.nextstop.wear.data.WatchStore

/*
 * Parts of the settings of the watch (r30wear): a switch row that stays tonal with a real switch
 * at its end, and the choice of the accent colour (as the phone's scheme, the Next Stop blue,
 * or an own colour), which the phone shows and changes too (WatchSettingKeys.ACCENT).
 */

/** A setting that is on or off: the label in up to three lines on the tonal ground, the switch at the end in the accent. */
@Composable
internal fun SettingSwitch(checked: Boolean, label: String, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val press = rememberWatchPress()
    SwitchButton(
        checked = checked,
        onCheckedChange = onChange,
        modifier = Modifier.fillMaxWidth().then(press.modifier).then(modifier),
        interactionSource = press.source,
        colors = SwitchButtonDefaults.switchButtonColors(
            checkedContainerColor = Brand.Tint,
            checkedContentColor = MaterialTheme.colorScheme.onSurface,
            checkedTrackColor = Brand.Blue,
            checkedTrackBorderColor = Brand.Blue,
            checkedThumbColor = Brand.OnBlue,
            checkedThumbIconColor = Brand.Blue,
            uncheckedContainerColor = Brand.Tint,
            uncheckedContentColor = MaterialTheme.colorScheme.onSurface,
        ),
        label = { WordSafeLabel(label) },
    )
}

/** The name of where the accent comes from, for the settings. */
internal fun accentName(choice: AccentChoice): Int = when (choice) {
    AccentChoice.Phone -> R.string.r30wear_accent_phone
    AccentChoice.NextStop -> R.string.r30wear_accent_next_stop
    AccentChoice.Custom -> R.string.r30wear_accent_custom
}

/** "Design der Uhr": the new or the classic look, two buttons beside each other, the one of now in the accent. */
@Composable
internal fun LookChoice(onChoose: (Boolean) -> Unit) {
    val classic by WatchStore.classicDesign.collectAsState()
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brand.Tint).padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.look_setting), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for (option in listOf(false, true)) {
                val on = option == classic
                val press = rememberWatchPress()
                val name = stringResource(if (option) R.string.look_classic else R.string.look_new)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .then(press.modifier)
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (on) Brand.Blue else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(interactionSource = press.source, indication = LocalIndication.current) { onChoose(option) }
                        .testTag(if (option) WatchUiTags.SETTINGS_LOOK_CLASSIC else WatchUiTags.SETTINGS_LOOK_NEW)
                        .semantics(mergeDescendants = true) {
                            role = Role.RadioButton
                            selected = on
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    FittingText(listOf(name), style = MaterialTheme.typography.labelMedium, color = if (on) Brand.OnBlue else MaterialTheme.colorScheme.onSurface, minScale = 0.75f, modifier = Modifier.padding(horizontal = 6.dp))
                }
            }
        }
    }
}

/** A small dot in [color]: the accent beside its setting. */
@Composable
internal fun AccentDot(color: Color) {
    Box(Modifier.size(18.dp).clip(CircleShape).background(color).border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape))
}

/**
 * The choice of the accent: as the phone (its colour scheme, Material You included), the Next
 * Stop blue (blue with lime), or an own colour of the phone's presets; the one chosen in the
 * accent with a check. Synced with the phone's watch settings both ways.
 */
@Composable
fun AccentScreen() {
    val context = LocalContext.current
    val choice by WatchStore.accentChoice.collectAsState()
    val custom by WatchStore.accentCustom.collectAsState()
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }) { contentPadding ->
        ScalingLazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus()) {
            item { ListHeader { Text(stringResource(R.string.r30wear_accent)) } }
            val options = listOf(
                Triple(AccentChoice.Phone, R.string.r30wear_accent_phone, R.string.r30wear_accent_phone_hint),
                Triple(AccentChoice.NextStop, R.string.r30wear_accent_next_stop, R.string.r30wear_accent_next_stop_hint),
                Triple(AccentChoice.Custom, R.string.r30wear_accent_custom_pick, null),
            )
            options.forEach { (option, label, hint) ->
                item {
                    val on = option == choice
                    val press = rememberWatchPress()
                    Button(
                        onClick = { WatchStore.chooseAccent(context, option) },
                        modifier = Modifier.fillMaxWidth().then(press.modifier),
                        interactionSource = press.source,
                        colors = if (on) brandButtonColors() else brandTonalButtonColors(),
                        icon = if (on) {
                            { Icon(painterResource(R.drawable.ic_check), contentDescription = null) }
                        } else {
                            null
                        },
                        label = { WordSafeLabel(stringResource(label)) },
                        secondaryLabel = hint?.let { { Text(stringResource(it), maxLines = 2) } },
                    )
                }
            }
            // The own colours, three to a row, each a full touch target.
            if (choice == AccentChoice.Custom) {
                WATCH_ACCENT_PRESETS.chunked(SWATCHES_PER_ROW).forEach { row ->
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            row.forEach { argb -> AccentSwatch(argb, picked = argb == custom, onPick = { WatchStore.chooseAccentCustom(context, argb) }) }
                        }
                    }
                }
            }
        }
    }
}

// The own colours per row of the accent page.
private const val SWATCHES_PER_ROW = 3

/** One own colour as a disc of a full touch target; the picked one with a white ring and a check. */
@Composable
private fun AccentSwatch(argb: Long, picked: Boolean, onPick: () -> Unit) {
    val name = stringResource(R.string.r30wear_accent_colour)
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .then(if (picked) Modifier.border(3.dp, Color.White, CircleShape) else Modifier)
            .clickable(onClick = onPick)
            .semantics {
                contentDescription = name
                role = Role.RadioButton
                selected = picked
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(if (picked) 36.dp else 44.dp).clip(CircleShape).background(Color(argb)))
        if (picked) Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}
