package io.github.jnbp.nextstop.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every scheme from an own accent reads, in light and in dark, on its opaque grounds and on
 * its glass over the map that is worst for it.
 */
class PaletteContrastTest {
    // The grounds of the map styles (LIGHT_MAP_GROUND and DARK_MAP_GROUND in ui/LineCasing.kt).
    private val lightMap = 0xFFF2F3F5.toInt()
    private val darkMap = 0xFF1B1E24.toInt()
    private fun worstMap(dark: Boolean) = if (dark) lightMap else darkMap

    // 12 hues by 3 strengths of colour (pale, medium, vivid), and the presets of the settings.
    private val accents: List<Int> =
        (0 until 12).flatMap { hue -> listOf(0.25f, 0.6f, 1f).map { chroma -> hslArgb(hue * 30f, chroma, 0.5f) } } +
            listOf(0xFF4F46E5, 0xFF7C3AED, 0xFFC026D3, 0xFFE11D48, 0xFFDC2626, 0xFFEA580C, 0xFFB7791F, 0xFF16A34A, 0xFF0D9488, 0xFF0284C7).map { it.toInt() }

    private fun name(argb: Int) = "#" + Integer.toHexString(argb)
    private fun reads(what: String, ground: Int, ink: Int, floor: Float) {
        val ratio = contrastRatio(ground, ink)
        assertTrue("$what: ${name(ink)} on ${name(ground)} is $ratio, below $floor", ratio >= floor)
    }

    private fun check(label: String, shown: PaletteInks) {
        val backdrop = worstMap(shown.dark)
        for (ground in intArrayOf(shown.card, shown.ground, shown.chip, shown.plainGround, shown.blueContainer)) {
            reads("$label ink", ground, shown.ink, TEXT_CONTRAST)
            reads("$label muted", ground, shown.muted, TEXT_CONTRAST)
            reads("$label main colour as a mark", ground, shown.blue, MARK_CONTRAST)
        }
        // The glass: the sheet, a card inside it, the same without a picture of the map, the fog.
        for (ground in glassGrounds(shown, backdrop)) {
            reads("$label ink on glass", ground, shown.ink, TEXT_CONTRAST)
            reads("$label muted on glass", ground, shown.muted, GLASS_MUTED_CONTRAST)
        }
        reads("$label on the main colour", shown.blue, shown.onBlue, TEXT_CONTRAST)
        reads("$label on its container", shown.blueContainer, shown.onBlueContainer, TEXT_CONTRAST)
        reads("$label on the highlight", shown.lime, shown.onLime, TEXT_CONTRAST)
        reads("$label on the ink", shown.ink, shown.onInk, TEXT_CONTRAST)
        // The picked column of the chart: its ground over the card.
        val column = overArgb(pickedColumnGround(shown.blueContainer, shown.dark), shown.card)
        reads("$label ink in the picked column", column, shown.ink, TEXT_CONTRAST)
        reads("$label muted in the picked column", column, shown.muted, TEXT_CONTRAST)
        reads("$label text of the picked column", column, shown.onBlueContainer, TEXT_CONTRAST)
    }

    @Test
    fun everyAccentReadsInLightAndDarkAlsoOnGlass() {
        assertEquals(46, accents.size)
        for (accent in accents) for (dark in listOf(false, true)) {
            val shown = readablePalette(accentInks(accent, dark), worstMap(dark))
            check("${name(accent)} ${if (dark) "dark" else "light"}", shown)
        }
    }

    @Test
    fun theDarkGlassWasTooThinOverALightMap() {
        // What the check was missing: 62 % of dark glass over a light map and a card of 14 % white on it.
        val before = accentInks(0xFF7C3AED.toInt(), dark = true)
        val card = glassGrounds(before, lightMap)[1]
        assertTrue(contrastRatio(card, before.ink) < TEXT_CONTRAST)
        assertTrue(contrastRatio(card, before.muted) < GLASS_MUTED_CONTRAST)
        val shown = readablePalette(before, lightMap)
        // The glass got more opaque, as little as it takes; it stays glass, and the ink stays the ink.
        assertTrue((shown.glassTint ushr 24) > (before.glassTint ushr 24))
        assertTrue((shown.glassTint ushr 24) < 0xE6)
        assertEquals(before.glassTint and 0xFFFFFF, shown.glassTint and 0xFFFFFF)
        assertEquals(before.ink, shown.ink)
        assertEquals(before.muted, shown.muted)
    }

    @Test
    fun theLightLookKeepsItsGlassAndItsTexts() {
        for (accent in accents) {
            val before = accentInks(accent, dark = false)
            val shown = readablePalette(before, darkMap)
            assertEquals(before.glassTint, shown.glassTint)
            assertEquals(before.glass, shown.glass)
            assertEquals(before.fog, shown.fog)
            assertEquals(before.fogTint, shown.fogTint)
            assertEquals(before.ink, shown.ink)
            assertEquals(before.muted, shown.muted)
        }
    }

    @Test
    fun aWallpaperSchemeWithLightSurfacesInDarkGetsReadableTexts() {
        // As Material You can come out: lilac surfaces rather light for a dark scheme, greyish texts.
        val odd = NEXT_STOP_DARK.copy(
            card = 0xFF3B3545.toInt(), ground = 0xFF2A2531.toInt(), chip = 0xFF4A4356.toInt(), plainGround = 0xFF332D3C.toInt(),
            ink = 0xFFCFC6DA.toInt(), muted = 0xFF9E94AB.toInt(), blue = 0xFF8E6FD0.toInt(), blueContainer = 0xFF5B4592.toInt(), onBlueContainer = 0xFFD9CCF5.toInt(),
            glass = 0xF23B3545.toInt(), glassTint = 0x9E3B3545.toInt(),
        )
        check("odd wallpaper", readablePalette(odd, lightMap))
    }

    @Test
    fun thePickedColumnIsATintWithAnOutlineInDarkAndAsItWasInLight() {
        val light = readablePalette(accentInks(0xFF7C3AED.toInt(), false), darkMap)
        assertEquals(light.blueContainer, pickedColumnGround(light.blueContainer, dark = false))
        assertEquals(0, pickedColumnOutline(light.blue, dark = false))
        val dark = readablePalette(accentInks(0xFF7C3AED.toInt(), true), lightMap)
        val tint = pickedColumnGround(dark.blueContainer, dark = true)
        assertTrue((tint ushr 24) <= (255 * 0.35f + 0.5f).toInt())
        assertEquals(dark.blueContainer and 0xFFFFFF, tint and 0xFFFFFF)
        assertTrue((pickedColumnOutline(dark.blue, dark = true) ushr 24) > 0)
        // Over the card it stays close to the card: the colours of the lines read as on any column.
        val column = overArgb(tint, dark.card)
        assertTrue(contrastRatio(column, dark.card) < 1.35f)
        // The opaque container was a good deal further from it.
        assertTrue(contrastRatio(dark.blueContainer, dark.card) > contrastRatio(column, dark.card))
        // And the outline shows on the card.
        assertTrue(contrastRatio(overArgb(pickedColumnOutline(dark.blue, true), dark.card), dark.card) >= 2f)
    }

    @Test
    fun theColourWheelIsTheOneOfThePlatform() {
        assertEquals(0xFFFF0000.toInt(), hslArgb(0f, 1f, 0.5f))
        assertEquals(0xFF00FF00.toInt(), hslArgb(120f, 1f, 0.5f))
        assertEquals(0xFF0000FF.toInt(), hslArgb(240f, 1f, 0.5f))
        assertEquals(0xFF808080.toInt(), hslArgb(77f, 0f, 0.5f))
        val violet = argbHsl(0xFF7C3AED.toInt())
        assertEquals(262f, violet[0], 1f)
        assertEquals(0.83f, violet[1], 0.01f)
        assertEquals(0.58f, violet[2], 0.01f)
        // There and back.
        for (accent in accents) {
            val (h, s, l) = argbHsl(accent).let { Triple(it[0], it[1], it[2]) }
            val back = hslArgb(h, s, l)
            for (shift in intArrayOf(16, 8, 0)) assertTrue(kotlin.math.abs(((accent shr shift) and 0xFF) - ((back shr shift) and 0xFF)) <= 1)
        }
    }

    // rv177: wallpaper schemes (Material You) of representative seeds, made the way Material 3 tints
    // them: dark grounds of the seed's hue at about a third of its colour, light texts; in light the
    // reverse. Brown, green, purple, red, yellow, grey and blue.
    private val seeds = listOf(0xFF7A5230, 0xFF2E7D32, 0xFF6A1B9A, 0xFFC62828, 0xFFF9A825, 0xFF757575, 0xFF1565C0).map { it.toInt() }

    private fun wallpaperScheme(seed: Int, dark: Boolean): WallpaperScheme {
        val hsl = argbHsl(seed)
        val h = hsl[0]
        val s = hsl[1]
        val ground = (s * 0.35f).coerceAtMost(0.4f)
        fun c(hue: Float, sat: Float, light: Float) = hslArgb(hue, sat, light)
        return if (dark) {
            WallpaperScheme(
                primary = c(h, s * 0.8f, 0.75f), onPrimary = c(h, s, 0.2f),
                primaryContainer = c(h, s * 0.8f, 0.3f), onPrimaryContainer = c(h, s, 0.9f),
                tertiaryContainer = c(h + 60f, s * 0.6f, 0.3f), onTertiaryContainer = c(h + 60f, s, 0.9f),
                onSurface = c(h, ground, 0.9f), onSurfaceVariant = c(h, ground, 0.8f),
                surface = c(h, ground, 0.07f), surfaceContainer = c(h, ground, 0.12f),
                surfaceContainerHigh = c(h, ground, 0.16f), surfaceContainerHighest = c(h, ground, 0.21f),
                surfaceContainerLowest = c(h, ground, 0.04f),
            )
        } else {
            WallpaperScheme(
                primary = c(h, s * 0.8f, 0.38f), onPrimary = 0xFFFFFFFF.toInt(),
                primaryContainer = c(h, s * 0.8f, 0.88f), onPrimaryContainer = c(h, s, 0.12f),
                tertiaryContainer = c(h + 60f, s * 0.6f, 0.88f), onTertiaryContainer = c(h + 60f, s, 0.12f),
                onSurface = c(h, ground, 0.1f), onSurfaceVariant = c(h, ground, 0.3f),
                surface = c(h, ground, 0.98f), surfaceContainer = c(h, ground, 0.93f),
                surfaceContainerHigh = c(h, ground, 0.91f), surfaceContainerHighest = c(h, ground, 0.89f),
                surfaceContainerLowest = 0xFFFFFFFF.toInt(),
            )
        }
    }

    private fun channelSpread(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return maxOf(r, g, b) - minOf(r, g, b)
    }

    @Test
    fun everyWallpaperSchemeReadsInLightAndDarkAlsoOnGlass() {
        for (seed in seeds) for (dark in listOf(false, true)) {
            val shown = readablePalette(wallpaperInks(wallpaperScheme(seed, dark), dark), worstMap(dark))
            check("wallpaper ${name(seed)} ${if (dark) "dark" else "light"}", shown)
        }
    }

    @Test
    fun theDarkGroundsOfAWallpaperAreCalm() {
        for (seed in seeds) {
            val shown = readablePalette(wallpaperInks(wallpaperScheme(seed, dark = true), dark = true), lightMap)
            for (ground in intArrayOf(shown.card, shown.ground, shown.chip, shown.plainGround, shown.glass, shown.glassTint)) {
                // The colour a ground keeps, as the spread of its channels (saturation alone is
                // large for any near-black after rounding to 8 bits).
                val spread = channelSpread(ground)
                assertTrue("${name(seed)}: ground ${name(ground)} keeps $spread of colour", spread <= 14)
            }
            // The main colour still carries the wallpaper.
            assertTrue(argbHsl(shown.blue)[1] > DARK_SURFACE_SATURATION || argbHsl(seed)[1] < 0.1f)
        }
    }

    @Test
    fun aBrownWallpaperNoLongerMakesMuddyCards() {
        val scheme = wallpaperScheme(0xFF7A5230.toInt(), dark = true)
        assertTrue(argbHsl(scheme.surfaceContainerHigh)[1] > DARK_SURFACE_SATURATION)
        val card = wallpaperInks(scheme, dark = true).card
        assertTrue(channelSpread(card) < channelSpread(scheme.surfaceContainerHigh))
        assertTrue(argbHsl(card)[1] <= DARK_SURFACE_SATURATION + 0.02f)
        // Its lightness stays: the look keeps its depth.
        assertEquals(argbHsl(scheme.surfaceContainerHigh)[2], argbHsl(card)[2], 0.02f)
    }
    /**
     * rv182: the dark schemes of the colour styles "Vibrant" and "Expressive" (Kräftig) have a
     * container of the main colour (and a tertiary container) of middle lightness, not a deep
     * slab. Ink and secondary text must read on it and on the dark cards at once, which no text
     * colour can: before, the text gave way to the container last and ended as a dim grey that
     * failed the cards (seen on the start page: "not set, tap to choose", "Where to?").
     */
    private fun vividDarkScheme(seed: Int, containerLightness: Float, variantLightness: Float): WallpaperScheme {
        val h = argbHsl(seed)[0]
        fun c(hue: Float, sat: Float, light: Float) = hslArgb(hue, sat, light)
        return WallpaperScheme(
            primary = c(h, 0.6f, 0.62f), onPrimary = c(h, 0.8f, 0.12f),
            primaryContainer = c(h, 0.55f, containerLightness), onPrimaryContainer = c(h, 0.7f, 0.95f),
            tertiaryContainer = c(h + 120f, 0.6f, containerLightness), onTertiaryContainer = c(h + 120f, 0.7f, 0.95f),
            onSurface = c(h, 0.08f, 0.9f), onSurfaceVariant = c(h, 0.1f, variantLightness),
            surface = c(h, 0.1f, 0.07f), surfaceContainer = c(h, 0.1f, 0.12f),
            surfaceContainerHigh = c(h, 0.1f, 0.16f), surfaceContainerHighest = c(h, 0.1f, 0.21f),
            surfaceContainerLowest = c(h, 0.1f, 0.04f),
        )
    }

    @Test
    fun vibrantAndExpressiveDarkSchemesKeepEveryTextReadable() {
        for (seed in seeds + 0xFF00838F.toInt()) for (container in listOf(0.3f, 0.38f, 0.45f, 0.52f, 0.6f)) for (variant in listOf(0.6f, 0.7f, 0.8f)) {
            val shown = readablePalette(wallpaperInks(vividDarkScheme(seed, container, variant), dark = true), lightMap)
            check("vivid ${name(seed)} container $container variant $variant", shown)
            // The texts stay light: a dark interface never gets grey or dark text.
            assertTrue("${name(seed)} $container: ink ${name(shown.ink)} too dim", relativeLuminance(shown.ink) > 0.6)
            assertTrue("${name(seed)} $container: muted ${name(shown.muted)} too dim", relativeLuminance(shown.muted) > 0.25)
        }
    }

    @Test
    fun aLightSchemeWithAMiddleContainerKeepsDarkTexts() {
        for (seed in seeds) for (container in listOf(0.5f, 0.6f, 0.7f)) {
            val base = wallpaperScheme(seed, dark = false)
            val h = argbHsl(seed)[0]
            val scheme = base.copy(primaryContainer = hslArgb(h, 0.55f, container), tertiaryContainer = hslArgb(h + 120f, 0.6f, container))
            val shown = readablePalette(wallpaperInks(scheme, dark = false), darkMap)
            check("light ${name(seed)} container $container", shown)
            assertTrue("${name(seed)} $container: ink ${name(shown.ink)} too light", relativeLuminance(shown.ink) < 0.05)
        }
    }

    @Test
    fun theNextStopSchemesStayAsTheyAre() {
        assertEquals(NEXT_STOP_DARK.blueContainer, readablePalette(NEXT_STOP_DARK, lightMap).blueContainer)
        assertEquals(NEXT_STOP_DARK.ink, readablePalette(NEXT_STOP_DARK, lightMap).ink)
        assertEquals(NEXT_STOP_DARK.muted, readablePalette(NEXT_STOP_DARK, lightMap).muted)
        assertEquals(NEXT_STOP_LIGHT.blueContainer, readablePalette(NEXT_STOP_LIGHT, darkMap).blueContainer)
        assertEquals(NEXT_STOP_LIGHT.muted, readablePalette(NEXT_STOP_LIGHT, darkMap).muted)
    }
}
