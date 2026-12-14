package io.github.jnbp.nextstop.wear.tile

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material3.ButtonColors
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.types.LayoutColor
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.TileBuilders
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.Journey
import io.github.jnbp.nextstop.wear.data.TransferComfort
import io.github.jnbp.nextstop.wear.data.levelArgb
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.inkOnArgb
import io.github.jnbp.nextstop.wear.data.badgeLine
import io.github.jnbp.nextstop.wear.data.lineArgb
import io.github.jnbp.nextstop.wear.data.onLineArgb
import io.github.jnbp.nextstop.wear.ui.MainActivity
import io.github.jnbp.nextstop.wear.ui.OpenRequest

/*
 * The faces of the tiles in the capsule style of the draft (r34tiles): a title, the main part,
 * the button at the edge, and for the trip a ring around the edge. A tile loads its data once and
 * draws a face for each entry of its timeline (see entryStarts), so its countdowns move on by
 * themselves between two requests (battery: no request every minute).
 */

/** One face of a tile: [main] opens [contentClick], the edge button [edge] opens [edgeClick]; [ring] around the edge. */
internal class Face(
    val title: String,
    val main: LayoutElementBuilders.LayoutElement,
    val edge: String,
    val edgeClick: ModifiersBuilders.Clickable,
    val contentClick: ModifiersBuilders.Clickable = edgeClick,
    val ring: TileRing? = null,
)

/** The ring around the edge: [fraction] of it filled in [argb]. */
internal class TileRing(val fraction: Float, val argb: Long)

private const val GREY = 0xFFC4C7CFL
private const val WHITE = 0xFFFFFFFFL
private const val TRACK = 0xFF2A2D34L
private const val RING_DP = 5f

private fun color(argb: Long) = ColorBuilders.argb(argb.toInt())

private fun spacer(width: Float = 0f, height: Float = 0f): LayoutElementBuilders.LayoutElement =
    LayoutElementBuilders.Spacer.Builder().setWidth(DimensionBuilders.dp(width)).setHeight(DimensionBuilders.dp(height)).build()

/** A tap that opens the app at [request] (its start page for null); [id] tells the taps of a tile apart. */
internal fun openClick(context: Context, id: String, request: OpenRequest?): ModifiersBuilders.Clickable =
    ModifiersBuilders.Clickable.Builder()
        .setId(id)
        .setOnClick(
            ActionBuilders.LaunchAction.Builder()
                .setAndroidActivity(
                    ActionBuilders.AndroidActivity.Builder()
                        .setPackageName(context.packageName)
                        .setClassName(MainActivity::class.java.name)
                        .apply {
                            if (request != null) {
                                OpenRequest.extras(request).forEach { (key, value) ->
                                    addKeyToExtraMapping(key, ActionBuilders.AndroidStringExtra.Builder().setValue(value).build())
                                }
                            }
                        }
                        .build(),
                )
                .build(),
        )
        .build()

/**
 * The face as the layout of a tile: the primary layout of Material 3, with the ring behind it
 * (on a screen [screenDp] wide, for the gap around the edge button). The edge button in the
 * accent of the app (r36wear), not the lavender of Material.
 */
internal fun MaterialScope.faceLayout(face: Face, screenDp: Float = DEFAULT_SCREEN_DP): LayoutElementBuilders.LayoutElement {
    // The whole main part opens the app too (#270), not only the button at the edge.
    val main = LayoutElementBuilders.Box.Builder()
        .setWidth(DimensionBuilders.expand())
        .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(face.contentClick).build())
        .addContent(face.main)
        .build()
    val layout = primaryLayout(
        titleSlot = { text(face.title.layoutString) },
        mainSlot = { main },
        bottomSlot = {
            textEdgeButton(onClick = face.edgeClick, colors = accentEdgeColors(), labelContent = { text(face.edge.layoutString) })
        },
    )
    val ring = face.ring ?: return layout
    return LayoutElementBuilders.Box.Builder()
        .setWidth(DimensionBuilders.expand())
        .setHeight(DimensionBuilders.expand())
        .addContent(ringArcs(ring, screenDp))
        .addContent(layout)
        .build()
}

/** The colours of the edge button: the accent of the app with its ink, as the buttons of the app. */
private fun accentEdgeColors(): ButtonColors {
    val accent = WatchStore.accent.value
    val ink = LayoutColor(inkOnArgb(accent).toInt())
    return ButtonColors(containerColor = LayoutColor(accent.toInt()), iconColor = ink, labelColor = ink, secondaryLabelColor = ink)
}

/** The width of a screen when the tile request does not say it (the small round watch). */
internal const val DEFAULT_SCREEN_DP = 192f

/**
 * The ring: a dark track and the part left, both open at the bottom where the edge button is
 * (r36wear: the ring ran behind it): from the left end of the gap clockwise over twelve o'clock
 * to its right end.
 */
private fun ringArcs(ring: TileRing, screenDp: Float): LayoutElementBuilders.LayoutElement {
    val gap = ringGapHalfDegrees(screenDp, RING_DP)
    val start = 180f + gap
    val open = 360f - 2f * gap
    fun arc(degrees: Float, argb: Long) = LayoutElementBuilders.Arc.Builder()
        .setAnchorAngle(DimensionBuilders.degrees(start))
        .setAnchorType(LayoutElementBuilders.ARC_ANCHOR_START)
        .addContent(
            LayoutElementBuilders.ArcLine.Builder()
                .setLength(DimensionBuilders.degrees(degrees))
                .setThickness(DimensionBuilders.dp(RING_DP))
                .setColor(color(argb))
                .setStrokeCap(LayoutElementBuilders.STROKE_CAP_ROUND)
                .build(),
        )
        .build()
    val box = LayoutElementBuilders.Box.Builder()
        .setWidth(DimensionBuilders.expand())
        .setHeight(DimensionBuilders.expand())
        .addContent(arc(open, TRACK))
    val filled = open * ring.fraction.coerceIn(0f, 1f)
    if (filled >= 1f) box.addContent(arc(filled, ring.argb))
    return box.build()
}

/**
 * The tile: one entry from each of [starts] (the first one now) to the next, the last one open,
 * each with the face [faceAt] draws for its start; asks for new data after [freshness] ms.
 */
internal fun MaterialScope.timelineTile(
    resourcesVersion: String,
    starts: List<Long>,
    freshness: Long,
    faceAt: (Long) -> Face,
    screenDp: Float = DEFAULT_SCREEN_DP,
): TileBuilders.Tile {
    val timeline = TimelineBuilders.Timeline.Builder()
    val shown = starts.ifEmpty { listOf(System.currentTimeMillis()) }
    shown.forEachIndexed { index, start ->
        val end = shown.getOrNull(index + 1) ?: Long.MAX_VALUE
        timeline.addTimelineEntry(
            TimelineBuilders.TimelineEntry.Builder()
                .setValidity(TimelineBuilders.TimeInterval.Builder().setStartMillis(start).setEndMillis(end).build())
                .setLayout(LayoutElementBuilders.Layout.fromLayoutElement(faceLayout(faceAt(start), screenDp)))
                .build(),
        )
    }
    return TileBuilders.Tile.Builder()
        .setResourcesVersion(resourcesVersion)
        .setFreshnessIntervalMillis(freshness)
        .setTileTimeline(timeline.build())
        .build()
}

/** A column of [parts], centred, with [gap] dp between them. */
internal fun stack(parts: List<LayoutElementBuilders.LayoutElement>, gap: Float = 3f): LayoutElementBuilders.LayoutElement {
    val column = LayoutElementBuilders.Column.Builder()
        .setWidth(DimensionBuilders.expand())
        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
    parts.forEachIndexed { index, part ->
        if (index > 0) column.addContent(spacer(height = gap))
        column.addContent(part)
    }
    return column.build()
}

/** A message alone in the main part. */
internal fun message(value: String): LayoutElementBuilders.LayoutElement = tileText(value, WHITE, 15f, bold = true, lines = 3)

/** A small grey line. */
internal fun small(value: String, lines: Int = 1): LayoutElementBuilders.LayoutElement = tileText(value, GREY, 12f, bold = false, lines = lines)

/** The big line ("4 min", "Los in 6 min"). */
internal fun big(value: String, size: Float = 30f): LayoutElementBuilders.LayoutElement = tileText(value, WHITE, size, bold = true)

/** A line as a badge in its colour. */
internal fun lineBadge(line: String, product: String, colour: Long?, size: Float = 13f): LayoutElementBuilders.LayoutElement {
    val argb = lineArgb(line, product, colour)
    return LayoutElementBuilders.Box.Builder()
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder()
                .setBackground(
                    ModifiersBuilders.Background.Builder()
                        .setColor(color(argb))
                        .setCorner(ModifiersBuilders.Corner.Builder().setRadius(DimensionBuilders.dp(6f)).build())
                        .build(),
                )
                .setPadding(ModifiersBuilders.Padding.Builder().setStart(DimensionBuilders.dp(6f)).setEnd(DimensionBuilders.dp(6f)).build())
                .build(),
        )
        .addContent(tileText(badgeLine(line) ?: line, onLineArgb(argb), size, bold = true))
        .build()
}

/** The lines of [journey] as chips in their colours with "›" between them (on foot: the word). */
internal fun lineBand(context: Context, journey: Journey): LayoutElementBuilders.LayoutElement {
    val rides = journey.rides.filter { it.line != null }
    if (rides.isEmpty()) return small(context.getString(R.string.r6comp_on_foot))
    val shown = bandLines(rides.map { it.line ?: "" })
    val row = LayoutElementBuilders.Row.Builder().setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
    shown.forEachIndexed { index, line ->
        if (index > 0) row.addContent(tileText(" › ", GREY, 11f, bold = true))
        val ride = rides.getOrNull(index)
        if (line == "…" || ride == null) {
            row.addContent(tileText(line, GREY, 11f, bold = true))
        } else {
            row.addContent(lineBadge(line, ride.product, ride.color, size = 11.5f))
        }
    }
    return row.build()
}

/** The colour of the dot of [comfort]: the one of every level (r42wear2, see levelArgb). */
internal fun comfortArgb(comfort: TransferComfort): Long = levelArgb(comfort)

/** The name of [comfort]. */
internal fun comfortName(context: Context, comfort: TransferComfort): String = context.getString(
    when (comfort) {
        TransferComfort.Relaxed -> R.string.comfort_relaxed
        TransferComfort.Normal -> R.string.comfort_normal
        TransferComfort.Risky -> R.string.comfort_risky
        TransferComfort.VeryRisky -> R.string.comfort_very_risky
    },
)

/** "[before] · (dot) level [after]": the level of the changes with its coloured dot. */
internal fun levelLine(context: Context, before: String, comfort: TransferComfort, after: String? = null): LayoutElementBuilders.LayoutElement {
    val dot = LayoutElementBuilders.Box.Builder()
        .setWidth(DimensionBuilders.dp(7f))
        .setHeight(DimensionBuilders.dp(7f))
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder()
                .setBackground(
                    ModifiersBuilders.Background.Builder()
                        .setColor(color(comfortArgb(comfort)))
                        .setCorner(ModifiersBuilders.Corner.Builder().setRadius(DimensionBuilders.dp(3.5f)).build())
                        .build(),
                )
                .build(),
        )
        .build()
    val row = LayoutElementBuilders.Row.Builder().setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
        .addContent(tileText("$before · ", GREY, 12f, bold = false))
        .addContent(dot)
        .addContent(spacer(width = 4f))
        .addContent(tileText(comfortName(context, comfort) + (after?.let { " · $it" } ?: ""), GREY, 12f, bold = false))
    return row.build()
}
