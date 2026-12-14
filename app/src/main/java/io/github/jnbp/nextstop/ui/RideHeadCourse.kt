package io.github.jnbp.nextstop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.theme.AppColors

/**
 * The second line of a ride's head in the detail and the Live-Fahrt: the times and, while the
 * stops are unfolded ([open]), "· Linienverlauf ›" as a link after them, in place of the link
 * at the foot of the stops. The link fades and grows in and out with the stops (at once with
 * animations off); the times shrink first, the link stays whole. Times and link have one size,
 * so centred they stand on one baseline.
 */
@Composable
internal fun RideHeadTimesLine(times: String?, spokenTimes: String?, open: Boolean, onCourse: (() -> Unit)?) {
    val parts = rideHeadLineParts(times, onCourse != null)
    if (parts.isEmpty()) return
    val animate = rememberAnimationsOn()
    Row(verticalAlignment = Alignment.CenterVertically) {
        for (part in parts) {
            when (part) {
                RideHeadPart.Times -> Text(
                    text = times.orEmpty(),
                    color = AppColors.Muted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .then(if (spokenTimes == null) Modifier else Modifier.semantics { contentDescription = spokenTimes }),
                )
                RideHeadPart.Course -> AnimatedVisibility(
                    visible = rideHeadLinkShown(open, onCourse != null),
                    enter = if (animate) {
                        fadeIn(tween(LINK_FADE_MILLIS)) + expandHorizontally(tween(LINK_FADE_MILLIS), expandFrom = Alignment.Start)
                    } else {
                        fadeIn(snap()) + expandHorizontally(snap<IntSize>(), expandFrom = Alignment.Start)
                    },
                    exit = if (animate) {
                        fadeOut(tween(LINK_FADE_MILLIS)) + shrinkHorizontally(tween(LINK_FADE_MILLIS), shrinkTowards = Alignment.Start)
                    } else {
                        fadeOut(snap()) + shrinkHorizontally(snap<IntSize>(), shrinkTowards = Alignment.Start)
                    },
                ) {
                    CourseLink(separated = parts.first() != RideHeadPart.Course, onClick = onCourse ?: {})
                }
            }
        }
    }
}

@Composable
private fun CourseLink(separated: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (separated) {
            Text(text = " · ", color = AppColors.Muted, fontSize = 13.sp, maxLines = 1)
        }
        Text(
            text = stringResource(R.string.line_course) + " ›",
            color = AppColors.Blue,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 4.dp)
                .testTag(UiTags.RIDE_COURSE_LINK),
        )
    }
}

// The link comes and goes with the stops, about as fast as they unfold.
private const val LINK_FADE_MILLIS = 220
