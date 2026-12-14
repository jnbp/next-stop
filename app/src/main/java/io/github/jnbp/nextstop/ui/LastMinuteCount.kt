package io.github.jnbp.nextstop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import io.github.jnbp.nextstop.data.lastMinuteLabel
import io.github.jnbp.nextstop.data.lastMinuteWakeMillis
import java.time.OffsetDateTime

/**
 * What stands for the minutes until [at] near it ([lastMinuteLabel]): with [seconds] (only the
 * Live-Fahrt) the seconds left in its last minute ("in 45 s", as on the watch), else
 * LAST_MINUTE_NOW ("now") from the last minute on; null else. Only a countdown that is near
 * ([near]: its minutes are 0 or 1) attends the shared clock ([SecondTicker]), which rests with
 * the app in the background and wakes every second only while a countdown with [seconds] is
 * in its last minute; one without wakes just twice. The rest of the page does not compose anew.
 */
@Composable
internal fun rememberLastMinuteSeconds(at: OffsetDateTime?, near: Boolean, seconds: Boolean): Int? {
    if (at == null || !near) return null
    val target = remember(at) { at.toInstant().toEpochMilli() }
    val owner = remember { Any() }
    LaunchedEffect(owner, target, seconds) { SecondTicker.attend(owner) { now -> lastMinuteWakeMillis(now, target, seconds) } }
    val label by remember(target, seconds) {
        derivedStateOf {
            // The ticker holds whole seconds; the label goes by the time read now.
            SecondTicker.seconds.longValue
            lastMinuteLabel(target - System.currentTimeMillis(), seconds)
        }
    }
    return label
}
