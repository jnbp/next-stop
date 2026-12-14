package io.github.jnbp.nextstop.ui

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
 * Lets the level pill of a change ("Relaxed", "Knapp", ...) pop once: it grows to
 * [LEVEL_POP_SCALE] and springs back, about 400 ms, when it first appears on a newly opened page
 * and whenever its [level] (an ordinal; below 0 for none) changes (see [levelPopDue]). Not again
 * when a list scrolls it back into view (the level last popped is saved). Rests with animations
 * off or the battery saver on, and while not [enabled]. Put it before the clip and background.
 */
internal fun Modifier.levelPop(level: Int, enabled: Boolean = true): Modifier = composed {
    val on = rememberIdleAnimationsOn() && enabled
    val scale = remember { Animatable(1f) }
    var popped by rememberSaveable { mutableStateOf(LEVEL_POP_NONE) }
    LaunchedEffect(level, on) {
        val due = levelPopDue(popped, level)
        popped = level
        if (!due || !on) {
            if (!on) scale.snapTo(1f)
            return@LaunchedEffect
        }
        scale.snapTo(1f)
        scale.animateTo(LEVEL_POP_SCALE, tween(LEVEL_POP_GROW_MILLIS, easing = FastOutSlowInEasing))
        scale.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium))
    }
    graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}
