package io.github.jnbp.nextstop.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import io.github.jnbp.nextstop.MainActivity
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.appointmentLate
import io.github.jnbp.nextstop.data.ChangePositions
import io.github.jnbp.nextstop.data.DelayDisplay
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.PlaceIcon
import io.github.jnbp.nextstop.data.plainStopName
import io.github.jnbp.nextstop.data.railReplacement
import io.github.jnbp.nextstop.data.replacedProduct
import io.github.jnbp.nextstop.ui.ACTION_OPEN_TRIP
import io.github.jnbp.nextstop.ui.SEV_MARK
import io.github.jnbp.nextstop.ui.StepKind
import io.github.jnbp.nextstop.ui.TripStep
import io.github.jnbp.nextstop.ui.boardingHint
import io.github.jnbp.nextstop.ui.boardingPositionOf
import io.github.jnbp.nextstop.ui.clock
import io.github.jnbp.nextstop.ui.lineColor
import io.github.jnbp.nextstop.ui.onLineColor
import io.github.jnbp.nextstop.ui.placeLine
import io.github.jnbp.nextstop.ui.rideAfter
import io.github.jnbp.nextstop.ui.shortLine
import io.github.jnbp.nextstop.ui.badgeLine
import io.github.jnbp.nextstop.ui.tripStep
import io.github.jnbp.nextstop.ui.theme.AppPalette
import io.github.jnbp.nextstop.ui.theme.ColorChoice
import io.github.jnbp.nextstop.ui.theme.appPalette
import androidx.glance.color.ColorProvider as dayNight

/** Taps on a widget that open the app on a stop, start a trip, search, or show other ways. */
internal const val ACTION_WIDGET_STOP = "io.github.jnbp.nextstop.WIDGET_STOP"
internal const val ACTION_WIDGET_START = "io.github.jnbp.nextstop.WIDGET_START"
internal const val ACTION_WIDGET_SEARCH = "io.github.jnbp.nextstop.WIDGET_SEARCH"
internal const val ACTION_WIDGET_WAYS = "io.github.jnbp.nextstop.WIDGET_WAYS"
internal const val EXTRA_STOP = "stop"
internal const val EXTRA_FROM = "from"
internal const val EXTRA_TO = "to"
internal const val EXTRA_KEY = "key"
internal const val EXTRA_DEPARTURE = "departure"
internal const val EXTRA_ARRIVAL = "arrival"
internal const val EXTRA_LOCATION = "location"
internal const val EXTRA_LEAVE = "leave"

/** True while a widget is drawn as the generated picture of the widget picker: no taps there. */
internal val LocalWidgetPreview = staticCompositionLocalOf { false }

/** From this width on a widget counts as wide (about three cells and more). */
internal val WIDE_WIDGET = 250.dp

/** From this height on a widget counts as tall (about three rows of cells and more). */
internal val TALL_WIDGET = 170.dp

/**
 * How a widget lays out at its size. [compact] is a single row of cells: one line of content.
 * [roomy] has room for a line more than the basic layout (such as the boarding hint), [tall]
 * for the extras of a large widget. [rows] is how many departures fit below the header.
 * [space] is the height inside the card in dp (0: unknown, the basic layout), [width] the width
 * inside it (0: unknown).
 */
internal data class WidgetLayout(
    val compact: Boolean = false,
    val wide: Boolean = false,
    val roomy: Boolean = false,
    val tall: Boolean = false,
    val rows: Int = 2,
    val space: Float = 0f,
    val width: Float = 0f,
)

/** The layout for a widget [width] by [height] dp; an unknown size gives the basic layout. */
internal fun widgetLayout(width: Float, height: Float): WidgetLayout {
    val compact = height < 80f
    return WidgetLayout(
        compact = compact,
        wide = width >= WIDE_WIDGET.value,
        roomy = height >= 130f,
        tall = height >= TALL_WIDGET.value,
        // The header takes about 26 dp, each row 28 dp, the padding 24 dp.
        rows = if (compact) 1 else ((height - 24f - 26f) / 28f).toInt().coerceIn(1, 8),
        space = (height - if (compact) 16f else 24f).coerceAtLeast(0f),
        width = (width - if (compact) 16f else 24f).coerceAtLeast(0f),
    )
}

/**
 * The colours a widget is drawn with (style "Material You" of the widget draft): the tonal
 * [card] with [ink] and [muted] on it, the inner [tile]s with [onTile] and [tileMuted], the
 * [accent] of buttons, and the colours of delay, early, a relaxed change ([good]) and the
 * track of the progress band. Line colours are never taken from here: always the real ones.
 */
internal class WidgetColors(
    val card: ColorProvider,
    val ink: ColorProvider,
    val muted: ColorProvider,
    val tile: ColorProvider,
    val onTile: ColorProvider,
    val tileMuted: ColorProvider,
    val accent: ColorProvider,
    val onAccent: ColorProvider,
    val delay: ColorProvider,
    val early: ColorProvider,
    val good: ColorProvider,
    val track: ColorProvider,
)

/** The colours of the app's own blue scheme for the widgets, light and dark (the draft's "blue wall"). */
private object NextStopWidgetTones {
    val cardLight = Color(0xFFDFE5FB)
    val cardDark = Color(0xFF2B3150)
    val inkLight = Color(0xFF14214A)
    val inkDark = Color(0xFFE3E8FF)
    val mutedLight = Color(0xFF4A5680)
    val mutedDark = Color(0xFFB7C0E6)
    val tileLight = Color(0xFFFFFFFF)
    val tileDark = Color(0xFF3B4470)
    val accentLight = Color(0xFF1B4FD8)
    val accentDark = Color(0xFFB8C7FF)
    val onAccentLight = Color(0xFFFFFFFF)
    val onAccentDark = Color(0xFF14214A)
    val trackLight = Color(0xFFC6D2F7)
    val trackDark = Color(0xFF3B4470)
    val goodLight = Color(0xFF1F8A3A)
    val goodDark = Color(0xFF7BD88F)
}

/**
 * The colours of a widget. Material You (the default) takes the dynamic colours of the
 * wallpaper: following the system, those of GlanceTheme, which change with the wallpaper on
 * their own; forced light or dark, the dynamic scheme of that moment. "App colours" are the
 * blue scheme of Next Stop, which is also the fallback where no dynamic colours exist.
 */
@Composable
internal fun widgetColors(config: WidgetConfig): WidgetColors {
    val context = LocalContext.current
    val chosen = when (config.scheme) {
        WidgetScheme.Global -> AppPrefs(context).widgetColors == WidgetColorChoice.MaterialYou
        WidgetScheme.NextStop -> false
        WidgetScheme.MaterialYou -> true
    }
    val material = chosen && dynamicWidgetColors()
    fun pick(day: Color, night: Color): ColorProvider = when (config.shade) {
        WidgetShade.System -> dayNight(day = day, night = night)
        WidgetShade.Light -> ColorProvider(day)
        WidgetShade.Dark -> ColorProvider(night)
    }
    val nextLight = appPalette(context, ColorChoice.NextStop, 0, false)
    val nextDark = appPalette(context, ColorChoice.NextStop, 0, true)
    val tones = NextStopWidgetTones
    val early = pick(nextLight.early, nextDark.early)
    val good = pick(tones.goodLight, tones.goodDark)
    if (material && config.shade == WidgetShade.System) {
        val theme = GlanceTheme.colors
        return WidgetColors(
            card = theme.primaryContainer,
            ink = theme.onPrimaryContainer,
            muted = theme.onSurfaceVariant,
            tile = theme.surface,
            onTile = theme.onSurface,
            tileMuted = theme.onSurfaceVariant,
            accent = theme.primary,
            onAccent = theme.onPrimary,
            delay = theme.error,
            early = early,
            good = good,
            track = theme.surface,
        )
    }
    if (material) {
        val light = appPalette(context, ColorChoice.System, 0, false)
        val dark = appPalette(context, ColorChoice.System, 0, true)
        fun both(from: (AppPalette) -> Color) = pick(from(light), from(dark))
        return WidgetColors(
            card = both { it.blueContainer },
            ink = both { it.onBlueContainer },
            muted = both { it.muted },
            tile = both { it.card },
            onTile = both { it.ink },
            tileMuted = both { it.muted },
            accent = both { it.blue },
            onAccent = both { it.onBlue },
            delay = pick(nextLight.delayRed, nextDark.delayRed),
            early = early,
            good = good,
            track = both { it.card },
        )
    }
    return WidgetColors(
        card = pick(tones.cardLight, tones.cardDark),
        ink = pick(tones.inkLight, tones.inkDark),
        muted = pick(tones.mutedLight, tones.mutedDark),
        tile = pick(tones.tileLight, tones.tileDark),
        onTile = pick(tones.inkLight, tones.inkDark),
        tileMuted = pick(tones.mutedLight, tones.mutedDark),
        accent = pick(tones.accentLight, tones.accentDark),
        onAccent = pick(tones.onAccentLight, tones.onAccentDark),
        delay = pick(nextLight.delayRed, nextDark.delayRed),
        early = early,
        good = good,
        track = pick(tones.trackLight, tones.trackDark),
    )
}

/** True where Android has colours from the wallpaper (Android 12 on); else the app's blue scheme is taken. */
internal fun dynamicWidgetColors(): Boolean = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S

/** The tonal card every widget sits on; a tap runs [onClick] where given. */
@Composable
internal fun WidgetCard(
    colors: WidgetColors,
    onClick: Action?,
    padding: Dp = 12.dp,
    content: @Composable () -> Unit,
) {
    val base = GlanceModifier
        .fillMaxSize()
        .appWidgetBackground()
        .background(colors.card)
        .cornerRadius(android.R.dimen.system_app_widget_background_radius)
    val tappable = onClick != null && !LocalWidgetPreview.current
    Box(modifier = (if (tappable && onClick != null) base.clickable(onClick) else base).padding(padding)) {
        content()
    }
}

/** An inner tile of a widget: rounded, in [color] (the tile colour by default). */
@Composable
internal fun Tile(
    colors: WidgetColors,
    modifier: GlanceModifier = GlanceModifier,
    color: ColorProvider = colors.tile,
    radius: Dp = 16.dp,
    padding: Dp = 8.dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier.background(color).cornerRadius(radius).padding(padding),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** A small rounded label on a tile, such as "arr. 17:42". */
@Composable
internal fun Pill(text: String, colors: WidgetColors) {
    Box(
        modifier = GlanceModifier.background(colors.tile).cornerRadius(12.dp).padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Label(text, colors.onTile, size = 11.sp, bold = true)
    }
}

/** A button of a widget: filled in the accent colour ([primary]) or tonal on a tile. */
@Composable
internal fun WidgetButton(text: String, action: Action, colors: WidgetColors, primary: Boolean = true, small: Boolean = false) {
    val base = GlanceModifier
        .background(if (primary) colors.accent else colors.tile)
        .cornerRadius(18.dp)
        .padding(horizontal = if (small) 10.dp else 14.dp, vertical = if (small) 3.dp else 6.dp)
    Box(
        modifier = if (LocalWidgetPreview.current) base else base.clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Label(text, if (primary) colors.onAccent else colors.onTile, size = if (small) 12.sp else 13.sp, bold = true)
    }
}

/** The small sign of the automatic widget in front of its caption. */
@Composable
internal fun AutoGlyph(color: ColorProvider) {
    Image(
        provider = ImageProvider(R.drawable.ic_widget_auto),
        contentDescription = null,
        modifier = GlanceModifier.size(12.dp),
        colorFilter = ColorFilter.tint(color),
    )
}

/**
 * The first line of a widget: [text] (with the sign of the automatic widget when [auto]) and
 * whatever [end] puts at its right.
 */
@Composable
internal fun WidgetHeader(text: String, colors: WidgetColors, auto: Boolean = false, end: (@Composable () -> Unit)? = null) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            if (auto) {
                AutoGlyph(colors.ink)
                Gap(width = 4.dp)
            }
            Label(text, colors.ink, size = if (auto) 12.sp else 13.sp, bold = true)
        }
        if (end != null) end()
    }
}

@Composable
internal fun Label(
    text: String,
    color: ColorProvider,
    size: TextUnit = 13.sp,
    bold: Boolean = false,
    maxLines: Int = 1,
    modifier: GlanceModifier = GlanceModifier,
    strike: Boolean = false,
) {
    Text(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontSize = size,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            textDecoration = if (strike) TextDecoration.LineThrough else null,
        ),
        maxLines = maxLines,
    )
}
/**
 * The badge of a line as in the app: its short name on its colour, [color] (ARGB, worked out
 * from the ride when the snapshot was made) where known.
 */
@Composable
internal fun LineBadge(line: String?, product: String, height: Dp = 20.dp, size: TextUnit = 12.sp, color: Int? = null) {
    // A rail replacement service (by the name of its line): "SEV" and the replaced line on
    // white, ringed in the colour of that line, as in the app (Glance draws no stripes).
    val replacement = railReplacement(line, product)
    if (replacement != null) {
        val replaced = replacement.replaced
        val ring = if (replaced != null) lineColor(replaced, replacedProduct(replaced)) else color?.let { Color(it) } ?: lineColor(line, product)
        Box(
            modifier = GlanceModifier
                .height(height)
                .background(ColorProvider(ring))
                .cornerRadius(6.dp)
                .padding(2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = GlanceModifier
                    .height(height - 4.dp)
                    .background(ColorProvider(Color.White))
                    .cornerRadius(4.dp)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Label(
                    listOfNotNull(SEV_MARK, replaced).joinToString(" "),
                    ColorProvider(onLineColor(Color.White)),
                    size = size,
                    bold = true,
                )
            }
        }
        return
    }
    val ground = color?.let { Color(it) } ?: lineColor(line, product)
    Box(
        modifier = GlanceModifier
            .height(height)
            .background(ColorProvider(ground))
            .cornerRadius(6.dp)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Label(badgeLine(line) ?: "", ColorProvider(onLineColor(ground)), size = size, bold = true)
    }
}

@Composable
internal fun Gap(width: Dp = 0.dp, height: Dp = 0.dp) {
    Spacer(modifier = GlanceModifier.width(width).height(height))
}

/** Minutes until [time] as the app writes them: "now", "5 min", or the clock time from 100 min on. */
internal fun minutesText(context: Context, time: Long, now: Long): String {
    val minutes = Math.floorDiv(time - now, 60_000L)
    return when {
        minutes < 1 -> context.getString(R.string.trip_now)
        minutes < 100 -> context.getString(R.string.trip_unit_minutes, minutes)
        else -> clockOf(time)
    }
}

internal fun clockOf(time: Long): String =
    OffsetDateTime.ofInstant(Instant.ofEpochMilli(time), ZoneId.systemDefault()).clock()

/**
 * "Location from 25 min ago" where the position the content starts from ([positionAt]) is
 * old enough to say so; the clock time once it is 100 minutes and more. Null otherwise.
 */
internal fun positionNote(context: Context, positionAt: Long?, now: Long): String? {
    val minutes = positionAgeMinutes(positionAt, now) ?: return null
    return if (minutes < 100 || positionAt == null) {
        context.getString(R.string.widget_position_minutes, minutes)
    } else {
        context.getString(R.string.widget_position_clock, clockOf(positionAt))
    }
}

/** What a favourite place is called on a widget: "Home", "To work", "To <name>". */
internal fun favoriteTitle(context: Context, label: String?, icon: PlaceIcon?): String = when {
    !label.isNullOrBlank() -> context.getString(R.string.widget_to_place, label)
    icon == PlaceIcon.Home -> context.getString(R.string.widget_to_home)
    icon == PlaceIcon.Work -> context.getString(R.string.widget_to_work)
    else -> context.getString(R.string.widget_to_favorite)
}

/** The sign of "load anew" on a widget. */
internal const val REFRESH_MARK = "\u21BB"

/** A tappable ↻ that loads all widgets anew (see WidgetRefreshAction); plain in the picker's preview. */
@Composable
internal fun RefreshMark(colors: WidgetColors) {
    val tappable = !LocalWidgetPreview.current
    Label(
        REFRESH_MARK,
        colors.muted,
        size = 13.sp,
        modifier = if (tappable) GlanceModifier.clickable(actionRunCallback<WidgetRefreshAction>()).padding(horizontal = 6.dp) else GlanceModifier,
    )
}

/** Opens the departures of a stop in the app. */
internal fun openStopAction(context: Context, board: StopBoard?): Action {
    val intent = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    if (board != null) {
        intent.setAction(ACTION_WIDGET_STOP)
            .putExtra(EXTRA_STOP, placeToText(board.stop))
            // Each stop its own intent, so two widgets never share one.
            .setData(Uri.parse("nextstop://widget/stop/" + Uri.encode(board.stop.id)))
    }
    return actionStartActivity(intent)
}

/** Opens the app and starts the trip companion for [connection]. */
internal fun startTripAction(context: Context, connection: WidgetConnection): Action =
    actionStartActivity(
        Intent(context, MainActivity::class.java)
            .setAction(ACTION_WIDGET_START)
            .putExtra(EXTRA_FROM, placeToText(connection.from))
            .putExtra(EXTRA_TO, placeToText(connection.to))
            .putExtra(EXTRA_KEY, connection.key)
            .putExtra(EXTRA_DEPARTURE, connection.departure)
            .setData(Uri.parse("nextstop://widget/start/" + Uri.encode(connection.key)))
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    )

/**
 * Opens the journey search to the place of [appointment], to be there by its start; the
 * plain app where there is no appointment.
 */
internal fun searchAppointmentAction(context: Context, appointment: WidgetAppointment?): Action {
    if (appointment == null || (appointment.place == null && appointment.location.isBlank())) {
        return openAppAction(context)
    }
    val place = appointment.place ?: appointment.connection?.to
    val intent = Intent(context, MainActivity::class.java)
        .setAction(ACTION_WIDGET_SEARCH)
        .putExtra(EXTRA_LOCATION, appointment.location)
        .putExtra(EXTRA_ARRIVAL, appointment.begin)
        // Each appointment its own intent, so an old one is never reused.
        .setData(Uri.parse("nextstop://widget/search/" + appointment.begin + "/" + Uri.encode(appointment.location)))
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    if (place != null) intent.putExtra(EXTRA_TO, placeToText(place))
    appointment.connection?.let { intent.putExtra(EXTRA_LEAVE, it.departure) }
    return actionStartActivity(intent)
}

/** Opens the app; on the page of the trip while one is followed. */
internal fun openAppAction(context: Context, trip: Boolean = false): Action {
    val intent = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    if (trip) intent.setAction(ACTION_OPEN_TRIP)
    return actionStartActivity(intent)
}

/** A short line that says why there is nothing to show. */
@Composable
internal fun ProblemText(problem: WidgetProblem?, colors: WidgetColors, maxLines: Int = 3) {
    val context = LocalContext.current
    val text = when (problem) {
        WidgetProblem.NoLocation -> context.getString(R.string.widget_no_location)
        WidgetProblem.NoFavorite -> context.getString(R.string.widget_no_favorite)
        WidgetProblem.NoConnection -> context.getString(R.string.widget_no_connection)
        WidgetProblem.Offline -> context.getString(R.string.widget_offline)
        WidgetProblem.NoCalendar -> context.getString(R.string.appointment_denied)
        WidgetProblem.NoAppointment -> context.getString(R.string.appointment_none)
        null -> context.getString(R.string.widget_loading)
    }
    Label(text, colors.muted, size = 12.sp, maxLines = maxLines)
}


/** "Take U7", "Get off", "Walk", "Arrived": the step in a few words. */
private fun stepText(context: Context, step: TripStep, line: String?): String = when (step.kind) {
    // Before the walk to the first ride: when to leave ("Leave 05:07"), not the ride.
    StepKind.Board -> if (step.leave) {
        context.getString(R.string.widget_leave_at, clockOf(step.time.toInstant().toEpochMilli()))
    } else {
        context.getString(R.string.widget_take_line, shortLine(line) ?: "")
    }
    StepKind.GetOff -> context.getString(R.string.widget_get_off)
    StepKind.WalkToEnd -> context.getString(if (step.cycling) R.string.widget_cycle else R.string.widget_walk)
    StepKind.Arrived -> context.getString(R.string.arrived)
}

/**
 * The minimal train of the boarding hint, of plain boxes: [segments] cars, those of the
 * third at [part] (0 rear, 1 middle, 2 front) in the colour of the line, the front rounded.
 */
@Composable
internal fun TrainCapsule(line: Color, part: Int, segments: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        for (index in 0 until segments) {
            val middle = (index + 0.5f) / segments
            val picked = when (part) {
                0 -> middle < 1f / 3f
                2 -> middle > 2f / 3f
                else -> middle in (1f / 3f)..(2f / 3f)
            }
            if (index > 0) Gap(width = 2.dp)
            Box(
                modifier = GlanceModifier
                    .width(if (index == segments - 1) 12.dp else 10.dp)
                    .height(8.dp)
                    .background(ColorProvider(if (picked) line else line.copy(alpha = 0.22f)))
                    .cornerRadius(if (index == segments - 1) 4.dp else 2.dp),
            ) {}
        }
    }
}


/** "in 12 min", "now", or the clock time when it is far. */
private fun minutesUntil(context: Context, time: Long, now: Long): String {
    val minutes = Math.floorDiv(time - now, 60_000L)
    return when {
        minutes < 1 -> context.getString(R.string.trip_now)
        minutes < 100 -> context.getString(R.string.in_minutes_text, minutes)
        else -> clockOf(time)
    }
}

// ---------------------------------------------------------------------------------------
/** True while the app knows the dataset of where to board; the trip widget loads it once. */
internal suspend fun loadBoardingData(context: Context) {
    if (!ChangePositions.loaded) ChangePositions.load(context)
}

/** Opens the search between the places of [connection] in the app: its other ways. */
internal fun otherWaysAction(context: Context, connection: WidgetConnection): Action =
    actionStartActivity(
        Intent(context, MainActivity::class.java)
            .setAction(ACTION_WIDGET_WAYS)
            .putExtra(EXTRA_FROM, placeToText(connection.from))
            .putExtra(EXTRA_TO, placeToText(connection.to))
            .putExtra(EXTRA_DEPARTURE, connection.departure)
            .setData(Uri.parse("nextstop://widget/ways/" + Uri.encode(connection.key)))
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    )

/** "Start" (or "Starten" where there is room) that follows [connection] in the trip companion. */
@Composable
internal fun StartButton(connection: WidgetConnection, colors: WidgetColors, small: Boolean = false, long: Boolean = false) {
    val context = LocalContext.current
    WidgetButton(
        context.getString(if (long) R.string.r34w_start_long else R.string.widget_start),
        startTripAction(context, connection),
        colors,
        small = small,
    )
}

/** The badges of [rides] in a row, joined by "›". */
@Composable
internal fun RideBand(rides: List<WidgetRide>, colors: WidgetColors, max: Int = 3) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        rides.take(max).forEachIndexed { index, ride ->
            if (index > 0) Label(" › ", colors.muted, size = 11.sp, bold = true)
            LineBadge(ride.line, ride.product, height = 18.dp, size = 11.sp, color = ride.color)
        }
        if (rides.size > max) Label(" +${rides.size - max}", colors.muted, size = 11.sp, bold = true)
    }
}

/** How a late departure is marked as the delay setting says (see DelayDisplay). */
private class DelayLook(val alert: Boolean, val plus: Int?, val struck: Long?)

private fun delayLook(context: Context, delayMinutes: Int, planned: Long?): DelayLook {
    if (delayMinutes <= 0) return DelayLook(false, null, null)
    return when (AppPrefs(context).delayDisplay) {
        DelayDisplay.RealtimeOnly -> DelayLook(true, null, null)
        DelayDisplay.StruckPlanned -> DelayLook(true, null, planned)
        else -> DelayLook(false, delayMinutes, null)
    }
}

// ---------------------------------------------------------------------------------------
// Departures

/**
 * The departures of a stop: its name (or the [caption] of the automatic widget) with the time
 * of the data, which a tap loads anew, then the departures. Wide, the next three as tiles
 * with big minutes and the rest as rows below where there is room; narrow, rows on tiles.
 * [compact] is the single plain row of a widget one cell high. Where the nearest stop comes
 * from an old position ([positionAt]), the header says how old instead of the clock.
 */
@Composable
internal fun DeparturesBody(
    board: StopBoard?,
    problem: WidgetProblem?,
    colors: WidgetColors,
    now: Long,
    layout: WidgetLayout,
    positionAt: Long? = null,
    caption: String? = null,
) {
    val context = LocalContext.current
    Column(modifier = GlanceModifier.fillMaxSize()) {
        if (!layout.compact) {
            val name = board?.stop?.name?.plainStopName() ?: context.getString(R.string.widget_departures_name)
            WidgetHeader(caption ?: name, colors, auto = caption != null) {
                // A tap on the time (with ↻) loads all widgets anew: the way to fresh data
                // without opening the app (and the only one at "Extrem", see WidgetUpdates).
                val stamp = REFRESH_MARK + " " + (positionNote(context, positionAt, now) ?: clockOf(now))
                val tappable = !LocalWidgetPreview.current
                Label(
                    stamp,
                    colors.muted,
                    size = 11.sp,
                    modifier = if (tappable) GlanceModifier.clickable(actionRunCallback<WidgetRefreshAction>()).padding(start = 6.dp) else GlanceModifier,
                )
            }
        }
        val upcoming = board?.departures?.filter { (it.leaves ?: 0L) >= now - 30_000 }.orEmpty()
        if (board == null || upcoming.isEmpty()) {
            if (!layout.compact) Gap(height = 6.dp)
            if (board == null) {
                ProblemText(problem, colors, maxLines = if (layout.compact) 1 else 3)
            } else {
                Label(context.getString(R.string.widget_no_departures), colors.muted, size = 12.sp)
            }
            return@Column
        }
        if (layout.compact) {
            DepartureRow(upcoming.first(), colors, now, layout.wide, onTile = false)
            return@Column
        }
        val plan = departurePlan(layout.space, layout.wide)
        Gap(height = 8.dp)
        if (plan.tiles > 0) {
            val tiles = upcoming.take(plan.tiles)
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                tiles.forEachIndexed { index, departure ->
                    if (index > 0) Gap(width = 8.dp)
                    DepartureTile(departure, colors, now, plan.fullTiles, GlanceModifier.defaultWeight())
                }
            }
        }
        // Glance draws at most ten children in one column: the rows carry their gap themselves.
        upcoming.drop(plan.tiles).take(plan.rows).forEach { departure ->
            Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp)) {
                Tile(colors, GlanceModifier.fillMaxWidth().height(30.dp), radius = 12.dp, padding = 0.dp) {
                    Box(modifier = GlanceModifier.fillMaxSize().padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                        DepartureRow(departure, colors, now, layout.wide, onTile = true)
                    }
                }
            }
        }
    }
}

/** How the departures fill [space] dp below the header: [tiles] (with direction when [fullTiles]) and [rows]. */
internal data class DeparturePlan(val tiles: Int, val fullTiles: Boolean, val rows: Int)

internal fun departurePlan(space: Float, wide: Boolean): DeparturePlan {
    // The header with its gap about 30 dp; a full tile 80, one without direction 60, a row 34.
    val room = if (space <= 0f) 120f else space - 30f
    if (wide && room >= 58f) {
        val full = room >= 80f
        val rest = room - (if (full) 80f else 60f)
        return DeparturePlan(3, full, (rest / 34f).toInt().coerceIn(0, 6))
    }
    return DeparturePlan(0, false, (room / 34f).toInt().coerceIn(1, 8))
}

/** One departure as a tile: the badge, the direction ([full]), the minutes big. */
@Composable
private fun DepartureTile(departure: WidgetDeparture, colors: WidgetColors, now: Long, full: Boolean, modifier: GlanceModifier) {
    val context = LocalContext.current
    Tile(colors, modifier, padding = 6.dp) {
        Column(modifier = GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            LineBadge(departure.line, departure.product, color = departure.color)
            if (full) {
                Gap(height = 4.dp)
                Label(departure.direction.plainStopName(), colors.onTile, size = 11.sp, strike = departure.cancelled)
            }
            if (departure.cancelled) {
                Label(context.getString(R.string.cancelled_tag), colors.delay, size = 14.sp, bold = true)
                return@Column
            }
            val look = delayLook(context, departure.delayMinutes, departure.plannedTime)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(
                    departure.leaves?.let { minutesText(context, it, now) } ?: "–",
                    if (look.alert) colors.delay else colors.onTile,
                    size = 20.sp,
                    bold = true,
                )
                look.plus?.let {
                    Gap(width = 3.dp)
                    Label("+$it", colors.delay, size = 11.sp, bold = true)
                }
            }
            look.struck?.let { Label(clockOf(it), colors.tileMuted, size = 10.sp, strike = true) }
        }
    }
}

/**
 * One departure in a row: the badge, the direction, the delay and (when [wide]) the clock
 * time, so the widget never only shows minutes that may be old, then the minutes.
 */
@Composable
private fun DepartureRow(departure: WidgetDeparture, colors: WidgetColors, now: Long, wide: Boolean, onTile: Boolean) {
    val context = LocalContext.current
    val ink = if (onTile) colors.onTile else colors.ink
    val muted = if (onTile) colors.tileMuted else colors.muted
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = GlanceModifier.width(44.dp)) { LineBadge(departure.line, departure.product, color = departure.color) }
        Gap(width = 6.dp)
        Label(departure.direction.plainStopName(), ink, modifier = GlanceModifier.defaultWeight(), strike = departure.cancelled)
        if (departure.cancelled) {
            Label(context.getString(R.string.cancelled_tag), colors.delay, size = 12.sp, bold = true)
            return@Row
        }
        val display = AppPrefs(context).delayDisplay
        val struck = display == DelayDisplay.StruckPlanned
        val planned = departure.plannedTime
        if (struck && departure.delayMinutes > 0 && planned != null) {
            // Takt style: the timetable time struck through, the new one beside it (below, when wide).
            Label(clockOf(planned), muted, size = 11.sp, strike = true)
            Gap(width = 4.dp)
            if (!wide) departure.leaves?.let {
                Label(clockOf(it), colors.delay, size = 11.sp, bold = true)
                Gap(width = 6.dp)
            }
        } else if (departure.delayMinutes > 0 && display != DelayDisplay.RealtimeOnly && !struck) {
            Label("+${departure.delayMinutes}", colors.delay, size = 12.sp, bold = true)
            Gap(width = 6.dp)
        }
        if (wide) {
            val shownTime = if (display == DelayDisplay.PlannedAndDelay) departure.plannedTime ?: departure.leaves else departure.leaves
            val lateAlone = departure.delayMinutes > 0 && (display == DelayDisplay.RealtimeOnly || struck)
            shownTime?.let { Label(clockOf(it), if (lateAlone) colors.delay else muted, size = 11.sp) }
            Gap(width = 6.dp)
        }
        Label(departure.leaves?.let { minutesText(context, it, now) } ?: "–", ink, size = 14.sp, bold = true)
    }
}

// ---------------------------------------------------------------------------------------
// Connection to a favourite place (and the way of the automatic widget)

/** The minutes until leaving as the big number of a tile, with its small word ("leave in", "leave at"). */
private fun leaveFace(context: Context, time: Long, now: Long): Pair<String, String?> {
    val minutes = Math.floorDiv(time - now, 60_000L)
    return when {
        minutes < 1 -> context.getString(R.string.trip_now) to null
        minutes < 100 -> context.getString(R.string.trip_unit_minutes, minutes) to context.getString(R.string.r34w_leave_in)
        else -> clockOf(time) to context.getString(R.string.r34w_leave_at_label)
    }
}

/**
 * The next connection to a place: its title (or the [caption] of the automatic widget) with
 * the arrival, a tile with the minutes until it leaves, the badges of its lines with departure
 * and arrival, and "Starten" with "Andere Wege" (the other ways in the app). Compact it is the
 * tile, the lines and "Start" in one row; tall it also names where it goes from and to. A
 * start at an old position of the user says how old it is next to the title.
 */
@Composable
internal fun ConnectionBody(
    snapshot: WidgetSnapshot?,
    colors: WidgetColors,
    now: Long,
    layout: WidgetLayout = WidgetLayout(),
    caption: String? = null,
) {
    val context = LocalContext.current
    val connection = snapshot?.connection
    val title = caption ?: favoriteTitle(context, snapshot?.label, snapshot?.icon)
    if (layout.compact) {
        Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (connection == null) {
                Label(title, colors.muted, size = 12.sp, bold = true)
                Gap(width = 6.dp)
                ProblemText(snapshot?.problem, colors, maxLines = 1)
                return@Row
            }
            val side = layout.space.takeIf { it > 0f }?.coerceIn(24f, 46f) ?: 40f
            Tile(colors, GlanceModifier.size(side.dp), radius = 14.dp, padding = 2.dp) {
                Label(leaveFace(context, connection.departure, now).first, colors.onTile, size = if (side >= 40f) 18.sp else 14.sp, bold = true)
            }
            Gap(width = 10.dp)
            Column(modifier = GlanceModifier.defaultWeight()) {
                if (side >= 40f) Label(title, colors.muted, size = 11.sp, bold = true)
                RideBand(connection.rides, colors, max = 2)
            }
            // Two cells wide hold the tile and the lines, not "Start" beside them too (see connectionStartPlace).
            if (connectionStartPlace(compact = true, wide = layout.wide, space = layout.space) != ButtonPlace.None) {
                StartButton(connection, colors, small = side < 40f)
            }
        }
        return
    }
    val big = layout.space <= 0f || layout.space >= 128f
    // Too low for a row of its own (two rows of cells): beside the connection where wide, else left out.
    val startPlace = connectionStartPlace(compact = false, wide = layout.wide, space = layout.space)
    Column(modifier = GlanceModifier.fillMaxSize()) {
        val note = if (connection == null) null else positionNote(context, snapshot?.positionAt, now)
        WidgetHeader(title, colors, auto = caption != null) {
            if (note != null) {
                Gap(width = 4.dp)
                Label(note, colors.muted, size = 10.sp)
            }
            if (connection != null) {
                Gap(width = 6.dp)
                Pill(context.getString(R.string.r34w_arrive_at, clockOf(connection.arrival)), colors)
            }
            if (caption != null) RefreshMark(colors)
        }
        if (connection == null) {
            Gap(height = 6.dp)
            ProblemText(snapshot?.problem, colors)
            return@Column
        }
        Gap(height = if (big) 10.dp else 6.dp)
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val (number, word) = leaveFace(context, connection.departure, now)
            Tile(colors, GlanceModifier.size(if (big) 58.dp else 42.dp), padding = 2.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                    Label(number, colors.onTile, size = if (number.length > 4) 15.sp else if (big) 22.sp else 18.sp, bold = true)
                    if (big && word != null) Label(word, colors.tileMuted, size = 10.sp)
                }
            }
            Gap(width = 12.dp)
            Column(modifier = GlanceModifier.defaultWeight()) {
                RideBand(connection.rides, colors)
                Gap(height = 4.dp)
                ConnectionTimes(connection, colors)
            }
            if (startPlace == ButtonPlace.Inline) {
                Gap(width = 8.dp)
                StartButton(connection, colors, small = true)
            }
        }
        if (layout.tall) {
            Gap(height = 6.dp)
            Label(
                "${connection.from.name.plainStopName()} → ${connection.to.name.plainStopName()}",
                colors.muted,
                size = 12.sp,
                maxLines = 2,
            )
        }
        if (startPlace != ButtonPlace.Below) return@Column
        Spacer(modifier = GlanceModifier.defaultWeight())
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            StartButton(connection, colors, small = !big, long = true)
            if (layout.wide) {
                Gap(width = 6.dp)
                WidgetButton(context.getString(R.string.r34w_other_ways), otherWaysAction(context, connection), colors, primary = false, small = !big)
            }
        }
    }
}

/** Departure and arrival of [connection], as the delay setting says: "+2", expected time, or struck timetable. */
@Composable
private fun ConnectionTimes(connection: WidgetConnection, colors: WidgetColors) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        val display = AppPrefs(context).delayDisplay
        val delay = (connection.departure - connection.plannedDeparture) / 60_000
        val start = if (display == DelayDisplay.PlannedAndDelay) connection.plannedDeparture else connection.departure
        val struck = display == DelayDisplay.StruckPlanned
        val late = delay > 0 && (display == DelayDisplay.RealtimeOnly || struck)
        // Takt style: the timetable time struck through before the new one.
        if (struck && delay > 0) {
            Label(clockOf(connection.plannedDeparture), colors.muted, size = 12.sp, strike = true)
            Gap(width = 4.dp)
        }
        Label("${clockOf(start)} – ${clockOf(connection.arrival)}", if (late) colors.delay else colors.muted, size = 12.sp)
        if (delay > 0 && display != DelayDisplay.RealtimeOnly && !struck) {
            Gap(width = 4.dp)
            Label("+$delay", colors.delay, size = 12.sp, bold = true)
        }
    }
}

// ---------------------------------------------------------------------------------------
// The followed trip

/**
 * The next step of the followed trip: its title (or the [caption] of the automatic widget)
 * with the arrival, a tile in the colour of the line with the minutes until the step, what to
 * do ("Take U7") and where (stop and platform), where to board as a small drawn train or how
 * many changes are left, and a band of the rides in their colours that fades where the trip
 * has been. Compact it is the minutes and the step in one line.
 */
@Composable
internal fun TripBody(
    journey: Journey,
    colors: WidgetColors,
    now: OffsetDateTime,
    layout: WidgetLayout = WidgetLayout(roomy = true),
    caption: String? = null,
) {
    val context = LocalContext.current
    val step = tripStep(journey, now)
    val leg = step.leg
    val minutes = Math.floorDiv(java.time.Duration.between(now, step.time).seconds, 60L).coerceAtLeast(0)
    val minutesLabel = when {
        step.kind == StepKind.Arrived -> context.getString(R.string.arrived)
        minutes < 1 -> context.getString(R.string.trip_now)
        else -> context.getString(R.string.trip_unit_minutes, minutes)
    }
    // The app's own estimate says "ca." as on the phone, small in front so narrow forms keep their room.
    val about = if (widgetCountAbout(step, minutes)) context.getString(R.string.estimated_prefix) else null
    if (layout.compact) {
        Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (about != null) {
                Label(about, colors.ink, size = 12.sp)
                Gap(width = 3.dp)
            }
            Label(minutesLabel, colors.ink, size = 18.sp, bold = true)
            if (step.kind != StepKind.Arrived) {
                Gap(width = 6.dp)
                if (leg != null && step.kind == StepKind.Board) {
                    LineBadge(leg.line, leg.product, height = 18.dp, size = 11.sp, color = lineColor(leg).toArgb())
                    Gap(width = 4.dp)
                }
                Label(stepText(context, step, leg?.line), colors.ink, size = 13.sp, bold = true, modifier = GlanceModifier.defaultWeight())
            }
        }
        return
    }
    val big = tripBig(layout.space)
    // Small: the row in the middle, as much room above it as below (see tripRowCentred).
    val centred = tripRowCentred(layout.space)
    Column(modifier = GlanceModifier.fillMaxSize()) {
        WidgetHeader(caption ?: context.getString(R.string.r34w_reason_trip), colors, auto = caption != null) {
            Pill(context.getString(R.string.r34w_arrive_at, journey.arrival.clock()), colors)
        }
        if (centred) Spacer(modifier = GlanceModifier.defaultWeight()) else Gap(height = 10.dp)
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val ride = leg?.takeIf { !it.walking }
            val ground = ride?.let { lineColor(it) }
            val side = if (big) 62.dp else 44.dp
            Box(
                modifier = GlanceModifier
                    .size(side)
                    .background(if (ground != null) ColorProvider(ground) else colors.tile)
                    .cornerRadius(18.dp),
                contentAlignment = Alignment.Center,
            ) {
                val ink = if (ground != null) ColorProvider(onLineColor(ground)) else colors.onTile
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                    val face = if (step.kind == StepKind.Arrived) journey.arrival.clock() else minutesLabel
                    val faceSp = if (face.length > 4) 14f else if (big) 20f else 16f
                    // "ca." on a line of its own above the minutes: the tile is too narrow for "ca. 12′".
                    val badge = big && ride != null
                    if (about != null && widgetTileAboutFits(side.value, faceSp, badge, context.resources.configuration.fontScale)) {
                        Label(about, ink, size = 10.sp)
                    }
                    Label(face, ink, size = faceSp.sp, bold = true)
                    if (badge && ride != null) Label(badgeLine(ride.line) ?: "", ink, size = 10.sp, bold = true)
                }
            }
            Gap(width = 12.dp)
            // The lines stand centred beside the tile (the row centres them), the step's on its middle.
            Column(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(stepText(context, step, leg?.line), colors.ink, size = 15.sp, bold = true)
                    StepDelay(step, colors)
                }
                Label(placeLine(context, step, journey), colors.muted, size = 12.sp)
                val hint = if (layout.roomy) boardingHint(context, step, journey) else null
                if (hint != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val part = if (step.kind == StepKind.Board && leg != null && ChangePositions.loaded) {
                            rideAfter(journey, leg)?.let { next -> boardingPositionOf(leg, next) }
                                ?.takeIf { !it.samePlatform }?.part
                        } else {
                            null
                        }
                        if (part != null && leg != null) {
                            TrainCapsule(lineColor(leg), part, if (leg.product == "suburban") 4 else 3)
                            Gap(width = 6.dp)
                        }
                        Label(hint, colors.ink, size = 11.sp, maxLines = 2)
                    }
                } else {
                    val left = changesLeft(journey, now)
                    if (left > 0) {
                        Label(context.resources.getQuantityString(R.plurals.r34w_changes_left, left, left), colors.muted, size = 12.sp)
                    }
                }
            }
        }
        Spacer(modifier = GlanceModifier.defaultWeight())
        RideProgress(journey, colors, now, (LocalSize.current.width.value - 24f).coerceAtLeast(40f))
    }
}

/** The delay of the step beside it, as the delay setting says. */
@Composable
private fun StepDelay(step: TripStep, colors: WidgetColors) {
    val context = LocalContext.current
    val display = AppPrefs(context).delayDisplay
    // Never for the app's own estimate: struck through, it would read as a delay of the provider.
    val planned = if (display == DelayDisplay.StruckPlanned) widgetStruckPlanned(step) else null
    val delay = if (display == DelayDisplay.RealtimeOnly || display == DelayDisplay.StruckPlanned) 0L else widgetStepDelay(step)
    if (planned != null) {
        // Takt style: the timetable time struck through, the new one in the colour of delay.
        Gap(width = 6.dp)
        Label(planned.clock(), colors.muted, size = 12.sp, strike = true)
        Gap(width = 4.dp)
        Label(step.time.clock(), colors.delay, size = 12.sp, bold = true)
    }
    if (delay > 0) {
        Gap(width = 6.dp)
        Label("+$delay", colors.delay, size = 12.sp, bold = true)
    }
}

/** How many changes are still ahead: the rides not yet over, less the one ridden or next. */
internal fun changesLeft(journey: Journey, now: OffsetDateTime): Int =
    (journey.rides.count { it.arrival.isAfter(now) } - 1).coerceAtLeast(0)

/**
 * One piece of the band of a trip: [weight] its share of the time, [color] the line colour
 * (null: a walk), [done] already behind.
 */
internal data class BandPiece(val weight: Float, val color: Int?, val done: Boolean)

/**
 * The band of [journey] at [now]: one piece per leg by its time, the leg under way split at
 * now into the part behind and the part ahead. More than [max] pieces give null (a plain bar).
 */
internal fun bandPieces(journey: Journey, now: OffsetDateTime, max: Int = 10): List<BandPiece>? {
    val start = journey.departure.toInstant().toEpochMilli()
    val total = (journey.arrival.toInstant().toEpochMilli() - start).coerceAtLeast(1L).toFloat()
    val at = now.toInstant().toEpochMilli()
    val pieces = mutableListOf<BandPiece>()
    for (leg in journey.legs) {
        val from = leg.departure.toInstant().toEpochMilli()
        val to = leg.arrival.toInstant().toEpochMilli()
        if (to <= from) continue
        val color = if (leg.walking) null else lineColor(leg).toArgb()
        when {
            to <= at -> pieces += BandPiece((to - from) / total, color, true)
            from >= at -> pieces += BandPiece((to - from) / total, color, false)
            else -> {
                pieces += BandPiece((at - from) / total, color, true)
                pieces += BandPiece((to - at) / total, color, false)
            }
        }
    }
    return pieces.takeIf { it.isNotEmpty() && it.size <= max }
}

/** The band of the rides in their colours, [width] dp wide; a plain bar where it has too many pieces. */
@Composable
private fun RideProgress(journey: Journey, colors: WidgetColors, now: OffsetDateTime, width: Float) {
    val pieces = bandPieces(journey, now)
    if (pieces == null) {
        val total = (journey.arrival.toInstant().toEpochMilli() - journey.departure.toInstant().toEpochMilli()).coerceAtLeast(1L)
        val done = (now.toInstant().toEpochMilli() - journey.departure.toInstant().toEpochMilli()).coerceIn(0L, total)
        LinearProgressIndicator(
            progress = done.toFloat() / total,
            modifier = GlanceModifier.fillMaxWidth().height(7.dp).cornerRadius(4.dp),
            color = colors.accent,
            backgroundColor = colors.track,
        )
        return
    }
    // Glance has no weights of its own size: each piece gets its share of the width, at least a sliver.
    val gap = 3f
    val free = (width - gap * (pieces.size - 1)).coerceAtLeast(pieces.size * 4f)
    Row(modifier = GlanceModifier.fillMaxWidth().height(7.dp), verticalAlignment = Alignment.CenterVertically) {
        pieces.forEachIndexed { index, piece ->
            val own = (free * piece.weight).coerceAtLeast(4f)
            val fill = piece.color?.let { ColorProvider(Color(it).copy(alpha = if (piece.done) 0.4f else 1f)) } ?: colors.track
            Box(modifier = GlanceModifier.width((own + if (index < pieces.size - 1) gap else 0f).dp).height(7.dp)) {
                Box(modifier = GlanceModifier.width(own.dp).height(7.dp).background(fill).cornerRadius(4.dp)) {}
            }
        }
    }
}

// ---------------------------------------------------------------------------------------
// Mini

/**
 * The next departure at one stop. One cell: the badge and the minutes; with [roomy] (64 dp
 * high and more) bigger, with the delay on a line of its own. Two cells wide ([wide]): the
 * badge, the stop and the direction, the minutes on a tile. A late departure shows its minutes
 * in the colour of delay.
 */
@Composable
internal fun MiniBody(
    board: StopBoard?,
    problem: WidgetProblem?,
    colors: WidgetColors,
    now: Long,
    wide: Boolean = false,
    roomy: Boolean = false,
) {
    val context = LocalContext.current
    val next = board?.departures?.firstOrNull { !it.cancelled && (it.leaves ?: 0L) >= now - 30_000 }
    if (next == null) {
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(if (board == null && problem != null) "!" else "–", colors.muted, size = 16.sp, bold = true)
        }
        return
    }
    val late = next.delayMinutes > 0
    val minutes = next.leaves?.let { minutesText(context, it, now) } ?: "–"
    if (wide) {
        Row(modifier = GlanceModifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            LineBadge(next.line, next.product, color = next.color)
            Gap(width = 6.dp)
            Column(modifier = GlanceModifier.defaultWeight()) {
                Label(board?.stop?.name?.plainStopName().orEmpty(), colors.muted, size = 11.sp)
                Label(next.direction.plainStopName(), colors.ink, size = 12.sp, bold = true)
            }
            Gap(width = 4.dp)
            Tile(colors, radius = 12.dp, padding = 6.dp) {
                Label(minutes, if (late) colors.delay else colors.onTile, size = 14.sp, bold = true)
            }
        }
        return
    }
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineBadge(next.line, next.product, height = if (roomy) 20.dp else 16.dp, size = if (roomy) 12.sp else 10.sp, color = next.color)
        Gap(height = if (roomy) 4.dp else 1.dp)
        Label(minutes, if (late && !roomy) colors.delay else colors.ink, size = if (roomy) 20.sp else 12.sp, bold = true)
        val display = AppPrefs(context).delayDisplay
        val planned = next.plannedTime
        if (late && roomy && display == DelayDisplay.StruckPlanned && planned != null) {
            // Takt style: the timetable time struck through (the minutes above are the new time).
            Label(clockOf(planned), colors.muted, size = 10.sp, strike = true)
        } else if (late && roomy && display != DelayDisplay.RealtimeOnly && display != DelayDisplay.StruckPlanned) {
            Label("+${next.delayMinutes}", colors.delay, size = 10.sp, bold = true)
        }
    }
}

// ---------------------------------------------------------------------------------------
// Appointment

/**
 * The next appointment: its start, title and place, and a tile with when to leave ("leave
 * at 17:52") beside the lines and how far that is ("in 12′ · 6 stops"). The automatic widget
 * gives its [caption] (title and place then share a line), "Route" (the search there) and
 * "Start" for the way found.
 */
@Composable
internal fun AppointmentBody(
    snapshot: WidgetSnapshot?,
    colors: WidgetColors,
    now: Long,
    layout: WidgetLayout = WidgetLayout(),
    caption: String? = null,
) {
    val context = LocalContext.current
    val appointment = snapshot?.appointment
    if (layout.compact) {
        // One line: when to leave (or when it starts) and what.
        Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (appointment == null) {
                ProblemText(snapshot?.problem, colors, maxLines = 1)
                return@Row
            }
            val connection = appointment.connection
            if (connection != null) {
                Tile(colors, radius = 12.dp, padding = 4.dp) {
                    Label(appointmentLeaveText(context, appointment, connection, now), colors.onTile, size = 13.sp, bold = true)
                }
            } else {
                Label(clockOf(appointment.begin), colors.muted, size = 13.sp, bold = true)
            }
            Gap(width = 8.dp)
            Label(widgetEventTitle(appointment.title).ifBlank { widgetEventTitle(appointment.location) }, colors.ink, size = 13.sp, modifier = GlanceModifier.defaultWeight())
        }
        return
    }
    val big = layout.space <= 0f || layout.space >= 120f
    val scale = context.resources.configuration.fontScale
    val connection = appointment?.connection
    // Once the time to leave has passed, never a time gone by: "Jetzt los".
    val late = appointment != null && connection != null && appointmentLate(appointment.begin, connection.departure, now)
    val leaveLabel = context.getString(R.string.r34w_leave_at_label)
    val leaveText = when {
        connection == null -> ""
        late -> context.getString(R.string.r35t_leave_now)
        big -> clockOf(connection.departure)
        else -> context.getString(R.string.widget_leave_at, clockOf(connection.departure))
    }
    val routeLabel = context.getString(R.string.r34w_route)
    val routeShown = caption != null && appointmentRouteShown(layout.wide)
    // The caption with the full time has priority over "Start" (see appointmentStartPlace).
    val startPlace = if (caption != null && connection != null) {
        appointmentStartPlace(
            header = caption,
            width = layout.width,
            space = layout.space,
            start = widgetButtonWidth(context.getString(R.string.widget_start), small = true, scale = scale),
            tileWidth = 12f + maxOf(
                if (big && !late) widgetTextWidth(leaveLabel, 10f, scale) else 0f,
                widgetTextWidth(leaveText, if (big) 20f else 14f, scale),
            ),
            routeWidth = if (routeShown) widgetButtonWidth(routeLabel, small = !big, scale = scale) else 0f,
            scale = scale,
        )
    } else {
        AppointmentStartPlace.None
    }
    Column(modifier = GlanceModifier.fillMaxSize()) {
        WidgetHeader(caption ?: context.getString(R.string.appointment_title), colors, auto = caption != null) {
            if (caption == null && appointment != null) Label(clockOf(appointment.begin), colors.muted, size = 12.sp)
            if (startPlace == AppointmentStartPlace.Header && connection != null) {
                StartButton(connection, colors, small = true)
            } else if (caption != null) {
                RefreshMark(colors)
            }
        }
        if (appointment == null) {
            Gap(height = 6.dp)
            ProblemText(snapshot?.problem, colors)
            return@Column
        }
        Gap(height = 4.dp)
        // No emoji, even from a snapshot stored before they were stripped (see widgetEventTitle).
        val title = widgetEventTitle(appointment.title)
        val location = widgetEventTitle(appointment.location)
        val what = title.ifBlank { location }
        val joined = caption != null && title.isNotBlank() && location.isNotBlank()
        // Lines break between words, never inside one (see appointmentTitleFit).
        val fit = appointmentTitleFit(if (joined) "$what · $location" else what, layout.width, maxLines = if (big) 2 else 1, scale = scale)
        Label(fit.text, colors.ink, size = fit.size.sp, bold = true, maxLines = fit.maxLines)
        if (!joined && big && title.isNotBlank()) Label(location, colors.muted, size = 12.sp)
        if (connection == null) return@Column
        Spacer(modifier = GlanceModifier.defaultWeight())
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Tile(colors, radius = 14.dp, padding = 6.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (big && !late) Label(leaveLabel, colors.tileMuted, size = 10.sp)
                    Label(leaveText, colors.onTile, size = if (big) 20.sp else 14.sp, bold = true)
                }
            }
            // No room for "Start" beside the caption: beside the tile where the lines keep theirs.
            if (startPlace == AppointmentStartPlace.BesideTile) {
                Gap(width = 6.dp)
                StartButton(connection, colors, small = true)
            }
            Gap(width = 10.dp)
            Column(modifier = GlanceModifier.defaultWeight()) {
                RideBand(connection.rides, colors)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(minutesUntil(context, connection.departure, now), colors.muted, size = 11.sp)
                    val ride = connection.rides.firstOrNull()
                    if (ride != null && ride.stops > 0) {
                        Label(
                            " · " + context.resources.getQuantityString(R.plurals.widget_stops, ride.stops, ride.stops),
                            colors.muted,
                            size = 11.sp,
                        )
                    }
                }
            }
            // Beside the tile and the lines only where wide; else the card itself searches the route.
            if (routeShown) {
                Gap(width = 6.dp)
                WidgetButton(routeLabel, searchAppointmentAction(context, appointment), colors, small = !big)
            }
        }
    }
}

// "Leave 17:52", or "Leave now" once that has passed (appointmentLate).
private fun appointmentLeaveText(context: Context, appointment: WidgetAppointment, connection: WidgetConnection, now: Long): String =
    if (appointmentLate(appointment.begin, connection.departure, now)) {
        context.getString(R.string.r35t_leave_now)
    } else {
        context.getString(R.string.widget_leave_at, clockOf(connection.departure))
    }

// ---------------------------------------------------------------------------------------
// Automatic

/** The caption of the automatic widget: why it shows what it shows ("As usual at this time"). */
internal fun reasonText(context: Context, reason: AutoReason, snapshot: WidgetSnapshot?): String {
    val stop = snapshot?.board?.stop?.name?.plainStopName()
    return when (reason) {
        AutoReason.Trip -> context.getString(R.string.r34w_reason_trip)
        AutoReason.Appointment -> snapshot?.appointment?.let { context.getString(R.string.r34w_reason_appointment_at, clockOf(it.begin)) }
            ?: context.getString(R.string.widget_reason_appointment)
        AutoReason.ToWork -> context.getString(R.string.widget_reason_to_work)
        AutoReason.ToHome -> context.getString(R.string.widget_reason_to_home)
        AutoReason.Habit -> context.getString(R.string.r34w_reason_habit)
        AutoReason.AtStop -> if (stop != null) context.getString(R.string.r34w_reason_at_stop, stop) else context.getString(R.string.widget_reason_nearby)
        AutoReason.NearHome -> if (stop != null) context.getString(R.string.r34w_reason_near_home_at, stop) else context.getString(R.string.r34w_reason_near_home)
        AutoReason.Nearby -> if (stop != null) context.getString(R.string.r34w_reason_nearby_at, stop) else context.getString(R.string.widget_reason_nearby)
    }
}
