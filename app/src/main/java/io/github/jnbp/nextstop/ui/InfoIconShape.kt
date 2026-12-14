package io.github.jnbp.nextstop.ui

/**
 * The shape of the info icon ("i" in a ring, see InfoIcon), on a grid of 24 by 24 units: a ring
 * of stroke 2 filling the box, a dot of radius 1.5 at 7.3 and a stem with round caps from 10.6
 * to 17.3 of stroke 2.3, all on the vertical middle line. As offsets from the centre of a box
 * [side] pixels wide, so it is centred exactly whatever the size.
 */
internal class InfoIconShape(side: Float) {
    private val unit = side / INFO_GRID
    val ringStroke = 2f * unit
    // Drawn on the middle of its stroke, so the ring's outer edge is the edge of the box.
    val ringRadius = side / 2f - ringStroke / 2f
    val dotRadius = 1.5f * unit
    val dotY = (7.3f - INFO_GRID / 2f) * unit
    val stemStroke = 2.3f * unit
    val stemTop = (10.6f - INFO_GRID / 2f) * unit
    val stemBottom = (17.3f - INFO_GRID / 2f) * unit

    /** The top of the "i" (its dot) and its bottom (the round cap of its stem), from the centre. */
    val glyphTop get() = dotY - dotRadius
    val glyphBottom get() = stemBottom + stemStroke / 2f
}

private const val INFO_GRID = 24f
