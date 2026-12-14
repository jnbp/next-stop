package io.github.jnbp.nextstop.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.theme.AppColors

/**
 * rv151: the overview's list or chart, switched in the options of the search (no switch of its
 * own on the page). The choice is the one stored setting `connectionsList`, shared with the
 * settings and with Plan B's "as the overview". rv154: both places show the same row
 * ([ConnectionsViewRow]), the one of the settings.
 */
object OverviewForm {
    /** The choice of the segmented toggle: chart first, list second. */
    fun index(listView: Boolean): Int = if (listView) 1 else 0

    /** The view a pick of the toggle stands for. */
    fun listPicked(index: Int): Boolean = index == 1

    const val IN_MILLIS = 240
    const val OUT_MILLIS = 120

    /** How far (as a share of its height) the list comes up from as it comes in. */
    const val LIST_RISE = 0.04f

    /** How small the chart starts as it comes in. */
    const val CHART_FROM_SCALE = 0.94f

    /**
     * The change between the two: the list rises a little and fades in, the chart grows a
     * little and fades in, the old one fades out quickly. Without animations: at once.
     */
    fun transition(toList: Boolean, animate: Boolean): ContentTransform {
        if (!animate) return EnterTransition.None togetherWith ExitTransition.None
        val enter = if (toList) {
            fadeIn(tween(IN_MILLIS)) + slideInVertically(tween(IN_MILLIS)) { height -> (height * LIST_RISE).toInt() }
        } else {
            fadeIn(tween(IN_MILLIS)) + scaleIn(tween(IN_MILLIS), initialScale = CHART_FROM_SCALE)
        }
        return enter togetherWith fadeOut(tween(OUT_MILLIS))
    }
}

/**
 * rv154: list or chart, as a row of the settings: title, text, the segmented toggle and the
 * preview. Shown in Settings › Darstellung and in the options of the overview alike.
 */
@Composable
internal fun ConnectionsViewRow(shape: Shape, listView: Boolean, onListView: (Boolean) -> Unit) {
    SettingsRow(
        shape = shape,
        title = stringResource(R.string.view_title),
        text = stringResource(R.string.view_text),
        // rv170: the same tiles as the setup (ViewChoiceTiles), tappable themselves.
        preview = { ConnectionsViewTiles(list = listView, compact = true, onPick = onListView) },
    ) {
        SegmentedToggle(
            labels = listOf(stringResource(R.string.view_chart), stringResource(R.string.view_list)),
            selected = OverviewForm.index(listView),
            onSelect = { index -> onListView(OverviewForm.listPicked(index)) },
            minHeight = 40.dp,
            ground = AppColors.Chip,
        )
    }
}
