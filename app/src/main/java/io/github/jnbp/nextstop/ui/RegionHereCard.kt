package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppLanguage
import io.github.jnbp.nextstop.data.HereJourneys
import io.github.jnbp.nextstop.data.HereWalks
import io.github.jnbp.nextstop.data.PackJob
import io.github.jnbp.nextstop.data.RegionPackState
import io.github.jnbp.nextstop.data.RegionRow
import io.github.jnbp.nextstop.data.SetupHereState
import io.github.jnbp.nextstop.data.StartHint
import io.github.jnbp.nextstop.data.hereJourneys
import io.github.jnbp.nextstop.data.hereWalks
import io.github.jnbp.nextstop.data.startHint
import io.github.jnbp.nextstop.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/*
 * The line about the station data on the start page (docs/regions.md). Since rv83 (the owner, 9
 * December 2026) no card and no map: "Automatisch" loads in the background while the app is
 * open or a trip runs, with its quiet notification, so it is information, not a task. One quiet
 * line shows only while a region is loading, or where the phone stands in a region whose data
 * is not here while "Automatisch" is off; a tap opens the page "Regionen & Daten" (and that
 * second line then does not come again for that region). The rule: startHint in
 * data/RegionSetup.kt. [HereContent] below is still what the page shows of a region.
 */

/**
 * The line on the start page; draws nothing unless there is something to say. [onSettings]
 * opens the settings (for the link of the page "Regionen & Daten" to the data sources).
 */
@Composable
fun RegionHereCard(onSettings: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { RegionPacks.init(context) }
    // Where the phone is: the position the app has anyway for the dot on the map (nothing is
    // asked of the phone for this), read now and then while the app is on screen.
    LaunchedEffect(Unit) {
        AppVisibility.visible.collectLatest { visible ->
            while (visible) {
                // rv89: the same position as the step "Deine Region" (RegionPosition).
                RegionPacks.setPosition(RegionPosition.read(context))
                delay(RegionPosition.LOOK_MILLIS)
            }
        }
    }
    val openSettings by rememberUpdatedState(onSettings)
    DisposableEffect(Unit) {
        val link = { openSettings() }
        RegionsPage.openSettings = link
        onDispose { if (RegionsPage.openSettings === link) RegionsPage.openSettings = null }
    }
    val state by RegionPacks.state.collectAsState()
    val row = state.here
    val hint = if (!state.featureOn) {
        StartHint.None
    } else {
        startHint(
            here = row,
            byPosition = state.hereByPosition,
            jobs = state.jobs,
            auto = state.settings.autoDownload,
            canLoad = row?.let { state.canLoad(it.id) } == true,
            dismissed = row?.id?.let { it in state.hereSeen } == true,
        )
    }
    // The line stays while it leaves.
    var shown by remember { mutableStateOf<StartHint>(StartHint.None) }
    if (hint != StartHint.None) shown = hint
    SettingReveal(visible = hint != StartHint.None) {
        val current = shown
        val text = when (current) {
            is StartHint.Loading -> stringResource(R.string.rv83_hint_loading, RegionPacks.displayName(current.id), Math.round(current.fraction * 100))
            is StartHint.NoData -> stringResource(R.string.rv83_hint_no_data, RegionPacks.displayName(current.id))
            StartHint.None -> return@SettingReveal
        }
        GlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(UiTags.HERE_CARD)
                    .clickable(role = Role.Button) {
                        if (current is StartHint.NoData) RegionPacks.hereSeen(current.id)
                        RegionsPage.open = true
                    }
                    .defaultMinSize(minHeight = 44.dp)
                    .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (current) {
                    is StartHint.Loading -> PackRing(SetupHereState.Loading, current.fraction, 18.dp)
                    else -> PackRing(SetupHereState.NotLoaded, 0f, 18.dp)
                }
                Text(text = text, color = AppColors.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(text = "›", color = AppColors.Muted, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** The plain sentence of a region: what journeys are like there, and what changes are like. */
@Composable
internal fun hereSentence(row: RegionRow, loadable: Boolean): String {
    val few = io.github.jnbp.nextstop.data.fewSources(row.coverage).takeIf { hereJourneys(row.quality) == HereJourneys.TimetableOnly }
    val journeys = if (few != null) stringResource(R.string.region_few_timetable, few.joinToString(", ")) else stringResource(
        when (hereJourneys(row.quality)) {
            HereJourneys.Live -> R.string.r61_here_live
            HereJourneys.PartlyLive -> R.string.r61_here_partly
            HereJourneys.TimetableOnly -> R.string.r61_here_timetable
            HereJourneys.Unknown -> R.string.r61_here_unknown
        },
    )
    val walks = stringResource(
        when (hereWalks(row.quality, loadable)) {
            HereWalks.Measured -> R.string.r61_walks_measured
            HereWalks.AfterLoading -> R.string.r61_walks_after
            HereWalks.StationsOnly -> R.string.r61_walks_stations
            HereWalks.RuleOfThumb -> R.string.r61_walks_thumb
        },
    )
    return stringResource(R.string.r61_here_sentence, journeys, walks)
}

/**
 * What the card says, also at the top of the page "Regionen": the title with the verdict, the
 * marks, the sentence, and the pack. On the card ([onClose] set) the answers are "Laden (x MB)"
 * and "Nicht jetzt", or "OK" where there is nothing to load, beside the link "Alle Regionen";
 * on the page the download manager of the region ([PackControls]).
 */
@Composable
internal fun HereContent(
    row: RegionRow,
    byPosition: Boolean,
    job: PackJob?,
    canLoad: Boolean,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    onAll: (() -> Unit)? = null,
) {
    val name = row.name(AppLanguage.code)
    val loadable = canLoad && row.pack == RegionPackState.Available
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(if (byPosition) R.string.r61_here_title_position else R.string.r61_here_title_looked, name),
                color = AppColors.Ink,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                modifier = Modifier.weight(1f),
            )
            Text(text = verdictText(row.quality.verdict), color = verdictColor(row.quality.verdict), fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 19.sp)
        }
        QualityMarks(row.quality)
        Text(text = hereSentence(row, loadable), color = AppColors.Muted, fontSize = 13.sp, lineHeight = 17.sp)
        val link: (@Composable () -> Unit)? = onAll?.let { open ->
            {
                Text(
                    text = stringResource(R.string.r61_here_all),
                    color = AppColors.Blue,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .testTag(UiTags.HERE_ALL)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = open)
                        .defaultMinSize(minHeight = 40.dp)
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                )
            }
        }
        when {
            // On the page, and on the card while its pack is in the download manager: the manager of the region.
            onClose == null || job != null -> PackControls(row = row, job = job, canLoad = canLoad, leading = link)
            else -> Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f)) { link?.invoke() }
                SecondaryButton(
                    text = stringResource(if (loadable) R.string.r53_pack_not_now else R.string.r61_here_ok),
                    onClick = onClose,
                    modifier = Modifier.testTag(UiTags.HERE_CLOSE),
                    ground = AppColors.Chip,
                    minHeight = 40.dp,
                )
                if (loadable) {
                    PrimaryButton(
                        text = stringResource(R.string.r61_here_load, packMb(row.bytes)),
                        onClick = { RegionPacks.download(row.id) },
                        modifier = Modifier.testTag(UiTags.regionLoad(row.id)),
                        minHeight = 40.dp,
                    )
                }
            }
        }
    }
}
