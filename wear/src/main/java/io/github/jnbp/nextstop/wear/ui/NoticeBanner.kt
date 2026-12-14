package io.github.jnbp.nextstop.wear.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.RunNotice
import kotlinx.coroutines.delay

/*
 * The disruption notices at the top of a departure board (r32wear): the red banner slides open
 * when the first notice comes and closes when the last one has gone; a tap unfolds the notices
 * in full below it, each as an item of the list (so a long text scrolls like any row), and a
 * tap again folds them away. Everything at once in ambient mode and with animations off.
 */

// How long the banner and the notices below it take to open or close.
private const val NOTICE_MILLIS = 260

// The ground and ink of the banner, as DisruptionBanner (a dark red with light text).
private val NOTICE_GROUND = Color(0xFF3A1A1A)
private val NOTICE_INK = Color(0xFFFFE1DE)

/** What the banner of a board shows and whether it is unfolded; see [rememberNoticeBanner]. */
@Stable
class NoticeBannerState {
    /** The notices in the list: kept a moment after they have gone, so the banner can close. */
    var listed by mutableStateOf<List<RunNotice>>(emptyList())
        internal set

    /** Whether the banner is (or opens) on screen. */
    var shown by mutableStateOf(false)
        internal set

    /** Whether the notices are unfolded below the banner. */
    var expanded by mutableStateOf(false)
        internal set

    /** Whether the items of the unfolded notices are in the list (a moment longer, while they fold away). */
    var bodies by mutableStateOf(false)
        internal set

    // Whether the banner and the unfolded notices have been on screen: an item that comes back
    // into view (scrolled away and back) is simply there, not opened again.
    internal var headSeen = false
    internal var bodiesSeen = false

    /** True when a tap shows more than the banner itself: a text, or more than one notice. */
    val unfolds: Boolean get() = listed.size > 1 || listed.any { it.body.isNotEmpty() }

    fun toggle() {
        if (!unfolds) return
        expanded = !expanded
        if (expanded) bodies = true
    }
}

/** The banner state of a board with [notices], following them with its open and close animation ([animate]). */
@Composable
fun rememberNoticeBanner(notices: List<RunNotice>, animate: Boolean): NoticeBannerState {
    val state = remember { NoticeBannerState() }
    LaunchedEffect(notices, animate) {
        if (notices.isNotEmpty()) {
            state.listed = notices
            state.shown = true
            if (!state.unfolds) state.expanded = false
        } else if (state.listed.isNotEmpty()) {
            state.shown = false
            state.expanded = false
            if (animate) delay(NOTICE_MILLIS.toLong())
            state.listed = emptyList()
            state.bodies = false
            state.headSeen = false
            state.bodiesSeen = false
        }
    }
    val expanded = state.expanded
    LaunchedEffect(expanded, animate) {
        if (!expanded && state.bodies) {
            if (animate) delay(NOTICE_MILLIS.toLong())
            if (!state.expanded) {
                state.bodies = false
                state.bodiesSeen = false
            }
        }
    }
    return state
}

/**
 * The items of the banner of [state]: the banner (key "notice-banner"), then while unfolded
 * each notice with its headline and text (keys "notice|0", "notice|1", ...).
 */
fun ScalingLazyListScope.noticeItems(state: NoticeBannerState, ambient: Boolean) {
    val notices = state.listed
    if (notices.isEmpty()) return
    item(key = "notice-banner") { NoticeBannerHead(state, ambient) }
    if (state.bodies) {
        notices.forEachIndexed { index, notice ->
            item(key = "notice|$index") {
                // The headline of a single notice is the banner's; more notices show each their own.
                NoticeBody(notice, withTitle = notices.size > 1, visible = state.expanded && state.shown, startsShown = state.bodiesSeen, ambient = ambient)
                SideEffect { if (state.expanded) state.bodiesSeen = true }
            }
        }
    }
}

/**
 * A part of a list that opens downwards and closes upwards as [visible] changes (r32wear);
 * already there when it [startsShown] (an item scrolled back into view). At once in [ambient]
 * mode and with animations off.
 */
@Composable
internal fun WatchUnfold(visible: Boolean, startsShown: Boolean, ambient: Boolean, content: @Composable () -> Unit) {
    val animate = !ambient && rememberWatchAnimationsOn()
    val transition = remember { MutableTransitionState(startsShown || !animate) }
    transition.targetState = visible
    AnimatedVisibility(
        visibleState = transition,
        enter = if (animate) {
            expandVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow), expandFrom = Alignment.Top) + fadeIn(tween(NOTICE_MILLIS))
        } else {
            EnterTransition.None
        },
        exit = if (animate) {
            shrinkVertically(tween(NOTICE_MILLIS), shrinkTowards = Alignment.Top) + fadeOut(tween(NOTICE_MILLIS / 2))
        } else {
            ExitTransition.None
        },
        label = "noticeUnfold",
    ) { content() }
}

@Composable
private fun NoticeBannerHead(state: NoticeBannerState, ambient: Boolean) {
    val notices = state.listed
    val first = notices.first()
    val more = notices.size - 1
    val text = if (more > 0) stringResource(R.string.r30wear_more_notices, first.headline, more) else first.headline
    val count = pluralStringResource(R.plurals.r32wear_notice_count, notices.size, notices.size)
    val expandedText = stringResource(R.string.r32wear_notice_expanded)
    val collapsedText = stringResource(R.string.r32wear_notice_collapsed)
    val actionLabel = stringResource(if (state.expanded) R.string.r32wear_notice_hide else R.string.r32wear_notice_show)
    val unfolds = state.unfolds
    val turn by animateFloatAsState(
        if (state.expanded) 180f else 0f,
        if (!ambient && rememberWatchAnimationsOn()) tween(NOTICE_MILLIS) else tween(0),
        label = "noticeChevron",
    )
    val shape = RoundedCornerShape(16.dp)
    SideEffect { if (state.shown) state.headSeen = true }
    WatchUnfold(visible = state.shown, startsShown = state.headSeen, ambient = ambient) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (ambient) Color.Transparent else NOTICE_GROUND)
                .then(if (ambient) Modifier.border(1.dp, Color.White, shape) else Modifier)
                .then(if (unfolds && !ambient) Modifier.clickable(onClickLabel = actionLabel, role = Role.Button) { state.toggle() } else Modifier)
                .semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Polite
                    if (unfolds) stateDescription = (if (state.expanded) expandedText else collapsedText) + ", " + count
                }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                painterResource(R.drawable.ic_warning),
                contentDescription = null,
                tint = if (ambient) Color.White else Brand.Late,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = text,
                color = if (ambient) Color.White else NOTICE_INK,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (unfolds) {
                Icon(
                    painterResource(R.drawable.ic_expand_more),
                    contentDescription = null,
                    tint = if (ambient) Color.White else NOTICE_INK,
                    modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = turn },
                )
            }
        }
    }
}

/** One notice in full, open, with its headline: the notices of the tile "Störungen" in full (r35stoer). */
@Composable
internal fun NoticeCard(notice: RunNotice, ambient: Boolean) {
    NoticeBody(notice, withTitle = true, visible = true, startsShown = true, ambient = ambient)
}

@Composable
private fun NoticeBody(notice: RunNotice, withTitle: Boolean, visible: Boolean, startsShown: Boolean, ambient: Boolean) {
    val shape = RoundedCornerShape(14.dp)
    WatchUnfold(visible = visible, startsShown = startsShown, ambient = ambient) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (ambient) Color.Transparent else NOTICE_GROUND.copy(alpha = 0.7f))
                .then(if (ambient) Modifier.border(1.dp, Color.White.copy(alpha = 0.7f), shape) else Modifier)
                .semantics(mergeDescendants = true) { }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (withTitle && notice.title.isNotEmpty()) {
                Text(notice.title, color = if (ambient) Color.White else NOTICE_INK, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold)
            }
            val body = notice.body.ifEmpty { if (withTitle) "" else notice.title }
            if (body.isNotEmpty()) {
                Text(body, color = if (ambient) Color.White else NOTICE_INK, fontSize = 12.sp, lineHeight = 15.sp)
            }
        }
    }
}
