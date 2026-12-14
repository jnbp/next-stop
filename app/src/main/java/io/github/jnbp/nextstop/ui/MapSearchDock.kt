package io.github.jnbp.nextstop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.theme.AppColors

/*
 * The search of the map tab (rv109): docked at the bottom, above the tab bar, where the thumb
 * is. While something tapped on the map has a card or sheet at the bottom (a stop, a pinned
 * place, a disruption) it goes to the top, so the card never covers it, and comes back down
 * when the card closes: it slides out at one edge and in at the other. A tap opens the search
 * (see SearchPanel), whose field is at the bottom too, its results growing upwards.
 */

/** Where the search field of the map tab starts, from the top, while it is at the top. */
internal val MAP_SEARCH_TOP = 8.dp

/** The "my location" button, the map buttons and the location note of the map tab while the search is at the top: below it. */
internal val MAP_BUTTONS_TOP = MAP_SEARCH_TOP + SEARCH_FIELD_HEIGHT + 8.dp

// The room between the docked search and what lies above it (the "my location" button, the hint of the vehicles).
private val MAP_SEARCH_ABOVE_GAP = 8.dp

/**
 * Whether the search of the map tab goes to the top: while a card or sheet at the bottom shows
 * what was tapped on the map ([stopCard] a stop, [placeCard] a pinned place, [noticeSheet] a
 * disruption), else it stays docked at the bottom.
 */
fun mapSearchAtTop(stopCard: Boolean, placeCard: Boolean, noticeSheet: Boolean): Boolean =
    stopCard || placeCard || noticeSheet

/**
 * The lower edge of the free map on the map tab, in pixels from the top of the screen, with
 * [bars] the top of the tab bar: above the docked search while it is at the bottom ([dockedTop]
 * its top edge, NaN while it is not docked there), else [bars].
 */
fun mapTabBottomEdge(bars: Float, dockedTop: Float, gapPx: Float): Float =
    if (dockedTop.isNaN()) bars else minOf(bars, dockedTop - gapPx)

/** What the docked search tells the controls around it. Main thread only. */
object MapSearchDock {
    /** The top edge of the search docked at the bottom, in pixels from the top of the screen; NaN while it is not there. */
    var dockedTop by mutableFloatStateOf(Float.NaN)
        internal set

    /** True while the search of the map tab is at the top (a card is open). */
    var atTop by mutableStateOf(false)
        internal set

    /** How far a snackbar at the bottom goes up to stand above the docked search: nothing while it is not docked. */
    val snackbarLift: Dp get() = if (dockedTop.isNaN()) 0.dp else SEARCH_FIELD_HEIGHT + MAP_SEARCH_ABOVE_GAP

    /** [bars] as the lower edge of the free map on the map tab, the docked search taken off (see mapTabBottomEdge). */
    fun bottomEdge(bars: Float, density: Float): Float = mapTabBottomEdge(bars, dockedTop, MAP_SEARCH_ABOVE_GAP.value * density)
}

/**
 * The search of the map tab, at the bottom above [bottomInset] or, with [atTop], at the top.
 * [shown] says whether it is there at all; [label] is the name of the place it found while
 * that is marked (see MapSearchPill).
 */
@Composable
internal fun BoxScope.MapSearchDockUi(
    shown: Boolean,
    atTop: Boolean,
    bottomInset: Dp,
    label: String?,
    onOpen: () -> Unit,
    onClear: () -> Unit,
    onPlaced: (Float) -> Unit,
) {
    val animate = rememberAnimationsOn()
    SideEffect { MapSearchDock.atTop = shown && atTop }
    DisposableEffect(Unit) {
        onDispose {
            MapSearchDock.dockedTop = Float.NaN
            MapSearchDock.atTop = false
        }
    }
    val enter: (Boolean) -> EnterTransition = { fromTop ->
        if (!animate) {
            EnterTransition.None
        } else {
            fadeIn(tween(200)) + slideInVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) {
                if (fromTop) -it / 2 else it / 2
            }
        }
    }
    val exit: (Boolean) -> ExitTransition = { toTop ->
        if (!animate) ExitTransition.None else fadeOut(tween(140)) + slideOutVertically(tween(160)) { if (toTop) -it / 2 else it / 2 }
    }
    AnimatedVisibility(
        visible = shown && atTop,
        enter = enter(true),
        exit = exit(true),
        modifier = Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .padding(start = SEARCH_FIELD_INSET, top = MAP_SEARCH_TOP, end = SEARCH_FIELD_INSET),
    ) {
        MapSearchPill(label = label, onOpen = onOpen, onClear = onClear, onPlaced = onPlaced)
    }
    val docked = shown && !atTop
    // Where the docked search rests, measured by an empty box of its size at its place (the
    // pill itself slides): the controls above it keep clear of it.
    if (docked) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(bottom = bottomInset)
                .height(SEARCH_FIELD_HEIGHT)
                .onGloballyPositioned { MapSearchDock.dockedTop = it.positionInRoot().y },
        )
    } else {
        SideEffect { MapSearchDock.dockedTop = Float.NaN }
    }
    AnimatedVisibility(
        visible = docked,
        enter = enter(false),
        exit = exit(false),
        modifier = Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .padding(start = SEARCH_FIELD_INSET, end = SEARCH_FIELD_INSET, bottom = bottomInset),
    ) {
        MapSearchPill(
            label = label,
            onOpen = onOpen,
            onClear = onClear,
            onPlaced = onPlaced,
        )
    }
}

/** How far from the top the map buttons of the map tab and the start page stand: below the search while it is at the top. */
@Composable
internal fun mapButtonsTop(onMapTab: Boolean): Dp {
    val target = when {
        !onMapTab -> 64.dp
        MapSearchDock.atTop -> MAP_BUTTONS_TOP
        else -> MAP_SEARCH_TOP
    }
    val animate = rememberAnimationsOn()
    val top by animateDpAsState(
        target,
        if (animate) spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow) else snap(),
        label = "mapButtonsTop",
    )
    return top
}

/**
 * The search of the map tab: a glass pill with the search sign in a soft round chip and the
 * hint, or the name of the place it found while that is marked, with a ✕ to let go of it. A
 * tap opens the search (see SearchPanel); [onPlaced] tells where the pill sits, for the
 * search field to spring from there.
 */
@Composable
private fun MapSearchPill(
    label: String?,
    onOpen: () -> Unit,
    onClear: () -> Unit,
    onPlaced: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hint = stringResource(R.string.map_search_hint)
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(UiTags.MAP_SEARCH)
            .onGloballyPositioned { onPlaced(it.positionInRoot().y) },
        shape = RoundedCornerShape(SEARCH_FIELD_CORNER),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = hint, onClick = onOpen)
                // Always as tall as the "Where to?" field: heightIn holds in every layout.
                .heightIn(min = SEARCH_FIELD_HEIGHT)
                .padding(start = 12.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The search sign in a soft round chip, as the round buttons of the map.
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(AppColors.Chip, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                GlyphIcon(Glyph.Search, color = AppColors.Ink, size = 20.dp)
            }
            AnimatedContent(
                targetState = label,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                modifier = Modifier.weight(1f),
                label = "mapSearchLabel",
            ) { shown ->
                Text(
                    text = shown ?: hint,
                    color = if (shown == null) AppColors.Muted else AppColors.Ink,
                    fontWeight = if (shown == null) FontWeight.Medium else FontWeight.SemiBold,
                    fontSize = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AnimatedVisibility(
                visible = label != null,
                enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.6f),
                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.6f),
            ) {
                RoundButton(
                    glyph = Glyph.Close,
                    description = stringResource(R.string.map_search_clear),
                    onClick = onClear,
                    size = 36.dp,
                    solid = true,
                )
            }
            // Keeps the pill as high as with the ✕ when there is none.
            if (label == null) Spacer(modifier = Modifier.height(36.dp))
        }
    }
}
