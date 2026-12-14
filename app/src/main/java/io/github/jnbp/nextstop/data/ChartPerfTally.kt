package io.github.jnbp.nextstop.data

import java.util.Locale

/*
 * r41: what the connections chart costs on the phone itself, for the log tag "ChartPerf" of the
 * developer options (see ui/ChartPerf.kt): per window of a few seconds the compositions of the
 * chart with the journeys it held, the columns composed, the time in the journey lists
 * (journeySelection), in merging pages (mergeSearchPages) and in laying out the row of columns,
 * the selections with their journeys, the ratings of changes they had to work out and whether
 * they ran on the main thread, and the frames while the chart showed, with those slower than CHART_SLOW_FRAME_MS. Counts and
 * times only, nothing of a journey. Pure logic, no Android; not thread-safe by itself.
 */

/** A frame whose work took longer than this (ms) counts as slow: two refreshes at 60 Hz. */
const val CHART_SLOW_FRAME_MS = 32L

/** The second line of a summary without counts (see [ChartPerfTally.summary]); %.0f is the seconds counted for. */
const val CHART_PERF_IDLE_NOTE =
    "Nothing recorded: no connections chart was shown in the %.0f s since the developer options were unlocked " +
        "(or since the last copy). Charts shown before that are not counted; open a chart and copy again."

/** The parts timed by [ChartPerfTally.time]. */
enum class ChartPerfPart(val label: String) { Compose("compose"), Selection("selection"), Merge("merge"), Layout("layout") }

/** The counts of one window, or of all windows since the last reset. */
class ChartPerfTally {
    var passes = 0L
        private set
    var journeysLast = 0
        private set
    var journeysMost = 0
        private set
    var columns = 0L
        private set
    var frames = 0L
        private set
    var slowFrames = 0L
        private set
    var longestFrameNanos = 0L
        private set
    /** r47 review: the selections made, those of them on the main thread, their journeys and the ratings they worked out. */
    var selections = 0L
        private set
    var selectionsOnMain = 0L
        private set
    var selectionJourneys = 0L
        private set
    var selectionJourneysMost = 0
        private set
    var ratingsComputed = 0L
        private set
    private val nanos = LongArray(ChartPerfPart.entries.size)
    private val calls = LongArray(ChartPerfPart.entries.size)
    private val longest = LongArray(ChartPerfPart.entries.size)

    /** One composition of the chart, with [journeys] columns in its row. */
    fun pass(journeys: Int) {
        passes++
        journeysLast = journeys
        if (journeys > journeysMost) journeysMost = journeys
    }

    /** One selection of [journeys] journeys that worked out [ratings] ratings of changes, [onMain] or off the main thread. */
    fun selection(journeys: Int, ratings: Long, onMain: Boolean) {
        selections++
        if (onMain) selectionsOnMain++
        selectionJourneys += journeys
        if (journeys > selectionJourneysMost) selectionJourneysMost = journeys
        if (ratings > 0L) ratingsComputed += ratings
    }

    /** One column composed. */
    fun column() {
        columns++
    }

    /** [part] took [took] ns once. */
    fun time(part: ChartPerfPart, took: Long) {
        if (took < 0L) return
        val index = part.ordinal
        nanos[index] += took
        calls[index]++
        if (took > longest[index]) longest[index] = took
    }

    /** One frame while the chart showed, its work [durationNanos] long. */
    fun frame(durationNanos: Long) {
        if (durationNanos < 0L) return
        frames++
        if (durationNanos > CHART_SLOW_FRAME_MS * 1_000_000L) slowFrames++
        if (durationNanos > longestFrameNanos) longestFrameNanos = durationNanos
    }

    fun calls(part: ChartPerfPart): Long = calls[part.ordinal]

    fun millis(part: ChartPerfPart): Double = nanos[part.ordinal] / 1e6

    /** True when anything was counted. */
    val busy: Boolean get() = passes > 0 || columns > 0 || frames > 0 || selections > 0 || calls.any { it > 0 }

    /** Adds what [other] counted (a window into the totals). */
    fun add(other: ChartPerfTally) {
        passes += other.passes
        if (other.passes > 0) journeysLast = other.journeysLast
        journeysMost = maxOf(journeysMost, other.journeysMost)
        columns += other.columns
        frames += other.frames
        slowFrames += other.slowFrames
        longestFrameNanos = maxOf(longestFrameNanos, other.longestFrameNanos)
        selections += other.selections
        selectionsOnMain += other.selectionsOnMain
        selectionJourneys += other.selectionJourneys
        selectionJourneysMost = maxOf(selectionJourneysMost, other.selectionJourneysMost)
        ratingsComputed += other.ratingsComputed
        for (i in nanos.indices) {
            nanos[i] += other.nanos[i]
            calls[i] += other.calls[i]
            longest[i] = maxOf(longest[i], other.longest[i])
        }
    }

    fun reset() {
        passes = 0L
        journeysLast = 0
        journeysMost = 0
        columns = 0L
        frames = 0L
        slowFrames = 0L
        longestFrameNanos = 0L
        selections = 0L
        selectionsOnMain = 0L
        selectionJourneys = 0L
        selectionJourneysMost = 0
        ratingsComputed = 0L
        nanos.fill(0L)
        calls.fill(0L)
        longest.fill(0L)
    }

    /**
     * [line] for the clipboard; where nothing was counted, a second line says why, so zeros are
     * not read as a measurement of charts that were looked at before the counting began.
     */
    fun summary(seconds: Double): String =
        if (busy) line(seconds) else line(seconds) + "\n" + String.format(Locale.US, CHART_PERF_IDLE_NOTE, seconds)

    /**
     * One line over [seconds]: passes, journeys (last, most), columns, each part as calls, ms in
     * all, ms per call and the longest, and the frames with the slow ones and the longest.
     */
    fun line(seconds: Double): String {
        val out = StringBuilder()
        out.append(String.format(Locale.US, "%.1f s: %d passes, journeys %d (most %d), %d columns", seconds, passes, journeysLast, journeysMost, columns))
        for (part in ChartPerfPart.entries) {
            val index = part.ordinal
            if (calls[index] == 0L) continue
            out.append(String.format(Locale.US, " | %s %d x %.1f ms (%.2f each, longest %.1f)",
                part.label, calls[index], nanos[index] / 1e6, nanos[index] / 1e6 / calls[index], longest[index] / 1e6))
        }
        if (selections > 0L) {
            out.append(String.format(Locale.US, " | selections %d (%d on main), journeys %.0f each (most %d), ratings computed %d",
                selections, selectionsOnMain, selectionJourneys.toDouble() / selections, selectionJourneysMost, ratingsComputed))
        }
        val slowShare = if (frames == 0L) 0.0 else slowFrames * 100.0 / frames
        out.append(String.format(Locale.US, " | frames %d, slow (>%d ms) %d (%.1f %%), longest %.1f ms",
            frames, CHART_SLOW_FRAME_MS, slowFrames, slowShare, longestFrameNanos / 1e6))
        return out.toString()
    }
}
