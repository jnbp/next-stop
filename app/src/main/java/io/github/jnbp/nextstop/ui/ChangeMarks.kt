package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.WaitTone
import io.github.jnbp.nextstop.ui.theme.TEXT_CONTRAST
import io.github.jnbp.nextstop.ui.theme.overArgb
import io.github.jnbp.nextstop.ui.theme.readableOnAll

/*
 * How the change between two rides of a journey column shows in the chart, free of Compose so
 * it can be tested. The owner (20.11.): the plain minutes between the blocks ("18′"), in the colour
 * of the change's level, where they are readable. r51 (the owner): where the gap has no room
 * for them, the minutes sit as a small chip on the seam between the two blocks, centred on the
 * column (before, r50, they stood in the margin left of the blocks, which read as belonging to
 * nothing). The chip never covers the name of a line in a short block (see seamChipPlace).
 */

/** The forms of the mark of a change in the chart (see changeMarkForm). */
internal enum class ChangeMarkForm {
    /** The minutes as plain text in the gap between the blocks, which has room for them. */
    Minutes,

    /**
     * r51: the minutes as a small chip that sits on the seam between the two blocks, centred on
     * the column (r59: no outline, a soft ground only where it lies on a block, see seamChipNeedsGround): a gap too low for a line of text between the blocks
     * (a change of a minute or two, or a chart zoomed far out). Where it lies: see seamChipPlace.
     */
    Chip,
}

/**
 * The form of the mark of a change of [minutes] by the clock (below 0 where the next ride leaves
 * before the arriving one comes in), where the gap holds [room] (2 a line of text, less: none,
 * see ColumnLook.gapRoom). The minutes always show as a number in the colour of the level, "0′"
 * and "1′" too (r50): plain between the blocks where they fit, else as a chip on the seam (r51);
 * never beside the blocks, never a dot in their place, never nothing. ([risky] no longer decides
 * the form: every change shows.) Where the chip is too wide for the column itself the drawing
 * falls back to a dot (see ChangeMark).
 */
@Suppress("UNUSED_PARAMETER")
internal fun changeMarkForm(minutes: Long, risky: Boolean, room: Int): ChangeMarkForm =
    if (room >= 2) ChangeMarkForm.Minutes else ChangeMarkForm.Chip

/*
 * r59, the look of the chip (the owner: the small outlined pill with the number was not pretty;
 * what stays: the minutes of a change always show as a number). Three signals lay on 12 dp: a
 * coloured extra-bold number, a coloured outline and a hard notch of the card colour across two
 * saturated blocks, and that on the shortest changes, where the blocks are the most colourful
 * part of the column. Now: no outline; the number in the colour of its level only where the
 * level matters (Knapp, Sprint, a missed change), in the muted ink otherwise; and a soft ground
 * (the card colour, a little see-through, no edge) only where the number lies on a block.
 */

/** Whether the number of a change of [tone] on the seam is in the colour of its level: Knapp and Sprint, and a [missed] change; a relaxed or normal change and a long wait are in the muted ink. */
internal fun seamChipLevelInk(tone: WaitTone, missed: Boolean): Boolean = missed || tone == WaitTone.Tight || tone == WaitTone.Sprint

/** How much of the card colour the soft ground of the chip has (the block colours shimmer through at the rest). */
internal const val SEAM_CHIP_GROUND_ALPHA = 0.92f

/**
 * Whether the chip at [chip] needs its soft ground: only where it reaches into a block, above
 * [seamTop] or below [seamBottom] (dp, see seamChipPlace). A chip that lies wholly in the gap
 * between the blocks stands on the ground of the chart, as the plain minutes do.
 */
internal fun seamChipNeedsGround(chip: SeamChip, seamTop: Float, seamBottom: Float): Boolean =
    chip.top < seamTop - 0.25f || chip.bottom > seamBottom + 0.25f

/** The soft ground of the chip on a chart whose cards are [card] (ARGB): that colour at SEAM_CHIP_GROUND_ALPHA. */
internal fun seamChipGroundArgb(card: Int): Int = (card and 0x00FFFFFF) or ((SEAM_CHIP_GROUND_ALPHA * 255f + 0.5f).toInt() shl 24)

/**
 * The colour of the number on the chip (ARGB): [ink] (the level colour or the muted ink of the
 * palette), moved as little as it takes to be readable as text on the card itself and on the
 * soft ground over any block colour (the darkest and the lightest a line can have). The inks
 * of the app's own palettes pass as they are; an own accent or the colours of the system may
 * not, and then the number gives way, not the reader.
 */
internal fun seamChipInkArgb(ink: Int, card: Int): Int {
    val soft = seamChipGroundArgb(card)
    return readableOnAll(intArrayOf(card or (0xFF shl 24), overArgb(soft, 0xFF000000.toInt()), overArgb(soft, 0xFFFFFFFF.toInt())), ink, TEXT_CONTRAST)
}

/**
 * rv59: the ink of the minutes of a change in the chart (ARGB), wherever they stand: on the seam
 * (the chip) and as the plain minutes between two blocks, so one change never shows in its
 * level colour in one place and grey in another. [levelInk] is the colour of its level (the red
 * of a missed change), [muted] the muted ink; see seamChipLevelInk and seamChipInkArgb.
 */
internal fun changeMarkInkArgb(tone: WaitTone, missed: Boolean, levelInk: Int, muted: Int, card: Int): Int =
    seamChipInkArgb(if (seamChipLevelInk(tone, missed)) levelInk else muted, card)

/**
 * rv59: the ink of the name of a line on the chip of a block too low for it (and of that name in
 * the chip it shares with a change): the colour of the line ([line], ARGB), made readable as the
 * number of a change is, on the card and on the soft ground over any block. The chip has no
 * outline since rv59, as the chip of a change.
 */
internal fun lineChipInkArgb(line: Int, card: Int): Int = seamChipInkArgb(line, card)

/** The height of the chip of a change on the seam of two blocks, and the least it shrinks to (dp at a font scale of 1). */
internal const val SEAM_CHIP_HEIGHT = 12f
internal const val SEAM_CHIP_LEAST = 10f

/** The air the chip keeps from the name of a line in a block (dp). */
internal const val SEAM_CHIP_AIR = 1f

/** Where the chip of a change lies in its column: its [top] and its [height] (dp, from the top of the column). */
internal data class SeamChip(val top: Float, val height: Float) {
    val bottom: Float get() = top + height
}

/**
 * How far a chip may reach into a ride block of [height] from its edge at the seam without
 * touching the name of the line, which is [label] high and centred in the block (0 for a block
 * too low for a name: half of it then, so a thin bar is never hidden whole). All in dp.
 */
internal fun seamChipReach(height: Float, label: Float): Float =
    if (label <= 0f) (height / 2f).coerceAtLeast(0f) else ((height - label) / 2f - SEAM_CHIP_AIR).coerceAtLeast(0f)

/**
 * Where the chip of a change lies (see ChangeMarkForm.Chip). The seam runs from [seamTop] (the
 * lower edge of the arriving ride's block) to [seamBottom] (the upper edge of the next one;
 * the same where they touch). [upperReach] and [lowerReach] say how far the chip may reach
 * into each block (see seamChipReach). All in dp.
 *
 *  - Room for the whole chip ([full] high): centred on the seam where that keeps both names
 *    free, else shifted towards the block that has the room, just as far as needed.
 *  - Less room than that: the chip shrinks, down to [least], and fills the room there is.
 *  - Not even room for the least chip (two low blocks with names): the least chip in the
 *    middle of the room, so it takes the same little off both names and hides neither.
 *
 * The chip is never clipped and never moves sideways (it is centred on the column).
 */
internal fun seamChipPlace(
    seamTop: Float,
    seamBottom: Float,
    upperReach: Float,
    lowerReach: Float,
    full: Float = SEAM_CHIP_HEIGHT,
    least: Float = SEAM_CHIP_LEAST,
): SeamChip {
    val bottom = maxOf(seamBottom, seamTop)
    // The room the chip may take: the gap and what each block gives.
    val from = seamTop - upperReach.coerceAtLeast(0f)
    val to = bottom + lowerReach.coerceAtLeast(0f)
    val height = (to - from).coerceIn(minOf(least, full), full)
    val seam = (seamTop + bottom) / 2f
    val centre = if (to - from >= height) seam.coerceIn(from + height / 2f, to - height / 2f) else (from + to) / 2f
    return SeamChip(centre - height / 2f, height)
}

/**
 * How a ride block too low for the name of its line says which line it is (r52): not at all
 * (it has its name, or is no single ride), by a chip of its own centred on the block, or in
 * one chip with the minutes of the change below it ("U4 · 2′") or above it ("2′ · U4"), where
 * the two would lie on each other.
 */
internal enum class LineChipForm { None, Own, WithBelow, WithAbove }

// rv132: a ride block lower than this is drawn as a thin bar at least CHIP_THIN_BAR high (as
// SMALL_BLOCK and THIN_BAR in Connections.kt).
internal const val CHIP_THIN_BLOCK = 5f
internal const val CHIP_THIN_BAR = 3f

/**
 * rv132: [place] of the chip of [block] where that block is a thin bar: as it is where it lies centred
 * on the bar (within 1 dp) or clear of it, else moved down to just below the bar ([air] between).
 */
internal fun clearOfThinBar(place: SeamChip, block: ChipBlock, air: Float = SEAM_CHIP_AIR): SeamChip {
    if (block.height >= CHIP_THIN_BLOCK) return place
    val barTop = block.top
    val barBottom = block.top + maxOf(block.height, CHIP_THIN_BAR)
    val overlaps = place.top < barBottom + air && place.bottom > barTop - air
    val centred = kotlin.math.abs((place.top + place.bottom) / 2f - (barTop + barBottom) / 2f) <= 1f
    return if (!overlaps || centred) place else SeamChip(barBottom + air, place.height)
}

/**
 * How far a chip may reach below the top of the arrival time under a column (dp at a font scale of
 * 1): the empty edge of both lines of text, so their letters do not touch yet.
 */
internal const val CHIP_OVER_ARRIVAL = 5f

/** The chip of the line of a low block: its [form] and where it lies ([place]; for a shared chip the one chip of both). */
internal data class LineChip(val form: LineChipForm, val place: SeamChip?)

/** A ride block of a column for [columnLineChips]: where it lies (dp) and whether it [wantsChip] (too low for its name). */
internal data class ChipBlock(val top: Float, val height: Float, val wantsChip: Boolean)

private fun chipsTouch(a: SeamChip, b: SeamChip, air: Float): Boolean = a.top < b.bottom + air && b.top < a.bottom + air

/**
 * The chips of the lines of a column, one entry per block of [blocks] (top to bottom).
 * [marks] has, for every block, where the mark of the change below it lies (its chip on the
 * seam, or its minutes in the gap), null where there is none.
 *
 *  - A block that wants a chip gets one of the height [chip], centred on the block.
 *  - Where that would touch the mark of the change below (closer than [air]), the two become
 *    one chip between them ([LineChipForm.WithBelow]); else where it would touch the mark
 *    above, one chip with that ([LineChipForm.WithAbove]). A mark is shared with one block only.
 *  - No chip lies on the one above it: it moves down just as far as needed.
 *  - rv132: no chip reaches above [ceiling] (the top of the column's first stretch: above it stand
 *    its departure time and, in Plan B, the line of now), and a chip lies on a thin bar (a block lower
 *    than CHIP_THIN_BLOCK, drawn CHIP_THIN_BAR high at least) only centred on it, else wholly below
 *    it: half on it, the bar along its upper edge, it looked cut (the walkthrough of 11.12., "S2 · 5′").
 *  - A chip moved down until it has no room is left out: the colour of the block still says there is
 *    a ride, while a name over the minutes of the next change or over the arrival time ([bottom], the
 *    lowest a chip may reach) makes both unreadable (four short rides at the end of a column). The
 *    minutes of a change come before the name of a line: a chip with them moves up instead.
 */
internal fun columnLineChips(
    blocks: List<ChipBlock>,
    marks: List<SeamChip?>,
    chip: Float = SEAM_CHIP_HEIGHT,
    air: Float = SEAM_CHIP_AIR,
    ceiling: Float = Float.NEGATIVE_INFINITY,
    bottom: Float = Float.POSITIVE_INFINITY,
): List<LineChip> {
    val out = ArrayList<LineChip>(blocks.size)
    // The marks already shared with a block, and the lowest edge of what was placed so far.
    val shared = BooleanArray(blocks.size)
    var floor = ceiling
    for (index in blocks.indices) {
        val block = blocks[index]
        val above = marks.getOrNull(index - 1)?.takeIf { index > 0 }
        val below = marks.getOrNull(index)
        if (!block.wantsChip) {
            out.add(LineChip(LineChipForm.None, null))
            // The mark below stands by itself (unless the next block takes it): nothing may lie on it.
            continue
        }
        val centre = block.top + block.height / 2f
        val own = SeamChip(centre - chip / 2f, chip)
        // A mark above that was not shared stands where it is.
        val aboveFree = above != null && !shared[index - 1]
        val hitsBelow = below != null && chipsTouch(own, below, air)
        val hitsAbove = above != null && chipsTouch(own, above, air)
        fun between(mark: SeamChip): SeamChip {
            val middle = (centre + (mark.top + mark.bottom) / 2f) / 2f
            return SeamChip(middle - chip / 2f, chip)
        }
        val placed = when {
            hitsBelow -> {
                shared[index] = true
                var place = between(below!!)
                // Clear of a mark above that stays, and of the chip before.
                if (aboveFree && chipsTouch(place, above!!, air)) place = SeamChip(above.bottom + air, chip)
                LineChip(LineChipForm.WithBelow, place)
            }
            hitsAbove && aboveFree -> {
                shared[index - 1] = true
                LineChip(LineChipForm.WithAbove, between(above!!))
            }
            else -> LineChip(LineChipForm.Own, own)
        }
        val place = placed.place!!
        val lifted = if (place.top < floor) SeamChip(floor, place.height) else place
        val moved = clearOfThinBar(lifted, block, air)
        val onNext = placed.form == LineChipForm.Own && below != null && moved != own && chipsTouch(moved, below, air)
        if (onNext) {
            out.add(LineChip(LineChipForm.None, null))
            continue
        }
        floor = moved.bottom + air
        out.add(placed.copy(place = moved))
    }
    // From the bottom up: what reaches too low goes (a name) or moves up (a change), and what that
    // would then lie on does the same.
    var limit = bottom
    for (index in out.indices.reversed()) {
        val chipHere = out[index]
        val place = chipHere.place ?: continue
        val fitting = when {
            place.bottom <= limit -> place
            chipHere.form == LineChipForm.Own -> null
            else -> SeamChip(maxOf(limit - place.height, ceiling), place.height)
        }
        if (fitting !== place) out[index] = if (fitting == null) LineChip(LineChipForm.None, null) else chipHere.copy(place = fitting)
        if (fitting != null) limit = fitting.top - air
    }
    return out
}
