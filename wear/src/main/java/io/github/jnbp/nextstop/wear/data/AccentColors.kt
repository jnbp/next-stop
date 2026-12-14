package io.github.jnbp.nextstop.wear.data

/*
 * The accent colour of the watch (r30wear): by default the one of the phone's chosen colour
 * scheme, or the Next Stop blue, or an own colour. The phone tells the watch its scheme in the
 * synced settings (WatchSettingKeys.PHONE_ACCENT, written by the phone alone); the choice
 * itself (WatchSettingKeys.ACCENT, ACCENT_CUSTOM) is edited on both sides like the other
 * watch settings. Everything here is pure: colours as ARGB longs, as LineColors.kt has them.
 */

/** Where the accent of the watch comes from. The names are stored and synced: never rename them. */
enum class AccentChoice { Phone, NextStop, Custom }

/** The blue of the app's icon: the accent of the Next Stop scheme (Brand.Blue). */
const val NEXT_STOP_BLUE = 0xFF1B4FD8L

/** The light blue the Next Stop scheme uses for text and icons on black (Brand.BlueOnDark). */
const val NEXT_STOP_BLUE_ON_DARK = 0xFF9DB8FFL

/** The dark tint of secondary actions in the Next Stop scheme (Brand.Tint). */
const val NEXT_STOP_TINT = 0xFF172443L

/** The value of WatchSettingKeys.PHONE_ACCENT when the phone uses the Next Stop scheme. */
const val PHONE_ACCENT_NEXT_STOP = "NextStop"

/**
 * The own colours to choose from: the same as the phone's (ui/theme/Theme.kt ACCENT_PRESETS),
 * so an own colour picked on one side is one of the other side's too.
 */
val WATCH_ACCENT_PRESETS: List<Long> = listOf(
    0xFF4F46E5L, 0xFF7C3AEDL, 0xFFC026D3L, 0xFFE11D48L, 0xFFDC2626L,
    0xFFEA580CL, 0xFFB7791FL, 0xFF16A34AL, 0xFF0D9488L, 0xFF0284C7L,
)

/** The stored [value] as a choice; the phone's scheme when there is none or it is unknown. */
fun accentChoice(value: String?): AccentChoice =
    AccentChoice.entries.firstOrNull { it.name == value } ?: AccentChoice.Phone

/** "#AARRGGBB" or "#RRGGBB" (also without "#") as an opaque ARGB colour; null when it does not read as one. */
fun parseArgb(text: String?): Long? {
    val hex = text?.trim()?.removePrefix("#") ?: return null
    if (hex.length != 6 && hex.length != 8) return null
    val value = hex.toLongOrNull(16) ?: return null
    return value or 0xFF000000L
}

/** [argb] as "#AARRGGBB", as the settings carry it. */
fun argbText(argb: Long): String = "#" + (argb and 0xFFFFFFFFL).toString(16).uppercase().padStart(8, '0')

/**
 * The accent of the watch: for [choice] Phone the colour the phone sent ([phone]: its scheme's
 * accent on dark as "#AARRGGBB", or [PHONE_ACCENT_NEXT_STOP]), for Custom the own colour
 * ([custom], the first preset when it is not set), else the Next Stop blue. Whatever does not
 * read falls back to the Next Stop blue, so the watch is never without an accent.
 */
fun watchAccentArgb(choice: AccentChoice, phone: String?, custom: String?): Long = when (choice) {
    AccentChoice.NextStop -> NEXT_STOP_BLUE
    AccentChoice.Custom -> parseArgb(custom) ?: WATCH_ACCENT_PRESETS.first()
    AccentChoice.Phone -> if (phone == PHONE_ACCENT_NEXT_STOP) NEXT_STOP_BLUE else parseArgb(phone) ?: NEXT_STOP_BLUE
}

private fun linear(channel: Long): Double {
    val c = (channel and 0xFF) / 255.0
    return if (c <= 0.04045) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
}

/** The relative luminance of [argb] (WCAG). */
fun relativeLuminance(argb: Long): Double =
    0.2126 * linear(argb shr 16) + 0.7152 * linear(argb shr 8) + 0.0722 * linear(argb)

/** The contrast of [a] and [b] (WCAG), 1 to 21. */
fun contrastRatio(a: Long, b: Long): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}

/**
 * The text on a ground of [argb]: dark (#16130A) on a light ground, white on any other, the
 * phone's rule for line badges (onLineColor there: luminance above 0.45). Line badges add the
 * Berlin subway signs (onLineArgb); everything else uses this.
 */
fun inkOnArgb(argb: Long): Long = if (relativeLuminance(argb) > 0.45) 0xFF16130AL else 0xFFFFFFFFL

/** [a] mixed with [b]: [share] of [b] (0 = [a], 1 = [b]), opaque. */
fun mixArgb(a: Long, b: Long, share: Double): Long {
    fun channel(shift: Int): Long {
        val x = (a shr shift) and 0xFF
        val y = (b shr shift) and 0xFF
        return Math.round(x + (y - x) * share).coerceIn(0, 255)
    }
    return 0xFF000000L or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}

/**
 * The accent as text and icons on black: the accent itself where it reads (contrast 7:1 or more),
 * else lightened towards white until it does. The Next Stop blue keeps its own light blue.
 */
fun accentOnDarkArgb(accent: Long): Long {
    if (accent == NEXT_STOP_BLUE) return NEXT_STOP_BLUE_ON_DARK
    var share = 0.0
    var color = accent or 0xFF000000L
    while (contrastRatio(color, 0xFF000000L) < 7.0 && share < 1.0) {
        share += 0.05
        color = mixArgb(accent, 0xFFFFFFFFL, share)
    }
    return color
}

/** The dark tint of secondary actions in the accent: mostly black, white text on it. The Next Stop blue keeps its own. */
fun accentTintArgb(accent: Long): Long =
    if (accent == NEXT_STOP_BLUE) NEXT_STOP_TINT else mixArgb(accent, 0xFF000000L, 0.78)
