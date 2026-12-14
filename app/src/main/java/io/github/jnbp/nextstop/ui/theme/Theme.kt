package io.github.jnbp.nextstop.ui.theme

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.ui.resolveMapStyle
import io.github.jnbp.nextstop.wear.PHONE_ACCENT_NEXT_STOP
import io.github.jnbp.nextstop.wear.WatchSettingKeys
import io.github.jnbp.nextstop.wear.WatchSettings
import io.github.jnbp.nextstop.wear.watchArgbText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where the colours of the app come from. The names are stored, so they must stay as they are. */
enum class ColorChoice { NextStop, System, Custom }

/** Light, dark, or as the system is set. The names are stored, so they must stay as they are. */
enum class DarkChoice { Light, Dark, System }

/**
 * Whether the vehicle badges on the map show the way they head. The names are stored, so they
 * must stay as they are. How the direction is drawn is the map's matter (see DirectionStyle).
 */
enum class VehicleDirectionChoice { Off, On }

/**
 * Which live vehicles the map shows: [All] everywhere, also far zoomed out; [Dynamic] only
 * zoomed in close (from DYNAMIC_VEHICLE_MIN_ZOOM), fewer and smaller requests, which spares
 * data and battery; [Off] none (recommended for less powerful phones). The names are stored,
 * so they must stay as they are.
 */
enum class MapVehiclesChoice { All, Dynamic, Off }

/**
 * The stored choice of the map vehicles: by its name [stored]; before there was one, the old
 * switch [legacyOn] where it was stored (on: [MapVehiclesChoice.All], off: [MapVehiclesChoice.Off]);
 * else [MapVehiclesChoice.Dynamic], the default: vehicles only zoomed in close.
 */
fun mapVehiclesChoice(stored: String?, legacyOn: Boolean?): MapVehiclesChoice =
    MapVehiclesChoice.entries.firstOrNull { it.name == stored } ?: when (legacyOn) {
        true -> MapVehiclesChoice.All
        false -> MapVehiclesChoice.Off
        null -> MapVehiclesChoice.Dynamic
    }

/** How a followed trip shows in the notifications. The names are stored, so they must stay as they are. */
enum class NotificationLook { LiveUpdate, AppLook }

/** The accent colours the user can pick for an own colour scheme. */
val ACCENT_PRESETS: List<Int> = listOf(
    0xFF4F46E5.toInt(), // indigo
    0xFF7C3AED.toInt(), // violet
    0xFFC026D3.toInt(), // magenta
    0xFFE11D48.toInt(), // rose
    0xFFDC2626.toInt(), // red
    0xFFEA580C.toInt(), // orange
    0xFFB7791F.toInt(), // amber
    0xFF16A34A.toInt(), // green
    0xFF0D9488.toInt(), // teal
    0xFF0284C7.toInt(), // sky
)

/**
 * All colours the interface uses, for one scheme in light or in dark. [blue] is the
 * main colour of the scheme and [lime] its bright highlight; the names come from the
 * colours of the Next Stop scheme. [card] is the ground of rows and cards (white in light).
 */
@Immutable
data class AppPalette(
    val dark: Boolean,
    val blue: Color,
    val onBlue: Color,
    val blueContainer: Color,
    val onBlueContainer: Color,
    val lime: Color,
    val onLime: Color,
    val ink: Color,
    val onInk: Color,
    val muted: Color,
    val chip: Color,
    val grid: Color,
    val card: Color,
    val ground: Color,
    val plainGround: Color,
    val delayRed: Color,
    val onDelayRed: Color,
    val early: Color,
    val tight: Color,
    val delayContainer: Color,
    val delayInk: Color,
    val calmContainer: Color,
    val calmInk: Color,
    val amberContainer: Color,
    val amberInk: Color,
    val warning: Color,
    val warningContainer: Color,
    val rail: Color,
    val divider: Color,
    val glass: Color,
    val glassTint: Color,
    val glassBorder: Color,
    val glassHighlight: Color,
    val glassShadow: Color,
    val fog: Color,
    val fogTint: Color,
    /**
     * Cards inside a glass sheet (tiles, the appointment card, chips, the cards of the
     * connection detail and the companion) are a second, brighter layer of the same frosted
     * glass: [innerCard] is laid over the glass of the sheet, so they stand out by light, not
     * by lines. [innerBorder] is at most a hairline of light along their top edge, and
     * [innerShadow] a soft, wide shadow without an outline.
     */
    val innerCard: Color,
    val innerBorder: Color,
    val innerShadow: Color,
)

private val NextStopLight = AppPalette(
    dark = false,
    blue = Color(NEXT_STOP_LIGHT.blue),
    onBlue = Color(NEXT_STOP_LIGHT.onBlue),
    blueContainer = Color(NEXT_STOP_LIGHT.blueContainer),
    onBlueContainer = Color(NEXT_STOP_LIGHT.onBlueContainer),
    lime = Color(NEXT_STOP_LIGHT.lime),
    onLime = Color(NEXT_STOP_LIGHT.onLime),
    ink = Color(NEXT_STOP_LIGHT.ink),
    onInk = Color(NEXT_STOP_LIGHT.onInk),
    muted = Color(NEXT_STOP_LIGHT.muted),
    chip = Color(NEXT_STOP_LIGHT.chip),
    grid = Color(0xFFDFE3EC),
    card = Color(NEXT_STOP_LIGHT.card),
    ground = Color(NEXT_STOP_LIGHT.ground),
    plainGround = Color(NEXT_STOP_LIGHT.plainGround),
    delayRed = Color(0xFFA3141F),
    onDelayRed = Color.White,
    early = Color(0xFF1B6B3A),
    tight = Color(0xFF9A5B00),
    delayContainer = Color(0xFFFCE9E6),
    delayInk = Color(0xFF5C0A0E),
    calmContainer = Color(0xFFDDF3E4),
    calmInk = Color(0xFF0C3D22),
    amberContainer = Color(0xFFFFE3A3),
    amberInk = Color(0xFF3A2700),
    warning = Color(0xFFEE7B00),
    warningContainer = Color(0xFFFFF1DC),
    rail = Color(0xFFC9CED9),
    divider = Color(0x1F171A21),
    // All glass of the app is set here: GlassSurface, the glass chips and buttons and the
    // tab bar read these values through glassGround.
    // Glass without a picture of the map behind it: nearly opaque, so text stays readable.
    glass = Color(NEXT_STOP_LIGHT.glass),
    // Glass over the blurred map: 66 %, a touch cool, so the brighter inner cards stand out.
    // The map behind is blurred and light, so dark ink keeps a contrast far above 4.5:1.
    glassTint = Color(NEXT_STOP_LIGHT.glassTint),
    // A thin light rim, and a soft light at the top edge inside, as on real glass.
    glassBorder = Color(0xCCFFFFFF),
    glassHighlight = Color(0x59FFFFFF),
    glassShadow = Color(0x3D1E325A),
    fog = Color(NEXT_STOP_LIGHT.fog),
    fogTint = Color(NEXT_STOP_LIGHT.fogTint),
    // White at 58 % over the glass of the sheet: about 86 % white in all, brighter than the sheet.
    innerCard = Color(NEXT_STOP_LIGHT.innerCard),
    innerBorder = Color(0x80FFFFFF),
    innerShadow = Color(0x1A1E325A),
)

// Dark: light ink on dark grounds; the status colours lighter, so they stand out on the dark.
private val NextStopDark = AppPalette(
    dark = true,
    blue = Color(NEXT_STOP_DARK.blue),
    onBlue = Color(NEXT_STOP_DARK.onBlue),
    blueContainer = Color(NEXT_STOP_DARK.blueContainer),
    onBlueContainer = Color(NEXT_STOP_DARK.onBlueContainer),
    lime = Color(NEXT_STOP_DARK.lime),
    onLime = Color(NEXT_STOP_DARK.onLime),
    ink = Color(NEXT_STOP_DARK.ink),
    onInk = Color(NEXT_STOP_DARK.onInk),
    muted = Color(NEXT_STOP_DARK.muted),
    chip = Color(NEXT_STOP_DARK.chip),
    grid = Color(0xFF343A47),
    card = Color(NEXT_STOP_DARK.card),
    ground = Color(NEXT_STOP_DARK.ground),
    plainGround = Color(NEXT_STOP_DARK.plainGround),
    delayRed = Color(0xFFFF6F66),
    onDelayRed = Color(0xFF3B0004),
    early = Color(0xFF5BD68A),
    tight = Color(0xFFF0B550),
    delayContainer = Color(0xFF4A1C1A),
    delayInk = Color(0xFFFFDAD6),
    calmContainer = Color(0xFF16382A),
    calmInk = Color(0xFFC2EFD2),
    amberContainer = Color(0xFF4A3800),
    amberInk = Color(0xFFFFE08A),
    warning = Color(0xFFFF9A3D),
    warningContainer = Color(0xFF3D2A12),
    rail = Color(0xFF4A5162),
    divider = Color(0x24FFFFFF),
    glass = Color(NEXT_STOP_DARK.glass),
    // 62 % over the blurred dark map, a touch cool; light ink keeps a contrast far above 4.5:1.
    glassTint = Color(NEXT_STOP_DARK.glassTint),
    glassBorder = Color(0x33FFFFFF),
    glassHighlight = Color(0x14FFFFFF),
    glassShadow = Color(0x66000000),
    fog = Color(NEXT_STOP_DARK.fog),
    fogTint = Color(NEXT_STOP_DARK.fogTint),
    // White at 14 % over the dark glass of the sheet: a lighter layer of the same glass.
    innerCard = Color(NEXT_STOP_DARK.innerCard),
    innerBorder = Color(0x1AFFFFFF),
    innerShadow = Color(0x40000000),
)

/** The WCAG contrast ratio of two opaque colours (1 to 21); see contrastRatio. */
fun contrastOf(a: Color, b: Color): Float = contrastRatio(a.toArgb(), b.toArgb())

/**
 * [ink] where it reads on [ground] (at least [minimum]:1); else moved step by step towards
 * near-black or white, whichever stands out more from the ground, until it does (see
 * readableArgb). The hue is kept as long as it can be, so a tinted text stays tinted.
 */
fun readableOn(ground: Color, ink: Color, minimum: Float = TEXT_CONTRAST): Color {
    if (contrastOf(ground, ink) >= minimum) return ink
    return Color(readableArgb(ground.toArgb(), ink.toArgb(), minimum))
}

/** The colours of this palette the contrast rules look at (see PaletteContrast.kt). */
private fun AppPalette.inks(): PaletteInks = PaletteInks(
    dark = dark,
    blue = blue.toArgb(),
    onBlue = onBlue.toArgb(),
    blueContainer = blueContainer.toArgb(),
    onBlueContainer = onBlueContainer.toArgb(),
    lime = lime.toArgb(),
    onLime = onLime.toArgb(),
    ink = ink.toArgb(),
    onInk = onInk.toArgb(),
    muted = muted.toArgb(),
    chip = chip.toArgb(),
    card = card.toArgb(),
    ground = ground.toArgb(),
    plainGround = plainGround.toArgb(),
    glass = glass.toArgb(),
    glassTint = glassTint.toArgb(),
    fog = fog.toArgb(),
    fogTint = fogTint.toArgb(),
    innerCard = innerCard.toArgb(),
)

/** This palette with the colours of [inks] in their places; a colour that did not move stays the very same. */
private fun AppPalette.withInks(inks: PaletteInks): AppPalette {
    fun shown(before: Color, argb: Int): Color = if (before.toArgb() == argb) before else Color(argb)
    return copy(
        blue = shown(blue, inks.blue),
        onBlue = shown(onBlue, inks.onBlue),
        blueContainer = shown(blueContainer, inks.blueContainer),
        onBlueContainer = shown(onBlueContainer, inks.onBlueContainer),
        lime = shown(lime, inks.lime),
        onLime = shown(onLime, inks.onLime),
        ink = shown(ink, inks.ink),
        onInk = shown(onInk, inks.onInk),
        muted = shown(muted, inks.muted),
        glass = shown(glass, inks.glass),
        glassTint = shown(glassTint, inks.glassTint),
        fog = shown(fog, inks.fog),
        fogTint = shown(fogTint, inks.fogTint),
    )
}

/**
 * The palette with every pair of a colour and the colour drawn on it readable, on its opaque
 * grounds and on its glass over the map that is worst for it: the lightest map style under the
 * dark look, the darkest under the light one (see [readablePalette]).
 */
private fun AppPalette.readable(): AppPalette =
    withInks(readablePalette(inks(), io.github.jnbp.nextstop.ui.mapGroundArgb(darkMap = !dark)))

/**
 * A scheme from one [accent] colour: its hue for the main colour and its containers, and a
 * bright highlight on the far side of the colour wheel, as lime lies to blue in the
 * Next Stop scheme (see [accentInks]).
 */
private fun accentPalette(accent: Int, dark: Boolean): AppPalette {
    val base = if (dark) NextStopDark else NextStopLight
    return base.withInks(accentInks(accent, dark)).readable()
}

/**
 * The colours of the wallpaper (Material You), with the status colours of the app. rv177: the
 * grounds of the dark look keep only a hint of the wallpaper's hue (see calmDarkSurface), and
 * every text is made readable on them and on the glass (see wallpaperInks, readablePalette).
 */
private fun dynamicPalette(scheme: ColorScheme, dark: Boolean): AppPalette {
    val base = if (dark) NextStopDark else NextStopLight
    val inks = wallpaperInks(
        WallpaperScheme(
            primary = scheme.primary.toArgb(),
            onPrimary = scheme.onPrimary.toArgb(),
            primaryContainer = scheme.primaryContainer.toArgb(),
            onPrimaryContainer = scheme.onPrimaryContainer.toArgb(),
            tertiaryContainer = scheme.tertiaryContainer.toArgb(),
            onTertiaryContainer = scheme.onTertiaryContainer.toArgb(),
            onSurface = scheme.onSurface.toArgb(),
            onSurfaceVariant = scheme.onSurfaceVariant.toArgb(),
            surface = scheme.surface.toArgb(),
            surfaceContainer = scheme.surfaceContainer.toArgb(),
            surfaceContainerHigh = scheme.surfaceContainerHigh.toArgb(),
            surfaceContainerHighest = scheme.surfaceContainerHighest.toArgb(),
            surfaceContainerLowest = scheme.surfaceContainerLowest.toArgb(),
        ),
        dark,
    )
    val lines = Color(if (dark) calmDarkSurface(scheme.outlineVariant.toArgb()) else scheme.outlineVariant.toArgb())
    val card = Color(inks.card)
    return base.copy(
        chip = Color(inks.chip),
        grid = lines,
        card = card,
        ground = Color(inks.ground),
        plainGround = Color(inks.plainGround),
        rail = lines,
        divider = scheme.onSurface.copy(alpha = 0.12f),
        glassBorder = if (dark) base.glassBorder else card.copy(alpha = base.glassBorder.alpha),
        innerBorder = Color.White.copy(alpha = if (dark) 0.10f else 0.5f),
    ).withInks(inks).readable()
}

/** The palette and the Material colours for one choice. Not composable: the notification uses it too. */
fun appPalette(context: Context, choice: ColorChoice, accent: Int, dark: Boolean): AppPalette = when (choice) {
    ColorChoice.NextStop -> if (dark) NextStopDark else NextStopLight
    ColorChoice.Custom -> accentPalette(accent, dark)
    ColorChoice.System -> dynamicPalette(
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context),
        dark,
    )
}

/** True when the system is set to dark. */
fun systemDark(context: Context): Boolean =
    (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

/** The palette as the stored settings ask for it, for places outside the interface such as the notification. */
fun storedPalette(context: Context): AppPalette {
    val prefs = AppPrefs(context)
    val dark = when (prefs.darkChoice) {
        DarkChoice.Light -> false
        DarkChoice.Dark -> true
        DarkChoice.System -> systemDark(context)
    }
    return appPalette(context, prefs.colorChoice, prefs.accentColor, dark)
}

/**
 * The appearance settings while the app runs. They are snapshot state, so a change is
 * drawn at once everywhere; every change is stored as well.
 */
object Appearance {
    var colorChoice by mutableStateOf(ColorChoice.NextStop)
        private set
    var darkChoice by mutableStateOf(DarkChoice.System)
        private set
    var accent by mutableIntStateOf(ACCENT_PRESETS.first())
        private set
    var mapStyle by mutableStateOf(MapStyleChoice.Auto)
        private set

    /** The styles "Automatisch" uses in the light and in the dark look (see resolveMapStyle). */
    var mapStyleAutoLight by mutableStateOf(MapStyleChoice.Light)
        private set
    var mapStyleAutoDark by mutableStateOf(MapStyleChoice.Dark)
        private set
    var vehicleDirection by mutableStateOf(VehicleDirectionChoice.Off)
        private set
    var notificationLook by mutableStateOf(NotificationLook.AppLook)
        private set

    /** Which live vehicles the map shows (see AppPrefs.mapVehicles). */
    var mapVehicles by mutableStateOf(MapVehiclesChoice.Dynamic)
        private set
    private var loaded = false

    /** Reads the stored settings once per process. */
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = AppPrefs(context)
        colorChoice = prefs.colorChoice
        darkChoice = prefs.darkChoice
        accent = prefs.accentColor
        mapStyle = prefs.mapStyle
        mapStyleAutoLight = prefs.mapStyleAutoLight
        mapStyleAutoDark = prefs.mapStyleAutoDark
        vehicleDirection = prefs.vehicleDirection
        notificationLook = prefs.notificationLook
        mapVehicles = prefs.mapVehicles
    }

    fun changeColorChoice(context: Context, value: ColorChoice) {
        colorChoice = value
        AppPrefs(context).colorChoice = value
    }

    fun changeDarkChoice(context: Context, value: DarkChoice) {
        darkChoice = value
        AppPrefs(context).darkChoice = value
    }

    fun changeMapStyle(context: Context, value: MapStyleChoice) {
        mapStyle = value
        AppPrefs(context).mapStyle = value
    }

    fun changeMapStyleAutoLight(context: Context, value: MapStyleChoice) {
        mapStyleAutoLight = value
        AppPrefs(context).mapStyleAutoLight = value
    }

    fun changeMapStyleAutoDark(context: Context, value: MapStyleChoice) {
        mapStyleAutoDark = value
        AppPrefs(context).mapStyleAutoDark = value
    }

    /** The style the map shows now with the app light or dark ([appDark]); never "automatic". */
    fun shownMapStyle(appDark: Boolean): MapStyleChoice =
        resolveMapStyle(mapStyle, appDark, mapStyleAutoLight, mapStyleAutoDark)

    fun changeVehicleDirection(context: Context, value: VehicleDirectionChoice) {
        vehicleDirection = value
        AppPrefs(context).vehicleDirection = value
    }

    fun changeAccent(context: Context, value: Int) {
        accent = value
        AppPrefs(context).accentColor = value
    }

    fun changeMapVehicles(context: Context, value: MapVehiclesChoice) {
        mapVehicles = value
        AppPrefs(context).mapVehicles = value
    }

    fun changeNotificationLook(context: Context, value: NotificationLook) {
        notificationLook = value
        AppPrefs(context).notificationLook = value
    }
}

/**
 * The colours of the app by name. They follow the chosen scheme and light or dark: every
 * read goes to snapshot state, so composition, layout and drawing that read a colour are
 * done again when the scheme changes. Line colours are not part of it; they stay the
 * official ones in every scheme.
 */
object AppColors {
    /** Set by [NextStopTheme]; read through the names below. */
    var palette by mutableStateOf(NextStopLight)

    val Blue: Color get() = palette.blue
    val OnBlue: Color get() = palette.onBlue
    val BlueContainer: Color get() = palette.blueContainer
    val OnBlueContainer: Color get() = palette.onBlueContainer
    val Lime: Color get() = palette.lime
    val OnLime: Color get() = palette.onLime
    val Ink: Color get() = palette.ink
    val OnInk: Color get() = palette.onInk
    val Muted: Color get() = palette.muted
    val Chip: Color get() = palette.chip
    val Grid: Color get() = palette.grid
    val Card: Color get() = palette.card
    val Ground: Color get() = palette.ground
    val PlainGround: Color get() = palette.plainGround
    val DelayRed: Color get() = palette.delayRed
    val OnDelayRed: Color get() = palette.onDelayRed
    val Early: Color get() = palette.early
    val Tight: Color get() = palette.tight
    val DelayContainer: Color get() = palette.delayContainer
    val DelayInk: Color get() = palette.delayInk
    val CalmContainer: Color get() = palette.calmContainer
    val CalmInk: Color get() = palette.calmInk
    val AmberContainer: Color get() = palette.amberContainer
    val AmberInk: Color get() = palette.amberInk

    /** A change that only works by delays: a deep red turning purple, beyond the red of a risk. */
    val VeryRisky: Color get() = if (palette.dark) Color(0xFFF07AC8) else Color(0xFF7D0F4F)
    val VeryRiskyContainer: Color get() = if (palette.dark) Color(0xFF4A1236) else Color(0xFFF5DCEA)
    val VeryRiskyInk: Color get() = if (palette.dark) Color(0xFFFFD8EF) else Color(0xFF46062C)
    /**
     * A long wait on the platform: a calm, warm sand, neither the green of a good change nor
     * the red, magenta or orange of a problem, and warmer than the grey of a plain one.
     */
    val Sand: Color get() = if (palette.dark) Color(0xFFCDBA95) else Color(0xFF7D6A47)
    val SandContainer: Color get() = if (palette.dark) Color(0xFF3A3428) else Color(0xFFF3EEE3)
    val SandInk: Color get() = if (palette.dark) Color(0xFFE9DEC6) else Color(0xFF6B5B3E)
    val Warning: Color get() = palette.warning
    val WarningContainer: Color get() = palette.warningContainer
    val Rail: Color get() = palette.rail
    val Divider: Color get() = palette.divider
    val Glass: Color get() = palette.glass
    val GlassTint: Color get() = palette.glassTint
    val GlassBorder: Color get() = palette.glassBorder
    val GlassHighlight: Color get() = palette.glassHighlight
    val GlassShadow: Color get() = palette.glassShadow
    val Fog: Color get() = palette.fog
    val FogTint: Color get() = palette.fogTint
    val InnerCard: Color get() = palette.innerCard
    val InnerBorder: Color get() = palette.innerBorder
    val InnerShadow: Color get() = palette.innerShadow
}

/** The Material colours of a palette, for the standard components (switches, dialogs, pickers). */
private fun materialScheme(palette: AppPalette): ColorScheme {
    val base = if (palette.dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = palette.blue,
        onPrimary = palette.onBlue,
        primaryContainer = palette.blueContainer,
        onPrimaryContainer = palette.onBlueContainer,
        secondaryContainer = palette.blueContainer,
        onSecondaryContainer = palette.onBlueContainer,
        tertiaryContainer = palette.lime,
        onTertiaryContainer = palette.onLime,
        background = palette.ground,
        onBackground = palette.ink,
        surface = palette.ground,
        onSurface = palette.ink,
        surfaceVariant = palette.chip,
        onSurfaceVariant = palette.muted,
        outlineVariant = palette.grid,
        error = palette.delayRed,
        onError = palette.onDelayRed,
        // Dialogs and pickers lie on these.
        surfaceContainerLowest = palette.card,
        surfaceContainerLow = if (palette.dark) palette.card else base.surfaceContainerLow,
        surfaceContainer = if (palette.dark) palette.card else base.surfaceContainer,
        surfaceContainerHigh = if (palette.dark) palette.chip else base.surfaceContainerHigh,
        surfaceContainerHighest = palette.chip,
    )
}

/**
 * The colours of the wallpaper for the standard components, with the text and marks that the
 * palette had to move for contrast (see readable): a switch, a button or a dialog reads as the
 * rest of the app does. Pairs the palette left as they were stay the wallpaper's own.
 */
private fun readableDynamic(scheme: ColorScheme, palette: AppPalette): ColorScheme {
    val shown = scheme.copy(
        primary = palette.blue,
        onPrimary = palette.onBlue,
        // rv182: the containers too, where the palette moved them for its texts.
        primaryContainer = palette.blueContainer,
        onPrimaryContainer = palette.onBlueContainer,
        onSecondaryContainer = readableOn(scheme.secondaryContainer, scheme.onSecondaryContainer),
        tertiaryContainer = palette.lime,
        onTertiaryContainer = palette.onLime,
        onBackground = palette.ink,
        onSurface = palette.ink,
        onSurfaceVariant = palette.muted,
    )
    if (!palette.dark) return shown
    // rv177: in dark the Material grounds (sheets, dialogs, menus, the bar) are the calm grounds
    // of the palette too, not the wallpaper's tinted slabs (see calmDarkSurface).
    fun calm(color: Color) = Color(calmDarkSurface(color.toArgb()))
    return shown.copy(
        background = palette.ground,
        surface = palette.ground,
        surfaceDim = calm(scheme.surfaceDim),
        surfaceBright = calm(scheme.surfaceBright),
        surfaceContainerLowest = calm(scheme.surfaceContainerLowest),
        surfaceContainerLow = calm(scheme.surfaceContainerLow),
        surfaceContainer = palette.plainGround,
        surfaceContainerHigh = palette.card,
        surfaceContainerHighest = palette.chip,
        surfaceVariant = calm(scheme.surfaceVariant),
        secondaryContainer = calm(scheme.secondaryContainer).let { if (contrastOf(it, scheme.onSecondaryContainer) >= TEXT_CONTRAST) it else scheme.secondaryContainer },
        outlineVariant = calm(scheme.outlineVariant),
    )
}

/** True when the app is drawn dark: by the setting, or as the system is set. */
@Composable
fun appInDark(): Boolean = when (Appearance.darkChoice) {
    DarkChoice.Light -> false
    DarkChoice.Dark -> true
    DarkChoice.System -> isSystemInDarkTheme()
}

@Composable
fun NextStopTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = appInDark()
    val choice = Appearance.colorChoice
    val accent = Appearance.accent
    val palette = remember(choice, accent, dark) { appPalette(context, choice, accent, dark) }
    // Written before the content is composed, so the first frame already has the new colours.
    if (AppColors.palette != palette) AppColors.palette = palette
    val scheme = remember(palette) {
        if (choice == ColorChoice.System) {
            readableDynamic(if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context), palette)
        } else {
            materialScheme(palette)
        }
    }
    // The watch takes the accent of this scheme by default (r30wear): its dark blue, or the
    // Next Stop scheme by name so the watch keeps its own blue. Sent only when it changed.
    LaunchedEffect(choice, accent) {
        withContext(Dispatchers.IO) {
            val value = if (choice == ColorChoice.NextStop) {
                PHONE_ACCENT_NEXT_STOP
            } else {
                watchArgbText(appPalette(context, choice, accent, dark = true).blue.toArgb())
            }
            WatchSettings.set(context, WatchSettingKeys.PHONE_ACCENT, value)
        }
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography,
    ) {
        CompositionLocalProvider(LocalContentColor provides palette.ink, content = content)
    }
}
