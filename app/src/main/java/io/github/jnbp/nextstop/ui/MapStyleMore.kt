package io.github.jnbp.nextstop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.theme.AppColors
import io.github.jnbp.nextstop.ui.theme.Appearance
import io.github.jnbp.nextstop.ui.theme.MapStyleChoice

/*
 * "Weitere Stile": the two further map styles (dark blue and 3D, see MORE_MAP_STYLES) under
 * the four main ones, in the setup and in the map settings. Kept apart from the four, so the
 * main choice stays as it is.
 */

/**
 * A quiet link "Weitere Stile" that unfolds the further styles as options like the four above
 * ([previewHeight], [gap] as there); unfolded from the start where one of them is chosen.
 */
@Composable
internal fun MoreMapStyles(previewHeight: Dp, gap: Dp) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(Appearance.mapStyle in MORE_MAP_STYLES) }
    val turn by animateFloatAsState(
        if (open) 180f else 0f,
        spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
        label = "moreMapStylesTurn",
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button) { open = !open }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.r34map_style_more),
                color = AppColors.Blue,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
            )
            Canvas(modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = turn }) { chevronDown(AppColors.Blue) }
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = gap)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                MORE_MAP_STYLES.forEach { style ->
                    val picked = Appearance.mapStyle == style
                    val reveal = rememberReveal(picked)
                    VisualOption(
                        label = stringResource(moreMapStyleLabel(style)),
                        selected = picked,
                        onClick = { Appearance.changeMapStyle(context, style) },
                        modifier = Modifier.weight(1f),
                        previewHeight = previewHeight,
                    ) { mapStyleSketch(style, reveal.value) }
                }
            }
        }
    }
}

/**
 * "Erweitert" under the styles while "Automatisch" is chosen: which light and which dark style
 * it switches between, unfolding and folding like "Weitere Stile". Plain choices, no previews.
 */
@Composable
internal fun AutoMapStyleChoices(gap: Dp) {
    val context = LocalContext.current
    AnimatedVisibility(
        visible = Appearance.mapStyle == MapStyleChoice.Auto,
        enter = expandVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
        exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = gap),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            Text(
                text = stringResource(R.string.r36autostyle_advanced),
                color = AppColors.Blue,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
            )
            Text(text = stringResource(R.string.r36autostyle_text), color = AppColors.Muted, fontSize = 13.sp)
            AutoMapStyleRow(
                title = stringResource(R.string.r36autostyle_light),
                styles = AUTO_LIGHT_MAP_STYLES,
                selected = resolveMapStyle(MapStyleChoice.Auto, false, Appearance.mapStyleAutoLight),
                onSelect = { Appearance.changeMapStyleAutoLight(context, it) },
            )
            AutoMapStyleRow(
                title = stringResource(R.string.r36autostyle_dark),
                styles = AUTO_DARK_MAP_STYLES,
                selected = resolveMapStyle(MapStyleChoice.Auto, true, autoDark = Appearance.mapStyleAutoDark),
                onSelect = { Appearance.changeMapStyleAutoDark(context, it) },
            )
        }
    }
}

/** One side of "Automatisch": its [title] over a choice among [styles]. */
@Composable
private fun AutoMapStyleRow(
    title: String,
    styles: List<MapStyleChoice>,
    selected: MapStyleChoice,
    onSelect: (MapStyleChoice) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = title, color = AppColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        SegmentedToggle(
            labels = styles.map { stringResource(mapStyleLabel(it)) },
            selected = styles.indexOf(selected).coerceAtLeast(0),
            onSelect = { index -> onSelect(styles[index]) },
        )
    }
}

/** The name of any map style. */
private fun mapStyleLabel(style: MapStyleChoice): Int = when (style) {
    MapStyleChoice.Light -> R.string.map_style_light
    MapStyleChoice.Colorful -> R.string.map_style_colorful
    MapStyleChoice.Dark -> R.string.map_style_dark
    MapStyleChoice.Auto -> R.string.map_style_auto
    MapStyleChoice.Fiord -> R.string.r34map_style_fiord
    MapStyleChoice.ThreeD -> R.string.r34map_style_3d
}

/** The name of a further map style. */
private fun moreMapStyleLabel(style: MapStyleChoice): Int = when (style) {
    MapStyleChoice.ThreeD -> R.string.r34map_style_3d
    else -> R.string.r34map_style_fiord
}

/** A small chevron pointing down, in [color]. */
private fun DrawScope.chevronDown(color: Color) {
    val path = Path().apply {
        moveTo(size.width * 0.25f, size.height * 0.38f)
        lineTo(size.width * 0.5f, size.height * 0.63f)
        lineTo(size.width * 0.75f, size.height * 0.38f)
    }
    drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

// The houses of the 3D sketch as shares of it: left, foot, width, height; the farther first.
private val SKETCH_BUILDINGS = listOf(
    floatArrayOf(0.2f, 0.34f, 0.1f, 0.16f),
    floatArrayOf(0.06f, 0.6f, 0.14f, 0.3f),
    floatArrayOf(0.53f, 0.62f, 0.12f, 0.22f),
)

// The faces of the houses, in the colour of Liberty's 3D buildings: lit roof, front, side in shade.
private val BUILDING_TOP = Color(0xFFE4E0D9)
private val BUILDING_FRONT = Color(0xFFCFC8BE)
private val BUILDING_SIDE = Color(0xFFB8B0A5)

/**
 * The houses of the 3D map in its little sketch: blocks seen at a slant, rising as the style is
 * picked ([reveal], 0 to 1).
 */
internal fun DrawScope.mapSketchBuildings(reveal: Float) {
    val rise = reveal.coerceIn(0f, 1f)
    val depth = size.height * 0.08f
    SKETCH_BUILDINGS.forEach { house ->
        val left = size.width * house[0]
        val foot = size.height * house[1]
        val width = size.width * house[2]
        val top = foot - size.height * house[3] * rise
        val side = Path().apply {
            moveTo(left + width, foot)
            lineTo(left + width + depth, foot - depth)
            lineTo(left + width + depth, top - depth)
            lineTo(left + width, top)
            close()
        }
        drawPath(side, BUILDING_SIDE)
        drawRect(BUILDING_FRONT, topLeft = Offset(left, top), size = Size(width, foot - top))
        val roof = Path().apply {
            moveTo(left, top)
            lineTo(left + depth, top - depth)
            lineTo(left + width + depth, top - depth)
            lineTo(left + width, top)
            close()
        }
        drawPath(roof, BUILDING_TOP)
    }
}
