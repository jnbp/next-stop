package io.github.jnbp.nextstop.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AllBox
import io.github.jnbp.nextstop.data.AllRegions
import io.github.jnbp.nextstop.data.AppLanguage
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.DataSource
import io.github.jnbp.nextstop.data.OWN_SOURCE_REGIONS
import io.github.jnbp.nextstop.data.PackContents
import io.github.jnbp.nextstop.data.PackJobState
import io.github.jnbp.nextstop.data.PackPart
import io.github.jnbp.nextstop.data.RealtimeTile
import io.github.jnbp.nextstop.data.RegionCountry
import io.github.jnbp.nextstop.data.RegionPackState
import io.github.jnbp.nextstop.data.RegionRow
import io.github.jnbp.nextstop.data.RegionStepLeave
import io.github.jnbp.nextstop.data.SetupHereState
import io.github.jnbp.nextstop.data.Support
import io.github.jnbp.nextstop.data.allRegions
import io.github.jnbp.nextstop.data.countriesByNearness
import io.github.jnbp.nextstop.data.countryTile
import io.github.jnbp.nextstop.data.laterCancels
import io.github.jnbp.nextstop.data.packParts
import io.github.jnbp.nextstop.data.realtimeTile
import io.github.jnbp.nextstop.data.regionCountries
import io.github.jnbp.nextstop.data.setupCountriesShown
import io.github.jnbp.nextstop.data.regionStepLeave
import io.github.jnbp.nextstop.data.regionsByNearness
import io.github.jnbp.nextstop.data.setupHere
import io.github.jnbp.nextstop.data.setupLoadsHere
import io.github.jnbp.nextstop.data.setupPickable
import io.github.jnbp.nextstop.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.text.Collator
import java.util.Locale

/*
 * The step "Deine Region" of the setup (docs/regions.md, "The setup"), also the screen once
 * after an update (RegionUpgradePage). Every region, Berlin too, is a download. Since rv77
 * (the owner's design of 9 December 2026), from top to bottom:
 *
 *  - a small drawing of a change (two platforms, a dotted walk, "4′") beside the title
 *    "Umstiege, die stimmen" and one line of what the data is for;
 *  - one card: where the phone is with a ring (loaded, loading, not loaded), how good the data
 *    is there ("Datenlage hier: Gut", three tiles Fahrplan / Echtzeit / Bahnhöfe, the country as
 *    a whole), the box "Automatisch nachladen" (ticked when the page comes) and the fold "Welche
 *    Daten sind das?";
 *  - ticked: one line, nothing more to do. Unticked: "Selbst auswählen", the countries as tiles
 *    (the phone's own first, then by distance); a country of one region loads with a tap, one of
 *    several opens a sheet of its regions by distance.
 *
 * rv83 (the owner, 9 December 2026): the card names the region detected now with its level in plain
 * words ("Sehr gut: Echtzeit, Gleise, Umstiegswege"; RegionDetected.kt) and, with the box
 * ticked, loads it at once with a bar (the user may go on meanwhile); where none is known it
 * says so and offers "Selbst auswählen". Below the card the compact coverage map
 * (CoverageMapView.kt).
 *
 * The box is applied when the user goes on (RegionStepChoice in the setup, the screen's own
 * "Weiter" after an update): ticked switches "Automatisch laden" on (RegionPacks.chooseAutomatic).
 * A tap on a tile or in the sheet loads at once (RegionPacks.download: the user's own, so it may
 * finish off screen). The rules: data/RegionSetup.kt; what loads by itself: RegionPackPolicy.kt.
 */

/**
 * The box "Automatisch nachladen" as the setup's own "Weiter" applies it ([leave]): in the setup
 * the step has no button of its own. Written by the page while it is composed, read when the
 * setup leaves it.
 */
internal class RegionStepChoice {
    private var seen = false
    private var automatic = true

    // Applied once per visit: the setup's "Weiter" applies at once, the pager settling on the next page again.
    private var left = false

    /** The step is the settled page (again): its next way on applies what is ticked then. */
    fun arrived() {
        left = false
    }

    fun show(automatic: Boolean) {
        seen = true
        this.automatic = automatic
    }

    /** The setup goes on from the step: the box switches "Automatisch laden" on or off. */
    fun leave() {
        if (left) return
        left = true
        when (regionStepLeave(seen, automatic)) {
            RegionStepLeave.Automatic -> RegionPacks.chooseAutomatic(true)
            RegionStepLeave.Manual -> RegionPacks.chooseAutomatic(false)
            RegionStepLeave.Nothing -> Unit
        }
    }
}

/**
 * In the setup: the box of the step "Deine Region" is applied when the pager settles on a later
 * page after it (a swipe on); the setup's "Weiter" applies it at once (RegionStepChoice.leave).
 * "Überspringen" closes the setup without it, as every other step's defaults.
 */
@Composable
internal fun ApplyRegionStepOnLeave(pager: PagerState, steps: List<SetupStep>, choice: RegionStepChoice) {
    val current by rememberUpdatedState(steps)
    LaunchedEffect(pager, choice) {
        var last = pager.settledPage
        if (current.getOrNull(last) == SetupStep.Region) choice.arrived()
        snapshotFlow { pager.settledPage }.collect { now ->
            if (now != last) {
                if (now > last && current.getOrNull(last) == SetupStep.Region) choice.leave()
                if (current.getOrNull(now) == SetupStep.Region) choice.arrived()
            }
            last = now
        }
    }
}

/**
 * The page; [active] while it is the settled page of the setup (or its own screen is open).
 * [step]: in the setup, whose "Weiter" applies the box; the card then has no buttons. Without
 * it (the screen after an update, [upgrade]: one line more on what changed) the card ends with
 * "Später" (applies nothing, and stops a download the page started by itself) and "Weiter"
 * (applies the box); both go on with [onLater].
 */
@Composable
internal fun SetupRegionContent(active: Boolean, onLater: () -> Unit, upgrade: Boolean = false, step: RegionStepChoice? = null) {
    val context = LocalContext.current
    // The list of the host, once the page is on screen: what opening the page "Regionen" does.
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        RegionPacks.init(context)
        // Where the phone is: the one position of the regions (RegionPosition), as the start page has it.
        RegionPosition.read(context)?.let { RegionPacks.setPosition(it) }
        RegionPacks.refreshManifest()
        // rv89: looked at again while the page is on screen: before, it was read once when the page
        // opened, and a fix that came later (or the permission, given on the step before) was never seen.
        // Only while the app is on screen (rv89 review): the step stays composed in the background.
        AppVisibility.visible.collectLatest { visible ->
            while (visible) {
                delay(RegionPosition.LOOK_MILLIS)
                RegionPosition.read(context)?.let { RegionPacks.setPosition(it) }
            }
        }
    }
    val state by RegionPacks.state.collectAsState()
    var auto by rememberSaveable { mutableStateOf(true) }
    // rv83: "Selbst auswählen" where no region is known: the countries come while the box stays as it is.
    var choose by rememberSaveable { mutableStateOf(false) }
    if (step != null) SideEffect { step.show(automatic = auto) }
    // rv83: with "Automatisch" ticked the region detected now loads at once, with its bar on the
    // card; the user may go on meanwhile (a download the user started: it may finish off screen).
    var started by rememberSaveable { mutableStateOf("") }
    val here = setupHere(state.here, state.hereByPosition, state.here?.let { state.job(it.id) })
    val canLoadHere = here.id?.let { state.canLoad(it) } == true
    LaunchedEffect(here.state, here.id, auto, active, canLoadHere) {
        val id = here.id ?: return@LaunchedEffect
        if (setupLoadsHere(here, auto, active, canLoadHere, started.split(' ').toSet())) {
            started = (started.split(' ').filter { it.isNotEmpty() } + id).joinToString(" ")
            RegionPacks.download(id)
        }
    }
    // rv83 review: on the screen after an update "Später" (and Back) applies nothing: what the
    // page started loading by itself stops again (laterCancels). In the setup there is no "Später".
    val later = {
        laterCancels(started.split(' ').filter { it.isNotEmpty() }.toSet(), RegionPacks.state.value.jobs).forEach { RegionPacks.cancel(it) }
        onLater()
    }
    BackHandler(enabled = step == null, onBack = later)
    SetupCard(
        title = "",
        text = "",
        bottom = if (step != null) null else { ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.rv69_setup_region_later),
                    color = AppColors.Blue,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .testTag(UiTags.SETUP_REGION_LATER)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = later)
                        .defaultMinSize(minHeight = 44.dp)
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                )
                Box(modifier = Modifier.weight(1f))
                PrimaryButton(
                    text = stringResource(R.string.setup_next),
                    onClick = {
                        RegionPacks.chooseAutomatic(auto)
                        onLater()
                    },
                    modifier = Modifier.testTag(UiTags.SETUP_REGION_AUTO_GO),
                    minHeight = 48.dp,
                )
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth().testTag(UiTags.SETUP_REGION), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            RegionHeader()
            if (upgrade) Text(text = stringResource(R.string.rv69_region_upgrade_lead), color = AppColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp)
            StatusCard(state = state, auto = auto, onAuto = { auto = it }, onChoose = { choose = true })
            CoverageMapCard(state = state, compact = true)
            SettingReveal(visible = auto && !choose) {
                Text(
                    text = stringResource(R.string.rv77_auto_done),
                    color = AppColors.Muted,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(horizontal = 4.dp).testTag(UiTags.SETUP_REGION_DONE),
                )
            }
            SettingReveal(visible = !auto || choose) {
                ManualPick(state)
            }
        }
    }
}

/** The drawing and the title with its one line. */
@Composable
private fun RegionHeader() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        ChangeArt(modifier = Modifier.size(width = 76.dp, height = 58.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.rv77_region_title),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 22.sp,
                lineHeight = 26.sp,
                modifier = Modifier.semantics { heading() },
            )
            Text(text = stringResource(R.string.rv77_region_text), color = AppColors.Muted, fontSize = 14.sp, lineHeight = 19.sp)
        }
    }
}

/** Two platforms, the dotted walk between them and its minutes: a picture only, silent to TalkBack. */
@Composable
private fun ChangeArt(modifier: Modifier) {
    val platform = AppColors.Muted.copy(alpha = 0.28f)
    val edge = AppColors.Muted.copy(alpha = 0.55f)
    val walk = AppColors.Blue
    Box(modifier = modifier.clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val corner = CornerRadius(3.dp.toPx())
            val thick = h * 0.15f
            // The lower platform on the left, the upper one on the right, each with its track edge.
            drawRoundRect(platform, Offset(0f, h * 0.68f), Size(w * 0.46f, thick), corner)
            drawLine(edge, Offset(0f, h * 0.68f + thick + 3.dp.toPx()), Offset(w * 0.46f, h * 0.68f + thick + 3.dp.toPx()), 1.5.dp.toPx(), StrokeCap.Round)
            drawRoundRect(platform, Offset(w * 0.54f, h * 0.12f), Size(w * 0.46f, thick), corner)
            drawLine(edge, Offset(w * 0.54f, h * 0.12f - 3.dp.toPx()), Offset(w, h * 0.12f - 3.dp.toPx()), 1.5.dp.toPx(), StrokeCap.Round)
            val start = Offset(w * 0.2f, h * 0.68f + thick / 2)
            val end = Offset(w * 0.8f, h * 0.12f + thick / 2)
            val path = Path().apply {
                moveTo(start.x, start.y)
                cubicTo(w * 0.5f, start.y, w * 0.5f, end.y, end.x, end.y)
            }
            val dot = 3.dp.toPx()
            drawPath(path, walk, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 2 * dot), 0f)))
            drawCircle(walk, radius = dot, center = start)
            drawCircle(walk, radius = dot, center = end)
        }
        Text(
            text = "4′",
            color = AppColors.Ink,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(AppColors.Chip).padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}

/** The card: where the phone is, how good the data is there, the box and the fold. */
@Composable
private fun StatusCard(state: RegionPacks.State, auto: Boolean, onAuto: (Boolean) -> Unit, onChoose: () -> Unit) {
    val row = state.here?.takeIf { state.hereByPosition }
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(AppColors.Card).padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // rv83: the region detected now, its level in plain words, its download with a bar.
        DetectedRegion(state, tag = UiTags.SETUP_REGION_STATUS, continueNote = true, onChoose = onChoose)
        if (row != null) Quality(row, state)
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(AppColors.Chip))
        AutoBox(auto, onAuto)
        WhatFold()
    }
}

/**
 * The ring of a pack: full with a tick where it is loaded, filling while it loads, an arrow
 * down where it can be loaded, a quiet empty ring otherwise. A picture: the words beside it say it.
 */
@Composable
internal fun PackRing(state: SetupHereState, fraction: Float, size: androidx.compose.ui.unit.Dp) {
    val blue = AppColors.Blue
    val track = AppColors.Chip
    val muted = AppColors.Muted
    val on = AppColors.OnBlue
    // rv130: the ring glides to each new fraction as the bar does (see PackProgressBar); with animations off it jumps.
    val glide by androidx.compose.animation.core.animateFloatAsState(
        targetValue = fraction,
        animationSpec = if (rememberAnimationsOn()) androidx.compose.animation.core.tween(PACK_PROGRESS_GLIDE_MS) else androidx.compose.animation.core.snap(),
        label = "packRing",
    )
    Canvas(modifier = Modifier.size(size).clearAndSetSemantics { }) {
        val stroke = (this.size.minDimension * 0.09f).coerceAtLeast(2.dp.toPx())
        val inset = stroke / 2
        val box = Size(this.size.width - stroke, this.size.height - stroke)
        when (state) {
            SetupHereState.Loaded -> {
                drawCircle(blue)
                tick(on, stroke)
            }
            SetupHereState.Loading -> {
                drawCircle(track, radius = (this.size.minDimension - stroke) / 2, style = Stroke(stroke))
                drawArc(blue, -90f, 360f * glide.coerceIn(0.04f, 1f), false, Offset(inset, inset), box, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            SetupHereState.NotLoaded -> {
                drawCircle(track, radius = (this.size.minDimension - stroke) / 2, style = Stroke(stroke))
                arrowDown(blue, stroke)
            }
            else -> drawCircle(track, radius = (this.size.minDimension - stroke) / 2, style = Stroke(stroke))
        }
        if (state == SetupHereState.Unknown) arrowDown(muted.copy(alpha = 0.6f), stroke)
    }
}

private fun DrawScope.tick(color: Color, stroke: Float) {
    val w = size.width
    val h = size.height
    val path = Path().apply {
        moveTo(w * 0.3f, h * 0.52f)
        lineTo(w * 0.44f, h * 0.66f)
        lineTo(w * 0.71f, h * 0.38f)
    }
    drawPath(path, color, style = Stroke(stroke * 1.1f, cap = StrokeCap.Round))
}

private fun DrawScope.arrowDown(color: Color, stroke: Float) {
    val w = size.width
    val h = size.height
    drawLine(color, Offset(w / 2, h * 0.3f), Offset(w / 2, h * 0.66f), stroke, StrokeCap.Round)
    drawLine(color, Offset(w * 0.36f, h * 0.53f), Offset(w / 2, h * 0.67f), stroke, StrokeCap.Round)
    drawLine(color, Offset(w * 0.64f, h * 0.53f), Offset(w / 2, h * 0.67f), stroke, StrokeCap.Round)
}

/** "Datenlage hier: Gut", the three tiles, and the country as a whole where it has more regions. */
@Composable
private fun Quality(row: RegionRow, state: RegionPacks.State) {
    val context = LocalContext.current
    val german = AppLanguage.code == "de"
    val country = remember(state.rows, state.coverage, row.country, german) {
        if (row.country.isEmpty()) {
            null
        } else {
            regionCountries(state.rows.filter { it.country == row.country }, state.coverage, RegionPacks::countryDisplayName, german).firstOrNull()
        }
    }
    val ownNames = remember(row.id) {
        if (row.id in OWN_SOURCE_REGIONS) AppPrefs(context).sourceChoice.inUse.filter { it.family == DataSource.Bvg }.map { backendName(context, it) } else emptyList()
    }
    Column(modifier = Modifier.fillMaxWidth().testTag(UiTags.SETUP_REGION_QUALITY), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QualityTile(stringResource(R.string.rv77_tile_timetable), timetableWord(row.quality.timetable), Modifier.weight(1f))
            QualityTile(
                stringResource(R.string.rv77_tile_realtime),
                realtimeWord(realtimeTile(row.id in OWN_SOURCE_REGIONS, ownNames, row.coverage ?: state.coverage.of(row.country), wholeCountry = country?.single == true)),
                Modifier.weight(1f),
            )
            QualityTile(stringResource(R.string.rv77_tile_stations), stationsWord(row, state), Modifier.weight(1f))
        }
        if (country != null && !country.single) {
            Text(
                text = stringResource(R.string.rv77_country_total, country.name(AppLanguage.code), countryVerdictText(country)),
                color = AppColors.Muted,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
    }
}

/** A tile: what it is about in small muted letters, then the word. Read as one by TalkBack. */
@Composable
private fun QualityTile(label: String, value: String, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(AppColors.Chip)
            .semantics(mergeDescendants = true) { }
            .defaultMinSize(minHeight = 52.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(text = label, color = AppColors.Muted, fontSize = 11.sp, lineHeight = 14.sp)
        Text(text = value, color = AppColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 3)
    }
}

@Composable
private fun timetableWord(support: Support?): String = stringResource(
    when (support) {
        Support.Yes -> R.string.rv77_tt_full
        Support.Partly -> R.string.rv77_tt_partly
        Support.No -> R.string.rv77_tt_none
        null -> R.string.rv77_unknown
    },
)

@Composable
private fun realtimeWord(tile: RealtimeTile): String = when (tile) {
    is RealtimeTile.Names -> tile.names.joinToString(", ").let { if (tile.more) stringResource(R.string.rv77_rt_more, it) else it }
    RealtimeTile.All -> stringResource(R.string.rv77_rt_all)
    RealtimeTile.Some -> stringResource(R.string.rv77_rt_some)
    RealtimeTile.None -> stringResource(R.string.rv77_rt_none)
    RealtimeTile.Unknown -> stringResource(R.string.rv77_unknown)
}

/**
 * What the pack of [row] holds, in short words ("Wege, Aufzüge, Ausgänge, Gleise"): from the
 * counts of the manifest where it has them, else the kinds of its files (packParts); "keine"
 * where the region has no pack at all.
 */
@Composable
private fun stationsWord(row: RegionRow, state: RegionPacks.State): String {
    val pack = state.manifest?.region(row.id)
    val contents = when {
        row.pack == RegionPackState.BuiltIn -> PackContents(stations = true, walks = true, boarding = true)
        pack != null -> PackContents.of(row.id, pack.files.map { it.name })
        // On the phone, or in the app (a bundled pack): without the host's list (offline, no host) it is still there.
        else -> state.installed.firstOrNull { it.id == row.id }?.let { PackContents.of(row.id, it.files) }
            ?: state.bundled.firstOrNull { it.id == row.id }?.contents
    } ?: return stringResource(R.string.rv77_st_none)
    val parts = packParts(contents, pack?.stationCounts).parts
    if (parts.isEmpty()) return stringResource(R.string.rv77_st_none)
    val order = listOf(PackPart.Walks, PackPart.Lifts, PackPart.Entrances, PackPart.Platforms)
    val words = order.filter { it in parts }.map { part ->
        stringResource(
            when (part) {
                PackPart.Walks -> R.string.rv77_st_walks
                PackPart.Lifts -> R.string.rv77_st_lifts
                PackPart.Entrances -> R.string.rv77_st_exits
                PackPart.Platforms -> R.string.rv77_st_platforms
            },
        )
    }
    return words.joinToString(", ").replaceFirstChar { it.uppercase() }
}

/**
 * "Automatisch nachladen": on when the page comes. rv99regions: a switch at the end, as the same
 * setting on the page "Regionen & Daten" and every on/off setting of the setup (SetupSwitch);
 * check boxes stay for picking regions from a list (the sheet of a country).
 */
@Composable
private fun AutoBox(auto: Boolean, onAuto: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .testTag(UiTags.SETUP_REGION_AUTO)
            .toggleable(value = auto, role = Role.Switch, onValueChange = onAuto)
            .padding(start = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = stringResource(R.string.rv77_auto_title), color = AppColors.Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(text = stringResource(R.string.rv77_auto_text), color = AppColors.Muted, fontSize = 13.sp, lineHeight = 17.sp)
        }
        Switch(checked = auto, onCheckedChange = null, modifier = Modifier.minimumInteractiveComponentSize())
    }
}

/** "Welche Daten sind das?": four lines with a small drawing each, and where the data comes from. */
@Composable
private fun WhatFold() {
    var open by rememberSaveable { mutableStateOf(false) }
    val folded = stringResource(if (open) R.string.r61_unfolded else R.string.r61_folded)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .testTag(UiTags.SETUP_REGION_WHAT)
                .clickable(role = Role.Button) { open = !open }
                .semantics { stateDescription = folded }
                .defaultMinSize(minHeight = 44.dp)
                .padding(start = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = stringResource(R.string.rv77_what_title), color = AppColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            FoldArrow(open)
        }
        SettingReveal(visible = open) {
            Column(modifier = Modifier.fillMaxWidth().testTag(UiTags.SETUP_REGION_WHAT_LIST).padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                WhatLine(PackPart.Platforms, R.string.rv77_what_platforms, R.string.rv77_what_platforms_text)
                WhatLine(PackPart.Entrances, R.string.rv77_what_exits, R.string.rv77_what_exits_text)
                WhatLine(PackPart.Lifts, R.string.rv77_what_lifts, R.string.rv77_what_lifts_text)
                WhatLine(PackPart.Walks, R.string.rv77_what_walks, R.string.rv77_what_walks_text)
                Text(text = stringResource(R.string.rv77_what_note), color = AppColors.Muted, fontSize = 11.sp, lineHeight = 15.sp)
            }
        }
    }
}

@Composable
private fun WhatLine(part: PackPart, title: Int, text: Int) {
    Row(modifier = Modifier.semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PartIcon(part)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = stringResource(title), color = AppColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 17.sp)
            Text(text = stringResource(text), color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

/** A small line drawing of a kind of station data; silent to TalkBack (its title says it). */
@Composable
private fun PartIcon(part: PackPart) {
    val color = AppColors.Blue
    Canvas(modifier = Modifier.padding(top = 1.dp).size(22.dp).clearAndSetSemantics { }) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        val line = Stroke(stroke, cap = StrokeCap.Round)
        when (part) {
            PackPart.Platforms -> {
                drawRoundRect(color, Offset(w * 0.1f, h * 0.22f), Size(w * 0.8f, h * 0.2f), CornerRadius(2.dp.toPx()), style = line)
                drawLine(color, Offset(w * 0.1f, h * 0.62f), Offset(w * 0.9f, h * 0.62f), stroke, StrokeCap.Round)
                drawLine(color, Offset(w * 0.1f, h * 0.8f), Offset(w * 0.9f, h * 0.8f), stroke, StrokeCap.Round)
            }
            PackPart.Entrances -> {
                drawRoundRect(color, Offset(w * 0.14f, h * 0.12f), Size(w * 0.42f, h * 0.76f), CornerRadius(2.dp.toPx()), style = line)
                drawLine(color, Offset(w * 0.5f, h * 0.5f), Offset(w * 0.92f, h * 0.5f), stroke, StrokeCap.Round)
                drawLine(color, Offset(w * 0.78f, h * 0.36f), Offset(w * 0.92f, h * 0.5f), stroke, StrokeCap.Round)
                drawLine(color, Offset(w * 0.78f, h * 0.64f), Offset(w * 0.92f, h * 0.5f), stroke, StrokeCap.Round)
            }
            PackPart.Lifts -> {
                drawRoundRect(color, Offset(w * 0.18f, h * 0.1f), Size(w * 0.64f, h * 0.8f), CornerRadius(3.dp.toPx()), style = line)
                val up = Path().apply {
                    moveTo(w * 0.5f, h * 0.24f)
                    lineTo(w * 0.36f, h * 0.42f)
                    lineTo(w * 0.64f, h * 0.42f)
                    close()
                }
                val down = Path().apply {
                    moveTo(w * 0.5f, h * 0.76f)
                    lineTo(w * 0.36f, h * 0.58f)
                    lineTo(w * 0.64f, h * 0.58f)
                    close()
                }
                drawPath(up, color)
                drawPath(down, color)
            }
            PackPart.Walks -> {
                val path = Path().apply {
                    moveTo(w * 0.12f, h * 0.8f)
                    cubicTo(w * 0.5f, h * 0.8f, w * 0.5f, h * 0.2f, w * 0.88f, h * 0.2f)
                }
                drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 3.5.dp.toPx()), 0f)))
                drawCircle(color, radius = 2.5.dp.toPx(), center = Offset(w * 0.12f, h * 0.8f))
                drawCircle(color, radius = 2.5.dp.toPx(), center = Offset(w * 0.88f, h * 0.2f))
            }
        }
    }
}

// The countries shown before "Alle N Länder".
private const val FIRST_COUNTRIES = 6

/**
 * "Selbst auswählen": the countries with packs as tiles, two by two, the phone's own first and
 * then by distance; "Alle N Länder" shows the rest. A country of one region loads with a tap
 * (a tap on a loaded one asks to remove it); one of several opens its sheet.
 */
@Composable
private fun ManualPick(state: RegionPacks.State) {
    val german = AppLanguage.code == "de"
    // The phone's own country: where it is, never a place only searched; without a position the language's country.
    val own = state.here?.takeIf { state.hereByPosition }?.country?.takeIf { it.isNotEmpty() } ?: Locale.getDefault().country
    val countries = remember(state.rows, state.coverage, german, own, state.hereId, state.hereByPosition) {
        val collator = Collator.getInstance(if (german) Locale.GERMAN else Locale.ENGLISH).apply { strength = Collator.PRIMARY }
        countriesByNearness(regionCountries(setupPickable(state.rows), state.coverage, RegionPacks::countryDisplayName, german, null, collator), own, RegionPacks::distanceKm)
    }
    var all by rememberSaveable { mutableStateOf(false) }
    // rv130: the search of "Regionen & Daten" (RegionSearchField, countriesMatching) above the tiles too.
    var query by rememberSaveable { mutableStateOf("") }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var remove by rememberSaveable { mutableStateOf<String?>(null) }
    Column(modifier = Modifier.fillMaxWidth().padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(text = stringResource(R.string.rv77_pick_title), color = AppColors.Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.semantics { heading() })
        when {
            countries.isEmpty() && state.manifestLoading -> Text(text = stringResource(R.string.rv69_setup_region_waiting), color = AppColors.Muted, fontSize = 13.sp)
            countries.isEmpty() -> Text(text = stringResource(R.string.r53_regions_not_reachable), color = AppColors.Muted, fontSize = 13.sp)
        }
        if (countries.size > FIRST_COUNTRIES) RegionSearchField(value = query, onChange = { query = it })
        val shown = setupCountriesShown(countries, query, all, FIRST_COUNTRIES)
        if (shown.isEmpty() && query.isNotBlank()) RegionSearchNothing(query)
        Column(modifier = Modifier.fillMaxWidth().testTag(UiTags.SETUP_REGION_GRID), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            shown.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { country ->
                        CountryTileView(country, state, Modifier.weight(1f)) {
                            val single = country.regions.singleOrNull()
                            when {
                                single == null -> sheet = country.code
                                single.pack == RegionPackState.Installed || single.pack == RegionPackState.UpdateAvailable -> remove = single.id
                                state.job(single.id) != null -> Unit
                                state.canLoad(single.id) -> RegionPacks.download(single.id)
                            }
                        }
                    }
                    if (pair.size == 1) Box(modifier = Modifier.weight(1f))
                }
            }
        }
        // While a query filters the tiles they are all shown that it finds: no "Alle N Länder" then.
        if (countries.size > FIRST_COUNTRIES && query.isBlank()) {
            Text(
                text = if (all) stringResource(R.string.rv77_fewer_countries) else stringResource(R.string.rv77_all_countries, countries.size),
                color = AppColors.Blue,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                modifier = Modifier
                    .testTag(UiTags.SETUP_REGION_ALL_COUNTRIES)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { all = !all }
                    .defaultMinSize(minHeight = 44.dp)
                    .padding(horizontal = 4.dp, vertical = 12.dp),
            )
        }
    }
    sheet?.let { code ->
        val country = countries.firstOrNull { it.code == code }
        if (country == null) sheet = null else CountrySheet(country, state, onRemove = { remove = it }, onDismiss = { sheet = null })
    }
    remove?.let { id ->
        RemoveDialog(name = RegionPacks.displayName(id), onRemove = {
            RegionPacks.delete(id)
            remove = null
        }, onKeep = { remove = null })
    }
}

/** A country tile: its name, its verdict, and how many regions it has or how much is loaded; a small ring in its corner. */
@Composable
private fun CountryTileView(country: RegionCountry, state: RegionPacks.State, modifier: Modifier, onTap: () -> Unit) {
    val tile = countryTile(country) { state.job(it) != null }
    val single = country.regions.singleOrNull()
    val line = when {
        single != null && tile.loading -> stringResource(R.string.rv77_tile_loading)
        single != null && tile.loaded > 0 -> stringResource(R.string.rv77_tile_loaded)
        single != null -> stringResource(R.string.rv70_mb, packMb(single.bytes))
        tile.loaded > 0 -> stringResource(R.string.rv77_tile_loaded_of, tile.loaded, tile.regions)
        else -> stringResource(R.string.r61_country_regions, tile.regions)
    }
    val job = single?.let { state.job(it.id) }
    val ring = when {
        tile.loading -> SetupHereState.Loading
        tile.loaded == tile.regions -> SetupHereState.Loaded
        else -> null
    }
    val fraction = job?.let { if (it.total > 0) it.loaded.toFloat() / it.total else 0f } ?: 0f
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Card)
            .testTag(UiTags.setupRegionCountry(country.code.ifEmpty { country.regions.first().id }))
            .clickable(role = Role.Button, onClick = onTap)
            .semantics { stateDescription = line }
            .defaultMinSize(minHeight = 72.dp)
            .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = country.name(AppLanguage.code), color = AppColors.Ink, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2)
            Text(text = countryVerdictText(country), color = verdictColor(country.verdict), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 15.sp)
            Text(text = line, color = AppColors.Muted, fontSize = 12.sp, lineHeight = 15.sp)
        }
        if (ring != null) PackRing(ring, fraction, 20.dp)
    }
}

/** Asked before a loaded region goes. */
@Composable
internal fun RemoveDialog(name: String, onRemove: () -> Unit, onKeep: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeep,
        title = { Text(text = stringResource(R.string.rv77_remove_title, name)) },
        text = { Text(text = stringResource(R.string.rv77_remove_text)) },
        confirmButton = {
            TextButton(onClick = onRemove, modifier = Modifier.testTag(UiTags.SETUP_REGION_REMOVE_YES)) { Text(text = stringResource(R.string.rv77_remove_yes)) }
        },
        dismissButton = { TextButton(onClick = onKeep) { Text(text = stringResource(R.string.r53_pack_keep)) } },
    )
}

/**
 * The sheet of a country of several regions: its name, how many and how big together, a close
 * button; the regions by distance from the phone ("Du bist hier" first), each with a box, its
 * verdict and what is missing, its state (a bar while it loads) and size; rv97: "Alle Regionen"
 * as a box with three states above the list, "Fertig" at the bottom.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CountrySheet(country: RegionCountry, state: RegionPacks.State, onRemove: (String) -> Unit, onDismiss: () -> Unit) {
    val hereId = state.here?.takeIf { state.hereByPosition }?.id
    // rv105world: worked out once per change, not in every recomposition while a pack loads.
    val position = RegionPacks.positionNow()
    val rows = remember(country.regions, hereId, position) { regionsByNearness(country.regions, hereId, RegionPacks::distanceKm) }
    val measured = remember(rows, position) { rows.any { RegionPacks.distanceKm(it.id) != null } }
    val together = remember(country.regions, state.manifest) { country.regions.sumOf { state.manifest?.region(it.id)?.downloadBytes ?: it.bytes } }
    val all = allRegions(country.regions, state::canLoad) { id -> state.job(id)?.let { it.state != PackJobState.Failed } == true }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AppColors.PlainGround,
        contentColor = AppColors.Ink,
    ) {
        CompositionLocalProvider(LocalBackdrop provides null) {
            // rv105world: a lazy list: a country of many regions (the United States: 51) composes only those in view.
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    // A sheet is a window of its own: its tags are told to UI tests here.
                    .uiTagsAsIds()
                    .testTag(UiTags.SETUP_REGION_SHEET)
                    .padding(start = 16.dp, end = 16.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "head") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(text = country.name(AppLanguage.code), fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, modifier = Modifier.semantics { heading() })
                        Text(text = stringResource(R.string.rv77_sheet_sub, country.regions.size, packMb(together)), color = AppColors.Muted, fontSize = 13.sp)
                    }
                    RoundButton(
                        glyph = Glyph.Close,
                        description = stringResource(R.string.rv77_sheet_close),
                        onClick = onDismiss,
                        modifier = Modifier.testTag(UiTags.SETUP_REGION_SHEET_CLOSE),
                        size = 44.dp,
                        solid = true,
                    )
                }
                }
                item(key = "all") { AllRegionsRow(all, if (all.load.isNotEmpty()) all.bytes else together) }
                item(key = "label") {
                Text(
                    text = stringResource(if (measured) R.string.rv77_sheet_near else R.string.rv77_sheet_regions),
                    color = AppColors.Muted,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                )
                }
                items(rows, key = { it.id }) { row ->
                    SheetRow(row, state, here = row.id == hereId) {
                        val job = state.job(row.id)
                        when {
                            row.pack == RegionPackState.Installed || row.pack == RegionPackState.UpdateAvailable -> onRemove(row.id)
                            job != null && job.state != PackJobState.Failed -> RegionPacks.cancel(row.id)
                            state.canLoad(row.id) -> RegionPacks.download(row.id)
                        }
                    }
                }
                item(key = "done") {
                Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    PrimaryButton(text = stringResource(R.string.rv77_sheet_done), onClick = onDismiss, modifier = Modifier.testTag(UiTags.SETUP_REGION_SHEET_DONE), minHeight = 48.dp)
                }
                }
            }
        }
    }
}

/**
 * rv97: the row "Alle Regionen" at the top of a country's sheet, above the regions: a box with
 * three states (none, some, all ticked). A tap ticks the regions still missing (they load at
 * once, as a tap on their own rows would) or, ticked through, cancels the downloads running;
 * what is on the phone stays. [bytes]: what ticking loads, or the country's size.
 */
@Composable
private fun AllRegionsRow(all: AllRegions, bytes: Long) {
    val box = when (all.box) {
        AllBox.Off -> ToggleableState.Off
        AllBox.Some -> ToggleableState.Indeterminate
        AllBox.On -> ToggleableState.On
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Card)
            .testTag(UiTags.SETUP_REGION_SHEET_ALL)
            .triStateToggleable(state = box, enabled = all.enabled, role = Role.Checkbox) {
                if (all.load.isNotEmpty()) all.load.forEach { RegionPacks.download(it) } else all.cancel.forEach { RegionPacks.cancel(it) }
            }
            .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TriStateCheckbox(state = box, onClick = null, enabled = all.enabled, modifier = Modifier.minimumInteractiveComponentSize())
        Text(
            text = stringResource(R.string.rv97_sheet_all_regions, packMb(bytes)),
            color = AppColors.Ink,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f).padding(vertical = 6.dp),
        )
    }
}

/** A region in the sheet: its box, name ("Du bist hier"), verdict with what is missing, state and size. */
@Composable
private fun SheetRow(row: RegionRow, state: RegionPacks.State, here: Boolean, onToggle: () -> Unit) {
    val job = state.job(row.id)
    val loaded = row.pack == RegionPackState.Installed || row.pack == RegionPackState.UpdateAvailable
    val running = job != null && job.state != PackJobState.Failed
    val side = when {
        loaded -> stringResource(R.string.rv77_tile_loaded)
        job?.state == PackJobState.Failed -> packStatus(row, job).first
        running -> stringResource(R.string.rv77_tile_loading)
        row.bytes > 0 -> stringResource(R.string.rv70_mb, packMb(row.bytes))
        else -> ""
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Card)
            .testTag(UiTags.setupRegionPick(row.id))
            .toggleable(value = loaded || running, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = if (running) 10.dp else 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Checkbox(checked = loaded || running, onCheckedChange = null, modifier = Modifier.minimumInteractiveComponentSize())
            Column(modifier = Modifier.weight(1f).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = row.name(AppLanguage.code), color = AppColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f, fill = false))
                    if (here) {
                        Text(
                            text = stringResource(R.string.rv77_sheet_here),
                            color = AppColors.Ink,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(AppColors.Chip).padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(text = verdictLine(row, state.canLoad(row.id)), color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
            if (side.isNotEmpty()) Text(text = side, color = if (job?.state == PackJobState.Failed) AppColors.DelayRed else AppColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp).widthIn(max = 110.dp), maxLines = 2)
        }
        job?.takeIf { running }?.let { loading -> PackProgressBar(loading, Modifier.fillMaxWidth().padding(start = 12.dp)) }
    }
}
