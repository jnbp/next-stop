package io.github.jnbp.nextstop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.Keyword
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.LegNoticePlan
import io.github.jnbp.nextstop.data.NoticeAcks
import io.github.jnbp.nextstop.data.NoticeGroupLabel
import io.github.jnbp.nextstop.data.NoticeKeyword
import io.github.jnbp.nextstop.data.NoticeLabel
import io.github.jnbp.nextstop.data.Warning
import io.github.jnbp.nextstop.data.noticeGroupLabel
import io.github.jnbp.nextstop.data.noticeHideable
import io.github.jnbp.nextstop.data.noticeKeyword
import io.github.jnbp.nextstop.ui.theme.AppColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * rv160: the notices of a journey at its rides (see data/LegNotices.kt). The page that shows
 * the rides (the detail in the Live-Fahrt look, the calm Live-Fahrt) provides a [LegNoticeHost];
 * the summary row at the top leads to the first ride with a notice, each ride with one carries a
 * small flag that unfolds its text under the head of the ride. Without a host (the classic
 * views) every notice is told at the top, the summary row unfolding them in place.
 */

/** How long a ride glows after the summary row led to it. */
private const val FLASH_MILLIS = 650L

/** The open notices and the glow of a page with rides; one per journey. */
@Stable
class LegNoticeState {
    /** The rides whose notice text is unfolded, by leg index. */
    val open = mutableStateListOf<Int>()

    /** The ride that glows for a moment after the summary row led to it; null while none does. */
    var flash by mutableStateOf<Int?>(null)

    /** The notice just hidden at a ride, for "Ausgeblendet · Rückgängig" there; null while none is. */
    var undo by mutableStateOf<Warning?>(null)

    /** The ride [undo] was hidden at. */
    var undoLeg by mutableStateOf<Int?>(null)

    /**
     * Set by a page whose rows are not all composed (a lazy list): scrolls so the ride [legIndex]
     * is in view. Null: the rides are reached by their [anchors].
     */
    var scrollTo: (suspend (Int) -> Unit)? = null

    internal val anchors = HashMap<Int, BringIntoViewRequester>()

    fun toggle(home: Int) {
        if (home in open) open.remove(home) else open.add(home)
    }
}

/** What a page with rides gives its rows: the [plan] of its notices, their [state], and how to lead to one. */
@Stable
class LegNoticeHost(val plan: LegNoticePlan, val state: LegNoticeState, private val scope: CoroutineScope, private val animate: Boolean) {
    /** Unfolds the notice told at the ride [home] and brings that ride into view, glowing for a moment. */
    fun jump(home: Int) {
        if (home !in state.open) state.open.add(home)
        if (animate) state.flash = home
        scope.launch {
            val scroll = state.scrollTo
            if (scroll != null) scroll(home) else state.anchors[home]?.bringIntoView()
            if (animate) {
                delay(FLASH_MILLIS)
                if (state.flash == home) state.flash = null
            }
        }
    }
}

/** The host of the page the rows are on; null where the page tells every notice at the top. */
val LocalLegNotices = compositionLocalOf<LegNoticeHost?> { null }

/** The host for a page of [legs] with the notices [shownNotices] (those to show, see alertingWarnings), kept per [key]. */
@Composable
fun rememberLegNoticeHost(key: Any, legs: List<Leg>, shownNotices: List<Warning>): LegNoticeHost {
    val state = remember(key) { LegNoticeState() }
    val scope = rememberCoroutineScope()
    val animate = rememberAnimationsOn()
    val plan = remember(legs, shownNotices) { io.github.jnbp.nextstop.data.planLegNotices(legs, shownNotices) }
    return remember(plan, state, scope, animate) { LegNoticeHost(plan, state, scope, animate) }
}

/** The word of a [NoticeLabel] on a flag: "Störung" or "Hinweis". */
@Composable
private fun flagWord(label: NoticeLabel): String =
    stringResource(if (label == NoticeLabel.Disruption) R.string.rv160_flag_disruption else R.string.rv160_flag_notice)

/** "1 Störung", "2 Störungen", "1 Hinweis", "3 Hinweise": all disruptions, else notices (mixed ones too). */
@Composable
fun noticeCountText(notices: List<Warning>): String {
    val n = notices.size
    return if (noticeGroupLabel(notices) == NoticeGroupLabel.Disruptions) {
        pluralStringResource(R.plurals.rv160_disruptions, n, n)
    } else {
        pluralStringResource(R.plurals.rv160_notices, n, n)
    }
}

/** The keyword of a notice in words of the app's language (see noticeKeyword). */
@Composable
fun keywordText(warning: Warning): String = when (val keyword = noticeKeyword(warning)) {
    is Keyword.Words -> keyword.words
    is Keyword.Known -> stringResource(
        when (keyword.keyword) {
            NoticeKeyword.Replacement -> R.string.rv160_kw_replacement
            NoticeKeyword.Cancellations -> R.string.rv160_kw_cancellations
            NoticeKeyword.Detour -> R.string.rv160_kw_detour
            NoticeKeyword.Closure -> R.string.rv160_kw_closure
            NoticeKeyword.Delays -> R.string.rv160_kw_delays
            NoticeKeyword.Construction -> R.string.rv160_kw_construction
            NoticeKeyword.Emergency -> R.string.rv160_kw_emergency
            NoticeKeyword.Strike -> R.string.rv160_kw_strike
            NoticeKeyword.Lift -> R.string.rv160_kw_lift
        },
    )
}

/**
 * The calm summary row at the top of a journey: "⚠ 1 Störung [S3] · Verspätungen ›". With a
 * host and only notices at rides, a tap leads to the first of them; otherwise it unfolds in place
 * the notices of no ride (each with "Ausblenden" where [onHide] is given) and, for those at rides,
 * one line each that leads there. Without a host every notice unfolds here in full.
 */
@Composable
fun NoticeSummaryRow(
    legs: List<Leg>,
    notices: List<Warning>,
    modifier: Modifier = Modifier,
    onHide: ((Warning) -> Unit)? = null,
) {
    if (notices.isEmpty()) return
    val host = LocalLegNotices.current
    val plan = host?.plan?.takeIf { it.all.toSet() == notices.toSet() }
    val atRides = plan?.atRides.orEmpty()
    val general = if (plan == null) notices else plan.general
    val jumpOnly = plan != null && general.isEmpty() && atRides.isNotEmpty()
    var open by remember { mutableStateOf(false) }
    val animate = rememberAnimationsOn()
    // The lines of the rides with a notice, each once, in the order of the journey.
    val lineLegs = plan?.home?.keys?.sorted()?.mapNotNull { legs.getOrNull(it) }?.distinctBy { it.line to it.product }.orEmpty()
    val first = notices.first()
    val jumpLabel = stringResource(R.string.rv160_summary_jump)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(UiTags.NOTICE_SUMMARY)
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Chip)
            .clickable(
                role = Role.Button,
                onClickLabel = if (jumpOnly) jumpLabel else null,
            ) {
                if (jumpOnly) plan?.firstHome?.let { host?.jump(it) } else open = !open
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WarningMark(size = 15.dp)
            Text(
                text = noticeCountText(notices),
                color = AppColors.Ink,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                maxLines = 1,
                softWrap = false,
            )
            // At most two lines, so the row never runs out of room on a narrow phone.
            lineLegs.take(2).forEach { CompactLineChip(it) }
            Text(
                text = "· " + keywordText(first),
                color = AppColors.Muted,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (jumpOnly) {
                Text(text = "›", color = AppColors.Muted, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            } else {
                Chevron(open = open)
            }
        }
        AnimatedVisibility(
            visible = open && !jumpOnly,
            enter = if (animate) expandVertically(Motion.settle()) + fadeIn(Motion.fadeIn()) else EnterTransition.None,
            exit = if (animate) shrinkVertically(Motion.settle()) + fadeOut(Motion.fadeOut()) else ExitTransition.None,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                general.forEach { NoticeTextBlock(it, onHide) }
                plan?.home?.keys?.sorted()?.forEach { home ->
                    val leg = legs.getOrNull(home) ?: return@forEach
                    val told = plan.home.getValue(home)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClickLabel = jumpLabel) { host?.jump(home) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CompactLineChip(leg)
                        Text(
                            text = keywordText(told.first()),
                            color = AppColors.Ink,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(text = "›", color = AppColors.Muted, fontSize = 16.sp)
                    }
                }
            }
        }
    }
}

/** One notice in full: what it is about, its text, its own words where translated, and "Ausblenden". */
@Composable
internal fun NoticeTextBlock(warning: Warning, onHide: ((Warning) -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = linkedText(warning.summary.ifEmpty { warning.text }, AppColors.Blue),
            color = AppColors.Ink,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
        )
        if (warning.summary.isNotEmpty() && warning.text.isNotEmpty()) {
            Text(text = linkedText(warning.text, AppColors.Blue), color = AppColors.Muted, fontSize = 13.sp)
        }
        warning.original?.let { OriginalNoticeText(it) }
        if (onHide != null && noticeHideable(warning)) {
            NoticeActionLink(stringResource(R.string.rv120_notice_hide), UiTags.NOTICE_HIDE, onClick = { onHide(warning) })
        }
    }
}

/**
 * The small flag at the end of the head of the ride [legIndex]: "⚠ Störung" or "⚠ Hinweis".
 * At the ride where the text is told it unfolds and folds it; at a later ride that carries the
 * same notice it leads to that ride. Nothing where the ride has no notice or no host is there.
 */
@Composable
fun LegNoticeFlag(legIndex: Int, modifier: Modifier = Modifier) {
    val host = LocalLegNotices.current ?: return
    val target = host.plan.flags[legIndex] ?: return
    val label = host.plan.flagLabel(legIndex) ?: return
    val own = target == legIndex
    Row(
        modifier = modifier
            .testTag(UiTags.LEG_NOTICE_FLAG)
            .clip(RoundedCornerShape(10.dp))
            .background(AppColors.AmberContainer)
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(if (own) R.string.rv160_flag_open else R.string.rv160_flag_jump),
            ) { if (own) host.state.toggle(legIndex) else host.jump(target) }
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        WarningMark(size = 12.dp)
        Text(
            text = flagWord(label),
            color = AppColors.AmberInk,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** The text of the notices told at the ride [legIndex], under its head while unfolded (see [LegNoticeFlag]). */
@Composable
fun LegNoticeBody(legIndex: Int, modifier: Modifier = Modifier) {
    val host = LocalLegNotices.current ?: return
    val context = LocalContext.current
    // Right after hiding here: "Ausgeblendet · Rückgängig" where the notice was, not at the top out of sight.
    val undoHere = host.state.undo?.takeIf { host.state.undoLeg == legIndex }
    if (undoHere != null) {
        NoticeUndoRow(
            key = undoHere,
            onUndo = {
                NoticeAcks.show(context, undoHere)
                host.state.undo = null
                host.state.undoLeg = null
            },
            onOver = {
                if (host.state.undo == undoHere) {
                    host.state.undo = null
                    host.state.undoLeg = null
                }
            },
            modifier = Modifier.padding(top = 6.dp),
        )
    }
    val notices = host.plan.home[legIndex] ?: return
    val animate = rememberAnimationsOn()
    AnimatedVisibility(
        visible = legIndex in host.state.open,
        enter = if (animate) expandVertically(Motion.settle()) + fadeIn(Motion.fadeIn()) else EnterTransition.None,
        exit = if (animate) shrinkVertically(Motion.settle()) + fadeOut(Motion.fadeOut()) else ExitTransition.None,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .testTag(UiTags.LEG_NOTICE_BODY)
                .clip(RoundedCornerShape(14.dp))
                .background(AppColors.WarningContainer)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            notices.forEach { warning ->
                NoticeTextBlock(warning) { hidden ->
                    NoticeAcks.hide(context, hidden)
                    host.state.undo = hidden
                    host.state.undoLeg = legIndex
                }
            }
        }
    }
}

/** Marks the ride [legIndex] as the place the summary row leads to (pages whose rows are all composed). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.legNoticeAnchor(legIndex: Int): Modifier {
    val host = LocalLegNotices.current ?: return this
    if (legIndex !in host.plan.home) return this
    val requester = remember { BringIntoViewRequester() }
    DisposableEffect(host.state, legIndex, requester) {
        host.state.anchors[legIndex] = requester
        onDispose { if (host.state.anchors[legIndex] === requester) host.state.anchors.remove(legIndex) }
    }
    return this.bringIntoViewRequester(requester)
}

/** A short orange ring around the ride [legIndex] after the summary row led to it (none without animations). */
@Composable
fun Modifier.legNoticeGlow(legIndex: Int, shape: Shape, width: Dp = 2.dp): Modifier {
    val host = LocalLegNotices.current ?: return this
    val animate = rememberAnimationsOn()
    val glow by animateFloatAsState(
        targetValue = if (host.state.flash == legIndex) 1f else 0f,
        animationSpec = if (animate) tween(durationMillis = 220) else snap(),
        label = "legNoticeGlow",
    )
    return if (glow <= 0f) this else this.border(width, AppColors.Warning.copy(alpha = glow), shape)
}

/**
 * The notices at the top of the Live-Fahrt: the summary row (see [NoticeSummaryRow]), with
 * "Ausblenden" and, right after hiding here, "Ausgeblendet · Rückgängig" (one hidden at a ride says so there).
 */
@Composable
fun CompanionNotices(legs: List<Leg>, warnings: List<Warning>) {
    val context = LocalContext.current
    val host = LocalLegNotices.current
    var undo by remember { mutableStateOf<Warning?>(null) }
    NoticeSummaryRow(legs, warnings, onHide = { warning ->
        NoticeAcks.hide(context, warning)
        undo = warning
    })
    undo?.let { warning ->
        NoticeUndoRow(
            key = warning,
            onUndo = {
                NoticeAcks.show(context, warning)
                undo = null
            },
            onOver = { undo = null },
        )
    }
}
