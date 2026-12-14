package io.github.jnbp.nextstop.ui

/*
 * The stairs glyph (see stairs in SetupSketches): a floor tread, then three steps rising to the
 * right to a longer landing at the top. Optically corrected: the risers are a little taller than
 * the treads, so the flight reads as steep at a small size. Drawn as one stroke with round ends.
 */

// The corners of the glyph in its own units, x then y: x from the middle of its width, y up from
// its foot. In a 150-unit box with a stroke of 12 it spans 92 by 90 units (the owner's variant "B").
private val STAIRS_CORNERS = floatArrayOf(
    -46f, 0f,
    -30f, 0f,
    -30f, 30f,
    -6f, 30f,
    -6f, 60f,
    18f, 60f,
    18f, 90f,
    46f, 90f,
)

/** The width of the stairs glyph in its own units (its stroke is 12 of them). */
const val STAIRS_GLYPH_WIDTH = 92f

/** The stroke of the stairs glyph in its own units. */
const val STAIRS_GLYPH_STROKE = 12f

/**
 * The corners of the stairs glyph on the screen, x then y: standing on [bottom], centred on
 * [centerX], [unit] pixels per unit of the glyph.
 */
fun stairsGlyphPoints(centerX: Float, bottom: Float, unit: Float): FloatArray =
    FloatArray(STAIRS_CORNERS.size) { index ->
        val value = STAIRS_CORNERS[index] * unit
        if (index % 2 == 0) centerX + value else bottom - value
    }
