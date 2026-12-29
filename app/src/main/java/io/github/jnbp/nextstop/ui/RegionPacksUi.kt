package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppLanguage
import io.github.jnbp.nextstop.data.PackFailure
import io.github.jnbp.nextstop.data.PackJob
import io.github.jnbp.nextstop.data.PackJobState
import io.github.jnbp.nextstop.data.PackPause
import io.github.jnbp.nextstop.data.RegionGap
import io.github.jnbp.nextstop.data.RegionPackState
import io.github.jnbp.nextstop.data.RegionQuality
import io.github.jnbp.nextstop.data.RegionRow
import io.github.jnbp.nextstop.data.RegionVerdict
import io.github.jnbp.nextstop.data.Support
import io.github.jnbp.nextstop.data.packMegabytes
import io.github.jnbp.nextstop.data.regionGap
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/*
 * What the pages of the regions share (see RegionPacks.kt and docs/regions.md): the marks and
 * the verdict of a region, the state of its pack with what can be done about it (the download
 * manager, [PackControls]), and the entry "Regionen & Daten" on the settings page
 * ([RegionsEntryRow], rv83). The card on the start page is in RegionHereCard.kt, the page itself
 * in RegionsPage.kt.
 *
 * And, whoever sees the regions, [RegionRatingNote]: the one line of the sheet "How transfers
 * are rated" where changes are rated by rules of thumb because no measured walks are there.
 */

internal fun packMb(bytes: Long): String = packMegabytes(bytes, comma = AppLanguage.code == "de")

/**
 * rv83: the entry "Regionen & Daten" on the settings page itself, above "Advanced" (it was a
 * group on "Advanced" before), in the look of that row; nothing while the feature is off. Opens
 * the page "Regionen & Daten" (RegionsPage).
 */
@Composable
internal fun RegionsEntryRow() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { RegionPacks.init(context) }
    val state by RegionPacks.state.collectAsState()
    if (!state.featureOn) return
    // The search of the settings jumps to a row of the page "Regionen & Daten": the page opens for that, and its rows answer the jump.
    val jump = LocalSettingsJump.current
    DisposableEffect(jump) {
        RegionsPage.jump = jump
        onDispose { if (RegionsPage.jump === jump) RegionsPage.jump = null }
    }
    val wanted = jumpWantsSheet(SettingPlace.REGIONS)
    LaunchedEffect(wanted) { if (wanted) RegionsPage.open = true }
    val count = state.installed.size
    val summary = if (count > 0) {
        stringResource(R.string.r53_regions_summary_installed, count, packMb(state.usedBytes))
    } else {
        stringResource(R.string.r61_regions_summary)
    }
    // rv89: the same header as the categories around it (SettingsEntryHeader), a chevron to the side.
    SettingsEntryHeader(
        title = stringResource(R.string.rv83_regions_entry),
        summary = summary,
        onClick = { RegionsPage.open = true },
        modifier = Modifier
            .settingAnchor(stringResource(R.string.rv83_regions_entry))
            .testTag(UiTags.REGIONS_ENTRY),
    )
}

internal fun shownDay(iso: String): String = try {
    LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
} catch (e: Exception) {
    iso
}

@Composable
internal fun verdictText(verdict: RegionVerdict): String = stringResource(
    when (verdict) {
        RegionVerdict.VeryGood -> R.string.r53_verdict_very_good
        RegionVerdict.Good -> R.string.r53_verdict_good
        RegionVerdict.TimetableOnly -> R.string.r53_verdict_timetable
        RegionVerdict.Unknown -> R.string.r53_verdict_unknown
    },
)

/**
 * The verdict of a region with what it lacks ("Nur Fahrplan, keine Echtzeit", regionGap), the
 * same words in the step "Deine Region" and on the page "Regionen"; [canLoad]: its pack can be loaded.
 */
@Composable
internal fun verdictLine(row: RegionRow, canLoad: Boolean): String {
    val verdict = verdictText(row.quality.verdict)
    // A timetable of one or a few operators only is said so, before anything it lacks (see fewSources).
    if (row.quality.verdict == RegionVerdict.TimetableOnly) {
        io.github.jnbp.nextstop.data.fewSources(row.coverage)?.let { return stringResource(R.string.region_few_timetable, it.joinToString(", ")) }
    }
    val gap = gapText(regionGap(row, canLoad)) ?: return verdict
    return stringResource(R.string.rv77_verdict_gap, verdict, gap)
}

/** What a region lacks, in a few words after its verdict; null where nothing is missing. */
@Composable
internal fun gapText(gap: RegionGap?): String? = gap?.let {
    stringResource(
        when (it) {
            RegionGap.NoRealtime -> R.string.rv77_gap_no_realtime
            RegionGap.SomeRealtime -> R.string.rv77_gap_some_realtime
            RegionGap.AfterLoading -> R.string.rv77_gap_after_loading
            RegionGap.NoStationData -> R.string.rv77_gap_no_station
            RegionGap.NoWalks -> R.string.rv77_gap_no_walks
        },
    )
}

/** rv104: a mark as a word ("ja", "teilweise", "nein"). */
@Composable
private fun supportWord(support: Support): String = stringResource(
    when (support) {
        Support.Yes -> R.string.r53_mark_yes
        Support.Partly -> R.string.r53_mark_partly
        Support.No -> R.string.r53_mark_no
    },
)

/**
 * rv104: what is live at a place, said positively next to its level word (see RealtimeOffer):
 * "Echtzeit: Fernverkehr ja · Regionalverkehr teilweise · Nahverkehr teilweise", or for a row
 * ([short]) "Echtzeit: Fernverkehr, teils Regional- und Nahverkehr". Null where nothing is known.
 */
@Composable
internal fun realtimeOfferText(offer: io.github.jnbp.nextstop.data.RealtimeOffer, short: Boolean = false): String? = when (offer) {
    is io.github.jnbp.nextstop.data.RealtimeOffer.Modes -> when {
        offer.longDistance == Support.Yes && offer.regional == Support.Yes && offer.local == Support.Yes -> stringResource(R.string.rv104_rt_modes_all)
        short && offer.longDistance == Support.Yes && offer.regional == Support.Partly && offer.local == Support.Partly -> stringResource(R.string.rv104_rt_modes_short)
        short && offer.longDistance == Support.Yes && offer.regional == Support.No && offer.local == Support.No -> stringResource(R.string.rv104_rt_modes_long_only)
        else -> stringResource(R.string.rv104_rt_modes, supportWord(offer.longDistance), supportWord(offer.regional), supportWord(offer.local))
    }
    is io.github.jnbp.nextstop.data.RealtimeOffer.Names ->
        stringResource(if (offer.more) R.string.rv104_rt_names_more else R.string.rv104_rt_names, offer.names.joinToString(", "))
    is io.github.jnbp.nextstop.data.RealtimeOffer.Datasets -> stringResource(R.string.rv104_rt_datasets, offer.live, offer.of)
    io.github.jnbp.nextstop.data.RealtimeOffer.Everywhere -> stringResource(R.string.rv104_rt_everywhere)
    io.github.jnbp.nextstop.data.RealtimeOffer.Some -> stringResource(R.string.rv104_rt_some)
    is io.github.jnbp.nextstop.data.RealtimeOffer.FewSources ->
        stringResource(if (offer.live) R.string.region_few_live else R.string.region_few_timetable, offer.names.joinToString(", "))
    io.github.jnbp.nextstop.data.RealtimeOffer.TimetableOnly -> stringResource(R.string.rv104_rt_timetable)
    io.github.jnbp.nextstop.data.RealtimeOffer.Unknown -> null
}

/** rv104: the line of [realtimeOfferText] in the look of the page (small, in ink: it says what there is). */
@Composable
internal fun RealtimeOfferLine(offer: io.github.jnbp.nextstop.data.RealtimeOffer, short: Boolean = false, modifier: Modifier = Modifier) {
    val text = realtimeOfferText(offer, short) ?: return
    Text(text = text, color = AppColors.Ink, fontSize = 12.sp, lineHeight = 16.sp, modifier = modifier.testTag(UiTags.REGION_REALTIME_OFFER))
}

@Composable
internal fun verdictColor(verdict: RegionVerdict): Color = when (verdict) {
    RegionVerdict.VeryGood -> AppColors.Early
    RegionVerdict.Good -> AppColors.Blue
    RegionVerdict.TimetableOnly -> AppColors.AmberInk
    RegionVerdict.Unknown -> AppColors.Muted
}

/** The five marks of a region, wrapping where the screen is narrow. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QualityMarks(quality: RegionQuality, modifier: Modifier = Modifier) {
    FlowRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        QualityMark(stringResource(R.string.r53_mark_timetable), quality.timetable)
        QualityMark(stringResource(R.string.r53_mark_realtime), quality.realtime)
        QualityMark(stringResource(R.string.r53_mark_alerts), quality.alerts)
        QualityMark(stringResource(R.string.r53_mark_stations), quality.stationPaths)
        QualityMark(stringResource(R.string.r53_mark_boarding), quality.boardingHints)
    }
}

/**
 * What the pack of [row] is doing or how it stands, in one line. A download that broke off goes
 * on by itself (see RegionPackQueue), so it says just that; only a phone without room says why.
 */
@Composable
internal fun packStatus(row: RegionRow, job: PackJob?): String {
    val day = row.dataDate.takeIf { it.isNotEmpty() }?.let { shownDay(it) }
    if (job != null) {
        val loaded = packMb(job.loaded)
        val total = packMb(job.total)
        return when (job.state) {
            PackJobState.Queued -> stringResource(R.string.r61_job_queued)
            PackJobState.Downloading -> stringResource(R.string.r53_pack_progress, loaded, total)
            PackJobState.Paused -> when (job.pause) {
                PackPause.Offline -> stringResource(R.string.r61_job_wait_offline)
                PackPause.Background -> stringResource(R.string.r61_job_wait_background)
                PackPause.ByUser, null -> stringResource(R.string.r61_job_paused, loaded, total)
            }
            PackJobState.Failed -> stringResource(
                when (job.failure) {
                    PackFailure.NoSpace -> R.string.r53_pack_failed_space
                    PackFailure.Storage -> R.string.r61_job_failed_storage
                    PackFailure.Network, PackFailure.Integrity, null -> R.string.r61_job_wait_later
                },
            )
        }
    }
    return when (row.pack) {
        RegionPackState.BuiltIn -> stringResource(R.string.r53_state_built_in)
        RegionPackState.Bundled -> stringResource(R.string.r53_state_bundled)
        RegionPackState.Installed -> stringResource(R.string.r53_state_installed, packMb(row.bytes), day ?: "–")
        RegionPackState.UpdateAvailable -> stringResource(R.string.r53_state_update, packMb(row.bytes), day ?: "–")
        RegionPackState.Available -> stringResource(R.string.r53_state_available, packMb(row.bytes))
        RegionPackState.None -> stringResource(R.string.r53_state_none)
    }
}

/**
 * The download manager of one region: the line of its state (see [packStatus]), a bar while it
 * loads, and what can be done now: load, pause or resume, cancel, try again, update, delete
 * (asked once more). [canLoad]: the host has a pack this build can load. [leading]: what stands
 * left of the buttons (the link of the card "Hier"). [quiet]: one of many in a list (the regions
 * of a country, rv99regions): "Laden" is a tonal button, not a filled blue one in every row.
 */
@Composable
internal fun PackControls(row: RegionRow, job: PackJob?, canLoad: Boolean, modifier: Modifier = Modifier, quiet: Boolean = false, leading: (@Composable () -> Unit)? = null) {
    var askDelete by remember(row.id) { mutableStateOf(false) }
    val status = packStatus(row, job)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = status, color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        // rv130: from the start of the download on, indeterminate until its size is known (see PackProgressBar).
        if (job != null && job.state != PackJobState.Failed && (job.loaded > 0 || job.state == PackJobState.Downloading)) {
            PackProgressBar(job, Modifier.fillMaxWidth())
        }
        val installed = row.pack == RegionPackState.Installed || row.pack == RegionPackState.UpdateAvailable
        val loadable = canLoad && (row.pack == RegionPackState.Available || row.pack == RegionPackState.UpdateAvailable)
        if (job == null && !installed && !loadable && leading == null) return@Column
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f)) { leading?.invoke() }
            when {
                job != null -> {
                    SecondaryButton(text = stringResource(R.string.r53_pack_cancel), onClick = { RegionPacks.cancel(row.id) }, ground = AppColors.Chip, minHeight = 36.dp)
                    when {
                        job.state == PackJobState.Failed ->
                            PrimaryButton(text = stringResource(R.string.r61_retry), onClick = { RegionPacks.download(row.id) }, minHeight = 36.dp)
                        job.state == PackJobState.Paused && job.pause == PackPause.ByUser ->
                            PrimaryButton(text = stringResource(R.string.r61_resume), onClick = { RegionPacks.resume(row.id) }, minHeight = 36.dp)
                        job.state == PackJobState.Downloading || job.state == PackJobState.Queued ->
                            SecondaryButton(text = stringResource(R.string.r61_pause), onClick = { RegionPacks.pause(row.id) }, ground = AppColors.Chip, minHeight = 36.dp)
                    }
                }
                askDelete -> {
                    SecondaryButton(text = stringResource(R.string.r53_pack_keep), onClick = { askDelete = false }, ground = AppColors.Chip, minHeight = 36.dp)
                    SecondaryButton(
                        text = stringResource(R.string.r53_pack_delete_yes),
                        onClick = {
                            askDelete = false
                            RegionPacks.delete(row.id)
                        },
                        ground = AppColors.DelayContainer,
                        ink = AppColors.DelayInk,
                        minHeight = 36.dp,
                    )
                }
                else -> {
                    if (installed) SecondaryButton(text = stringResource(R.string.r53_pack_delete), onClick = { askDelete = true }, ground = AppColors.Chip, minHeight = 36.dp)
                    if (loadable) {
                        val label = if (row.pack == RegionPackState.UpdateAvailable) stringResource(R.string.r53_pack_update) else stringResource(R.string.r61_here_load, packMb(row.bytes))
                        if (quiet) {
                            SecondaryButton(
                                text = label,
                                onClick = { RegionPacks.download(row.id) },
                                modifier = Modifier.testTag(UiTags.regionLoad(row.id)),
                                ground = AppColors.BlueContainer,
                                ink = AppColors.OnBlueContainer,
                                minHeight = 36.dp,
                            )
                        } else {
                            PrimaryButton(text = label, onClick = { RegionPacks.download(row.id) }, modifier = Modifier.testTag(UiTags.regionLoad(row.id)), minHeight = 36.dp)
                        }
                    }
                }
            }
        }
    }
}

/** A mark with its word: a full dot (yes), a half dot (partly), a ring (no) or a question mark (not known). */
@Composable
internal fun QualityMark(label: String, support: Support?) {
    val spoken = label + ": " + stringResource(
        when (support) {
            Support.Yes -> R.string.r53_mark_yes
            Support.Partly -> R.string.r53_mark_partly
            Support.No -> R.string.r53_mark_no
            null -> R.string.r53_mark_unknown
        },
    )
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MarkDot(support)
        Text(text = label, color = if (support == Support.No || support == null) AppColors.Muted else AppColors.Ink, fontSize = 12.sp, modifier = Modifier.clearAndSetSemantics { })
    }
}

@Composable
private fun MarkDot(support: Support?) {
    val full = AppColors.Early
    val part = AppColors.AmberInk
    val none = AppColors.Muted
    if (support == null) {
        Text(text = "?", color = none, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clearAndSetSemantics { })
        return
    }
    Canvas(modifier = Modifier.size(10.dp)) {
        val stroke = 1.5.dp.toPx()
        val inset = stroke / 2
        val box = Size(size.width - stroke, size.height - stroke)
        when (support) {
            Support.Yes -> drawCircle(full)
            Support.Partly -> {
                drawArc(part, startAngle = 90f, sweepAngle = 180f, useCenter = true, topLeft = Offset(inset, inset), size = box)
                drawCircle(part, radius = (size.minDimension - stroke) / 2, style = Stroke(stroke))
            }
            Support.No -> drawCircle(none, radius = (size.minDimension - stroke) / 2, style = Stroke(stroke))
        }
    }
}

/** What the marks mean, once at the top of the list of countries (rv104). */
@Composable
internal fun MarkLegend(modifier: Modifier = Modifier) {
    Row(modifier = modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        QualityMark(stringResource(R.string.r53_mark_yes), Support.Yes)
        QualityMark(stringResource(R.string.r53_mark_partly), Support.Partly)
        QualityMark(stringResource(R.string.r53_mark_no), Support.No)
        QualityMark(stringResource(R.string.r53_mark_unknown), null)
    }
}

/**
 * The line of the sheet "How transfers are rated" where the app last looked at a place without
 * measured change walks: the levels there are rules of thumb. Nothing elsewhere.
 */
@Composable
internal fun RegionRatingNote() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { RegionPacks.init(context) }
    val state by RegionPacks.state.collectAsState()
    if (!state.ruleOfThumb) return
    Text(
        text = stringResource(R.string.r53_rating_rule_of_thumb),
        color = AppColors.AmberInk,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppColors.AmberContainer).padding(horizontal = 14.dp, vertical = 10.dp),
    )
}
