package io.github.jnbp.nextstop.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.wear.data.lineArgb
import io.github.jnbp.nextstop.wear.data.onLineArgb
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.LocalTextStyle
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.RescueOffer

/**
 * The phone's offer where a delay broke the chosen change ahead, over the pages of the trip:
 * "Anschluss klappt nicht mehr", "S7 um 16:06 nehmen?" with the platform and the stop, and
 * "Wechseln" ([onSwitch]: the phone switches the trip) or "Nicht jetzt" ([onLater]). It makes
 * no sound of its own: the phone decides whether to notify (its channel and its quiet rules).
 */
@Composable
fun RescueCard(offer: RescueOffer, onSwitch: () -> Unit, onLater: () -> Unit) {
    if (Look.expressive) {
        ExpressiveRescueCard(offer, onSwitch, onLater)
        return
    }
    // Never scrolls (#180): the question and "Switch" always stay; what does not fit goes first.
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        FitColumn(top = 36.dp, bottom = 28.dp, horizontal = 24.dp, edge = 8.dp, spacing = 4.dp) {
            FitLine(RESCUE_ICON) {
                Icon(painterResource(R.drawable.ic_warning), contentDescription = null, tint = RESCUE_AMBER, modifier = Modifier.size(22.dp))
            }
            FitLine(RESCUE_TITLE) {
                Text(
                    stringResource(R.string.r6_rescue_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
            // The offer as one capsule in the colour of its line (r30wear): the question with the
            // line and time, and where it leaves, so a small watch still shows which line it is.
            FitLine { RescueCapsule(offer) }
            FitLine { WatchAction(stringResource(R.string.r6_rescue_switch), onClick = onSwitch, icon = R.drawable.ic_replan, primary = true) }
            FitLine(RESCUE_LATER) { WatchAction(stringResource(R.string.r6_rescue_later), onClick = onLater, icon = R.drawable.ic_close) }
        }
    }
}

/** The offered ride: "Take the S7 at 16:06?" and its platform chip and stop, on the colour of its line. */
@Composable
private fun RescueCapsule(offer: RescueOffer) {
    val argb = lineArgb(offer.line, offer.product, offer.color)
    val ink = Color(onLineArgb(argb))
    val platform = platformText(offer.platform, offer.line, offer.product)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(argb))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            stringResource(R.string.r6_rescue_take, offer.line ?: "", clock(offer.departure)),
            color = ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (platform != null || offer.stop.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (platform != null) PlatformChip(platform, changed = false, onLine = true)
                if (offer.stop.isNotEmpty()) {
                    StopNameLine(offer.stop, style = LocalTextStyle.current.copy(fontSize = 11.sp), color = ink, modifier = Modifier.weight(1f, fill = false))
                }
            }
        }
    }
}

// What of the rescue card goes first where the screen is small (#180): the icon, the badge,
// the platform, then "Not now" (a swipe or the back gesture also closes it), then the title.
private const val RESCUE_TITLE = 90
private const val RESCUE_LATER = 80
private const val RESCUE_ICON = 50

// The amber of a warning, as the companion's.
private val RESCUE_AMBER = Color(0xFFFFB300)
