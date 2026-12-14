package io.github.jnbp.nextstop.ui

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.util.Log
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.HeatmapLayer
import org.maplibre.android.style.layers.HillshadeLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.TransitionOptions

/*
 * rv150 (the owner, 12 Dec): since rv146 switched MapLibre's placement fade off, station signs
 * that give way to each other while zooming vanish and appear in one frame; and the pop of all
 * signs as the map zooms out of the city is too much, above all on older phones.
 *
 * Why no pop per sign: MapLibre Native (android-v11.8.0) does the collision itself, per symbol,
 * inside its renderer (Placement). The one animation it has for a symbol that collision hides or
 * shows is its placement fade, an opacity whose length is the style's transition duration
 * (Placement::symbolFadeChange); icon-size is a layout property and cannot follow feature state,
 * so no single sign can grow or shrink. A pop per sign would need the app to place the signs
 * itself (queryRenderedFeatures every frame, or an own collision per zoom step): costly on just
 * the phones where it matters, and a second placement that can disagree with MapLibre's. Tuning
 * priorities is done already (symbol-sort-key "rank": stations before stops).
 *
 * So: on a phone that animates the map ([MapMotionLevel.Pop]) the placement fade is back but short
 * ([PLACEMENT_FADE_MILLIS], about six frames: a quick blink in and out, not the 300 ms cross-fade
 * rv146 removed). The style's transition is also the default of every paint change; so every layer
 * gets its paint transitions set to none ([freezePaintTransitions]) and the app's own frame by frame
 * animations and opacity steps stay exact. Where the map does not animate ([MapMotionLevel.Instant]:
 * animations off, battery saver, a weak phone, or pops seen running below about 30 frames per second)
 * nothing fades and nothing pops: the tiers switch at once (see TierPop.kt).
 *
 * rv163 (the owner, Pixel 6 Pro: signs that give way to each other still vanish and appear in one
 * frame): the 100 ms fade was too short to be seen, and one pop whose frames came slowly (a pop
 * changes icon sizes, so MapLibre places anew every frame: slow frames are normal there) switched
 * the map to Instant for the rest of the process, the placement fade with it. Now the placement
 * fade has MapLibre's own length (PLACEMENT_FADE_MILLIS, 300 ms), only SLOW_POPS_IN_A_ROW slow pops
 * in a row count as a slow phone (a smooth one in between starts over), and the decision and why
 * is kept in [MapMotion.reason] and logged (tag "MapMotion"), for the walkthrough and logcat.
 * The station signs no longer pop at all (they fade by the zoom, see ZoomTiers.kt): only the
 * vehicles do.
 */

/** How long a symbol that collision hides or shows fades, on a phone that animates the map (scaled by the animator duration scale): MapLibre's own default (rv163). */
const val PLACEMENT_FADE_MILLIS = 300L

/** Slow pops in a row after which the phone counts as too slow for the map's animations (rv163: one alone says little). */
const val SLOW_POPS_IN_A_ROW = 3

/** A pop whose frames came on average slower than this (about 30 per second) shows the phone is too slow for them. */
const val SLOW_POP_FRAME_MILLIS = 34L

/** Frames a pop needs to have before its pace says anything. */
const val POP_BUDGET_MIN_FRAMES = 3

/** Memory from which a phone without a declared performance class counts as able to animate the map, in MB. */
const val MOTION_MIN_MEMORY_MB = 3500L

/** Cores from which a phone without a declared performance class counts as able to animate the map. */
const val MOTION_MIN_CORES = 6

/** How the map changes its tiers and placements. */
enum class MapMotionLevel {
    /** Tiers pop (TierPop.kt), collision fades for [PLACEMENT_FADE_MILLIS]. */
    Pop,

    /** Everything switches at once. */
    Instant,
}

/** What is known of the phone: low on RAM by the system's word, its media performance class (0 for none), its memory, its cores. */
data class MotionDevice(val lowRam: Boolean, val performanceClass: Int, val totalMemoryMb: Long, val cores: Int)

/** Whether [device] can animate the map smoothly: a declared performance class (Android 11 level or newer) does; low RAM does not; else memory and cores. */
fun motionCapable(device: MotionDevice): Boolean = when {
    device.lowRam -> false
    device.performanceClass >= Build.VERSION_CODES.R -> true
    else -> device.totalMemoryMb >= MOTION_MIN_MEMORY_MB && device.cores >= MOTION_MIN_CORES
}

/** The slow pops in a row after one with [slow], from [before]: a smooth pop starts over. */
fun slowPopsInARow(before: Int, slow: Boolean): Int = if (slow) before + 1 else 0

/** Why [device] counts as [capable] or not, in words for logcat and the walkthrough. */
fun motionReason(device: MotionDevice, capable: Boolean): String {
    val why = when {
        device.lowRam -> "low RAM device"
        device.performanceClass >= Build.VERSION_CODES.R -> "media performance class ${device.performanceClass}"
        else -> "${device.totalMemoryMb} MB, ${device.cores} cores (needs $MOTION_MIN_MEMORY_MB MB and $MOTION_MIN_CORES cores)"
    }
    return (if (capable) "capable: " else "not capable: ") + why
}

/** How the map moves: pops only with animations on, no battery saver, a capable phone and no slow pop seen. */
fun mapMotionLevel(animationsOn: Boolean, batterySaver: Boolean, capable: Boolean, slowSeen: Boolean): MapMotionLevel =
    if (animationsOn && !batterySaver && capable && !slowSeen) MapMotionLevel.Pop else MapMotionLevel.Instant

/** The placement fade for [level] at the animator duration scale [scale]: 0 (none) where the map does not pop. */
fun placementFadeMillis(level: MapMotionLevel, scale: Float): Long =
    if (level == MapMotionLevel.Pop) scaledMillis(PLACEMENT_FADE_MILLIS, scale) else 0L

/** The style's transition for [level] at [scale]: the placement fade only (no delay), off without one. */
fun mapTransition(level: MapMotionLevel, scale: Float): Triple<Long, Long, Boolean> {
    val fade = placementFadeMillis(level, scale)
    return Triple(fade, 0L, fade > 0L)
}

/** Measures the pace of one pop from the times of its frames. Not thread safe: one pop, one budget. */
class PopFrameBudget {
    private var last = -1L
    private var frames = 0
    private var total = 0L

    /** A frame of the pop was drawn at [atMillis]. */
    fun frame(atMillis: Long) {
        if (last >= 0L && atMillis >= last) {
            total += atMillis - last
            frames++
        }
        last = atMillis
    }

    /** True when the pop's frames came on average slower than [SLOW_POP_FRAME_MILLIS] (after [POP_BUDGET_MIN_FRAMES] of them). */
    val slow: Boolean get() = frames >= POP_BUDGET_MIN_FRAMES && total.toDouble() / frames > SLOW_POP_FRAME_MILLIS
}

/**
 * Counts the tier pops running (signs and vehicles may overlap on a fast zoom). While one runs
 * the placement fade is off: what a tier brings is placed anew, and with the fade it would come
 * in half seen while it grows; without it, it is solid at once (rv146). Not thread safe.
 */
class PlacementHold {
    /** Pops running now. */
    var running = 0
        private set

    /** A pop starts: true when it is the first, so the fade goes off. */
    fun start(): Boolean {
        running++
        return running == 1
    }

    /** A pop ended: true when it was the last, so the fade may come back. */
    fun end(): Boolean {
        if (running == 0) return false
        running--
        return running == 0
    }
}

/** The phone's way of moving the map, for the whole process. Main thread only. */
object MapMotion {
    /** Whether the phone can animate the map (until [install]: yes). */
    var capable = true
        private set

    /** True once [SLOW_POPS_IN_A_ROW] pops in a row ran too slowly in this process: from then on the map switches at once. */
    var slowSeen = false
        private set

    /** Slow pops in a row so far (a smooth one starts over). */
    var slowInARow = 0
        private set

    /** Why the map moves as it does: what was read of the phone and whether slow pops were seen; for the walkthrough and logcat. */
    var reason = "not installed"
        private set

    private var installed = false

    /** Reads what the phone is; once per process. */
    fun install(context: Context) {
        if (installed) return
        installed = true
        capable = try {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memory = ActivityManager.MemoryInfo().also { manager?.getMemoryInfo(it) }
            val performanceClass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.VERSION.MEDIA_PERFORMANCE_CLASS else 0
            val device = MotionDevice(
                lowRam = manager?.isLowRamDevice == true,
                performanceClass = performanceClass,
                totalMemoryMb = memory.totalMem / (1024L * 1024L),
                cores = Runtime.getRuntime().availableProcessors(),
            )
            motionCapable(device).also { reason = motionReason(device, it) }
        } catch (e: Exception) {
            reason = "capable (unknown phone)"
            true
        }
        log()
    }

    private fun log() {
        try {
            Log.i("MapMotion", reason + if (slowSeen) "; switched to instant after slow pops" else "")
        } catch (e: RuntimeException) {
            // Unit tests without Android.
        }
    }

    /** The level now, with animations [animationsOn] (see rememberAnimationsOn) and the battery saver as it is. */
    fun level(animationsOn: Boolean): MapMotionLevel = mapMotionLevel(animationsOn, BatterySaver.active, capable, slowSeen)

    private val hold = PlacementHold()

    /** The level for the style's transition, with animations [animationsOn]: [MapMotionLevel.Instant] while a tier pop runs. */
    fun transitionLevel(animationsOn: Boolean): MapMotionLevel = if (hold.running > 0) MapMotionLevel.Instant else level(animationsOn)

    /** The transition level with the animations as the system and the battery saver have them. */
    fun transitionLevelNow(): MapMotionLevel = transitionLevel(animationsAllowed(SystemAnimation.now) && !BatterySaver.extreme)

    /** A tier pop starts on [style]: no placement fade while it runs (see [PlacementHold]). */
    fun popStarted(style: Style?) {
        if (hold.start() && style != null) applyMapTransition(style, MapMotionLevel.Instant)
    }

    /** A tier pop that [popStarted] ended: the placement fade comes back once none runs. */
    fun popFinished(style: Style?) {
        if (hold.end() && style != null) applyMapTransition(style, transitionLevelNow())
    }

    /**
     * A pop ended with [budget]: true when it made the phone count as too slow (the map switches
     * at once from now on): only after [SLOW_POPS_IN_A_ROW] slow pops in a row, a smooth one
     * starts the count over.
     */
    fun popEnded(budget: PopFrameBudget): Boolean {
        if (slowSeen) return false
        slowInARow = slowPopsInARow(slowInARow, budget.slow)
        if (slowInARow < SLOW_POPS_IN_A_ROW) return false
        slowSeen = true
        reason = "$reason; $SLOW_POPS_IN_A_ROW slow pops in a row"
        log()
        return true
    }

    /** For tests: forgets what slow pops were seen. */
    internal fun resetSlowForTest() {
        slowSeen = false
        slowInARow = 0
    }
}

/** Sets the style's transition for [level]: the short placement fade, or none. Main thread. */
fun applyMapTransition(style: Style, level: MapMotionLevel) {
    val (duration, delay, placement) = mapTransition(level, SystemAnimation.now)
    try {
        style.transition = TransitionOptions(duration, delay, placement)
    } catch (e: Exception) {
        // The style went away meanwhile: the next one gets its transition when it loads.
    }
}

private val NO_TRANSITION = TransitionOptions(0L, 0L)

/**
 * Sets every paint transition of every layer of [style] to none, so the style's transition
 * (the placement fade, see [applyMapTransition]) changes nothing but the placement: a paint
 * change the app makes (an opacity step, a frame of a pop) takes effect at once. Called once a
 * style has all its layers (installAppLayers adds all of the app's). Main thread.
 */
fun freezePaintTransitions(style: Style) {
    val layers = try {
        style.layers
    } catch (e: Exception) {
        return
    }
    for (layer in layers) {
        try {
            freezeLayer(layer)
        } catch (e: Exception) {
            // A layer the style dropped meanwhile.
        }
    }
}

private fun freezeLayer(layer: Layer) {
    val none = NO_TRANSITION
    when (layer) {
        is SymbolLayer -> {
            layer.setIconOpacityTransition(none)
            layer.setIconColorTransition(none)
            layer.setIconHaloColorTransition(none)
            layer.setIconHaloWidthTransition(none)
            layer.setIconHaloBlurTransition(none)
            layer.setIconTranslateTransition(none)
            layer.setTextOpacityTransition(none)
            layer.setTextColorTransition(none)
            layer.setTextHaloColorTransition(none)
            layer.setTextHaloWidthTransition(none)
            layer.setTextHaloBlurTransition(none)
            layer.setTextTranslateTransition(none)
        }
        is LineLayer -> {
            layer.setLineOpacityTransition(none)
            layer.setLineColorTransition(none)
            layer.setLineWidthTransition(none)
            layer.setLineGapWidthTransition(none)
            layer.setLineOffsetTransition(none)
            layer.setLineBlurTransition(none)
            layer.setLineTranslateTransition(none)
            layer.setLineDasharrayTransition(none)
            layer.setLinePatternTransition(none)
        }
        is CircleLayer -> {
            layer.setCircleOpacityTransition(none)
            layer.setCircleColorTransition(none)
            layer.setCircleRadiusTransition(none)
            layer.setCircleBlurTransition(none)
            layer.setCircleTranslateTransition(none)
            layer.setCircleStrokeOpacityTransition(none)
            layer.setCircleStrokeColorTransition(none)
            layer.setCircleStrokeWidthTransition(none)
        }
        is FillLayer -> {
            layer.setFillOpacityTransition(none)
            layer.setFillColorTransition(none)
            layer.setFillOutlineColorTransition(none)
            layer.setFillTranslateTransition(none)
            layer.setFillPatternTransition(none)
        }
        is FillExtrusionLayer -> {
            layer.setFillExtrusionOpacityTransition(none)
            layer.setFillExtrusionColorTransition(none)
            layer.setFillExtrusionHeightTransition(none)
            layer.setFillExtrusionBaseTransition(none)
            layer.setFillExtrusionTranslateTransition(none)
            layer.setFillExtrusionPatternTransition(none)
        }
        is BackgroundLayer -> {
            layer.setBackgroundOpacityTransition(none)
            layer.setBackgroundColorTransition(none)
            layer.setBackgroundPatternTransition(none)
        }
        is RasterLayer -> {
            layer.setRasterOpacityTransition(none)
            layer.setRasterContrastTransition(none)
            layer.setRasterSaturationTransition(none)
            layer.setRasterHueRotateTransition(none)
            layer.setRasterBrightnessMinTransition(none)
            layer.setRasterBrightnessMaxTransition(none)
        }
        is HeatmapLayer -> {
            layer.setHeatmapOpacityTransition(none)
            layer.setHeatmapIntensityTransition(none)
            layer.setHeatmapRadiusTransition(none)
        }
        is HillshadeLayer -> {
            layer.setHillshadeAccentColorTransition(none)
            layer.setHillshadeExaggerationTransition(none)
            layer.setHillshadeHighlightColorTransition(none)
            layer.setHillshadeShadowColorTransition(none)
        }
        else -> Unit
    }
}
