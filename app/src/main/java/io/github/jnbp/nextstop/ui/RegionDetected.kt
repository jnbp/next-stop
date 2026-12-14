package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppLanguage
import io.github.jnbp.nextstop.data.ExpectPart
import io.github.jnbp.nextstop.data.PackContents
import io.github.jnbp.nextstop.data.PackJobState
import io.github.jnbp.nextstop.data.RegionRow
import io.github.jnbp.nextstop.data.SetupHereState
import io.github.jnbp.nextstop.data.RegionVerdict
import io.github.jnbp.nextstop.data.expectLine
import io.github.jnbp.nextstop.data.NoPackNote
import io.github.jnbp.nextstop.data.inWideArea
import io.github.jnbp.nextstop.data.nearestPacks
import io.github.jnbp.nextstop.data.noPackNote
import io.github.jnbp.nextstop.data.regionExpect
import io.github.jnbp.nextstop.data.setupHere
import io.github.jnbp.nextstop.ui.theme.AppColors

/*
 * rv83: the region detected right now, as the step "Deine Region" and the page "Regionen &
 * Daten" show it at the top: where the phone is, its level in plain words once its data is
 * there ("Sehr gut: Echtzeit, Gleise, Umstiegswege", or only "Nur Fahrplan"), whether its data
 * is on the phone, loading (with a bar) or not yet, and how big it is. Where no region is
 * known, it says so and offers to choose one ([onChoose]). The rules: regionExpect and
 * setupHere in data/RegionSetup.kt.
 */

/** The words of a part, in the app's language. */
@Composable
private fun partWord(part: ExpectPart): String = stringResource(
    when (part) {
        ExpectPart.Realtime -> R.string.rv83_part_realtime
        ExpectPart.SomeRealtime -> R.string.rv83_part_some_realtime
        ExpectPart.Platforms -> R.string.rv83_part_platforms
        ExpectPart.Walks -> R.string.rv83_part_walks
    },
)

/** The parts of the pack of [row] the host offers (null: not in its list). */
internal fun packOffered(row: RegionRow, state: RegionPacks.State): PackContents? =
    state.manifest?.region(row.id)?.let { pack -> PackContents.of(row.id, pack.files.map { it.name }) }

/**
 * The detected region with its state. [tag]: the test tag of the block. [continueNote]: in the
 * setup, the line that the user may go on while it loads. [offerLoad]: a button "Laden" where
 * its data is not there and nothing loads it by itself (the page "Regionen & Daten").
 */
@Composable
internal fun DetectedRegion(
    state: RegionPacks.State,
    tag: String,
    modifier: Modifier = Modifier,
    continueNote: Boolean = false,
    offerLoad: Boolean = false,
    onChoose: (() -> Unit)? = null,
) {
    val row = state.here?.takeIf { state.hereByPosition }
    val job = row?.let { state.job(it.id) }
    val here = setupHere(state.here, state.hereByPosition, job)
    if (row == null || here.state == SetupHereState.Unknown) {
        val waiting = state.manifest == null && state.manifestLoading
        Row(modifier = modifier.fillMaxWidth().testTag(tag), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PackRing(SetupHereState.Unknown, 0f, 40.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = stringResource(R.string.rv83_none_detected), color = AppColors.Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 20.sp)
                Text(
                    text = stringResource(if (waiting) R.string.rv69_setup_region_waiting else R.string.rv83_none_detected_text),
                    color = AppColors.Muted,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                )
                if (onChoose != null) {
                    Text(
                        text = stringResource(R.string.rv83_choose),
                        color = AppColors.Blue,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        modifier = Modifier
                            .testTag(UiTags.REGION_CHOOSE)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button, onClick = onChoose)
                            .defaultMinSize(minHeight = 44.dp)
                            .padding(vertical = 12.dp),
                    )
                }
            }
        }
        return
    }
    val name = row.name(AppLanguage.code)
    val expect = regionExpect(row, packOffered(row, state))
    val expected = expect.verdict
    val verdict = verdictText(expected)
    // rv104: what is live, said positively on a line of its own; the level line then names only the stations.
    val offer = io.github.jnbp.nextstop.data.realtimeOffer(row, state.coverage.of(row.country), wholeCountry = row.id.startsWith("country-"))
    val offerText = realtimeOfferText(offer)
    val parts = expect.parts
        .filter { offerText == null || (it != io.github.jnbp.nextstop.data.ExpectPart.Realtime && it != io.github.jnbp.nextstop.data.ExpectPart.SomeRealtime) }
        .map { partWord(it) }
    val word = stringResource(
        when (here.state) {
            SetupHereState.Loaded -> R.string.rv77_state_loaded
            SetupHereState.Loading -> R.string.rv77_state_loading
            SetupHereState.NotLoaded -> R.string.rv77_state_not_loaded
            else -> R.string.rv77_state_no_pack
        },
    )
    // rv141: once loaded, the size is what lies on the phone ("1,8 MB auf dem Handy"); before, the download ("noch nicht geladen · 1,8 MB").
    val stateLine = when {
        here.bytes <= 0 -> word
        here.state == SetupHereState.Loaded -> stringResource(R.string.rv141_state_on_phone, packMb(here.bytes))
        else -> stringResource(R.string.rv77_state_size, word, packMb(here.bytes))
    }
    val intro = stringResource(R.string.rv77_here_in)
    val level = if (parts.isEmpty()) verdict else verdict + ": " + parts.joinToString(", ")
    Column(modifier = modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "$intro " + expectLine(name, verdict, parts) + (offerText?.let { ". $it" } ?: "") + ", $stateLine" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PackRing(here.state, here.fraction, 40.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(text = intro, color = AppColors.Muted, fontSize = 12.sp, lineHeight = 15.sp)
                Text(text = name, color = AppColors.Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp)
                Text(text = level, color = verdictColor(expected), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.testTag(UiTags.REGION_LEVEL))
                RealtimeOfferLine(offer)
                Text(text = stateLine, color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
        if (here.state == SetupHereState.NoPack) {
            NoPackHere(row, state, expected)
        }
        if (job != null && job.state != PackJobState.Failed) {
            PackProgressBar(job, Modifier.fillMaxWidth())
            Text(
                text = packStatus(row, job).first + if (continueNote) " · " + stringResource(R.string.rv83_continue) else "",
                color = AppColors.Muted,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        } else if (job != null) {
            // Failed: what went wrong, and the way to try again, as on the page of the regions.
            PackControls(row = row, job = job, canLoad = state.canLoad(row.id))
        } else if (offerLoad && here.state == SetupHereState.NotLoaded && state.canLoad(row.id)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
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

/**
 * rv89: the phone stands in a region without station data to load (a country such as
 * Switzerland): what that means in one calm line, and the nearest regions that have station
 * data, each with its pack (size, "Laden"), where any is near (nearestPacks).
 */
@Composable
private fun NoPackHere(row: RegionRow, state: RegionPacks.State, expected: RegionVerdict) {
    Text(text = stringResource(R.string.rv83_no_pack_here), color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
    val position = RegionPacks.positionNow()
    val note = noPackNote(position?.let { inWideArea(it.first, it.second) } ?: true, expected)
    if (note != NoPackNote.None) {
        Text(
            text = stringResource(if (note == NoPackNote.OutsideArea) R.string.rv89_outside_area else R.string.rv89_no_pack_means),
            color = AppColors.Muted,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
    }
    val nearest = remember(state.rows, row.id, position) { nearestPacks(state.rows, row.id, RegionPacks::distanceKm) }
    if (nearest.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth().testTag(UiTags.REGION_NEAREST), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = stringResource(R.string.rv89_nearest_title), color = AppColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 17.sp)
        val language = AppLanguage.code
        nearest.forEach { (near, km) ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.rv89_nearest_line, near.name(language), Math.round(km).toInt()),
                    color = AppColors.Ink,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                )
                PackControls(row = near, job = state.job(near.id), canLoad = state.canLoad(near.id))
            }
        }
    }
}
