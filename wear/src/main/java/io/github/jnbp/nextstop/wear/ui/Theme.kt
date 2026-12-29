package io.github.jnbp.nextstop.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import io.github.jnbp.nextstop.wear.data.NEXT_STOP_BLUE
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.accentOnDarkArgb
import io.github.jnbp.nextstop.wear.data.accentTintArgb
import io.github.jnbp.nextstop.wear.data.inkOnArgb
import io.github.jnbp.nextstop.wear.data.mixArgb
import androidx.wear.compose.material3.ButtonColors
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme

/*
 * The colours of Next Stop on the watch, in one place: the blue and lime of the app's icon
 * (ic_launcher_background, ic_launcher_foreground) and the shades of them that read well on
 * the black of a watch. Screens take their colours from here or from MaterialTheme, never a
 * literal of their own. Line colours are not brand colours: they come from data/LineColors.kt.
 */
object Brand {
    /**
     * The accent of the watch as ARGB (r30wear: the phone's scheme by default, see
     * AccentColors.kt and WatchStore.accent); the Next Stop blue until the settings are read.
     * A snapshot state, so whatever reads [Blue], [BlueOnDark], [Tint] or [OnBlue] follows a change.
     */
    var accent by mutableLongStateOf(NEXT_STOP_BLUE)

    /** The accent: the filled main action of a page (the blue of the icon in the Next Stop scheme, white on it). */
    val Blue: Color get() = Color(accent)

    /** The lime of the icon's dot. */
    val Lime = Color(0xFFC8F16B)

    /** A light blue for text and icons on black, where the full blue would be too dark to read (about 8:1). */
    val BlueOnDark: Color get() = Color(accentOnDarkArgb(accent))

    /** The container of secondary actions: a dark blue tint, white text on it (about 15:1). */
    val Tint: Color get() = Color(accentTintArgb(accent))

    /** Text on [Blue]. */
    val OnBlue: Color get() = Color(inkOnArgb(accent))

    /** Secondary text on [Blue]: still above 4.5:1. */
    val OnBlueSoft: Color get() = Color(mixArgb(inkOnArgb(accent), accent, 0.15))

    /** A late time or delay: the phone's dark-scheme delay red (see DepartureTones). */
    val Late = Color(0xFFFF6F66)

    /** A time on time or early, an early delay: the phone's dark-scheme green (see DepartureTones). */
    val Early = Color(0xFF5BD68A)
}

/** The main action of a page: filled in the brand blue. */
@Composable
fun brandButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = Brand.Blue,
    contentColor = Brand.OnBlue,
    secondaryContentColor = Brand.OnBlueSoft,
    iconColor = Brand.OnBlue,
)

/** The other actions of the start page: the brand tint, the icon in light blue. */
@Composable
fun brandTonalButtonColors(): ButtonColors = ButtonDefaults.filledTonalButtonColors(
    containerColor = Brand.Tint,
    contentColor = MaterialTheme.colorScheme.onSurface,
    secondaryContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    iconColor = Brand.BlueOnDark,
)

/**
 * The theme of every page of the watch: Wear's dark Material 3 with the accent of the watch
 * (r30wear, see Brand.accent) as its primary colour, so headers, kickers and progress take the
 * phone's colour scheme too.
 */
@Composable
fun WatchTheme(content: @Composable () -> Unit) {
    val accent by WatchStore.accent.collectAsState()
    // Written before the content is composed, so the first frame already has the colour.
    if (Brand.accent != accent) Brand.accent = accent
    // The look too (see Look.kt): the expressive one unless the classic one was chosen.
    val classic by WatchStore.classicDesign.collectAsState()
    if (Look.expressive == classic) Look.expressive = !classic
    val scheme = MaterialTheme.colorScheme.copy(primary = Brand.BlueOnDark)
    MaterialTheme(colorScheme = scheme, content = content)
}
