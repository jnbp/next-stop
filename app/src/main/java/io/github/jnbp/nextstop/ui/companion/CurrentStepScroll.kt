package io.github.jnbp.nextstop.ui.companion

import android.os.SystemClock
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Velocity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.jnbp.nextstop.ui.rememberAnimationsOn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Where the current step of the live trip's timeline lies in its scrolled list (see
 * [CurrentStepScroll]): the list marks its content ([content]) and the timeline the row of the
 * current step ([row]); [userWatch] notes the user's own scrolls. Only read while scrolling,
 * never in composition.
 */
internal class CurrentStepAnchor {
    private var contentCoordinates: LayoutCoordinates? = null
    private var rowCoordinates: LayoutCoordinates? = null
    private var rowKey: String? = null

    /** When the user last scrolled the list by hand (uptime), null for never. */
    var lastUserScroll: Long? = null
        private set

    /** On the scrolled content of the list, after its verticalScroll. */
    val content: Modifier = Modifier.onPlaced { contentCoordinates = it }

    /** On the row of the current step, its [key] (see JourneyRow.key). */
    fun row(key: String): Modifier = Modifier.onPlaced {
        rowCoordinates = it
        rowKey = key
    }

    /** Before the list's verticalScroll: the user's drags and flings of it, not the app's own scrolls. */
    val userWatch: Modifier = Modifier.nestedScroll(
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) noteUser()
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                noteUser()
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                noteUser()
                return Velocity.Zero
            }
        },
    )

    fun noteUser() {
        lastUserScroll = SystemClock.uptimeMillis()
    }

    /** The top of the row of [key] in the scrolled content (px), null while it is not laid out. */
    fun rowTop(key: String): Int? {
        val content = contentCoordinates ?: return null
        val row = rowCoordinates ?: return null
        if (rowKey != key || !content.isAttached || !row.isAttached) return null
        return content.localPositionOf(row, Offset.Zero).y.roundToInt()
    }
}

/** The anchor of the list the timeline is in; null where nothing scrolls to the current step. */
internal val LocalCurrentStepAnchor = compositionLocalOf<CurrentStepAnchor?> { null }

/**
 * Brings the live trip's list ([scroll]) to the current step ([currentKey], see
 * currentStepIndex) just under what covers its top ([topCover] px, read when it scrolls):
 * when the list opens, when the app comes back to the front, and when the step moves on.
 * Never while the user scrolls it or within [CURRENT_STEP_QUIET_MILLIS] after: a scroll that
 * falls in that time waits for its end. Gently, at the animator scale; at once without
 * animations. Earlier steps stay above, to scroll back to.
 */
@Composable
internal fun CurrentStepScroll(
    scroll: ScrollState,
    anchor: CurrentStepAnchor,
    currentKey: String?,
    topCover: () -> Int,
    gap: Int,
) {
    val animate = rememberAnimationsOn()
    val animateNow by rememberUpdatedState(animate)
    val key by rememberUpdatedState(currentKey)
    val cover by rememberUpdatedState(topCover)
    // Counts the times the list is to be brought to the current step; the first is the opening.
    val due = remember { mutableIntStateOf(1) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        var stopped = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> stopped = true
                // Back in front after it was away: once more.
                Lifecycle.Event.ON_START -> if (stopped) {
                    stopped = false
                    due.intValue++
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // The step moved on (not the first value: that is the opening).
    val seenKey = remember { arrayOf(currentKey) }
    LaunchedEffect(currentKey) {
        if (currentKey != seenKey[0]) {
            seenKey[0] = currentKey
            if (currentKey != null) due.intValue++
        }
    }
    LaunchedEffect(scroll, anchor) {
        snapshotFlow { due.intValue }.collectLatest {
            // Not while the user scrolls, nor right after.
            while (true) {
                val wait = currentStepWait(SystemClock.uptimeMillis(), anchor.lastUserScroll)
                if (wait <= 0L) break
                delay(wait)
            }
            // The row has to be laid out first (at the opening, a few frames).
            var top: Int? = null
            for (frame in 0 until CURRENT_STEP_FRAMES) {
                val wanted = key ?: return@collectLatest
                top = anchor.rowTop(wanted)
                if (top != null && scroll.maxValue > 0) break
                withFrameNanos { }
            }
            val rowTop = top ?: return@collectLatest
            val goal = currentStepScrollTo(rowTop, cover(), gap, scroll.maxValue)
            if (abs(goal - scroll.value) < 2) return@collectLatest
            try {
                if (animateNow) {
                    scroll.animateScrollTo(goal, tween(CURRENT_STEP_SCROLL_MILLIS, easing = FastOutSlowInEasing))
                } else {
                    scroll.scrollTo(goal)
                }
            } catch (e: CancellationException) {
                // Taken over by a touch of the user: theirs from here on.
                if (!currentCoroutineContext().isActive) throw e
                anchor.noteUser()
            }
        }
    }
}

// How many frames the scroll waits at most for the row of the current step to be laid out.
private const val CURRENT_STEP_FRAMES = 30
