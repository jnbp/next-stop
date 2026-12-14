package io.github.jnbp.nextstop.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jnbp.nextstop.data.Warning

/**
 * rv130: a made-up notice for the instrumented walkthrough (docs/ui-walkthrough.md), so its step
 * "journey page: hide a notice" always has one to hide: set, it stands among the notices of the
 * journey open on its page (see JourneyNotices), with "Ausblenden" like any other. Only the
 * walkthrough sets it, for that step, and takes it away again; null in the app.
 */
object NoticeDrill {
    var notice by mutableStateOf<Warning?>(null)
}
