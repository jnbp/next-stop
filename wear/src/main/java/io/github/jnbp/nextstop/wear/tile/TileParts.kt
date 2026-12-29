package io.github.jnbp.nextstop.wear.tile

import android.content.Context
import androidx.wear.protolayout.ColorBuilders
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.complication.countdownLabel
import io.github.jnbp.nextstop.wear.complication.countdownMinutes
import io.github.jnbp.nextstop.wear.data.Departure
import io.github.jnbp.nextstop.wear.data.Journey
import io.github.jnbp.nextstop.wear.data.badgeLine
import io.github.jnbp.nextstop.wear.data.discLabelSp
import io.github.jnbp.nextstop.wear.data.compactStopName
import io.github.jnbp.nextstop.wear.data.bandShares
import io.github.jnbp.nextstop.wear.data.lineArgb
import io.github.jnbp.nextstop.wear.data.minutesUntil
import io.github.jnbp.nextstop.wear.data.mixArgb
import io.github.jnbp.nextstop.wear.data.onLineArgb
import io.github.jnbp.nextstop.wear.data.stopNameParts
import io.github.jnbp.nextstop.wear.ui.clock

/*
 * The parts of the tiles in the look of the app (r30wear): departures as capsules in the colour
 * of their line with the minutes in a black disc (lime within three minutes), the trip with its
 * upper part in the line colour, and a journey as a band of its line colours. Built with the
 * plain protolayout builders; colours as the app's (line colours and the ink on them as the
 * phone, see onLineArgb). [pale] draws a part of offline data dimmed.
 */

// The lime of the minutes within three minutes, and the black of the discs.
private const val LIME = 0xFFC8F16BL
private const val BLACK = 0xFF000000L
private const val WHITE = 0xFFFFFFFFL
private const val SOON_MINUTES = 3L

// The width of the colour band of a journey on the tile (dp).
private const val BAND_WIDTH_DP = 128f

private fun color(argb: Long) = ColorBuilders.argb(argb.toInt())

/** A plain text of the tile in [argb], [size] sp, bold or not, up to [lines] lines. */
internal fun tileText(value: String, argb: Long, size: Float, bold: Boolean, lines: Int = 1): LayoutElementBuilders.LayoutElement =
    LayoutElementBuilders.Text.Builder()
        .setText(value)
        .setMaxLines(lines)
        // An ellipsis where it is too long (r36wear: a destination was cut hard at the capsule's edge).
        .setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE)
        .setFontStyle(
            LayoutElementBuilders.FontStyle.Builder()
                .setColor(color(argb))
                .setSize(DimensionBuilders.sp(size))
                .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL)
                .build(),
        )
        .build()

private fun spacer(width: Float = 0f, height: Float = 0f): LayoutElementBuilders.LayoutElement =
    LayoutElementBuilders.Spacer.Builder().setWidth(DimensionBuilders.dp(width)).setHeight(DimensionBuilders.dp(height)).build()

private fun background(argb: Long, radius: Float) = ModifiersBuilders.Background.Builder()
    .setColor(color(argb))
    .setCorner(ModifiersBuilders.Corner.Builder().setRadius(DimensionBuilders.dp(radius)).build())
    .build()

private fun padding(start: Float, end: Float, vertical: Float) = ModifiersBuilders.Padding.Builder()
    .setStart(DimensionBuilders.dp(start))
    .setEnd(DimensionBuilders.dp(end))
    .setTop(DimensionBuilders.dp(vertical))
    .setBottom(DimensionBuilders.dp(vertical))
    .build()

/** The minutes ("4'", "now", the clock from an hour on) in a black disc, lime when soon. */
private fun minutesDisc(label: String, soon: Boolean, pale: Boolean, size: Float = 34f): LayoutElementBuilders.LayoutElement =
    LayoutElementBuilders.Box.Builder()
        .setWidth(DimensionBuilders.dp(size))
        .setHeight(DimensionBuilders.dp(size))
        .setModifiers(ModifiersBuilders.Modifiers.Builder().setBackground(background(BLACK, size / 2f)).build())
        // rv135: sized to the disc, so "Jetzt"/"Now" stays inside it (see discLabelSp).
        .addContent(tileText(label, if (pale) 0xFF9AA0A6L else if (soon) LIME else WHITE, discLabelSp(label, size, if (size < 30f) 12f else 14f), bold = true))
        .build()

/** The countdown label of [time] at [now] as the complications have it. */
internal fun tileMinutes(context: Context, time: Long, now: Long): String = countdownLabel(
    countdownMinutes(time, now),
    clock(time),
    context.getString(R.string.now),
    context.getString(R.string.minutes_short),
)

/**
 * One departure as a capsule in its line colour: the line and direction, the minutes in a disc.
 * [compact] (r34tiles): line and direction in one row and a smaller disc, so three fit a tile.
 */
internal fun departureCapsule(context: Context, departure: Departure, now: Long, pale: Boolean, compact: Boolean = false): LayoutElementBuilders.LayoutElement {
    if (compact && tileExpressive) return expressiveDepartureRow(context, departure, now, pale)
    val line = lineArgb(departure.line, departure.product, departure.color)
    val ground = if (pale) mixArgb(line, BLACK, 0.55) else line
    val ink = onLineArgb(line)
    val time = departure.time ?: now
    val soon = minutesUntil(time, now) <= SOON_MINUTES
    if (compact) {
        return LayoutElementBuilders.Row.Builder()
            .setWidth(DimensionBuilders.expand())
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setBackground(background(ground, 15f)).setPadding(padding(9f, 2f, 2f)).build())
            .addContent(tileText(badgeLine(departure.line) ?: departure.line, ink, 13f, bold = true))
            .addContent(spacer(width = 5f))
            .addContent(
                LayoutElementBuilders.Box.Builder()
                    .setWidth(DimensionBuilders.expand())
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_START)
                    .addContent(tileText(tileStopName(departure.direction, TILE_CAPSULE_NAME_MAX_CHARS), ink, 11.5f, bold = true))
                    .build(),
            )
            .addContent(spacer(width = 3f))
            .addContent(minutesDisc(tileMinutes(context, time, now), soon, pale, size = 26f))
            .build()
    }
    val words = LayoutElementBuilders.Column.Builder()
        .setWidth(DimensionBuilders.expand())
        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_START)
        .addContent(tileText(badgeLine(departure.line) ?: departure.line, ink, 14f, bold = true))
        .addContent(tileText(tileStopName(departure.direction, TILE_TITLE_MAX_CHARS), ink, 12f, bold = true))
        .build()
    return LayoutElementBuilders.Row.Builder()
        .setWidth(DimensionBuilders.expand())
        .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
        .setModifiers(ModifiersBuilders.Modifiers.Builder().setBackground(background(ground, 22f)).setPadding(padding(10f, 4f, 3f)).build())
        .addContent(words)
        .addContent(spacer(width = 4f))
        .addContent(minutesDisc(tileMinutes(context, time, now), soon, pale))
        .build()
}

/**
 * The trip: an upper part in the colour of its line ([line] null: the dark tint) with the line
 * and what to do, below it the minutes in lime and the platform or hint ([lines] of tripLines).
 */
internal fun tripCapsule(lineArgbOrNull: Long?, lines: List<String>): LayoutElementBuilders.LayoutElement {
    val ground = lineArgbOrNull ?: 0xFF2A2D34L
    val ink = if (lineArgbOrNull != null) onLineArgb(lineArgbOrNull) else WHITE
    val column = LayoutElementBuilders.Column.Builder()
        .setWidth(DimensionBuilders.expand())
        .setModifiers(ModifiersBuilders.Modifiers.Builder().setBackground(background(ground, 20f)).setPadding(padding(12f, 12f, 5f)).build())
    lines.getOrNull(1)?.let { column.addContent(tileText(it, ink, 14f, bold = true, lines = 2)) }
    val outer = LayoutElementBuilders.Column.Builder().setWidth(DimensionBuilders.expand()).addContent(column.build())
    lines.getOrNull(0)?.let { outer.addContent(spacer(height = 3f)).addContent(tileText(it, LIME, 18f, bold = true)) }
    lines.getOrNull(2)?.let { outer.addContent(tileText(it, WHITE, 13f, bold = false, lines = 2)) }
    return outer.build()
}

/**
 * A journey as a band of its line colours (each ride as long as it takes, walks as thin grey
 * parts, see bandShares), the minutes big, the times and changes small.
 */
internal fun journeyBand(context: Context, journey: Journey, now: Long): LayoutElementBuilders.LayoutElement {
    val legs = journey.legs
    val shares = bandShares(legs.map { (it.arrival - it.departure) / 60_000L }, legs.map { !it.walking }, 0.2f)
    val band = LayoutElementBuilders.Row.Builder().setWidth(DimensionBuilders.expand()).setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
    legs.forEachIndexed { index, leg ->
        val share = shares.getOrElse(index) { 0f }
        if (share <= 0f) return@forEachIndexed
        // Fixed widths of a band that fits the main slot of the smallest round tile.
        val width = DimensionBuilders.dp((share * BAND_WIDTH_DP - 2f).coerceAtLeast(2f))
        if (leg.walking) {
            band.addContent(
                LayoutElementBuilders.Box.Builder().setWidth(width).setHeight(DimensionBuilders.dp(2f))
                    .setModifiers(ModifiersBuilders.Modifiers.Builder().setBackground(background(0xFF8A90A0L, 1f)).build()).build(),
            )
        } else {
            val argb = lineArgb(leg.line, leg.product, leg.color)
            band.addContent(
                LayoutElementBuilders.Box.Builder().setWidth(width).setHeight(DimensionBuilders.dp(18f))
                    .setModifiers(ModifiersBuilders.Modifiers.Builder().setBackground(background(argb, 9f)).build())
                    .addContent(tileText(badgeLine(leg.line) ?: "", onLineArgb(argb), 11f, bold = true))
                    .build(),
            )
        }
        band.addContent(spacer(width = 2f))
    }
    val changes = if (journey.transfers == 0) context.getString(R.string.direct) else context.getString(R.string.changes, journey.transfers)
    val column = LayoutElementBuilders.Column.Builder().setWidth(DimensionBuilders.expand())
    // Without a ride the band is only a walk: it says so in words too.
    if (journey.rides.isEmpty()) column.addContent(tileText(context.getString(R.string.r6comp_on_foot), WHITE, 13f, bold = true))
    return column
        .addContent(band.build())
        .addContent(spacer(height = 4f))
        .addContent(tileText(tileMinutes(context, journey.departure, now), WHITE, 22f, bold = true))
        .addContent(tileText("${clock(journey.departure)}–${clock(journey.arrival)} · $changes", 0xFFC4C7CFL, 12f, bold = false))
        .build()
}

/**
 * A stop's name for a line of a tile (r37wear): as shown (see stopNameParts) where it has at most
 * [max] letters, else short (see compactStopName: "Berlin Hbf" for "S+U Berlin Hauptbahnhof").
 */
internal fun tileStopName(name: String, max: Int): String =
    tileTitle(listOf(stopNameParts(name).title, compactStopName(name)), max)

// The letters of a stop's name in a compact capsule beside its line and minutes, and of " · 350 m" after a name.
internal const val TILE_CAPSULE_NAME_MAX_CHARS = 13
internal const val STOP_METRES_CHARS = 8
