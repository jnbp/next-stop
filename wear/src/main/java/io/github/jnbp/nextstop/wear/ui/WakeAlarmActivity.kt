package io.github.jnbp.nextstop.wear.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.WakeRing

/**
 * The wake-up alarm of the phone on the watch (r30wear): the time of the watch at the top as on
 * every page, lime rings along the round edge, "Wake up!" in lime, where (bold) and when to get
 * off, and "I'm awake" as the large edge button in lime at the foot.
 */
class WakeAlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        setContent {
            WatchTheme {
                AppScaffold {
                    val ringing by WakeRing.ringing.collectAsState()
                    LaunchedEffect(ringing) { if (ringing == null) finish() }
                    val info = ringing
                    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
                    ScreenScaffold(
                        scrollInfoProvider = rememberTimeStays(listState),
                        scrollIndicator = { ScrollIndicator(listState) },
                        edgeButton = {
                            EdgeButton(
                                onClick = {
                                    WakeRing.confirm(this@WakeAlarmActivity)
                                    finish()
                                },
                                buttonSize = EdgeButtonSize.Large,
                                colors = ButtonDefaults.buttonColors(containerColor = Brand.Lime, contentColor = WAKE_ON_LIME),
                                interactionSource = remember { MutableInteractionSource() },
                            ) {
                                // Fits the edge button (r31wear): smaller rather than "Ich bin …".
                                EdgeLabel(stringResource(R.string.wake_confirm), fontWeight = FontWeight.Bold)
                            }
                        },
                    ) { contentPadding ->
                        Box(Modifier.fillMaxSize()) {
                            // The rings along the edge: still, so they cost nothing.
                            Canvas(Modifier.fillMaxSize()) {
                                for ((index, alpha) in WAKE_RING_ALPHAS.withIndex()) {
                                    val inset = (3 + index * 7).dp.toPx()
                                    drawArc(
                                        Brand.Lime.copy(alpha = alpha), 0f, 360f, useCenter = false,
                                        topLeft = Offset(inset, inset), size = Size(size.width - 2 * inset, size.height - 2 * inset),
                                        style = Stroke(3.dp.toPx()),
                                    )
                                }
                            }
                            // r37wear: no auto-centring above an edge button (Wear M3): the last item ends right above it, no gap.
                            ScalingLazyColumn(autoCentering = null, state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus()) {
                                item {
                                    Text(
                                        text = stringResource(R.string.wake_title),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.ExtraBold,
                                        textAlign = TextAlign.Center,
                                        color = Brand.Lime,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                if (info != null) {
                                    item {
                                        // The stop in bold within the sentence ("In Leipzig Hbf um 03:11 aussteigen").
                                        val sentence = stringResource(R.string.wake_text, info.stop, info.arrival)
                                        val at = sentence.indexOf(info.stop)
                                        val text = buildAnnotatedString {
                                            if (at < 0 || info.stop.isEmpty()) {
                                                append(sentence)
                                            } else {
                                                append(sentence.substring(0, at))
                                                withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) { append(info.stop) }
                                                append(sentence.substring(at + info.stop.length))
                                            }
                                        }
                                        Text(
                                            text = text,
                                            style = MaterialTheme.typography.bodyLarge,
                                            textAlign = TextAlign.Center,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// The ink on the lime of the button, and how strong the rings along the edge are, outside in.
private val WAKE_ON_LIME = Color(0xFF16130A)
private val WAKE_RING_ALPHAS = listOf(0.9f, 0.45f, 0.2f)
