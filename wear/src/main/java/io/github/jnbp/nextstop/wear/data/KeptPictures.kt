package io.github.jnbp.nextstop.wear.data

/**
 * rv191: the map pictures kept in memory, the most recently used last, at most [capacity] (a
 * picture is up to 640 x 640 pixels, so a few megabytes each: sized for a watch). A view that a
 * kept picture covers is shown from here at once, so panning away and back asks nothing again;
 * the disk cache ([MapImageCache]) keeps more of them beyond this. [frameOf] gives a picture's
 * area, [usable] leaves out pictures that never stand for a view (the quick ones).
 */
class KeptPictures<T : Any>(
    private val capacity: Int,
    private val frameOf: (T) -> MapFrame,
    private val usable: (T) -> Boolean = { true },
) {
    private val items = ArrayDeque<T>()

    val size: Int @Synchronized get() = items.size

    /** Keeps [item] as the most recently used, dropping the least recently used beyond [capacity]. */
    @Synchronized
    fun keep(item: T) {
        items.remove(item)
        items.addLast(item)
        while (items.size > capacity) items.removeFirst()
    }

    /** The newest kept picture that covers [view] (see [MapFrame.covers]), now the most recently used; null when none does. */
    @Synchronized
    fun covering(view: MapImageRequest): T? =
        items.lastOrNull { usable(it) && frameOf(it).covers(view) }?.also { keep(it) }

    /**
     * The kept picture that shows most of [view] at a zoom at most [maxZoomOff] away, when it
     * shows at least [minOverlap] of it (shown meanwhile); null when none does.
     */
    @Synchronized
    fun nearest(view: MapImageRequest, maxZoomOff: Double, minOverlap: Double): T? =
        items.filter { usable(it) && frameOf(it).dark == view.dark && kotlin.math.abs(frameOf(it).zoom - view.zoom) <= maxZoomOff }
            .maxByOrNull { frameOf(it).overlap(view) }
            ?.takeIf { frameOf(it).overlap(view) >= minOverlap }

    /** The most recently used kept picture that matches [predicate]; null when none does. */
    @Synchronized
    fun latest(predicate: (T) -> Boolean): T? = items.lastOrNull { usable(it) && predicate(it) }
}
