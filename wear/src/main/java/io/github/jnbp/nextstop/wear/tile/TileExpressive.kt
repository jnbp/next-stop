package io.github.jnbp.nextstop.wear.tile

import android.content.Context
import androidx.wear.protolayout.ColorBuilders
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.complication.countdownMinutes
import io.github.jnbp.nextstop.wear.data.Departure
import io.github.jnbp.nextstop.wear.data.Journey
import io.github.jnbp.nextstop.wear.data.LineTones
import io.github.jnbp.nextstop.wear.data.StepKind
import io.github.jnbp.nextstop.wear.data.TransferComfort
import io.github.jnbp.nextstop.wear.data.TripSnapshot
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.accentOnDarkArgb
import io.github.jnbp.nextstop.wear.data.discLabelSp
import io.github.jnbp.nextstop.wear.data.lineArgb
import io.github.jnbp.nextstop.wear.data.lineTones
import io.github.jnbp.nextstop.wear.ui.clock

/*
 * The tiles in the expressive look (see ui/Look.kt): cards in the tones of the lines instead of
 * lines of text. The same data, titles and taps as the classic faces (TileContent.kt), which ask
 * [tileExpressive] and take their main part from here.
 */

/** Whether the tiles are drawn in the expressive look, as the app (read with every tile request). */
internal val tileExpressive: Boolean get() = !WatchStore.classicDesign.value

private const val WHITE = 0xFFFFFFFFL
private const val CARD_GREY = 0xFF1E222BL
private const val ON_TIME = 0xFF6FE0A0L
private const val LATE = 0xFFFF8A80L

// The gap between two cards, and the share of the screen the left one of two is wide.
private const val CARD_GAP = 4f
private const val LEFT_SHARE = 0.46f

private typealias Element = LayoutElementBuilders.LayoutElement

private fun gap(width: Float = 0f, height: Float = 0f): Element =
    LayoutElementBuilders.Spacer.Builder().setWidth(DimensionBuilders.dp(width)).setHeight(DimensionBuilders.dp(height)).build()

/** A card of [height] dp ([width] dp wide, null: all there is) in [ground] with [parts] under each other. */
private fun card(ground: Long, radius: Float, height: Float?, parts: List<Element>, width: Float? = null): Element {
    val column = LayoutElementBuilders.Column.Builder().setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
    parts.forEach { column.addContent(it) }
    val box = LayoutElementBuilders.Box.Builder()
        .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder()
                .setBackground(
                    ModifiersBuilders.Background.Builder()
                        .setColor(ColorBuilders.argb(ground.toInt()))
                        .setCorner(ModifiersBuilders.Corner.Builder().setRadius(DimensionBuilders.dp(radius)).build())
                        .build(),
                )
                .setPadding(
                    ModifiersBuilders.Padding.Builder()
                        .setStart(DimensionBuilders.dp(8f)).setEnd(DimensionBuilders.dp(8f))
                        .setTop(DimensionBuilders.dp(3f)).setBottom(DimensionBuilders.dp(3f))
                        .build(),
                )
                .build(),
        )
        .addContent(column.build())
    if (width != null) box.setWidth(DimensionBuilders.dp(width)) else box.setWidth(DimensionBuilders.expand())
    if (height != null) box.setHeight(DimensionBuilders.dp(height))
    return box.build()
}

/** The tones of the accent of the watch: what belongs to no line. */
private fun accentTones(): LineTones = lineTones(accentOnDarkArgb(WatchStore.accent.value))

/** How high the cards of a tile may be together on a screen [screenDp] wide. */
private fun cardsHeight(screenDp: Float): Float = tileMainHeightDp(screenDp).coerceIn(84f, 132f)

/**
 * One departure: the badge of its line, where it goes, and the minutes on a disc in the light
 * tone of the line, the row in the dark one; as high as the classic compact capsule.
 */
internal fun expressiveDepartureRow(context: Context, departure: Departure, now: Long, pale: Boolean): Element {
    val tones = lineTones(lineArgb(departure.line, departure.product, departure.color))
    val disc = if (pale) tones.mid else tones.main
    val label = tileMinutes(context, departure.time ?: now, now)
    val minutes = LayoutElementBuilders.Box.Builder()
        .setWidth(DimensionBuilders.dp(DISC_DP))
        .setHeight(DimensionBuilders.dp(DISC_DP))
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder()
                .setBackground(
                    ModifiersBuilders.Background.Builder()
                        .setColor(ColorBuilders.argb(disc.toInt()))
                        .setCorner(ModifiersBuilders.Corner.Builder().setRadius(DimensionBuilders.dp(DISC_DP / 2f)).build())
                        .build(),
                )
                .build(),
        )
        .addContent(tileText(label, if (pale) tones.soft else tones.onMain, discLabelSp(label, DISC_DP, 14f), bold = true))
        .build()
    return LayoutElementBuilders.Row.Builder()
        .setWidth(DimensionBuilders.expand())
        .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder()
                .setBackground(
                    ModifiersBuilders.Background.Builder()
                        .setColor(ColorBuilders.argb(tones.deep.toInt()))
                        .setCorner(ModifiersBuilders.Corner.Builder().setRadius(DimensionBuilders.dp(TILE_CAPSULE_DP / 2f)).build())
                        .build(),
                )
                .setPadding(
                    ModifiersBuilders.Padding.Builder()
                        .setStart(DimensionBuilders.dp(7f)).setEnd(DimensionBuilders.dp(2f))
                        .setTop(DimensionBuilders.dp(2f)).setBottom(DimensionBuilders.dp(2f))
                        .build(),
                )
                .build(),
        )
        .addContent(lineBadge(departure.line, departure.product, departure.color, size = 12f))
        .addContent(gap(width = 5f))
        .addContent(
            LayoutElementBuilders.Box.Builder()
                .setWidth(DimensionBuilders.expand())
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_START)
                .addContent(tileText(tileStopName(departure.direction, TILE_CAPSULE_NAME_MAX_CHARS), if (pale) tones.soft else WHITE, 12.5f, bold = true))
                .build(),
        )
        .addContent(gap(width = 3f))
        .addContent(minutes)
        .build()
}

// The disc of the minutes: with the padding of the row as high as a compact capsule (TILE_CAPSULE_DP).
private const val DISC_DP = 26f

/**
 * The trip as cards: the minutes to the next step big in the colour of its line under what
 * they count ("Aussteigen in") with [detail] below; beside it the clock time and, below, what follows
 * (the next line at a change, the platform before a ride, else the stops left).
 */
internal fun expressiveTrip(context: Context, trip: TripSnapshot, detail: String?, at: Long, screenDp: Float): Element {
    val line = trip.line?.takeIf { trip.kind == StepKind.Board || trip.kind == StepKind.GetOff }
    val tones = if (line != null) lineTones(lineArgb(line, trip.product, trip.color)) else accentTones()
    val height = cardsHeight(screenDp)
    val label = tileMinutes(context, trip.time, at)
    val small = screenDp < SMALL_SCREEN_DP
    val left = card(
        tones.main, 30f, height, width = screenDp * LEFT_SHARE,
        parts = listOfNotNull(
            tileText(tripHead(context, trip, at), tones.onMain, if (small) 10.5f else 12f, bold = true),
            tileText(label, tones.onMain, if (label.length > 3) (if (small) 22f else 27f) else if (small) 30f else 40f, bold = true),
            detail?.let { tileText(it, tones.onMain, if (small) 10.5f else 11.5f, bold = true, lines = 2) },
        ),
    )
    val half = (height - CARD_GAP) / 2f
    val above = card(
        tones.mid, 22f, half,
        listOf(
            tileText(clock(trip.time), WHITE, 16f, bold = true),
        ),
    )
    val next = trip.next?.takeIf { trip.kind == StepKind.GetOff }
    val nextLine = next?.line
    val below = when {
        next != null && nextLine != null -> {
            val after = lineTones(lineArgb(nextLine, next.product, next.color))
            card(after.main, 22f, half, listOf(tileText(context.getString(R.string.look_then), after.onMain, 11f, bold = true), tileText(nextLine, after.onMain, 16f, bold = true)))
        }
        trip.kind == StepKind.Board && line != null -> card(
            tones.deep, 22f, half,
            listOfNotNull(lineBadge(line, trip.product, trip.color, size = 14f), tripPlatformText(context, trip)?.let { tileText(it, WHITE, 12f, bold = true) }),
        )
        else -> null
    }
    val side = LayoutElementBuilders.Column.Builder().setWidth(DimensionBuilders.expand()).addContent(above)
    if (below != null) side.addContent(gap(height = CARD_GAP)).addContent(below)
    return LayoutElementBuilders.Row.Builder()
        .setWidth(DimensionBuilders.expand())
        .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
        .addContent(left)
        .addContent(gap(width = CARD_GAP))
        .addContent(side.build())
        .build()
}

// Below this width a watch is a small one: the big card writes smaller.
private const val SMALL_SCREEN_DP = 210f

/** What the minutes of the big card count: "Aussteigen in", from an hour on (a clock time) "Aussteigen um", at last "Aussteigen". */
private fun tripHead(context: Context, trip: TripSnapshot, at: Long): String {
    val minutes = countdownMinutes(trip.time, at)
    val words = when {
        trip.kind == StepKind.GetOff && trip.change -> Triple(R.string.r30wear_change_in, R.string.r38rwatch_change_at, R.string.change_label)
        trip.kind == StepKind.GetOff -> Triple(R.string.r30wear_get_off_in, R.string.r38rwatch_get_off_at, R.string.look_get_off)
        trip.kind == StepKind.WalkToEnd -> Triple(R.string.look_arrive_in, R.string.look_arrive_at, R.string.look_arrive)
        trip.leave -> Triple(R.string.look_leave_in, R.string.look_leave_at, R.string.r30wear_leave)
        else -> Triple(R.string.r30wear_departs_in_label, R.string.r30wear_departs_at_label, R.string.look_departs)
    }
    return context.getString(if (minutes == null) words.second else if (minutes <= 0L) words.third else words.first)
}

/** The colour of the ring of the trip tile: the light tone of its line. */
internal fun expressiveRingArgb(argb: Long): Long = lineTones(argb).main

/**
 * A way to a place as two cards: [headline] big ("Los in 9 min", or the times) with [facts]
 * and the level of the changes below it on the accent, and the lines of [journey] with the next one [after] it.
 */
internal fun expressiveWay(context: Context, headline: String, facts: String, journey: Journey, comfort: TransferComfort, after: String? = null): Element {
    val tones = accentTones()
    return stack(
        listOf(
            card(tones.main, 28f, null, listOf(tileText(headline, tones.onMain, if (headline.length > 12) 20f else 23f, bold = true), tileText(facts + " · " + comfortName(context, comfort), tones.onMain, 12.5f, bold = true))),
            card(
                CARD_GREY, 22f, null,
                listOfNotNull(lineBand(context, journey), after?.let { small(it) }),
            ),
        ),
        gap = CARD_GAP,
    )
}

/** The next appointment: what and where on a grey card, [words] when to leave (null: not known) with the lines on the accent. */
internal fun expressiveAppointment(context: Context, name: String, place: String, words: String?, kind: LeaveKind?, journey: Journey?): Element {
    val tones = accentTones()
    val parts = ArrayList<Element>()
    parts += card(CARD_GREY, 22f, null, listOf(tileText(name, WHITE, 14f, bold = true), tileText(place, 0xFFC4C7CFL, 11.5f, bold = false)))
    if (words != null && journey != null) {
        parts += card(tones.deep, 24f, null, listOf(tileText(words, if (kind == LeaveKind.Late) LATE else if (kind == LeaveKind.Exact) ON_TIME else WHITE, if (words.length > 16) 15f else 19f, bold = true), gap(height = 2f), lineBand(context, journey)))
    }
    return stack(parts, gap = CARD_GAP)
}
