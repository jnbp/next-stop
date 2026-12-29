package io.github.jnbp.nextstop.ui

/*
 * rv137 (the owner's Pixel, live walk after getting off: the name of the destination beside its
 * badge was cut at the right edge of the map): the names along a journey on the map (see
 * JourneyLabels) are placed only where they are whole on the map; start and destination, which
 * always keep their names, take a side where they fit (left of the badge near the right edge)
 * and are kept inside the map where none fits. Pure, so it is tested on the JVM.
 */

/** The left edge of a name [width] wide on [side] (0 right, 1 left, 2 above, 3 below) of a dot at [x] of [radius]. */
internal fun labelSideX(side: Int, x: Float, radius: Float, gap: Float, width: Float): Float = when (side) {
    0 -> x + radius + gap
    1 -> x - radius - gap - width
    else -> x - width / 2f
}

/** The top edge of a name [height] high on [side] (see labelSideX) of a dot at [y] of [radius]. */
internal fun labelSideY(side: Int, y: Float, radius: Float, gap: Float, height: Float): Float = when (side) {
    2 -> y - radius - gap - height
    3 -> y + radius + gap
    else -> y - height / 2f
}

/** rv137: whether a name at [left], [top] ([width] × [height]) lies whole on a map [areaWidth] × [areaHeight], [margin] inside its edges. */
fun labelInView(left: Float, top: Float, width: Float, height: Float, areaWidth: Float, areaHeight: Float, margin: Float): Boolean =
    left >= margin && top >= margin && left + width <= areaWidth - margin && top + height <= areaHeight - margin

/**
 * rv137: the side (see labelSideX) a name that must show (start, destination) takes beside its
 * mark at [x], [y] of [radius] where no side is free of other names: the first on which it lies
 * whole on the map, else right of it (then kept inside by keepInView).
 */
fun forcedLabelSide(
    x: Float,
    y: Float,
    radius: Float,
    gap: Float,
    width: Float,
    height: Float,
    areaWidth: Float,
    areaHeight: Float,
    margin: Float,
    cornerWidth: Float = 0f,
    cornerHeight: Float = 0f,
): Int {
    for (side in 0 until 4) {
        val left = labelSideX(side, x, radius, gap, width)
        val top = labelSideY(side, y, radius, gap, height)
        if (!labelInView(left, top, width, height, areaWidth, areaHeight, margin)) continue
        // Not over the logo of the map in the lower left corner.
        if (left < cornerWidth && top + height > areaHeight - cornerHeight) continue
        return side
    }
    return 0
}

/**
 * Whether any of the mark at [x], [y] of [radius] lies on a map [areaWidth] × [areaHeight]: only
 * then its name is held inside the map (see keepInView). A mark off the map has no name on it.
 */
fun markInView(x: Float, y: Float, radius: Float, areaWidth: Float, areaHeight: Float): Boolean =
    x + radius >= 0f && y + radius >= 0f && x - radius <= areaWidth && y - radius <= areaHeight

/** rv137: [start] of something [size] long moved so it lies within 0..[area], [margin] inside; at the margin where it is longer. */
fun keepInView(start: Float, size: Float, area: Float, margin: Float): Float {
    val max = area - margin - size
    return if (max < margin) margin else start.coerceIn(margin, max)
}
