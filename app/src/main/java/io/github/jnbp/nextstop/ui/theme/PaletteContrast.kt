package io.github.jnbp.nextstop.ui.theme

import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * The contrast rules of a palette on plain ARGB ints, so they can be checked without Compose
 * or Android: which colours a scheme from an own accent gets ([accentInks]) and how every pair
 * of a text and its ground is made readable ([readablePalette]), also on the glass of the app,
 * which is see-through: its ground is its tint laid over whatever the map shows behind it.
 * Theme.kt builds its palettes on this.
 */

/**
 * The colours of a palette the contrast rules look at, as ARGB: the texts ([ink], [muted],
 * the main colour [blue] as the colour of links and marks, and what is drawn on the main
 * colour, its container and the highlight), the opaque grounds ([card], [ground], [chip],
 * [plainGround], [blueContainer]) and the glass ([glass], [glassTint], [fog], [fogTint] with
 * their alpha, and [innerCard], the second layer of a card inside a glass sheet).
 */
data class PaletteInks(
    val dark: Boolean,
    val blue: Int,
    val onBlue: Int,
    val blueContainer: Int,
    val onBlueContainer: Int,
    val lime: Int,
    val onLime: Int,
    val ink: Int,
    val onInk: Int,
    val muted: Int,
    val chip: Int,
    val card: Int,
    val ground: Int,
    val plainGround: Int,
    val glass: Int,
    val glassTint: Int,
    val fog: Int,
    val fogTint: Int,
    val innerCard: Int,
)

/** These colours of the Next Stop scheme in light: the one place they are set (Theme.kt reads them). */
val NEXT_STOP_LIGHT = PaletteInks(
    dark = false,
    blue = 0xFF1B4FD8.toInt(),
    onBlue = 0xFFFFFFFF.toInt(),
    blueContainer = 0xFFDBE3FF.toInt(),
    onBlueContainer = 0xFF00174D.toInt(),
    lime = 0xFFC8F16B.toInt(),
    onLime = 0xFF1A2600.toInt(),
    ink = 0xFF171A21.toInt(),
    onInk = 0xFFFFFFFF.toInt(),
    muted = 0xFF454A57.toInt(),
    chip = 0xFFECEEF4.toInt(),
    card = 0xFFFFFFFF.toInt(),
    ground = 0xFFF8F9FC.toInt(),
    plainGround = 0xFFEEF0F5.toInt(),
    glass = 0xF2FFFFFF.toInt(),
    glassTint = 0xA8F4F7FC.toInt(),
    fog = 0xB8F0F3F8.toInt(),
    fogTint = 0xA8F0F3F8.toInt(),
    innerCard = 0x94FFFFFF.toInt(),
)

/** And in dark. */
val NEXT_STOP_DARK = PaletteInks(
    dark = true,
    blue = 0xFF3D6AF2.toInt(),
    onBlue = 0xFFFFFFFF.toInt(),
    blueContainer = 0xFF223A7E.toInt(),
    onBlueContainer = 0xFFDCE3FF.toInt(),
    lime = 0xFFC8F16B.toInt(),
    onLime = 0xFF1A2600.toInt(),
    ink = 0xFFE7E9F0.toInt(),
    onInk = 0xFF171A21.toInt(),
    muted = 0xFFAAB0BE.toInt(),
    chip = 0xFF2B303B.toInt(),
    card = 0xFF1C2029.toInt(),
    ground = 0xFF111318.toInt(),
    plainGround = 0xFF15181E.toInt(),
    glass = 0xF21C2029.toInt(),
    glassTint = 0x9E181C26.toInt(),
    fog = 0xC0111318.toInt(),
    fogTint = 0xB0111318.toInt(),
    innerCard = 0x24FFFFFF.toInt(),
)

// The secondary text on glass reads at least at this contrast; the main text at TEXT_CONTRAST.
const val GLASS_MUTED_CONTRAST = MARK_CONTRAST

// A tint of glass is made more opaque in steps of this much alpha (of 255).
private const val TINT_STEP = 5

/** The colour of [hue] (degrees), [saturation] and [lightness] (0 to 1), opaque; as ColorUtils.HSLToColor. */
fun hslArgb(hue: Float, saturation: Float, lightness: Float): Int {
    val h = ((hue % 360f) + 360f) % 360f
    val s = saturation.coerceIn(0f, 1f)
    val l = lightness.coerceIn(0f, 1f)
    val c = (1f - abs(2 * l - 1f)) * s
    val m = l - 0.5f * c
    val x = c * (1f - abs((h / 60f % 2f) - 1f))
    val (r, g, b) = when (h.toInt() / 60) {
        0 -> Triple(c + m, x + m, m)
        1 -> Triple(x + m, c + m, m)
        2 -> Triple(m, c + m, x + m)
        3 -> Triple(m, x + m, c + m)
        4 -> Triple(x + m, m, c + m)
        else -> Triple(c + m, m, x + m)
    }
    fun part(value: Float) = (255 * value).roundToInt().coerceIn(0, 255)
    return (0xFF shl 24) or (part(r) shl 16) or (part(g) shl 8) or part(b)
}

/** Hue (degrees), saturation and lightness (0 to 1) of [argb]; as ColorUtils.colorToHSL. */
fun argbHsl(argb: Int): FloatArray {
    val rf = ((argb shr 16) and 0xFF) / 255f
    val gf = ((argb shr 8) and 0xFF) / 255f
    val bf = (argb and 0xFF) / 255f
    val max = maxOf(rf, gf, bf)
    val min = minOf(rf, gf, bf)
    val delta = max - min
    val l = (max + min) / 2f
    var h = 0f
    var s = 0f
    if (max != min) {
        h = when (max) {
            rf -> ((gf - bf) / delta) % 6f
            gf -> ((bf - rf) / delta) + 2f
            else -> ((rf - gf) / delta) + 4f
        }
        s = delta / (1f - abs(2f * l - 1f))
    }
    h = (h * 60f) % 360f
    if (h < 0) h += 360f
    return floatArrayOf(h.coerceIn(0f, 360f), s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
}

// Dark ink on a light ground, white on a dark one.
private fun inkOnArgb(ground: Int): Int = if (relativeLuminance(ground) > 0.3) 0xFF16130A.toInt() else 0xFFFFFFFF.toInt()

/**
 * The scheme of an own [accent] colour, before it is made readable ([readablePalette]): its
 * hue for the main colour and its containers, and a bright highlight on the far side of the
 * colour wheel, as lime lies to blue in the Next Stop scheme; everything else as there.
 */
fun accentInks(accent: Int, dark: Boolean): PaletteInks {
    val values = argbHsl(accent)
    val hue = values[0]
    val saturation = values[1].coerceIn(0.45f, 0.85f)
    val highlightHue = hue + 214f
    val base = if (dark) NEXT_STOP_DARK else NEXT_STOP_LIGHT
    val main = if (dark) hslArgb(hue, saturation, 0.56f) else hslArgb(hue, saturation, 0.42f)
    return base.copy(
        blue = main,
        onBlue = inkOnArgb(main),
        blueContainer = if (dark) hslArgb(hue, saturation * 0.6f, 0.26f) else hslArgb(hue, saturation, 0.92f),
        onBlueContainer = if (dark) hslArgb(hue, 0.9f, 0.9f) else hslArgb(hue, 0.9f, 0.15f),
        lime = hslArgb(highlightHue, 0.8f, 0.68f),
        onLime = hslArgb(highlightHue, 0.9f, 0.12f),
    )
}

/** [top] with its alpha laid over the opaque [below], as drawing does (in sRGB); opaque. */
fun overArgb(top: Int, below: Int): Int = mixArgb(below, top, (top ushr 24) / 255f)

private fun withAlpha(argb: Int, alpha: Int): Int = (argb and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

/**
 * The grounds the glass of [palette] makes over a map of the colour [backdrop]: the sheet
 * ([PaletteInks.glassTint] over the map) and a card inside it ([PaletteInks.innerCard] over
 * that), the same for the glass without a picture of the map ([PaletteInks.glass]), and the
 * fog over a page behind ([PaletteInks.fogTint], [PaletteInks.fog]).
 */
fun glassGrounds(palette: PaletteInks, backdrop: Int): IntArray {
    val sheet = overArgb(palette.glassTint, backdrop)
    val plain = overArgb(palette.glass, backdrop)
    return intArrayOf(
        sheet,
        overArgb(palette.innerCard, sheet),
        plain,
        overArgb(palette.innerCard, plain),
        overArgb(palette.fogTint, backdrop),
        overArgb(palette.fog, backdrop),
    )
}

/**
 * [tint] (a glass of the palette) made as opaque as [ink] and [muted] need on it over
 * [backdrop], with [inner] (0 for none) laid over it as well: [TEXT_CONTRAST] for the main
 * text and [GLASS_MUTED_CONTRAST] for the secondary. Unchanged where they read already; fully
 * opaque at the most (then the colours of the texts have to give, see [readablePalette]).
 */
internal fun readableTint(tint: Int, inner: Int, backdrop: Int, ink: Int, muted: Int): Int {
    var alpha = tint ushr 24
    while (true) {
        val shown = withAlpha(tint, alpha)
        val sheet = overArgb(shown, backdrop)
        val grounds = if (inner ushr 24 == 0) intArrayOf(sheet) else intArrayOf(sheet, overArgb(inner, sheet))
        if (alpha >= 255 || grounds.all { contrastRatio(it, ink) >= TEXT_CONTRAST && contrastRatio(it, muted) >= GLASS_MUTED_CONTRAST }) return shown
        alpha = (alpha + TINT_STEP).coerceAtMost(255)
    }
}

/**
 * [palette] with every pair of a colour and the colour drawn on it readable: text on the
 * opaque grounds (cards, sheets, chips, and the container of the main colour, on which a
 * picked row lies with the plain ink and the muted text), on the main colour, its container
 * and the highlight; and on the glass, whose ground depends on the map behind it. [backdrop]
 * is the worst map for this palette: the lightest map style under a dark interface, the
 * darkest under a light one (a user can pair them so). There the main text reaches
 * [TEXT_CONTRAST] and the secondary [GLASS_MUTED_CONTRAST]: first the tints of the glass are
 * made more opaque, as little as it takes ([readableTint]); what then still falls short moves
 * the text itself. The colours of the wallpaper (Material You) and an own accent can come
 * out in any lightness; this moves only what falls short.
 */
fun readablePalette(palette: PaletteInks, backdrop: Int): PaletteInks {
    val grounds = intArrayOf(palette.card, palette.ground, palette.chip, palette.plainGround, palette.blueContainer)
    val ink = readableOnAll(grounds, palette.ink, TEXT_CONTRAST)
    val muted = readableOnAll(grounds, palette.muted, TEXT_CONTRAST)
    val tinted = palette.copy(
        glassTint = readableTint(palette.glassTint, palette.innerCard, backdrop, ink, muted),
        glass = readableTint(palette.glass, palette.innerCard, backdrop, ink, muted),
        fogTint = readableTint(palette.fogTint, 0, backdrop, ink, muted),
        fog = readableTint(palette.fog, 0, backdrop, ink, muted),
    )
    val glass = glassGrounds(tinted, backdrop)
    // Opaque glass that still falls short (an inner card too light for the ink): the text gives.
    val shownInk = readableOnAll(grounds + glass, ink, TEXT_CONTRAST)
    val shownMuted = readableOnAll(grounds, readableOnAll(glass, muted, GLASS_MUTED_CONTRAST), TEXT_CONTRAST)
    // The main colour is also the colour of links, icons and selected marks on the grounds.
    var shownBlue = readableOnAll(grounds, palette.blue, MARK_CONTRAST)
    var onBlue = readableArgb(shownBlue, palette.onBlue)
    if (contrastRatio(shownBlue, onBlue) < TEXT_CONTRAST) {
        // A main colour of middle lightness, on which neither dark nor white text reads: it moves
        // on, away from the grounds (darker in light, lighter in dark), until one of them does.
        val away = if (palette.dark) 0xFFFFFFFF.toInt() else 0xFF101114.toInt()
        for (step in 1..10) {
            val moved = mixArgb(shownBlue, away, step / 20f)
            val on = readableArgb(moved, palette.onBlue)
            if (contrastRatio(moved, on) >= TEXT_CONTRAST) {
                shownBlue = moved
                onBlue = on
                break
            }
        }
    }
    return tinted.copy(
        ink = shownInk,
        onInk = readableArgb(shownInk, palette.onInk),
        muted = shownMuted,
        blue = shownBlue,
        onBlue = onBlue,
        onBlueContainer = readableArgb(palette.blueContainer, palette.onBlueContainer),
        onLime = readableArgb(palette.lime, palette.onLime),
    )
}

/** How opaque the ground of the picked column of the chart is in the dark look, at the most. */
const val PICKED_COLUMN_DARK_ALPHA = 0.35f

/**
 * The ground of the picked column of the connections chart, as ARGB: in light the container
 * of the main colour as it is. In dark that container is a deep, saturated slab on which the
 * colours of the lines and the texts drown, so it becomes a tint of it over the card
 * ([PICKED_COLUMN_DARK_ALPHA]) and the column gets an outline ([pickedColumnOutline]).
 */
fun pickedColumnGround(container: Int, dark: Boolean): Int =
    if (dark) withAlpha(container, ((container ushr 24) * PICKED_COLUMN_DARK_ALPHA).roundToInt()) else container

/** The outline of the picked column: the main colour in dark, none (0) in light. */
fun pickedColumnOutline(main: Int, dark: Boolean): Int = if (dark) withAlpha(main, 0xB3) else 0
