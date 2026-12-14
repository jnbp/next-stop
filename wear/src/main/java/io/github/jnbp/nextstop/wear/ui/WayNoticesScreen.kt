package io.github.jnbp.nextstop.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.tile.WayNoticeView
import io.github.jnbp.nextstop.wear.tile.wayNoticeDetails
import io.github.jnbp.nextstop.wear.tile.wayNoticeView

/*
 * "Details" of the tile "Störungen" (r35stoer): the notices on the user's own ways in full, as
 * the phone sent them, each as the unfolded notices of a departure board (NoticeCard, r32wear).
 * Without any: "Alles läuft" with the green check, or that the phone sent nothing lately.
 */

@Composable
fun WayNoticesScreen() {
    val places by WatchStore.places.collectAsState()
    val summary = places.wayNotices
    val view = wayNoticeView(summary, System.currentTimeMillis())
    val notices = if (view is WayNoticeView.Unknown) emptyList() else wayNoticeDetails(summary)
    val ambient = rememberPageAmbient()
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }) { contentPadding ->
        ScalingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus(),
        ) {
            item(key = "way-notices-head") { ListHeader { Text(stringResource(R.string.r35stoer_tile_label)) } }
            when {
                view is WayNoticeView.Unknown -> item(key = "way-notices-unknown") {
                    WayNoticesMessage(stringResource(R.string.r35stoer_unknown), stringResource(R.string.r35stoer_unknown_hint), check = false, ambient = ambient)
                }
                notices.isEmpty() -> item(key = "way-notices-clear") {
                    WayNoticesMessage(stringResource(R.string.r35stoer_all_clear), stringResource(R.string.r35stoer_on_your_ways), check = true, ambient = ambient)
                }
                else -> notices.forEachIndexed { index, notice ->
                    item(key = "way-notice|$index") { NoticeCard(notice, ambient) }
                }
            }
        }
    }
}

/** A message alone: [title] big (with the green check when [check]), [hint] small below. */
@Composable
private fun WayNoticesMessage(title: String, hint: String, check: Boolean, ambient: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (check) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = if (ambient) Color.White else Brand.Early,
                modifier = Modifier.size(32.dp),
            )
        }
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = Color.White)
        Text(hint, fontSize = 12.sp, textAlign = TextAlign.Center, color = Color(0xFFC4C7CF))
    }
}
