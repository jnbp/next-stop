package io.github.jnbp.nextstop.ui

/*
 * rv146: where the pulse of a live train's dot goes, worked out from the badge's real text.
 *
 * rv137 fitted the pulse around the badge text like the badge (icon-text-fit with stretch zones),
 * but its image is a distance field (SDF, so the halo can grow it), and MapLibre Native 11.8
 * draws the fixed parts of a stretched SDF icon 16 times too far out: its SDF vertex shader adds
 * the pixel offsets of getIconQuads without the division by 16 the plain icon shader has. On the
 * owner's Pixel the ring became a soft green blob of more than 100 dp round the badge. So the
 * pulse is again a plain square image (nothing stretched, no pixel offsets) moved to the dot by
 * an icon offset, now from the measured width of the text in the map's own font instead of an
 * estimate per character, and grown with the badge as it pops (see pulseOffsetExpression).
 */

/** The text size of the vehicle badges on the map, in sp (dp on the map). */
internal const val BADGE_TEXT_SIZE_SP = 11f

// The room around the badge text the badge image is fitted into: top, right, bottom, left (dp).
internal const val BADGE_FIT_TOP_DP = 2f
internal const val BADGE_FIT_RIGHT_DP = 5f
internal const val BADGE_FIT_BOTTOM_DP = 1f
internal const val BADGE_FIT_LEFT_DP = 5f

// MapLibre lays text out at 24 px a em, a line 1.2 em high (text-line-height, not set by the app).
private const val GLYPH_EM_PX = 24f
private const val LINE_HEIGHT_EM = 1.2f

// The advances of Noto Sans Bold (the bold font of the OpenFreeMap styles, which the badges use)
// at MapLibre's 24 px glyph size, as its glyph sheets give them (whole pixels), for the characters
// of line names; others count as a digit.
private const val ADVANCE_CHARS =
    " !\"#\$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~ÄÖÜäöüßéèàáçñ–·"
private val ADVANCES = intArrayOf(
    6, 7, 11, 16, 14, 22, 18, 6, 8, 8, 13, 14, 7, 8, 7, 10,
    14, 14, 14, 14, 14, 14, 14, 14, 14, 14, 7, 7, 14, 14, 14, 11,
    22, 17, 16, 15, 18, 13, 13, 17, 18, 9, 8, 16, 13, 23, 20, 19,
    15, 19, 16, 13, 14, 18, 16, 23, 16, 15, 14, 8, 10, 8, 14, 10,
    9, 14, 15, 12, 15, 14, 9, 15, 16, 7, 7, 15, 7, 23, 16, 15,
    15, 15, 11, 12, 10, 16, 14, 21, 14, 14, 12, 9, 13, 9, 14,
    17, 19, 18, 14, 15, 16, 17, 14, 14, 14, 14, 12, 16, 12, 7,
)
private const val DEFAULT_ADVANCE = 14

/** The advance of [c] in Noto Sans Bold at 24 px. */
internal fun badgeGlyphAdvance(c: Char): Int {
    val at = ADVANCE_CHARS.indexOf(c)
    return if (at >= 0) ADVANCES[at] else DEFAULT_ADVANCE
}

/** How wide MapLibre lays out [label] in the badges at [textSp] (the sum of its advances), in dp. */
internal fun badgeTextWidthDp(label: String, textSp: Float = BADGE_TEXT_SIZE_SP): Float {
    var sum = 0
    for (c in label) sum += badgeGlyphAdvance(c)
    return sum * textSp / GLYPH_EM_PX
}

/** Half the height of the text box MapLibre fits a badge around (one line) at [textSp], in dp. */
internal fun badgeTextHalfHeightDp(textSp: Float = BADGE_TEXT_SIZE_SP): Float = LINE_HEIGHT_EM * textSp / 2f

/**
 * Where the middle of the live dot of the badge with [label], moved by ([dx], [dy]) dp, lies from
 * its point at [scale] of the badge's text size, in dp (right and down positive): at the upper
 * right corner of the box fitted around the text, LIVE_DOT_INSET_DP inside (see badgeImageLayout).
 * The text and its offset grow with the scale, the fit padding does not.
 */
internal fun liveDotCentreDp(label: String, dx: Float, dy: Float, scale: Float = 1f): FloatArray {
    val half = badgeTextWidthDp(label) / 2f
    return floatArrayOf(
        scale * (dx + half) + BADGE_FIT_RIGHT_DP - LIVE_DOT_INSET_DP,
        scale * (dy - badgeTextHalfHeightDp()) - BADGE_FIT_TOP_DP + LIVE_DOT_INSET_DP,
    )
}

/**
 * The size of the square pulse image at [density], in pixels: the ring at its widest
 * (dot with outline plus LIVE_PULSE_REACH_DP) and a pixel more each side; its middle is the dot's.
 */
internal fun pulseImageSizePx(density: Float): Int =
    (2 * ((LIVE_DOT_RADIUS_DP + LIVE_DOT_OUTLINE_DP) * density + (LIVE_PULSE_REACH_DP + 1) * density)).toInt().coerceAtLeast(8)

/** rv146: the text scale at which a feature's "poff" gives the offset of its pulse (see pulseOffsetExpression). */
internal const val PULSE_OFFSET_SCALE = 2f

/** rv146: the offset of the pulse with no text at all (scale 0): the fit padding and the inset alone. */
internal val PULSE_OFFSET_AT_NO_TEXT: Array<Float> = liveDotCentreDp("", 0f, 0f, 0f).toTypedArray()

/** rv146: a vehicle's "poff": the middle of its live dot at PULSE_OFFSET_SCALE (see liveDotCentreDp). */
internal fun pulseOffsetAtScale(label: String, dx: Float, dy: Float): FloatArray =
    liveDotCentreDp(label, dx, dy, PULSE_OFFSET_SCALE)
