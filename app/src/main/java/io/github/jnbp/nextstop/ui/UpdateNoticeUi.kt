package io.github.jnbp.nextstop.ui

import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.update.UpdateNotice
import io.github.jnbp.nextstop.update.UpdateNotices
import io.github.jnbp.nextstop.update.dismissUpdateNotice
import io.github.jnbp.nextstop.update.StoreBuild
import io.github.jnbp.nextstop.ui.theme.AppColors

/*
 * rv145: the calm notice of a newer version over the app (see update/UpdateState.kt): a small
 * glass card at the top, below the status bar, with "Später" and one action. GitHub build:
 * "Neue Version verfügbar", "Ansehen" opens the release page in the browser (nothing is
 * downloaded). Play build: after Google Play has downloaded a flexible update, "Update geladen",
 * "Neu starten" lets Play install it. No sound, no vibration, no notification in the system bar;
 * "Später" puts it away (an available version for good, a downloaded update until the next start).
 */

/** The notice, if there is one; drawn by MainActivity over the app's page (not over the setup). */
@Composable
internal fun UpdateNoticeHost() {
    val notice = UpdateNotices.shown
    val context = LocalContext.current
    val animate = rememberAnimationsOn()
    // The last notice stays drawn while it fades out.
    var last by remember { mutableStateOf<UpdateNotice?>(null) }
    if (notice != null) last = notice
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            visible = notice != null,
            enter = if (animate) fadeIn(Motion.fadeIn()) else EnterTransition.None,
            exit = if (animate) fadeOut(Motion.fadeOut()) else ExitTransition.None,
        ) {
            val shown = last ?: return@AnimatedVisibility
            UpdateNoticeCard(
                notice = shown,
                onLater = { dismissUpdateNotice(context, shown) },
                onAction = {
                    val activity = context as? ComponentActivity
                    if (activity != null) StoreBuild.updates.act(activity, shown)
                },
            )
        }
    }
}

@Composable
private fun UpdateNoticeCard(notice: UpdateNotice, onLater: () -> Unit, onAction: () -> Unit) {
    val (title, text, action) = when (notice) {
        is UpdateNotice.Available -> Triple(
            stringResource(R.string.update_notice_title),
            stringResource(R.string.update_notice_version, notice.release.version),
            stringResource(R.string.update_notice_open),
        )
        UpdateNotice.Downloaded -> Triple(
            stringResource(R.string.update_ready_title),
            stringResource(R.string.update_ready_text),
            stringResource(R.string.update_ready_restart),
        )
    }
    GlassSurface(
        modifier = Modifier
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .testTag(UiTags.UPDATE_NOTICE),
        shape = RoundedCornerShape(24.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, color = AppColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
                Text(text = text, color = AppColors.Muted, fontSize = 13.sp, maxLines = 2)
            }
            NoticeButton(stringResource(R.string.update_notice_later), AppColors.Muted, UiTags.UPDATE_NOTICE_LATER, onLater)
            NoticeButton(action, AppColors.Blue, UiTags.UPDATE_NOTICE_ACTION, onAction)
        }
    }
}

@Composable
private fun NoticeButton(label: String, color: androidx.compose.ui.graphics.Color, tag: String, onClick: () -> Unit) {
    Text(
        text = label,
        color = color,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}
