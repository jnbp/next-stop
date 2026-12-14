package io.github.jnbp.nextstop.wear.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Lets the rating of a change ("6′ · normal") pop once: it grows to [WATCH_LEVEL_POP_SCALE] and
 * springs back, about 400 ms, when it first appears on a newly opened page and whenever its
 * [level] (an ordinal; below 0 for none) changes (see [watchLevelPopDue]). Not in ambient mode
 * ([ambient]): there it simply stands, and a level that changed in ambient does not pop on waking.
 * Rests with animations off (system or the app's setting).
 */
internal fun Modifier.watchLevelPop(level: Int, ambient: Boolean): Modifier = composed {
    val on = rememberWatchAnimationsOn()
    val scale = remember { Animatable(1f) }
    var popped by rememberSaveable { mutableStateOf(WATCH_LEVEL_POP_NONE) }
    LaunchedEffect(level, ambient, on) {
        val due = watchLevelPopDue(popped, level, ambient)
        popped = level
        if (!due || !on) {
            scale.snapTo(1f)
            return@LaunchedEffect
        }
        scale.snapTo(1f)
        scale.animateTo(WATCH_LEVEL_POP_SCALE, tween(WATCH_LEVEL_POP_GROW_MILLIS, easing = FastOutSlowInEasing))
        scale.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium))
    }
    graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}
