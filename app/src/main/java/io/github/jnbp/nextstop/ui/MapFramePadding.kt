package io.github.jnbp.nextstop.ui

import kotlin.math.roundToInt

/** rv132: the least room in dp the framing of the map leaves between what covers its top and its bottom. */
internal const val MAP_FRAME_MIN_ROOM_DP = 120f

/** rv132: the margin in dp that is kept at a cover where the room is tight (see mapFramePadding). */
private const val MAP_FRAME_TIGHT_MARGIN_DP = 8f

/**
 * The room the page leaves free on the map, as padding in pixels on top and at the bottom (see
 * AppRoot's framePadding): below what covers its top ([coverTop], the lower edge of the blue box and
 * its chips; px from the top of the map) and above what covers its bottom ([coverBottom], the upper
 * edge of the sheet), [marginDp] clear of each, and above the room of the floating "centre on me"
 * button ([locateRoomDp], #165). NaN covers are unknown: [topDp] and [bottomDp] stand for them.
 *
 * rv132 (the walkthrough of 11.12.: on the live trip's map with the sheet half up the route lay under
 * the blue box): where less than MAP_FRAME_MIN_ROOM_DP is left, the framing fell back to the fixed
 * paddings, which lie inside the blue box on a phone. Now the room is won step by step instead: first
 * the button's room goes, then the margins shrink to a few dp, then the sheet (see-through at its
 * edge, and pulled down at will) gives the rest; never the blue box. Only where the box itself leaves
 * less than that room below it, or the height is unknown, the designed paddings hold as before.
 */
internal fun mapFramePadding(
    height: Float,
    coverTop: Float,
    coverBottom: Float,
    topDp: Int,
    bottomDp: Int,
    marginDp: Float,
    locateRoomDp: Float,
    density: Float,
): Pair<Int, Int> {
    val least = MAP_FRAME_MIN_ROOM_DP * density
    val knownTop = !coverTop.isNaN() && coverTop > 0f && (height.isNaN() || coverTop < height)
    val knownBottom = !coverBottom.isNaN() && !height.isNaN() && coverBottom > 0f && coverBottom < height
    val locate = locateRoomDp * density
    fun top(margin: Float) = if (knownTop) coverTop + margin * density else topDp * density
    fun bottom(margin: Float) = if (knownBottom) height - coverBottom + margin * density else bottomDp * density
    fun result(top: Float, bottom: Float) = top.roundToInt() to bottom.roundToInt()
    if (height.isNaN()) return result(top(marginDp), bottom(marginDp) + locate)
    fun fits(top: Float, bottom: Float) = height - top - bottom >= least
    if (fits(top(marginDp), bottom(marginDp) + locate)) return result(top(marginDp), bottom(marginDp) + locate)
    if (fits(top(marginDp), bottom(marginDp))) return result(top(marginDp), bottom(marginDp))
    val tight = MAP_FRAME_TIGHT_MARGIN_DP
    if (fits(top(tight), bottom(tight))) return result(top(tight), bottom(tight))
    // The sheet gives the rest, as long as something is left below the blue box at all.
    val top = top(tight)
    if (knownTop && height - top >= least) return result(top, (height - top - least).coerceAtLeast(0f))
    return result(topDp * density, bottomDp * density)
}
