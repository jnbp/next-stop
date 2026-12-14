package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.theme.AppColors

/** Choices that are explained once, the first time the user makes them. */
enum class FirstHint { VeryRisky, EveryMinute }

/**
 * Explains [hint] in a short dialog; the user closes it with one button. rv99: in the look of
 * the app's own sheets (the glass card with round corners, a bold title, the blue button), not
 * the plain dialog of Material: Sprint with its sign on the ground of its level.
 */
@Composable
fun FirstHintDialog(hint: FirstHint, onDismiss: () -> Unit) {
    val (glyph, ground, ink) = when (hint) {
        FirstHint.VeryRisky -> Triple(Glyph.Run, AppColors.VeryRiskyContainer, AppColors.VeryRiskyInk)
        FirstHint.EveryMinute -> Triple(Glyph.Bolt, AppColors.Chip, AppColors.Ink)
    }
    Dialog(onDismissRequest = onDismiss) {
        CompositionLocalProvider(LocalBackdrop provides null) {
            GlassSurface(shape = RoundedCornerShape(32.dp)) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        HintSign(glyph, ground, ink)
                        Text(
                            text = stringResource(
                                when (hint) {
                                    FirstHint.VeryRisky -> R.string.hint_very_risky_title
                                    FirstHint.EveryMinute -> R.string.hint_every_minute_title
                                },
                            ),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp,
                            lineHeight = 24.sp,
                            color = AppColors.Ink,
                            modifier = Modifier.weight(1f).semantics { heading() },
                        )
                    }
                    Text(
                        text = stringResource(
                            when (hint) {
                                FirstHint.VeryRisky -> R.string.hint_very_risky_text
                                FirstHint.EveryMinute -> R.string.hint_every_minute_text
                            },
                        ),
                        color = AppColors.Ink,
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                    )
                    PrimaryButton(
                        text = stringResource(R.string.hint_understood),
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        minHeight = 52.dp,
                    )
                }
            }
        }
    }
}

// The sign of a hint in a small round ground.
@Composable
private fun HintSign(glyph: Glyph, ground: Color, ink: Color) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(ground),
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(glyph, color = ink, size = 20.dp)
    }
}
