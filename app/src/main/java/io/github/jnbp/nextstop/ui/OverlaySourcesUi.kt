package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.OverlayGroup
import io.github.jnbp.nextstop.data.OverlayKind
import io.github.jnbp.nextstop.data.OverlaySource
import io.github.jnbp.nextstop.data.PteSource
import io.github.jnbp.nextstop.data.RMV_OVERLAY_KEY
import io.github.jnbp.nextstop.data.RealtimeOverlays
import io.github.jnbp.nextstop.data.SourceChoice
import io.github.jnbp.nextstop.data.disabledOverlays
import io.github.jnbp.nextstop.data.official
import io.github.jnbp.nextstop.data.overlayGroups
import io.github.jnbp.nextstop.data.overlayOn
import io.github.jnbp.nextstop.data.rmvOverlayOn
import io.github.jnbp.nextstop.data.switchedOverlay
import io.github.jnbp.nextstop.ui.theme.AppColors

/*
 * Settings > Advanced: the one place "Datenquellen" with two parts. "Fahrplan und Suche" is the
 * ordered list of the backends (DataSourceGroup, unchanged); "Echtzeit" lists the realtime
 * sources on top of Transitous (see RealtimeOverlay) without an order, since the freshest
 * plausible value wins, in groups, each with a switch, a chip official or unofficial, its
 * holder and licence and links. All but gtfs.de, VBN and the EFA servers start on (see
 * OverlaySource.defaultOn); a switch takes effect at once (see RealtimeOverlays.disabled).
 */

/** The data sources of the page "Advanced": the title, then "Fahrplan und Suche" and "Echtzeit". */
@Composable
internal fun DataSourcesSection(
    choice: SourceChoice,
    onChoice: (SourceChoice) -> Unit,
    ownServer: String,
    onOwnServer: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.settings_sources),
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            modifier = Modifier.padding(start = 8.dp, top = 4.dp),
        )
        DataSourceGroup(
            choice = choice,
            onChoice = onChoice,
            ownServer = ownServer,
            onOwnServer = onOwnServer,
            label = stringResource(R.string.r30src_timetable),
        )
        RealtimeSourceGroup()
        TrainFormationGroup()
    }
}

/** The unofficial train formation of bahn.de (see TrainFormations): one switch, off by default. */
@Composable
private fun TrainFormationGroup() {
    val context = LocalContext.current
    val prefs = remember(context) { AppPrefs(context) }
    var on by remember { mutableStateOf(prefs.trainFormation) }
    SettingsGroup(label = stringResource(R.string.r35wagen_group)) {
        RealtimeRow(
            shape = groupShape(0, 0),
            title = stringResource(R.string.r35wagen_title),
            official = false,
            text = stringResource(R.string.r35wagen_setting_text),
            checked = on,
            onChange = { value ->
                on = value
                prefs.trainFormation = value
                trainFormationOn.value = value
            },
            links = listOf(stringResource(R.string.source_link_website) to TRAIN_FORMATION_PAGE),
        )
    }
}

// The page of bahn.de about train formations.
private const val TRAIN_FORMATION_PAGE = "https://www.bahn.de/service/fahrplaene/wagenreihung"

/** The realtime sources: one short line on how they combine, then each group of rows, then the note on unofficial ones. */
@Composable
private fun RealtimeSourceGroup() {
    val context = LocalContext.current
    val prefs = remember(context) { AppPrefs(context) }
    var off by remember { mutableStateOf(prefs.overlayOff) }
    var on by remember { mutableStateOf(prefs.overlayOn) }
    // The EFA servers only in builds with public-transport-enabler.
    val groups = remember { overlayGroups(efaIncluded = PteSource.INCLUDED) }
    SettingsGroup(label = stringResource(R.string.r30src_realtime)) {
        SourceNote(stringResource(R.string.r30src_realtime_text))
        groups.forEach { (group, sources) ->
            GroupLabel(stringResource(groupName(group)))
            // The EFA servers start off: say why before their switches.
            if (group == OverlayGroup.Efa) SourceNote(stringResource(R.string.r36legal2_efa_hint))
            sources.forEachIndexed { index, source ->
                OverlaySourceRow(
                    shape = groupShape(index, sources.lastIndex),
                    source = source,
                    checked = overlayOn(source, off, on),
                    onChange = { value ->
                        val (newOff, newOn) = switchedOverlay(source.key, value, off, on)
                        off = newOff
                        on = newOn
                        prefs.overlayOff = newOff
                        prefs.overlayOn = newOn
                        RealtimeOverlays.disabled = disabledOverlays(newOff, newOn)
                    },
                )
            }
        }
        // Sources that need a key of one's own (see RmvRow).
        GroupLabel(stringResource(R.string.r30src_group_own_key))
        RmvRow(
            shape = groupShape(0, 0),
            prefs = prefs,
            off = off,
            onOff = { newOff ->
                off = newOff
                prefs.overlayOff = newOff
                RealtimeOverlays.disabled = disabledOverlays(newOff, on)
            },
        )
        if (groups.any { (group, _) -> group == OverlayGroup.Efa }) SourceNote(stringResource(R.string.r30rt_overlays_note))
    }
}

/**
 * The official RMV API (HAFAS ReST) with the user's own key, kept on this device only like the
 * VBB key. Its switch stays grey until a key is entered. TODO: not asked yet; wire it as a board
 * overlay (departureBoard at the stop, like the EFA servers) once the key format and the API are
 * checked with a real key against the RMV documentation (https://www.rmv.de/hapi/).
 */
@Composable
private fun RmvRow(shape: Shape, prefs: AppPrefs, off: Set<String>, onOff: (Set<String>) -> Unit) {
    var key by remember { mutableStateOf(prefs.rmvAccessId) }
    RealtimeRow(
        shape = shape,
        title = stringResource(R.string.r30src_rmv_title),
        official = true,
        text = stringResource(R.string.r30src_rmv_text),
        checked = rmvOverlayOn(key, off),
        enabled = key.isNotBlank(),
        onChange = { value -> onOff(if (value) off - RMV_OVERLAY_KEY else off + RMV_OVERLAY_KEY) },
        links = listOf(
            stringResource(R.string.source_link_website) to RMV_OPEN_DATA_URL,
            stringResource(R.string.source_link_docs) to RMV_API_DOCS_URL,
        ),
    ) {
        SecretField(
            value = key,
            onValue = { value ->
                key = value
                prefs.rmvAccessId = value
            },
        )
    }
}

// The pages of the RMV open data: where a key is asked for, and the description of the API.
private const val RMV_OPEN_DATA_URL = "https://www.rmv.de/s/de/rmv-open-data"
private const val RMV_API_DOCS_URL = "https://www.rmv.de/hapi/"

private fun groupName(group: OverlayGroup): Int = when (group) {
    OverlayGroup.BerlinBrandenburg -> R.string.r30src_group_berlin
    OverlayGroup.OpenFeeds -> R.string.r30src_group_open
    OverlayGroup.Efa -> R.string.r30src_group_efa
    OverlayGroup.Notices -> R.string.r30src_group_notices
}

/** A muted line of explanation between the rows. */
@Composable
private fun SourceNote(text: String) {
    Text(
        text = text,
        color = AppColors.Muted,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

/** The name of a group of rows within the part "Echtzeit": smaller than the label of the part. */
@Composable
private fun GroupLabel(text: String) {
    Text(
        text = text,
        color = AppColors.Muted,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp),
    )
}

/** The small label "offiziell" or "inoffiziell" next to a source's name. */
@Composable
internal fun OfficialChip(official: Boolean) {
    Text(
        text = stringResource(if (official) R.string.r30src_official else R.string.r30src_unofficial),
        color = if (official) AppColors.Blue else AppColors.Muted,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(AppColors.Chip)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/**
 * A source of the part "Echtzeit" as a row like the other settings: its name with the chip,
 * a line of explanation, its links below, and the switch at the end ([enabled] false: greyed).
 */
@Composable
internal fun RealtimeRow(
    shape: Shape,
    title: String,
    official: Boolean,
    text: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    links: List<Pair<String, String>>,
    enabled: Boolean = true,
    content: (@Composable () -> Unit)? = null,
) {
    val ticks = rememberTicks()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AppColors.Card)
            .settingAnchor(title),
    ) {
        // The switch's row reaches to the card's edges, so all of it toggles and ripples (as SwitchRow).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = checked, enabled = enabled, role = Role.Switch) { value ->
                    ticks.toggle(value)
                    onChange(value)
                }
                .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 4.dp)
                .defaultMinSize(minHeight = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f, fill = false))
                    OfficialChip(official)
                }
                if (text.isNotEmpty()) Text(text = text, color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
            Switch(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.minimumInteractiveComponentSize())
        }
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (content != null) Column(modifier = Modifier.padding(start = 4.dp)) { content() }
            SourceLinks(links)
        }
    }
}

/** One realtime source: what it gives with holder and licence, the links to its page and licence. */
@Composable
private fun OverlaySourceRow(shape: Shape, source: OverlaySource, checked: Boolean, onChange: (Boolean) -> Unit) {
    val what = stringResource(
        when (source.kind) {
            OverlayKind.TripFeed -> R.string.r30rt_kind_trips
            OverlayKind.Siri -> R.string.r30rt_kind_siri
            OverlayKind.AlertFeed -> R.string.r30rt_kind_alerts
            OverlayKind.Efa -> R.string.r30rt_kind_efa
        },
    )
    val credit = if (source.open) {
        stringResource(R.string.r30rt_overlay_open, source.holder, source.licence)
    } else {
        stringResource(R.string.r30src_credit_efa, source.holder)
    }
    // The large feed of all Germany: off until switched on, and only over Wi-Fi.
    val volume = if (source.large) "\n" + stringResource(R.string.r30src_large_hint) else ""
    val links = buildList {
        add(stringResource(R.string.source_link_website) to source.pageUrl)
        source.licenceUrl?.let { add(stringResource(R.string.r30rt_link_licence) to it) }
    }
    RealtimeRow(
        shape = shape,
        title = source.title,
        official = source.official,
        text = "$what\n$credit$volume",
        checked = checked,
        onChange = onChange,
        links = links,
    )
}
