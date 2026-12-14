package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.ui.theme.MapStyleChoice

// OpenStreetMap styles served by OpenFreeMap: calm light, colourful, dark and dark blue
// ("fiord"). No API key needed. The colourful one (Liberty) has its buildings as 3D shapes
// of their own (layer "building-3d", from zoom 14): seen from straight above they look flat,
// at a slant they stand up. That is all the 3D map is, as on openfreemap.org: Liberty and a
// camera tilted towards the horizon.
internal const val LIGHT_MAP_STYLE_URL = "https://tiles.openfreemap.org/styles/positron"
private const val COLORFUL_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
private const val DARK_STYLE_URL = "https://tiles.openfreemap.org/styles/dark"
private const val FIORD_STYLE_URL = "https://tiles.openfreemap.org/styles/fiord"

/** How far the 3D map is tilted from straight above, in degrees (MapLibre allows up to 60). */
const val MAP_3D_TILT = 55.0

/** The further styles, under "Weitere Stile" below the four main ones. */
val MORE_MAP_STYLES: List<MapStyleChoice> = listOf(MapStyleChoice.Fiord, MapStyleChoice.ThreeD)

/** The styles "Automatisch" may use while the app is light; the first is the default (Positron). */
val AUTO_LIGHT_MAP_STYLES: List<MapStyleChoice> = listOf(MapStyleChoice.Light, MapStyleChoice.Colorful, MapStyleChoice.ThreeD)

/** The styles "Automatisch" may use while the app is dark; the first is the default. */
val AUTO_DARK_MAP_STYLES: List<MapStyleChoice> = listOf(MapStyleChoice.Dark, MapStyleChoice.Fiord)

/**
 * The style the map shows now: the [choice] itself, or for "automatic" the light style
 * [autoLight] or the dark style [autoDark] the user picked for it, with the light or dark look
 * of the app ([appDark]). A stored pick that does not belong to its side falls back to the
 * default of that side, so the result is never "automatic" and never light in the dark.
 */
fun resolveMapStyle(
    choice: MapStyleChoice,
    appDark: Boolean,
    autoLight: MapStyleChoice = AUTO_LIGHT_MAP_STYLES.first(),
    autoDark: MapStyleChoice = AUTO_DARK_MAP_STYLES.first(),
): MapStyleChoice = when {
    choice != MapStyleChoice.Auto -> choice
    appDark -> autoDark.takeIf { it in AUTO_DARK_MAP_STYLES } ?: AUTO_DARK_MAP_STYLES.first()
    else -> autoLight.takeIf { it in AUTO_LIGHT_MAP_STYLES } ?: AUTO_LIGHT_MAP_STYLES.first()
}

/** The style of the map for the [choice] of the user; automatic follows the light or dark look of the app ([appDark]). */
fun mapStyleUrl(choice: MapStyleChoice, appDark: Boolean): String = when (choice) {
    MapStyleChoice.Light -> LIGHT_MAP_STYLE_URL
    MapStyleChoice.Colorful -> COLORFUL_STYLE_URL
    MapStyleChoice.Dark -> DARK_STYLE_URL
    MapStyleChoice.Auto -> if (appDark) DARK_STYLE_URL else LIGHT_MAP_STYLE_URL
    MapStyleChoice.Fiord -> FIORD_STYLE_URL
    MapStyleChoice.ThreeD -> COLORFUL_STYLE_URL
}

/** True when the map of [styleUrl] is dark (also the dark blue one), so what the app draws on it can use light ink. */
fun isDarkMapStyle(styleUrl: String): Boolean = styleUrl == DARK_STYLE_URL || styleUrl == FIORD_STYLE_URL

/**
 * The tilt the camera of the big map comes back to for [choice] (on start, "my location", the
 * frames of a trip): slanted for 3D, straight from above for the others. A tilt the user gives
 * the map with two fingers stays until then.
 */
fun mapBaseTilt(choice: MapStyleChoice): Double = if (choice == MapStyleChoice.ThreeD) MAP_3D_TILT else 0.0

/**
 * Whether the status bar shows light icons (for a dark ground): over the map ([mapUnder], a page
 * on the map) as dark as the map ([mapDark], see isDarkMapStyle), else as the app ([appDark]).
 */
fun statusBarOnDark(appDark: Boolean, mapUnder: Boolean, mapDark: Boolean): Boolean = if (mapUnder) mapDark else appDark
