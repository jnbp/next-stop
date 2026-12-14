package io.github.jnbp.nextstop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.NoticeAcks
import io.github.jnbp.nextstop.data.Warning
import io.github.jnbp.nextstop.data.acknowledgedWarnings
import io.github.jnbp.nextstop.data.alertingWarnings
import io.github.jnbp.nextstop.data.quietWarnings
import io.github.jnbp.nextstop.ui.theme.AppColors
import kotlinx.coroutines.delay

/*
 * rv120: the notices of a journey on its page, and what goes with taking note of one (see
 * data/NoticeAcks.kt): the row of those that raise the warning sign, each with "Ausblenden"
 * when unfolded; right after hiding, "Ausgeblendet · Rückgängig" for a few seconds; the quiet
 * row about lifts; and the quiet line "1 ausgeblendete Meldung", which unfolds the hidden ones
 * with "Wieder anzeigen". Cancellations and platform changes are the journey's own live state,
 * not notices: they are shown elsewhere and cannot be hidden.
 */

/** How long "Ausgeblendet · Rückgängig" stays after a notice was hidden. */
private const val UNDO_MILLIS = 6_000L

/**
 * The notices of [journey] at the head of its page (emitted into the page's column): those that
 * raise the sign (each can be hidden), the quiet ones, and the line of those hidden.
 */
@Composable
fun JourneyNotices(journey: Journey, stepFree: Boolean) {
    val context = LocalContext.current
    // Read here, so the page follows a hiding (or showing again) at once.
    val acks = NoticeAcks.acks
    // rv130: the walkthrough's made-up notice (see NoticeDrill), null in the app.
    val drill = NoticeDrill.notice
    val all = if (drill == null) journey.warnings else journey.warnings + drill
    val alerting = remember(journey, stepFree, acks, drill) { alertingWarnings(all, stepFree) }
    // rv149: none at all where notices about lifts are not wanted (see accessNoticesShown).
    val shown = rememberAccessNoticesShown()
    val quiet = remember(journey, stepFree, acks, drill, shown) { quietWarnings(all, stepFree, shown = shown) }
    val hidden = remember(journey, acks, drill) { acknowledgedWarnings(all) }
    var undo by remember(journey.id) { mutableStateOf<Warning?>(null) }
    // rv160: one calm row; the notices of rides are told at their rides (see LegNoticeUi.kt),
    // where one hidden says "Ausgeblendet · Rückgängig" itself.
    NoticeSummaryRow(journey.legs, alerting, onHide = { warning ->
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
    QuietNotices(quiet)
    HiddenNotices(hidden, onShow = { NoticeAcks.show(context, it) })
}

/** "Ausgeblendet · Rückgängig": a calm row right after hiding [key]; gone after [UNDO_MILLIS] ([onOver]). */
@Composable
fun NoticeUndoRow(key: Any, onUndo: () -> Unit, onOver: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(key) {
        delay(UNDO_MILLIS)
        onOver()
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag(UiTags.NOTICE_UNDO)
            .clip(RoundedCornerShape(18.dp))
            .background(AppColors.Chip)
            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.rv120_notice_hidden),
            color = AppColors.Muted,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        NoticeActionLink(stringResource(R.string.undo), tag = null, onClick = onUndo, color = AppColors.Blue, fontSize = 13)
    }
}

/**
 * The notices hidden on this journey: one quiet line "1 ausgeblendete Meldung" without the sign;
 * a tap unfolds them, each with "Wieder anzeigen". Nothing where none is hidden.
 */
@Composable
fun HiddenNotices(warnings: List<Warning>, onShow: (Warning) -> Unit, modifier: Modifier = Modifier) {
    if (warnings.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val animate = rememberAnimationsOn()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(UiTags.NOTICES_HIDDEN)
            .clip(RoundedCornerShape(18.dp))
            .background(AppColors.Chip)
            .clickable { open = !open }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = pluralStringResource(R.plurals.rv120_notices_hidden, warnings.size, warnings.size),
                color = AppColors.Muted,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Chevron(open = open)
        }
        AnimatedVisibility(
            visible = open,
            enter = if (animate) expandVertically(Motion.settle()) + fadeIn(Motion.fadeIn()) else EnterTransition.None,
            exit = if (animate) shrinkVertically(Motion.settle()) + fadeOut(Motion.fadeOut()) else ExitTransition.None,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                warnings.forEach { warning ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = linkedText(warning.summary.ifEmpty { warning.text }, AppColors.Blue),
                            color = AppColors.Ink,
                            fontSize = 13.sp,
                        )
                        if (warning.summary.isNotEmpty() && warning.text.isNotEmpty()) {
                            Text(text = linkedText(warning.text, AppColors.Blue), color = AppColors.Muted, fontSize = 13.sp)
                        }
                        NoticeActionLink(stringResource(R.string.rv120_notice_show_again), UiTags.NOTICE_SHOW_AGAIN, onClick = { onShow(warning) })
                    }
                }
                Text(
                    text = stringResource(R.string.rv120_notices_hidden_note_journey),
                    color = AppColors.Muted,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
        }
    }
}

/** A quiet action under a notice ("Ausblenden", "Wieder anzeigen"): small words, no button frame; lined up with the text above. */
@Composable
fun NoticeActionLink(text: String, tag: String?, onClick: () -> Unit, color: Color = AppColors.Muted, fontSize: Int = 12) {
    Text(
        text = text,
        color = color,
        fontWeight = FontWeight.SemiBold,
        fontSize = fontSize.sp,
        maxLines = 1,
        modifier = Modifier
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .offset(x = (-6).dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
    )
}
