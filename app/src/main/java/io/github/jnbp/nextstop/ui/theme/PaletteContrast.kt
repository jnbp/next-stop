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
    // rv182: the texts are set by the grounds of the look (cards, sheets, chips). The container of
    // the main colour, on which a picked row lies with the same texts, gives way to them, not the
    // other way round: a wallpaper scheme ("Vibrant", "Expressive") can have a container of middle
    // lightness, on which no text reads that also reads on a dark card. Moving the texts for it
    // left them a dim grey (or near-black in dark) that failed every card.
    val looks = intArrayOf(palette.card, palette.ground, palette.chip, palette.plainGround)
    val ink = readableOnAll(looks, palette.ink, TEXT_CONTRAST)
    val muted = readableOnAll(looks, palette.muted, TEXT_CONTRAST)
    val container = groundForTexts(palette.blueContainer, palette.dark, ink, muted)
    val grounds = looks + container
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
    val lime = groundForTexts(palette.lime, palette.dark, readableArgb(palette.lime, palette.onLime))
    return tinted.copy(
        ink = shownInk,
        onInk = readableArgb(shownInk, palette.onInk),
        muted = shownMuted,
        blue = shownBlue,
        onBlue = onBlue,
        blueContainer = container,
        onBlueContainer = readableArgb(container, palette.onBlueContainer),
        lime = lime,
        onLime = readableArgb(lime, palette.onLime),
    )
}

/**
 * [ground] as it is where every one of [texts] reads on it at [TEXT_CONTRAST]; else moved,
 * its hue kept, towards the side of the look (near-black in dark, white in light) until they do
 * or, for a text on the other side, away from it. Used for the grounds a palette gets from
 * outside (the container of the main colour, the highlight), which can come out in any lightness.
 */
internal fun groundForTexts(ground: Int, dark: Boolean, vararg texts: Int): Int {
    if (texts.all { contrastRatio(ground, it) >= TEXT_CONTRAST }) return ground
    // A light text wants a dark ground, a dark text a light one; in a look the texts agree.
    val lightTexts = texts.count { relativeLuminance(it) > relativeLuminance(ground) }
    val towards = if (lightTexts * 2 >= texts.size) DARK_SIDE else LIGHT_SIDE
    var best = ground
    for (step in 1..20) {
        best = mixArgb(ground, towards, step / 20f)
        if (texts.all { contrastRatio(best, it) >= TEXT_CONTRAST }) return best
    }
    return if (dark) DARK_SIDE else best
}

private const val DARK_SIDE = 0xFF101114.toInt()
private const val LIGHT_SIDE = 0xFFFFFFFF.toInt()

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

/**
 * rv177: the colours the app takes from the scheme of the wallpaper (Material You), as ARGB, so
 * the rules can be checked without Android ([wallpaperInks]).
 */
data class WallpaperScheme(
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val tertiaryContainer: Int,
    val onTertiaryContainer: Int,
    val onSurface: Int,
    val onSurfaceVariant: Int,
    val surface: Int,
    val surfaceContainer: Int,
    val surfaceContainerHigh: Int,
    val surfaceContainerHighest: Int,
    val surfaceContainerLowest: Int,
)

/**
 * How much colour a ground of the dark look keeps at the most (HSL saturation). The containers of
 * a wallpaper scheme are tinted with its hue; in dark a warm or strong hue (brown, red, yellow)
 * makes every card, chip and the glass a muddy slab of it. Capped, they read as the calm grey of
 * the Next Stop scheme with a hint of the hue, and the main colour carries the wallpaper.
 */
const val DARK_SURFACE_SATURATION = 0.12f

/** [argb] (its alpha kept) with at most [DARK_SURFACE_SATURATION] of colour, its hue and lightness as they are. */
fun calmDarkSurface(argb: Int): Int {
    val hsl = argbHsl(argb)
    if (hsl[1] <= DARK_SURFACE_SATURATION) return argb
    return (hslArgb(hsl[0], DARK_SURFACE_SATURATION, hsl[2]) and 0x00FFFFFF) or (argb and 0xFF000000.toInt())
}

/**
 * The scheme of the wallpaper as the app shows it, before it is made readable ([readablePalette]):
 * the main colour and its container, the highlight from the tertiary container, the texts, and
 * the grounds with the strengths of the Next Stop glass; in dark the grounds calmed
 * ([calmDarkSurface]).
 */
fun wallpaperInks(scheme: WallpaperScheme, dark: Boolean): PaletteInks {
    val base = if (dark) NEXT_STOP_DARK else NEXT_STOP_LIGHT
    fun ground(argb: Int) = if (dark) calmDarkSurface(argb) else argb
    val card = ground(if (dark) scheme.surfaceContainerHigh else scheme.surfaceContainerLowest)
    val surface = ground(scheme.surface)
    fun alpha(argb: Int, of: Int) = (argb and 0x00FFFFFF) or (of and 0xFF000000.toInt())
    return base.copy(
        blue = scheme.primary,
        onBlue = scheme.onPrimary,
        blueContainer = scheme.primaryContainer,
        onBlueContainer = scheme.onPrimaryContainer,
        lime = scheme.tertiaryContainer,
        onLime = scheme.onTertiaryContainer,
        ink = scheme.onSurface,
        onInk = surface,
        muted = scheme.onSurfaceVariant,
        chip = ground(scheme.surfaceContainerHighest),
        card = card,
        ground = surface,
        plainGround = ground(scheme.surfaceContainer),
        glass = alpha(card, base.glass),
        glassTint = alpha(card, base.glassTint),
        fog = alpha(surface, if (dark) 0xBF000000.toInt() else 0xB8000000.toInt()),
        fogTint = alpha(surface, if (dark) 0xB0000000.toInt() else 0xA8000000.toInt()),
        innerCard = if (dark) 0x24FFFFFF else 0x94FFFFFF.toInt(),
    )
}
