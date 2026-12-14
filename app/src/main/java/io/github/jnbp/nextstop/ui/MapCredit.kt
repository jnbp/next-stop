package io.github.jnbp.nextstop.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface

/*
 * The small "© OpenStreetMap" in the lower right corner of the still map pictures of the phone
 * (the small maps of walks and disruptions, the maps of ways; see takeSnapshot). MapLibre's own
 * logo and attribution are left out of those pictures (withLogo(false)), and they stand far from
 * the "i" of the big map, so the OpenStreetMap attribution guidelines want a credit on them.
 */

/** Text size of the credit, in dp. */
private const val CREDIT_TEXT_DP = 8f

/**
 * [picture] with [credit] drawn small in its lower right corner, on a ground that suits the
 * map under it (light or dark). A picture that cannot be drawn on is copied first.
 */
internal fun withMapCredit(picture: Bitmap, credit: String, density: Float): Bitmap {
    val bitmap = if (picture.isMutable) picture else picture.copy(Bitmap.Config.ARGB_8888, true) ?: return picture
    if (bitmap.width < 2 || bitmap.height < 2 || credit.isBlank()) return bitmap
    val dark = isDarkCorner(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = CREDIT_TEXT_DP * density
        typeface = Typeface.DEFAULT
        color = if (dark) Color.rgb(0xBD, 0xBD, 0xBD) else Color.rgb(0x42, 0x42, 0x42)
    }
    val pad = 3f * density
    val textWidth = paint.measureText(credit)
    val metrics = paint.fontMetrics
    val textHeight = metrics.descent - metrics.ascent
    val right = bitmap.width - 2f * density
    val bottom = bitmap.height - 2f * density
    val ground = RectF(right - textWidth - 2 * pad, bottom - textHeight - pad / 2, right, bottom)
    val groundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (dark) Color.argb(0xB0, 0, 0, 0) else Color.argb(0xC8, 0xFF, 0xFF, 0xFF)
    }
    val canvas = Canvas(bitmap)
    canvas.drawRoundRect(ground, ground.height() / 2, ground.height() / 2, groundPaint)
    canvas.drawText(credit, ground.left + pad, ground.bottom - pad / 4 - metrics.descent, paint)
    return bitmap
}

/** True where the map in the lower right corner of [bitmap] is dark (the dark map style). */
private fun isDarkCorner(bitmap: Bitmap): Boolean {
    val pixel = bitmap.getPixel(bitmap.width - 2, bitmap.height - 2)
    return creditLuminance(Color.red(pixel), Color.green(pixel), Color.blue(pixel)) < 0.5
}

/** The relative brightness 0 to 1 of a colour of [red], [green], [blue] (0 to 255 each). */
internal fun creditLuminance(red: Int, green: Int, blue: Int): Double =
    (0.2126 * red + 0.7152 * green + 0.0722 * blue) / 255.0
