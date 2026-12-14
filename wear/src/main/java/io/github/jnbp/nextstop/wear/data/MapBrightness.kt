package io.github.jnbp.nextstop.wear.data

/*
 * rv142: "Karte heller anzeigen" (off by default). While a full-screen map of the watch is in
 * front and interactive, its window asks for a fixed brightness of MAP_WINDOW_BRIGHTNESS (bright
 * enough for a dim room, not the full 1.0); leaving the map, the app going to the background and
 * always-on (ambient) give the window back the brightness it had before. The window itself is
 * reached through [read] and [write] (see MapBrightnessEffect), so the rule here is plain Kotlin.
 */

/** The window brightness of the map while the setting is on (0..1; the system's maximum is 1). */
const val MAP_WINDOW_BRIGHTNESS = 0.8f

/** WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE: the window follows the system's brightness. */
const val WINDOW_BRIGHTNESS_NONE = -1f

/**
 * Whether the map raises the brightness: the setting [on], the map shown ([onMap]), the app in
 * front ([resumed]) and not in always-on ([ambient]).
 */
fun mapBrightnessWanted(on: Boolean, onMap: Boolean, resumed: Boolean, ambient: Boolean): Boolean =
    on && onMap && resumed && !ambient

/**
 * Raises the window's brightness to [MAP_WINDOW_BRIGHTNESS] while any of its maps wants it, and
 * gives back the value the window had before ([read] at the moment it was raised) as soon as none
 * does; one per window (see MapBrightnessEffect), shared by every map in it: during a page change
 * two maps can be composed at once, and the second must neither take the raised value for the
 * window's own nor be left dark when the first goes. Never raises twice, never restores what it
 * did not raise. [update] and [release] without a holder are for a single map.
 */
class MapBrightnessController(
    private val read: () -> Float,
    private val write: (Float) -> Unit,
) {
    // The window's own brightness from before the raise; null while not raised.
    private var before: Float? = null

    // The maps that want the raise now.
    private val holders = mutableSetOf<Any>()

    /** True while the window has the map's brightness. */
    val raised: Boolean get() = before != null

    fun update(wanted: Boolean) = update(SINGLE, wanted)

    fun update(holder: Any, wanted: Boolean) {
        if (wanted) holders += holder else holders -= holder
        if (holders.isNotEmpty()) {
            if (before == null) {
                before = read()
                write(MAP_WINDOW_BRIGHTNESS)
            }
        } else {
            before?.let {
                before = null
                write(it)
            }
        }
    }

    fun release() = update(SINGLE, false)

    fun release(holder: Any) = update(holder, false)

    private companion object {
        val SINGLE = Any()
    }
}
