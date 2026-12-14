package io.github.jnbp.nextstop.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.metrics.performance.FrameDataApi24
import androidx.metrics.performance.JankStats
import io.github.jnbp.nextstop.BuildConfig
import io.github.jnbp.nextstop.data.ChartPerfPart
import io.github.jnbp.nextstop.data.ChartPerfTally
import io.github.jnbp.nextstop.data.DiagLog
import kotlinx.coroutines.delay

/*
 * r41: the connections chart measured on the phone itself, with the developer options on (see
 * ChartPerfTally for what is counted). While the chart shows, every CHART_PERF_WINDOW_MILLIS a
 * line goes to logcat under the tag "ChartPerf" (and into the app's log with the detailed
 * recording); the developer options copy the totals since the last copy. Off, every hook
 * returns at once: one volatile read. Only counts and times, nothing of a journey.
 */

/** The log tag of the chart's measurement. */
internal const val CHART_PERF_TAG = "ChartPerf"

// How often a line goes to the log while the chart shows (ms).
private const val CHART_PERF_WINDOW_MILLIS = 2_000L

internal object ChartPerf {
    /** Follows the developer options (see [switch]). */
    @Volatile
    var on = false
        private set

    // Guards the tallies: merging runs off the main thread, frames come on the frame metrics thread.
    private val lock = Any()
    private val window = ChartPerfTally()
    private val total = ChartPerfTally()
    private var windowSince = SystemClock.uptimeMillis()
    private var totalSince = windowSince

    /**
     * Follows the developer options (see PerfLab.unlock). Switched on, the counting starts
     * afresh: the seconds of [summary] are the time that was measured, not the time since the
     * app started (charts looked at before the options were unlocked are never counted, and a
     * copy right after unlocking read "2287.6 s: 0 passes" as if they had been).
     */
    fun switch(value: Boolean) {
        synchronized(lock) {
            if (value && !on) {
                total.reset()
                window.reset()
                totalSince = SystemClock.uptimeMillis()
                windowSince = totalSince
            }
            on = value
        }
    }

    /** A start for [stop]: 0 while off, so the pair costs nothing then. */
    fun start(): Long = if (on) System.nanoTime() else 0L

    /** Counts [part] as begun at [started] (from [start]). */
    fun stop(part: ChartPerfPart, started: Long) {
        if (started == 0L || !on) return
        val took = System.nanoTime() - started
        synchronized(lock) { window.time(part, took) }
    }

    /** Runs [block] as [part]. */
    inline fun <T> time(part: ChartPerfPart, block: () -> T): T {
        val started = start()
        try {
            return block()
        } finally {
            stop(part, started)
        }
    }

    /** One composition of the chart with [journeys] columns, begun at [started] (from [start]). */
    fun composed(journeys: Int, started: Long) {
        if (started == 0L || !on) return
        val took = System.nanoTime() - started
        synchronized(lock) {
            window.pass(journeys)
            window.time(ChartPerfPart.Compose, took)
        }
    }

    /** One selection (see ChartPerfTally.selection). */
    fun selection(journeys: Int, ratings: Long, onMain: Boolean) {
        if (!on) return
        synchronized(lock) { window.selection(journeys, ratings, onMain) }
    }

    /** One column composed. */
    fun column() {
        if (!on) return
        synchronized(lock) { window.column() }
    }

    // Each frame of the window while the chart shows: the work of the frame (main and render thread).
    internal val frames = JankStats.OnFrameListener { frame ->
        if (!on) return@OnFrameListener
        val nanos = (frame as? FrameDataApi24)?.frameDurationCpuNanos ?: frame.frameDurationUiNanos
        synchronized(lock) { window.frame(nanos) }
    }

    /** Logs the window when anything was counted in it and starts the next one; main thread. */
    fun report() {
        if (!on) return
        val now = SystemClock.uptimeMillis()
        val line = synchronized(lock) {
            if (!window.busy) {
                windowSince = now
                return
            }
            val text = window.line((now - windowSince) / 1000.0)
            total.add(window)
            window.reset()
            windowSince = now
            text
        }
        if (DiagLog.debugOn) DiagLog.d(CHART_PERF_TAG) { line } else Log.d(CHART_PERF_TAG, line)
    }

    /** The totals since the last reset as text, the open window included. */
    fun summary(): String = synchronized(lock) {
        val all = ChartPerfTally().also { it.add(total); it.add(window) }
        "Next Stop ${BuildConfig.VERSION_NAME} · $CHART_PERF_TAG\n" +
            all.summary((SystemClock.uptimeMillis() - totalSince) / 1000.0)
    }

    /**
     * Puts [summary] on the clipboard and starts counting afresh; nothing else leaves the phone.
     * False where nothing was counted: no chart was shown since the options were unlocked or the last copy.
     */
    fun copy(context: Context): Boolean {
        val measured = synchronized(lock) { total.busy || window.busy }
        val text = summary()
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return measured
        clipboard.setPrimaryClip(ClipData.newPlainText("Next Stop $CHART_PERF_TAG", text))
        synchronized(lock) {
            total.reset()
            window.reset()
            totalSince = SystemClock.uptimeMillis()
            windowSince = totalSince
        }
        return measured
    }
}

/**
 * While the chart shows and the developer options are on: counts the frames of the window
 * (JankStats) and logs a line every CHART_PERF_WINDOW_MILLIS (see ChartPerf.report).
 */
@Composable
internal fun ChartPerfProbe() {
    if (!ChartPerf.on) return
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.context.perfActivity()?.window ?: return@DisposableEffect onDispose { }
        val stats = JankStats.createAndTrack(window, ChartPerf.frames)
        onDispose { stats.isTrackingEnabled = false }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(CHART_PERF_WINDOW_MILLIS)
            ChartPerf.report()
        }
    }
}

/** Times laying out this element (and what it composes and measures in it) as ChartPerfPart.Layout. */
internal fun Modifier.chartPerfLayout(): Modifier = layout { measurable, constraints ->
    val started = ChartPerf.start()
    val placeable = try {
        measurable.measure(constraints)
    } finally {
        ChartPerf.stop(ChartPerfPart.Layout, started)
    }
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

private fun Context.perfActivity(): Activity? {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
