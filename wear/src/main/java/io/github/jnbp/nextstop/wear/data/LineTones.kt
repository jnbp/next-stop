package io.github.jnbp.nextstop.wear.data

/*
 * The expressive look of the watch (ui/Look.kt) paints whole shapes in the colour of a line: a
 * dark ground with the line on it, a big shape with a number, a ring. One line colour is not
 * enough for that, and the dark ones (the U5's brown, the S9's red) would not stand out on the
 * black of a watch. So each colour gets a small family of tones of the same hue. The badge of a
 * line keeps the exact colour of its operator (ui LineBadge); only the shapes around it use these.
 */

/**
 * The tones of one colour, all ARGB: [main] fills big shapes (the colour itself where it is
 * light enough, else lightened in its own hue), [onMain] is the dark ink on it; [deep] the dark
 * ground of a card (white text on it), [mid] a chip on that ground and [soft] the light text on
 * [deep] and [mid].
 */
data class LineTones(val main: Long, val onMain: Long, val deep: Long, val mid: Long, val soft: Long)

// As light as a shape must be so that its dark ink reads well on it and it stands out on black.
private const val MAIN_LUMINANCE = 0.26

// The lightness of the other tones, and how colourful the dark and the light ones may be.
private const val INK_LIGHTNESS = 0.07
private const val DEEP_LIGHTNESS = 0.13
private const val MID_LIGHTNESS = 0.23
private const val SOFT_LIGHTNESS = 0.88
private const val DARK_SATURATION = 0.6

/** The tones of [argb] (see [LineTones]). */
fun lineTones(argb: Long): LineTones {
    val (hue, saturation, lightness) = hslOf(argb)
    var light = lightness
    var main = argb or 0xFF000000L
    while (relativeLuminance(main) < MAIN_LUMINANCE && light < 1.0) {
        light += 0.01
        main = argbOfHsl(hue, saturation, light)
    }
    val dark = saturation.coerceAtMost(DARK_SATURATION)
    return LineTones(
        main = main,
        onMain = argbOfHsl(hue, dark, INK_LIGHTNESS),
        deep = argbOfHsl(hue, dark, DEEP_LIGHTNESS),
        mid = argbOfHsl(hue, dark, MID_LIGHTNESS),
        soft = argbOfHsl(hue, saturation, SOFT_LIGHTNESS),
    )
}

/** Hue (0..360), saturation and lightness (0..1) of [argb]. */
internal fun hslOf(argb: Long): Triple<Double, Double, Double> {
    val r = ((argb shr 16) and 0xFF) / 255.0
    val g = ((argb shr 8) and 0xFF) / 255.0
    val b = (argb and 0xFF) / 255.0
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val lightness = (max + min) / 2
    val spread = max - min
    if (spread == 0.0) return Triple(0.0, 0.0, lightness)
    val saturation = spread / (1 - Math.abs(2 * lightness - 1))
    val hue = when (max) {
        r -> 60 * (((g - b) / spread + 6) % 6)
        g -> 60 * ((b - r) / spread + 2)
        else -> 60 * ((r - g) / spread + 4)
    }
    return Triple(hue, saturation.coerceIn(0.0, 1.0), lightness)
}

/** The opaque ARGB of [hue], [saturation] and [lightness] (see [hslOf]). */
internal fun argbOfHsl(hue: Double, saturation: Double, lightness: Double): Long {
    val l = lightness.coerceIn(0.0, 1.0)
    val chroma = (1 - Math.abs(2 * l - 1)) * saturation
    val second = chroma * (1 - Math.abs((hue / 60) % 2 - 1))
    val (r, g, b) = when ((hue / 60).toInt()) {
        0 -> Triple(chroma, second, 0.0)
        1 -> Triple(second, chroma, 0.0)
        2 -> Triple(0.0, chroma, second)
        3 -> Triple(0.0, second, chroma)
        4 -> Triple(second, 0.0, chroma)
        else -> Triple(chroma, 0.0, second)
    }
    val base = l - chroma / 2
    fun channel(value: Double): Long = Math.round((value + base) * 255).coerceIn(0, 255)
    return 0xFF000000L or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
}

/** The point of the edge of a cookie ([lobes] soft waves of [depth] around radius 1) at [angle] in radians: how far out it lies. */
fun cookieRadius(angle: Double, lobes: Int, depth: Double): Double = (1 + depth * Math.cos(lobes * angle)) / (1 + depth)

/** One piece of the ring of a ride: the stretch between two stops, from [start] to [end] (shares of the ring, 0..1), of which [done] (0..1) lies behind. */
data class RingPiece(val start: Float, val end: Float, val done: Float)

/**
 * The ring of a ride with [stops] stops (the first and the last included) as one piece per
 * stretch between two stops, [fraction] (0..1) of the way behind; one single piece where the
 * stops are not known or too many to tell apart ([most]).
 */
fun ringPieces(stops: Int, fraction: Float, most: Int): List<RingPiece> {
    val way = fraction.coerceIn(0f, 1f)
    val count = if (stops < 2 || stops - 1 > most) 1 else stops - 1
    return List(count) { index ->
        RingPiece(index.toFloat() / count, (index + 1f) / count, (way * count - index).coerceIn(0f, 1f))
    }
}
