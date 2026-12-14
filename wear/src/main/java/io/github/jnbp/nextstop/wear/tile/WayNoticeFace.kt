package io.github.jnbp.nextstop.wear.tile

import android.content.Context
import androidx.wear.protolayout.ColorBuilders
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.ui.OpenRequest

/*
 * The face of the tile "Störungen" (r35stoer, design E of "Kacheln für die Uhr"): up to three
 * notices on the user's own ways as dark red capsules ("▲ U9 · Halt entfällt", as the banner of
 * a departure board), "auf deinen Wegen" below; a green check and "Alles läuft" when none holds.
 * "Details" opens the notices in full on the watch.
 */

// The ground and ink of the capsules, as the notice banner of a board (NoticeBanner), and the mark.
private const val NOTICE_GROUND = 0xFF3A1A1AL
private const val NOTICE_INK = 0xFFFFE1DEL
private const val NOTICE_MARK = 0xFFFF7A6BL
private const val CLEAR_GREEN = 0xFF81C784L
private const val CLEAR_INK = 0xFFFFFFFFL

private fun argbColor(argb: Long) = ColorBuilders.argb(argb.toInt())

/** The tile "Störungen" titled [title], showing [view]; the edge and the content open the notices. */
internal fun wayNoticeFace(context: Context, title: String, view: WayNoticeView): Face {
    val details = openClick(context, "way-notices", OpenRequest.WayNotices)
    val edge = context.getString(R.string.r35stoer_details)
    val main = when (view) {
        WayNoticeView.Unknown -> stack(
            listOf(
                tileText(context.getString(R.string.r35stoer_unknown), CLEAR_INK, 14f, bold = true, lines = 2),
                small(context.getString(R.string.r35stoer_on_your_ways)),
            ),
            gap = 3f,
        )
        WayNoticeView.Clear -> stack(
            listOf(
                tileText("✓", CLEAR_GREEN, 30f, bold = true),
                tileText(context.getString(R.string.r35stoer_all_clear), CLEAR_INK, 16f, bold = true),
                small(context.getString(R.string.r35stoer_on_your_ways)),
            ),
            gap = 2f,
        )
        is WayNoticeView.Rows -> {
            val parts = ArrayList<LayoutElementBuilders.LayoutElement>()
            view.rows.forEach { parts += noticeCapsule(it) }
            parts += small(
                if (view.more > 0) {
                    context.getString(R.string.r35stoer_on_your_ways_more, view.more)
                } else {
                    context.getString(R.string.r35stoer_on_your_ways)
                },
            )
            stack(parts, gap = 4f)
        }
    }
    return Face(title, main, edge, details)
}

/** One notice as a dark red capsule: the mark, then "U9 · Halt entfällt" in one line. */
private fun noticeCapsule(row: String): LayoutElementBuilders.LayoutElement =
    LayoutElementBuilders.Row.Builder()
        .setWidth(DimensionBuilders.expand())
        .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder()
                .setBackground(
                    ModifiersBuilders.Background.Builder()
                        .setColor(argbColor(NOTICE_GROUND))
                        .setCorner(ModifiersBuilders.Corner.Builder().setRadius(DimensionBuilders.dp(14f)).build())
                        .build(),
                )
                .setPadding(
                    ModifiersBuilders.Padding.Builder()
                        .setStart(DimensionBuilders.dp(9f))
                        .setEnd(DimensionBuilders.dp(9f))
                        .setTop(DimensionBuilders.dp(4f))
                        .setBottom(DimensionBuilders.dp(4f))
                        .build(),
                )
                .build(),
        )
        .addContent(tileText("▲", NOTICE_MARK, 12f, bold = true))
        .addContent(LayoutElementBuilders.Spacer.Builder().setWidth(DimensionBuilders.dp(6f)).build())
        .addContent(
            LayoutElementBuilders.Box.Builder()
                .setWidth(DimensionBuilders.expand())
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_START)
                .addContent(tileText(row, NOTICE_INK, 12f, bold = true))
                .build(),
        )
        .build()
