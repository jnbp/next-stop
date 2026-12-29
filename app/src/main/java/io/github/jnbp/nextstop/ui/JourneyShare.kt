package io.github.jnbp.nextstop.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.CalendarContract
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.Backend
import io.github.jnbp.nextstop.data.FavoritePlace
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.PlaceIcon
import io.github.jnbp.nextstop.data.PlaceKind
import io.github.jnbp.nextstop.data.WalkTargetKind
import io.github.jnbp.nextstop.data.plainStopName
import io.github.jnbp.nextstop.data.samePlatformByNumbers
import java.time.OffsetDateTime

/** A platform as people read it: "Platform 4", "Bay 13" for a tram or bus, texts such as "Pos. 11" as they are. */
private fun sharePlatform(context: Context, platform: String?, product: String?): String? = platformLabel(context, platform, product)

/**
 * The legs of [journey] as plain lines: each ride with its line, where it starts with
 * time and platform, and where it ends; each walk (or ride by bike) with its minutes.
 */
fun journeyLegsText(context: Context, journey: Journey): String = journey.legs.mapNotNull { leg ->
    if (leg.walking) {
        val minutes = minutesBetween(leg.departure, leg.arrival)
        if (minutes > 0) context.getString(if (leg.cycling) R.string.share_cycle else R.string.share_walk, durationText(context, minutes)) else null
    } else {
        val start = sharePlatform(context, leg.departurePlatform, leg.product)
            ?.let { context.getString(R.string.share_platform, leg.departure.clock(), it) }
            ?: leg.departure.clock()
        context.getString(
            R.string.share_ride,
            leg.line ?: leg.product,
            leg.from.plainStopName(),
            start,
            leg.to.plainStopName(),
            leg.arrival.clock(),
        )
    }
}.joinToString("\n")

/**
 * The whole journey as a readable text ("Als Text"): from and to, day and times, duration
 * and changes, then each ride and walk as a block of its own (see journeyPlainText).
 */
fun journeyText(context: Context, journey: Journey, fromName: String, toName: String): String =
    journeyPlainText(journey, fromName, toName, journeyTextWords(context), context.resources.configuration.locales[0])

/** The words of [journeyPlainText] in the language of the app. */
internal fun journeyTextWords(context: Context): JourneyTextWords = JourneyTextWords(
    title = context.getString(R.string.calendar_title),
    datePattern = context.getString(R.string.share_text_date_pattern),
    timeRange = context.getString(R.string.time_range),
    minutes = context.getString(R.string.share_text_minutes),
    hours = context.getString(R.string.share_text_hours),
    hoursMinutes = context.getString(R.string.share_text_hours_minutes),
    noChange = context.getString(R.string.share_text_no_change),
    oneChange = context.getString(R.string.share_text_one_change),
    changes = context.getString(R.string.share_text_changes),
    direction = context.getString(R.string.direction),
    departs = context.getString(R.string.share_text_departs),
    arrives = context.getString(R.string.share_text_arrives),
    platform = context.getString(R.string.platform),
    bay = context.getString(R.string.platform_bay),
    platformTrack = context.getString(R.string.platform_and_track),
    position = context.getString(R.string.walk_target_pos),
    walkToStop = context.getString(R.string.share_text_walk_to_stop),
    walkToLine = context.getString(R.string.share_text_walk_to_line),
    walkToEnd = context.getString(R.string.share_text_walk_to_end),
    cycleToStop = context.getString(R.string.share_text_cycle_to_stop),
    cycleToLine = context.getString(R.string.share_text_cycle_to_line),
    cycleToEnd = context.getString(R.string.share_text_cycle_to_end),
    staySeated = context.getString(R.string.share_text_stay_seated),
    cancelled = context.getString(R.string.cancelled),
    railReplacement = context.getString(R.string.rail_replacement),
    railReplacementFor = context.getString(R.string.share_text_rail_replacement_for),
)

/** Opens the share sheet of the system with [journey] as text ("Nur als Text" of [ShareSheet]). */
internal fun shareConnectionText(context: Context, journey: Journey, fromName: String, toName: String) {
    val text = journeyText(context, journey, fromName, toName)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.calendar_title, fromName, toName))
        .putExtra(Intent.EXTRA_TEXT, text)
    try {
        context.startActivity(Intent.createChooser(send, context.getString(R.string.share_chooser)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_share_app, Toast.LENGTH_SHORT).show()
    }
}

/**
 * Opens the dialog of the calendar app for a new event from the first departure of [journey]
 * to its arrival, at the stop where it starts. The calendar app writes the event itself, so
 * no permission is needed. Without a start name of its own (the current location) the title
 * only names where the trip leads.
 */
fun addJourneyToCalendar(context: Context, journey: Journey, fromName: String, toName: String) {
    val title = if (fromName.isBlank() || fromName == context.getString(R.string.current_location)) {
        context.getString(R.string.calendar_title_to, toName)
    } else {
        context.getString(R.string.calendar_title, fromName, toName)
    }
    // Where the user sets off: the stop of the first ride, or the start of a journey on foot.
    val start = (journey.rides.firstOrNull() ?: journey.legs.first()).from.plainStopName()
    val insert = Intent(Intent.ACTION_INSERT)
        .setData(CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, journey.departure.toInstant().toEpochMilli())
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, journey.arrival.toInstant().toEpochMilli())
        .putExtra(CalendarContract.Events.TITLE, title)
        .putExtra(CalendarContract.Events.EVENT_LOCATION, start)
        .putExtra(CalendarContract.Events.DESCRIPTION, journeyText(context, journey, fromName, toName))
    try {
        context.startActivity(insert)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_calendar_app, Toast.LENGTH_SHORT).show()
    }
}

/**
 * A followed trip as it stands at [now], to send to someone: where it leads, the next step
 * with its live time, the expected arrival by the live times ("I expect to arrive at 14:32",
 * with the delay where there is one), and the legs still ahead.
 */
fun tripShareText(context: Context, journey: Journey, now: OffsetDateTime): String {
    val destination = journey.legs.last().to.plainStopName()
    val step = tripStep(journey, now)
    val late = journey.legs.last().arrivalDelayMinutes
    val arrival = context.getString(R.string.trip_share_arrival, journey.arrival.clock()) +
        (if (late > 0) context.getString(R.string.trip_share_late, late) else "") + "."
    val ahead = journey.legs.filter { it.arrival.isAfter(now) }
    return listOfNotNull(
        tripShareHeading(context, sharedDestination(context, journey, destination)),
        when {
            step.kind == StepKind.Arrived -> null
            // "Leave at 05:07" already says its time.
            step.leave -> context.getString(R.string.trip_share_now_plain, stepLabel(context, step))
            else -> context.getString(R.string.trip_share_now, stepLabel(context, step), step.time.clock())
        },
        arrival,
        "",
        if (ahead.isEmpty()) null else journeyLegsText(context, Journey(ahead)),
    ).joinToString("\n").trimEnd()
}

/** Opens the share sheet of the system with the followed [journey] as it stands at [now]. */
internal fun shareTripText(context: Context, journey: Journey, now: OffsetDateTime) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, tripShareText(context, journey, now))
    try {
        context.startActivity(Intent.createChooser(send, context.getString(R.string.trip_share)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_share_app, Toast.LENGTH_SHORT).show()
    }
}

/* ---------- Live link ---------- */

// TODO: after "Übernehmen" of a faster connection the shared live link still shows the old
// journey; offer to share it again then.

/** Opens the share sheet of the system with a live [url], with the line [lead] before it when given (see linkShareText). */
internal fun shareLiveLink(context: Context, url: String, lead: String? = null) {
    val text = linkShareText(lead, context.getString(R.string.live_link_text), url)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, text)
    try {
        context.startActivity(Intent.createChooser(send, context.getString(R.string.live_link_share)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_share_app, Toast.LENGTH_SHORT).show()
    }
}

/**
 * Where a shared trip leads as others may read it: a saved place of the user (home, work, a
 * favourite) by its label instead of its address, [kind] "h" for home and "w" for work (the
 * texts then say "nach Hause", "zur Arbeit"); any other destination by its [name] as it is.
 */
internal data class SharedDestination(val name: String, val kind: String? = null, val saved: Boolean = false)

/** The destination of [journey], named [name] in the app, as [SharedDestination] for a live link and its text. */
internal fun sharedDestination(context: Context, journey: Journey, name: String): SharedDestination {
    val last = journey.legs.last()
    val end = last.toPlace?.position ?: last.path.lastOrNull()
    val prefs = AppPrefs(context)
    val places = prefs.loadFavoritePlaces() + prefs.loadSavedPlaces().map { it.asFavorite() }
    val saved = savedPlaceAt(places, last.toPlace?.id, end?.first, end?.second) ?: return SharedDestination(name)
    val iconLabel = context.getString(placeIconLabelRes(saved.icon))
    val label = saved.name.trim().ifEmpty { iconLabel }
    // "Nach Hause" only for the home as such; a place with a name of its own goes by that name.
    val kind = when {
        label != iconLabel -> null
        saved.icon == PlaceIcon.Home -> "h"
        saved.icon == PlaceIcon.Work -> "w"
        else -> null
    }
    return SharedDestination(label, kind, saved = true)
}

// How near the end of a journey must be to a saved place to count as it, in metres.
internal const val SAVED_PLACE_MATCH_M = 150.0

/** The saved place among [places] that a journey ending at [id] or at the position ends at; null for none. */
internal fun savedPlaceAt(places: List<FavoritePlace>, id: String?, latitude: Double?, longitude: Double?): FavoritePlace? =
    places.firstOrNull { favorite ->
        val place = favorite.place ?: return@firstOrNull false
        val sameId = !id.isNullOrBlank() && place.id == id && id != CURRENT_LOCATION_ID
        val lat = place.latitude
        val lon = place.longitude
        sameId || (
            latitude != null && longitude != null && lat != null && lon != null &&
                metersBetween(latitude, longitude, lat, lon) <= SAVED_PLACE_MATCH_M
            )
    }

/** The first line of a shared trip: "Ich bin unterwegs nach …", "… auf dem Weg nach Hause". */
internal fun tripShareHeading(context: Context, target: SharedDestination): String = when (target.kind) {
    "h" -> context.getString(R.string.trip_share_heading_home)
    "w" -> context.getString(R.string.trip_share_heading_work)
    else -> context.getString(R.string.trip_share_heading, target.name)
}

/** The language of the app as the links pass it on ("de", "en"): the pages use it when the recipient's is neither. */
internal fun shareLanguage(context: Context): String? =
    context.resources.configuration.locales.takeIf { it.size() > 0 }?.get(0)?.language

/**
 * The live link of [journey] to [destination] on the live page at [base] (the address from the
 * settings), with the times the journey has at [now] and the first [name] the page shows (none
 * when blank); null when [base] is no web address. [destination] is what the page calls it: the
 * label of a saved place ([destinationKind] "h" or "w" for home and work, see
 * [SharedDestination]), whose position then goes only to about 100 m. The start of the trip is
 * never in the link: a first walk starts at the stop it leads to, named after the start only
 * when that is a stop itself. [language] is the sender's ([shareLanguage]).
 */
fun liveLink(
    base: String,
    journey: Journey,
    destination: String,
    now: OffsetDateTime,
    name: String? = null,
    destinationKind: String? = null,
    savedDestination: Boolean = destinationKind != null,
    language: String? = null,
): String? {
    val root = liveBase(base) ?: return null
    val last = journey.legs.last()
    val end = (last.toPlace?.position ?: last.path.lastOrNull())
        ?.let { if (savedDestination) coarse(it.first) to coarse(it.second) else it }
    val target = LivePlace(destination, null, end?.first, end?.second, null, 0)
    val legs = journey.legs.map { leg -> liveLeg(leg) }.toMutableList()
    // A walk at the end leads to the destination as the page shows it, not to its address.
    if (last.walking) {
        val walk = legs.last()
        legs[legs.size - 1] = walk.copy(to = target.copy(time = walk.to.time))
    }
    val first = journey.legs.first()
    val origin = first.fromPlace
        ?.takeIf { first.walking && it.kind == PlaceKind.Stop && it.id != CURRENT_LOCATION_ID }
        ?.let { first.from.plainStopName() }
    val json = liveLinkCompactJson(
        name = name?.trim()?.takeIf { it.isNotEmpty() },
        legs = legs,
        destination = target,
        created = now.toEpochSecond(),
        origin = origin,
        destinationKind = destinationKind,
    )
    return siteLink(root, LIVE_PAGE, json, language)
}

/** A coordinate to 3 decimals, about 100 m: a saved place shows where it is, not which door. */
private fun coarse(value: Double): Double = Math.round(value * 1000.0) / 1000.0

internal fun liveLeg(leg: Leg): LiveLeg {
    val start = leg.fromPlace?.position ?: leg.path.firstOrNull()
    val end = leg.toPlace?.position ?: leg.path.lastOrNull()
    // Trips of the backends with a tag (VBB HAFAS "vbb~", public-transport-enabler "pte~") are
    // unknown to the live page, which asks BVG REST or Transitous: such a leg goes without its trip.
    // rv96: from a stop with a VBB number the page looks for its trip at the BVG by stop, minute
    // and line (findableRide in web/shared/core.js, as the route page; see pageFindsTrip).
    val trip = leg.tripId?.takeIf { !leg.walking && Backend.entries.none { b -> b.tag.isNotEmpty() && it.startsWith(b.tag) } }
    return LiveLeg(
        provider = trip?.let { if (it.startsWith(TRANSITOUS_PREFIX)) "tr" else "bvg" },
        trip = trip?.removePrefix(TRANSITOUS_PREFIX),
        line = if (leg.walking) null else leg.line ?: leg.product,
        direction = if (leg.walking) null else leg.direction,
        walk = leg.walking,
        from = LivePlace(
            name = leg.from.plainStopName(),
            id = leg.fromPlace?.id?.removePrefix(TRANSITOUS_PREFIX),
            latitude = start?.first,
            longitude = start?.second,
            time = (leg.plannedDeparture ?: leg.departure).toEpochSecond(),
            delayMinutes = leg.departureDelayMinutes,
        ),
        to = LivePlace(
            name = leg.to.plainStopName(),
            id = leg.toPlace?.id?.removePrefix(TRANSITOUS_PREFIX),
            latitude = end?.first,
            longitude = end?.second,
            time = (leg.plannedArrival ?: leg.arrival).toEpochSecond(),
            delayMinutes = leg.arrivalDelayMinutes,
        ),
    )
}

// The prefix of Transitous ids in the app (see DataSource.Transitous).
private const val TRANSITOUS_PREFIX = "tr:"

/**
 * The site of the web pages that shared links lead to while the setting is empty: the project
 * website, which hosts web/live and web/route. Users who host the pages themselves set their own.
 */
const val DEFAULT_SITE_ADDRESS = "https://nextstop.bapo.me"

// The folders of the two pages on the site (web/live, web/route) and the link format they read.
private const val LIVE_PAGE = "live"
private const val ROUTE_PAGE = "route"
// v1: base64url JSON; v2: the JSON raw-deflated, then base64url (both still read by the pages);
// v3: the JSON without keys (liveLinkCompactJson), raw-deflated with [LINK_DICTIONARY];
// v4, route links only: the much shorter JSON of [routeLinkJson], raw-deflated with [LINK_DICTIONARY_4].
private const val LIVE_LINK_VERSION = 3
internal const val ROUTE_LINK_VERSION = 4

/** The address of the web pages for the [setting] as typed: the setting, or [DEFAULT_SITE_ADDRESS] when it is blank. */
internal fun siteAddress(setting: String): String = setting.trim().ifEmpty { DEFAULT_SITE_ADDRESS }

/**
 * The link to [page] ("live" or "route") of the site at [base] with [json] in its fragment, in the
 * form the pages read (readLinkFragment in web/shared/core.js): `<site>/<page>/#<version><language><data>`,
 * the [version] 3 (live links) or 4 (route links), the language "d" (German), "e" (English) or "0"
 * (another or none), the data the base64url of [json] raw-deflated with the dictionary of the
 * version ([LINK_DICTIONARY], [LINK_DICTIONARY_4]). As short as it can be: a link of more than
 * about 1000 characters is folded away behind "Mehr lesen" in WhatsApp. Null when [base] is no web address.
 */
internal fun siteLink(
    base: String,
    page: String,
    json: String,
    language: String? = null,
    version: Int = if (page == ROUTE_PAGE) ROUTE_LINK_VERSION else LIVE_LINK_VERSION,
): String? {
    val root = liveBase(base) ?: return null
    val lang = when (language?.lowercase()) {
        "de" -> 'd'
        "en" -> 'e'
        else -> '0'
    }
    val dictionary = if (version >= 4) LINK_DICTIONARY_4 else LINK_DICTIONARY
    return "$root/$page/#$version$lang" + base64Url(deflateRaw(json, dictionary))
}

/** The address of the web pages as typed, made a plain https root without a trailing "/live" or "/route". */
internal fun liveBase(base: String): String? {
    var root = base.trim().trimEnd('/')
    if (root.isEmpty()) return null
    if (!root.startsWith("https://") && !root.startsWith("http://")) root = "https://$root"
    root = root.removeSuffix("/$LIVE_PAGE").removeSuffix("/$ROUTE_PAGE").trimEnd('/')
    val host = root.substringAfter("://").substringBefore('/')
    return if (host.isEmpty() || host.contains(' ')) null else root
}

/* ---------- Route link ---------- */

/**
 * The route link of [journey] to [destination] on the route page at [base] (the address from
 * the settings): the connection step by step for someone else to travel, with platforms, stop
 * positions, the station exits and entrances of the walks, where to board, and the ways of the
 * walks (and of rides the page cannot ask for, coarse where it can find their trip at the BVG,
 * see [pageFindsTrip]; it asks for the others itself). Null when [base]
 * is no web address. Carries no name; the start is in it as the journey has it (which is the
 * current position when the search started there, as in the live link), to about 10 m.
 */
fun routeLink(context: Context, base: String, journey: Journey, destination: String, now: OffsetDateTime): String? {
    val root = liveBase(base) ?: return null
    val hints = AppPrefs(context).boardingHints
    val last = journey.legs.last()
    val end = last.toPlace?.position ?: last.path.lastOrNull()
    val legs = journey.legs.map { leg -> routeLeg(leg, if (hints) boardingCode(journey, leg) else null) }
    val json = routeLinkJson(legs, destination, end?.first, end?.second, now.toEpochSecond())
    return siteLink(root, ROUTE_PAGE, json, shareLanguage(context))
}

/**
 * Where to board [leg] for the change after it, as the route link writes it: "f", "m" or "r"
 * and whether it is an estimate; null where it does not matter or is not known.
 */
private fun boardingCode(journey: Journey, leg: Leg): Pair<String, Boolean>? {
    if (leg.walking) return null
    val next = rideAfter(journey, leg) ?: return null
    if (leg.tripId != null && leg.tripId == next.tripId) return null
    if (samePlatformByNumbers(leg, next)) return null
    // The dataset may not be loaded yet; then the estimate from the map, or nothing.
    val position = runCatching { boardingPositionOf(leg, next) }.getOrNull() ?: return null
    if (position.samePlatform) return null
    val part = when (position.part) {
        0 -> "r"
        2 -> "f"
        else -> "m"
    }
    return part to position.estimated
}

private fun routeLeg(leg: Leg, board: Pair<String, Boolean>?): RouteLeg {
    val start = leg.fromPlace?.position ?: leg.path.firstOrNull()
    val end = leg.toPlace?.position ?: leg.path.lastOrNull()
    // As for the live link: trips of tagged backends are unknown to the page (no live data then).
    val trip = leg.tripId?.takeIf { !leg.walking && Backend.entries.none { b -> b.tag.isNotEmpty() && it.startsWith(b.tag) } }
    val walk = leg.walking
    return RouteLeg(
        provider = trip?.let { if (it.startsWith(TRANSITOUS_PREFIX)) "tr" else "bvg" },
        trip = trip?.removePrefix(TRANSITOUS_PREFIX),
        line = if (walk) null else leg.line ?: leg.product,
        product = if (walk) null else leg.product,
        direction = if (walk) null else leg.direction,
        walk = walk,
        bike = walk && leg.cycling,
        from = RoutePlace(
            name = leg.from.plainStopName(),
            id = leg.fromPlace?.id?.removePrefix(TRANSITOUS_PREFIX),
            latitude = start?.first,
            longitude = start?.second,
            time = (leg.plannedDeparture ?: leg.departure).toEpochSecond(),
            delayMinutes = if (walk) 0L else leg.departureDelayMinutes,
            platform = if (walk) null else leg.departurePlatform,
            spot = if (walk) null else leg.boardingSpot?.label,
            // A walk out of a station: the exit it leaves by.
            exit = if (walk) leg.walkExit?.takeIf { it.kind == WalkTargetKind.Entrance }?.label else null,
        ),
        to = RoutePlace(
            name = leg.to.plainStopName(),
            id = leg.toPlace?.id?.removePrefix(TRANSITOUS_PREFIX),
            latitude = end?.first,
            longitude = end?.second,
            time = (leg.plannedArrival ?: leg.arrival).toEpochSecond(),
            delayMinutes = if (walk) 0L else leg.arrivalDelayMinutes,
            platform = if (walk) null else leg.arrivalPlatform,
            // A walk to a ride: the stop position or the station entrance it leads to.
            spot = if (walk) leg.walkTarget?.takeIf { it.kind == WalkTargetKind.StopPosition }?.label else leg.alightingSpot?.label,
            entrance = if (walk) leg.walkTarget?.takeIf { it.kind == WalkTargetKind.Entrance }?.label else null,
        ),
        meters = if (walk) leg.walkMeters else null,
        stopCount = if (!walk && leg.stopovers.size >= 2) leg.stopovers.size - 2 else null,
        board = board?.first,
        boardEstimated = board?.second ?: false,
        cancelled = !walk && leg.cancelled,
        // The way of a ride with a trip is left out: the page asks for the trip anyway and draws its way.
        // A ride the page can find at the BVG by its stop gets a coarse way only, for the time
        // until then (or a page that cannot); others keep theirs.
        shape = when {
            walk -> routeShape(leg.path, WALK_SHAPE_TOLERANCE_M, WALK_SHAPE_MAX_POINTS)
            trip != null -> null
            pageFindsTrip(line = leg.line ?: leg.product, fromId = leg.fromPlace?.id) ->
                routeShape(leg.path, FOUND_RIDE_SHAPE_TOLERANCE_M, FOUND_RIDE_SHAPE_MAX_POINTS)
            else -> routeShape(leg.path, RIDE_SHAPE_TOLERANCE_M)
        },
    )
}

/** Opens the share sheet of the system with a route [url] to [destination]. */
internal fun shareRouteLink(context: Context, url: String, destination: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, linkShareText(null, context.getString(R.string.route_link_text, destination), url))
    try {
        context.startActivity(Intent.createChooser(send, context.getString(R.string.share_chooser)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_share_app, Toast.LENGTH_SHORT).show()
    }
}

/**
 * Puts [url] on the clipboard ("Link kopieren" of [ShareSheet]). From Android 13 the system shows
 * what was copied itself; before it a short toast says so.
 */
internal fun copyLink(context: Context, url: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.share_link_title), url))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, R.string.share_link_copied, Toast.LENGTH_SHORT).show()
    }
}

// region live-link-core (plain Kotlin, also run by the test harness in web/test)

/** A place of the live link: [time] in epoch seconds (planned), [delayMinutes] as known when shared. */
internal data class LivePlace(
    val name: String,
    val id: String?,
    val latitude: Double?,
    val longitude: Double?,
    val time: Long?,
    val delayMinutes: Long,
)

/** A leg of the live link; [provider] "bvg" or "tr", null for a walk. */
internal data class LiveLeg(
    val provider: String?,
    val trip: String?,
    val line: String?,
    val direction: String?,
    val walk: Boolean,
    val from: LivePlace,
    val to: LivePlace,
)

/**
 * The journey as compact JSON for the fragment of the live link (format v3, read by expandLive3
 * in web/live/app.js, which documents it; encodeLive3 there writes exactly the same JSON): an
 * array without keys, [n, b, c, s, r, o, e, z, k], with 0 for what is not there and nothing at
 * the end of an array that is not there. Times are whole minutes, each after the time written
 * before it; each stop is written once, its position in steps of 1e-4 degrees (about 10 m) after
 * the stop written before it; and a walk between two legs is only its two times on the leg after
 * it ([e] for the walk to the destination). The start of a first walk is never written: it starts
 * at the stop it leads to, named [origin] when given.
 */
internal fun liveLinkCompactJson(
    name: String?,
    legs: List<LiveLeg>,
    destination: LivePlace,
    created: Long,
    origin: String? = null,
    destinationKind: String? = null,
): String {
    val base = epochMinute(legs.first().from.time ?: created)
    val clock = LinkClock(base)
    val stops = LinkStops(LIVE_GRID)
    fun stopIndex(place: LivePlace): String {
        val id = place.id?.takeIf { it.isNotEmpty() }
        val at = gridPosition(place.latitude, place.longitude, LIVE_GRID)
        val key = if (id != null) "i:$id|${place.name}" else "n:${place.name}|${at?.let { "${it.first},${it.second}" } ?: ""}"
        return stops.add(key, place.name, id, place.latitude, place.longitude).toString()
    }
    // The same stop: the same id where both have one, else the same name.
    fun same(a: LivePlace, b: LivePlace): Boolean =
        if (!a.id.isNullOrEmpty() && !b.id.isNullOrEmpty()) a.id == b.id else a.name == b.name
    val rides = mutableListOf<String>()
    var walkBefore: String? = null
    var end: String? = null
    legs.forEachIndexed { i, leg ->
        val next = legs.getOrNull(i + 1)
        val prev = legs.getOrNull(i - 1)
        if (leg.walk) {
            val linksFrom = i == 0 || (prev != null && !prev.walk && same(prev.to, leg.from))
            if (next != null && !next.walk && linksFrom && same(leg.to, next.from)) {
                walkBefore = "[${clock.next(leg.from.time)},${clock.next(leg.to.time)}]"
            } else if (next == null && prev != null && !prev.walk && same(prev.to, leg.from)) {
                end = "[${clock.next(leg.from.time)},${clock.next(leg.to.time)}]"
            } else {
                // The start of the trip is never in the link: a first walk starts where it leads.
                val from = stopIndex(if (i == 0) leg.to else leg.from)
                val to = stopIndex(leg.to)
                rides += linkArray(listOf(from, to, clock.next(leg.from.time), clock.next(leg.to.time), "-1"))
            }
            return@forEachIndexed
        }
        val from = stopIndex(leg.from)
        val to = stopIndex(leg.to)
        rides += linkArray(
            listOf(
                from,
                to,
                clock.next(leg.from.time),
                clock.next(leg.to.time),
                providerCode(leg.provider),
                linkText(leg.trip),
                linkText(leg.line),
                linkText(leg.direction),
                leg.from.delayMinutes.toString(),
                leg.to.delayMinutes.toString(),
                walkBefore ?: "0",
            ),
        )
        walkBefore = null
    }
    return linkArray(
        listOf(
            linkText(name?.trim()),
            base.toString(),
            (epochMinute(created) - base).toString(),
            stops.entries.joinToString(",", "[", "]"),
            rides.joinToString(",", "[", "]"),
            linkText(origin),
            end ?: "0",
            stops.destination(destination.name, destination.latitude, destination.longitude),
            destinationKind?.takeIf { it == "h" || it == "w" }?.let { jsonString(it) } ?: "0",
        ),
    )
}

/* ---------- Route link ("So kommst du hin", web/route) ---------- */

/**
 * A place of the route link: [time] in epoch seconds (planned), [delayMinutes] as known when
 * shared, the [platform] ("2", "Pos. 11"), the OpenStreetMap stop position [spot] ("3"), and for
 * walks the label of the station [exit] it starts from or the [entrance] it leads to.
 */
internal data class RoutePlace(
    val name: String,
    val id: String?,
    val latitude: Double?,
    val longitude: Double?,
    val time: Long?,
    val delayMinutes: Long = 0,
    val platform: String? = null,
    val spot: String? = null,
    val exit: String? = null,
    val entrance: String? = null,
)

/**
 * A leg of the route link: a ride with [provider] "bvg" or "tr" and its [trip], or a walk with
 * its [meters]. [stopCount] counts the stops in between, [board] says where to board for the
 * change after it ("f" front, "m" middle, "r" rear; [boardEstimated] when guessed from the map),
 * [shape] is its way as an encoded polyline (precision 5): for v4 ([routeShape]) only the points
 * between its two ends, which the page draws from [from] to [to]; for v3 the whole way. Null when
 * it is a straight line or the page draws it from the trip.
 */
internal data class RouteLeg(
    val provider: String?,
    val trip: String?,
    val line: String?,
    val product: String?,
    val direction: String?,
    val walk: Boolean,
    val from: RoutePlace,
    val to: RoutePlace,
    val meters: Int? = null,
    /** For a walk: it is ridden by bike (the bike combo). */
    val bike: Boolean = false,
    val stopCount: Int? = null,
    val board: String? = null,
    val boardEstimated: Boolean = false,
    val cancelled: Boolean = false,
    val shape: String? = null,
)

/**
 * The connection as compact JSON for the fragment of the route link (format v4, read by
 * expandRoute4 in web/route/app.js, which documents it; encodeRoute4 there writes exactly the
 * same JSON): an array without keys, [b, c, s, l, z], packed as the live link
 * ([liveLinkCompactJson]) with positions in steps of 1e-4 degrees. A ride is
 * [f, t, d, a, p, trip, line, prod, dir, poly, dd, ad, plFrom, plTo, n + 1, b, flags, posFrom, posTo]
 * (flags: 1 the boarding place is estimated, 2 cancelled), a walk [f, t, d, a, -1 (-2 by bike), m,
 * poly, exit, entr, posTo]; a way [poly] holds the points between its two stops ([routeShape]),
 * the first after the position of its stop [f] ([rebasePolyline], in steps of 1e-5 degrees). [z]
 * is left out when the destination is where the last leg ends, by the same name. No name of the
 * person who shares it. [version] 3 writes the format before (positions in steps of 1e-5
 * degrees, always a destination), which the page still reads; only the tests write it, and its
 * ways must then be given whole (as v3 had them), not as [routeShape] makes them for v4.
 */
internal fun routeLinkJson(
    legs: List<RouteLeg>,
    destination: String,
    latitude: Double?,
    longitude: Double?,
    created: Long,
    version: Int = ROUTE_LINK_VERSION,
): String {
    val grid = if (version >= 4) LIVE_GRID else ROUTE_GRID
    // The steps of a way (1e-5 degrees) in one step of the stop positions.
    val shapeSteps = Math.round(ROUTE_GRID / grid)
    val base = epochMinute(legs.firstOrNull()?.from?.time ?: created)
    val clock = LinkClock(base)
    val stops = LinkStops(grid)
    // Only the very same place is written once: the same name, id and position.
    fun stopIndex(place: RoutePlace): String {
        val id = place.id?.trim()?.takeIf { it.isNotEmpty() }
        val at = gridPosition(place.latitude, place.longitude, grid)
        val key = "$id|${place.name}|${at?.let { "${it.first},${it.second}" } ?: ""}"
        return stops.add(key, place.name, id, place.latitude, place.longitude).toString()
    }
    val legList = legs.map { leg ->
        val from = stopIndex(leg.from)
        val to = stopIndex(leg.to)
        val dep = clock.next(leg.from.time)
        val arr = clock.next(leg.to.time)
        // A way starts after the stop it leaves from: its first point is a few metres from it.
        val shape = linkText(
            leg.shape?.let {
                stops.positionOf(from.toInt())?.let { at -> rebasePolyline(it.trim(), -at.first * shapeSteps, -at.second * shapeSteps) } ?: it
            },
        )
        if (leg.walk) {
            linkArray(
                listOf(
                    from, to, dep, arr, if (leg.bike) "-2" else "-1",
                    leg.meters?.takeIf { it > 0 }?.toString() ?: "0",
                    shape,
                    linkText(leg.from.exit),
                    linkText(leg.to.entrance),
                    linkText(leg.to.spot),
                ),
            )
        } else {
            val board = leg.board?.takeIf { it == "f" || it == "m" || it == "r" }
            val flags = (if (board != null && leg.boardEstimated) 1 else 0) + (if (leg.cancelled) 2 else 0)
            linkArray(
                listOf(
                    from, to, dep, arr,
                    providerCode(leg.provider),
                    linkText(leg.trip),
                    linkText(leg.line),
                    linkText(leg.product),
                    linkText(leg.direction),
                    shape,
                    leg.from.delayMinutes.toString(),
                    leg.to.delayMinutes.toString(),
                    linkText(leg.from.platform),
                    linkText(leg.to.platform),
                    leg.stopCount?.takeIf { it >= 0 }?.let { (it + 1).toString() } ?: "0",
                    board?.let { jsonString(it) } ?: "0",
                    flags.toString(),
                    linkText(leg.from.spot),
                    linkText(leg.to.spot),
                ),
            )
        }
    }
    val head = listOf(
        base.toString(),
        (epochMinute(created) - base).toString(),
        stops.entries.joinToString(",", "[", "]"),
        legList.joinToString(",", "[", "]"),
    )
    if (version < 4) return (head + stops.destination(destination, latitude, longitude)).joinToString(",", "[", "]")
    // No destination when it is the end of the last leg, by its name.
    val end = legs.lastOrNull()?.to
    val at = gridPosition(latitude, longitude, grid)
    val endAt = end?.let { gridPosition(it.latitude, it.longitude, grid) }
    val atEnd = end != null && destination == end.name && at == endAt
    return linkArray(head + (if (atEnd) "0" else stops.destination(destination, latitude, longitude)))
}

/** [points] (latitude, longitude) as a Google encoded polyline with [precision] decimals (decodePolyline in web/shared/core.js). */
internal fun encodePolyline(points: List<Pair<Double, Double>>, precision: Int = 5): String {
    val factor = Math.pow(10.0, precision.toDouble())
    val out = StringBuilder()
    var lastLat = 0L
    var lastLon = 0L
    fun put(value: Long) {
        var v = if (value < 0) (value shl 1).inv() else value shl 1
        while (v >= 0x20) {
            out.append(((0x20L or (v and 0x1f)) + 63).toInt().toChar())
            v = v shr 5
        }
        out.append((v + 63).toInt().toChar())
    }
    for ((lat, lon) in points) {
        val a = Math.round(lat * factor)
        val o = Math.round(lon * factor)
        put(a - lastLat)
        put(o - lastLon)
        lastLat = a
        lastLon = o
    }
    return out.toString()
}

/**
 * [points] with fewer points (Douglas–Peucker): every left-out point lies within [toleranceMeters]
 * of the line that is kept. The ends always stay.
 */
internal fun simplifyPath(points: List<Pair<Double, Double>>, toleranceMeters: Double): List<Pair<Double, Double>> {
    if (points.size < 3) return points
    val keep = BooleanArray(points.size)
    keep[0] = true
    keep[points.size - 1] = true
    // A flat frame in metres around the first point (good within a region).
    val k = Math.cos(Math.toRadians(points[0].first))
    fun x(p: Pair<Double, Double>) = p.second * k * 111320.0
    fun y(p: Pair<Double, Double>) = p.first * 110540.0
    fun offLine(p: Pair<Double, Double>, a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
        val dx = x(b) - x(a)
        val dy = y(b) - y(a)
        val length = dx * dx + dy * dy
        val t = if (length > 0) (((x(p) - x(a)) * dx + (y(p) - y(a)) * dy) / length).coerceIn(0.0, 1.0) else 0.0
        return Math.hypot(x(p) - (x(a) + dx * t), y(p) - (y(a) + dy * t))
    }
    val stack = ArrayDeque<Pair<Int, Int>>()
    stack.addLast(0 to points.size - 1)
    while (stack.isNotEmpty()) {
        val (first, last) = stack.removeLast()
        var worst = -1
        var worstDistance = toleranceMeters
        for (i in first + 1 until last) {
            val d = offLine(points[i], points[first], points[last])
            if (d > worstDistance) {
                worst = i
                worstDistance = d
            }
        }
        if (worst > 0) {
            keep[worst] = true
            stack.addLast(first to worst)
            stack.addLast(worst to last)
        }
    }
    return points.filterIndexed { i, _ -> keep[i] }
}

// How closely the shared ways follow those of the app, in metres: fewer points, a shorter link.
// A walk within 6 m stays on its pavement on the map (4 m until v3). A ride keeps its curves round
// (a curve of 300 m radius bends by about 23 degrees per point at most); 25 m made the lines
// angular next to other apps. Only rides the page cannot ask for have a way in the link.
internal const val WALK_SHAPE_TOLERANCE_M = 6.0
internal const val RIDE_SHAPE_TOLERANCE_M = 6.0

// A ride without a trip from a stop with a VBB number: the route page looks for its trip at the
// BVG by stop, minute and line (findableRide in web/route/app.js) and then draws the trip's own
// way, so the link needs only a rough one, for the moment until then and for a page that cannot
// (no answer, an older page). 100 m stays on the right side of the city on the whole-route map
// and makes a link with such rides about as long as one with trips (LinkLengthTest).
internal const val FOUND_RIDE_SHAPE_TOLERANCE_M = 100.0
internal const val FOUND_RIDE_SHAPE_MAX_POINTS = 24

private val VBB_STOP_NUMBER = Regex("9\\d{8}")

/**
 * Whether the route page can find the trip of a ride without one (a trip of a tagged backend,
 * "vbb~" or "pte~"): it leaves from a stop with a VBB number ([fromId], as the link writes it),
 * which the BVG knows by the same number, and has a [line] to match. As findableRide in
 * web/route/app.js.
 */
internal fun pageFindsTrip(line: String?, fromId: String?): Boolean =
    !line.isNullOrBlank() && fromId != null && VBB_STOP_NUMBER.matches(fromId)

// Points of one way at most; beyond it the tolerance grows in small steps. Some 2 kB for a long ride.
internal const val ROUTE_SHAPE_MAX_POINTS = 300
// Points of a walk at most: a long walk stays a few hundred characters.
internal const val WALK_SHAPE_MAX_POINTS = 80

/**
 * The way of a leg for the route link v4: simplified to [toleranceMeters] (more if it still has
 * more than [maxPoints] points), then only the points between its two ends, encoded (the page
 * draws it from the stop where it starts through them to the stop where it ends); null for a
 * straight line or no way.
 */
internal fun routeShape(points: List<Pair<Double, Double>>, toleranceMeters: Double, maxPoints: Int = ROUTE_SHAPE_MAX_POINTS): String? {
    val simple = simplifiedWay(points, toleranceMeters, maxPoints) ?: return null
    return encodePolyline(simple.subList(1, simple.size - 1))
}

/**
 * [points] simplified to [toleranceMeters], more while they still have more than [maxPoints]
 * points; null when fewer than three are left (a straight line).
 */
internal fun simplifiedWay(points: List<Pair<Double, Double>>, toleranceMeters: Double, maxPoints: Int = ROUTE_SHAPE_MAX_POINTS): List<Pair<Double, Double>>? {
    val clean = points.filter { it.first.isFinite() && it.second.isFinite() && Math.abs(it.first) <= 90 && Math.abs(it.second) <= 180 }
    if (clean.size < 3) return null
    var tolerance = toleranceMeters
    var simple = simplifyPath(clean, tolerance)
    while (simple.size > Math.max(3, maxPoints) && tolerance < 5000) {
        tolerance *= 1.5
        simple = simplifyPath(clean, tolerance)
    }
    return if (simple.size < 3) null else simple
}

/** UTF-8 [text] as base64url without padding, safe in a URL fragment. */
internal fun base64Url(text: String): String = base64Url(text.toByteArray(Charsets.UTF_8))

/** [bytes] as base64url without padding. */
internal fun base64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

/**
 * UTF-8 [text] as raw deflate data (RFC 1951, no zlib header), with the preset [dictionary] when
 * given (as readLinkFragment in web/shared/core.js unpacks it: DecompressionStream("deflate-raw")
 * after a stored block of the dictionary). A JSON of some 4 kB shrinks to about a quarter.
 */
internal fun deflateRaw(text: String, dictionary: String? = null): ByteArray {
    val deflater = Deflater(Deflater.BEST_COMPRESSION, true)
    try {
        dictionary?.let { deflater.setDictionary(it.toByteArray(Charsets.UTF_8)) }
        deflater.setInput(text.toByteArray(Charsets.UTF_8))
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (!deflater.finished()) {
            val n = deflater.deflate(buffer)
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    } finally {
        deflater.end()
    }
}

/* ---------- Packing of v3 links ---------- */

// The grids of the positions in v3 and v4 links: 1e-4 degrees (about 10 m) in the live link and
// the route link v4, 1e-5 (about 1 m) in the route link v3 and in the ways.
private const val LIVE_GRID = 1e4
private const val ROUTE_GRID = 1e5

private fun epochMinute(seconds: Long): Long = Math.floorDiv(seconds, 60L)

/** [latitude] and [longitude] in whole steps of 1/[grid] degree; null without a usable position. */
private fun gridPosition(latitude: Double?, longitude: Double?, grid: Double): Pair<Long, Long>? =
    if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
        null
    } else {
        Math.round(latitude * grid) to Math.round(longitude * grid)
    }

/** The times of a v3 link: whole minutes, each after the one written before it, the first after [base]. */
private class LinkClock(private val base: Long) {
    private var last = 0L

    fun next(epochSeconds: Long?): String {
        val time = (epochSeconds?.let(::epochMinute) ?: base) - base
        val step = time - last
        last = time
        return step.toString()
    }
}

/**
 * The stops of a v3 link, each once as [name, id or 0, lat, lon] (positions in steps of 1/[grid]
 * degree after the stop written before it), [name, id] or [name] without a position.
 */
private class LinkStops(private val grid: Double) {
    val entries = mutableListOf<String>()
    private val positions = mutableListOf<Pair<Long, Long>?>()
    private val indexes = HashMap<String, Int>()
    private var lastLat = 0L
    private var lastLon = 0L

    fun add(key: String, name: String, id: String?, latitude: Double?, longitude: Double?): Int {
        indexes[key]?.let { return it }
        val at = gridPosition(latitude, longitude, grid)
        val entry = mutableListOf(jsonString(name))
        if (at != null) {
            entry += listOf(id?.let { jsonString(it) } ?: "0", (at.first - lastLat).toString(), (at.second - lastLon).toString())
            lastLat = at.first
            lastLon = at.second
        } else if (id != null) {
            entry += jsonString(id)
        }
        entries += entry.joinToString(",", "[", "]")
        positions += at
        indexes[key] = entries.size - 1
        return entries.size - 1
    }

    /** The position of the stop at [index] in steps of the grid; null without one. */
    fun positionOf(index: Int): Pair<Long, Long>? = positions.getOrNull(index)

    /** The destination after all stops: [name, lat, lon] with its position after the last stop, or [name]. */
    fun destination(name: String, latitude: Double?, longitude: Double?): String {
        val at = gridPosition(latitude, longitude, grid) ?: return "[${jsonString(name)}]"
        return "[${jsonString(name)},${at.first - lastLat},${at.second - lastLon}]"
    }
}

/**
 * The encoded polyline [shape] with its first point moved by [latitude] and [longitude] steps (of
 * its precision); the rest stays, as each point after the first is written after the one before
 * it. rebasePolyline in web/shared/core.js moves it back. [shape] as it is when it cannot be read.
 */
internal fun rebasePolyline(shape: String, latitude: Long, longitude: Long): String {
    var index = 0
    fun next(): Long? {
        var result = 0L
        var shift = 0
        while (true) {
            if (index >= shape.length || shift > 30) return null
            val b = shape[index++].code - 63
            if (b < 0 || b > 63) return null
            result = result or ((b and 0x1f).toLong() shl shift)
            shift += 5
            if (b < 0x20) break
        }
        return if (result and 1L != 0L) (result shr 1).inv() else result shr 1
    }
    val lat = next() ?: return shape
    val lon = next() ?: return shape
    return encodePolylineSteps(lat + latitude, lon + longitude) + shape.substring(index)
}

/** Whole steps as the values of an encoded polyline, one after the other. */
private fun encodePolylineSteps(vararg values: Long): String {
    val out = StringBuilder()
    for (value in values) {
        var v = if (value < 0) (value shl 1).inv() else value shl 1
        while (v >= 0x20) {
            out.append(((0x20L or (v and 0x1f)) + 63).toInt().toChar())
            v = v shr 5
        }
        out.append((v + 63).toInt().toChar())
    }
    return out.toString()
}

/** "bvg" 1, "tr" 2, else 0. */
private fun providerCode(provider: String?): String = when (provider) {
    "bvg" -> "1"
    "tr" -> "2"
    else -> "0"
}

/** A text of a v3 link: trimmed and quoted, "0" when empty. */
private fun linkText(value: String?): String = value?.trim()?.takeIf { it.isNotEmpty() }?.let { jsonString(it) } ?: "0"

/** A JSON array of the [items] (JSON values) without the zeros at its end: they are what is not there. */
private fun linkArray(items: List<String>): String {
    var size = items.size
    while (size > 0 && items[size - 1] == "0") size--
    return items.subList(0, size).joinToString(",", "[", "]")
}

/**
 * The preset dictionary of the deflate data of v3 links (LINK_DICTIONARY in web/shared/core.js,
 * byte for byte): words that links often have, so that even their first use costs a few bits.
 * The most common come last, nearest to the data. Changing it breaks every link made before: a
 * new dictionary needs a new format version.
 */
internal val LINK_DICTIONARY: String = listOf(
    // HAFAS trip ids of the long form
    "#VN#1#ST#", "#PI#0#ZI#", "#TA#0#DA#", "#1S#", "#1T#", "#LS#", "#LT#", "#PU#86#RT#1#CA#", "#ZE#", "#ZB#", "#PC#",
    "#FR#", "#FT#", "#TO#", "#TT#",
    // trains and towns
    "ICE ", "IC ", "EC ", "FLX ", "FEX", "RB", "RE", "Hamburg", "München", "Leipzig", "Dresden", "Hannover",
    "Frankfurt (Main)", "Köln", "Cottbus", "Frankfurt (Oder)", "Potsdam", "Brandenburg", "Oranienburg", "Bernau",
    "Erkner", "Königs Wusterhausen", "Strausberg", "Hennigsdorf", "Teltow", "Blankenfelde", "Ahrensfelde",
    "Wartenberg", "Spandau", "Wannsee", "Pankow", "Rudow", "Wittenau", "Krumme Lanke", "Ruhleben", "Hönow",
    // stations and words of stop names
    "Hermannstr.", "Osloer Str.", "Warschauer Str.", "Flughafen BER", "Gesundbrunnen", "Südkreuz", "Ostkreuz",
    "Westkreuz", "Ostbahnhof", "Zoologischer Garten", "Alexanderplatz", "Friedrichstr.", "Hauptbahnhof", "Bahnhof",
    "Rathaus ", "Kirche", "Chaussee", "Ring", "Nord", "Süd", "Ost", "West", "Stadt", "Mitte", "Center", "Schule",
    "Park", "Weg", "Allee", "allee", "damm", "brücke", "berg", "dorf", "felde", "Hbf", "(tief)", "Platz", "platz",
    "straße", "Str.", "str. ", ", 1", "Berlin", "Bus ", "Tram ", "M1",
    // products, platforms and exits of the route link
    "express", "regional", "ferry", "coach", "tram", "bus", "subway", "suburban", "Gleis ", "Pos. ",
    // Transitous ids
    "de-DELFI_de:12", "_de-DELFI_", "de-DELFI_de:11000:900", "::1", "::2",
    // BVG HAFAS trip ids
    "|86|", "\"1|",
    // the frame of the JSON
    "]],[[", "\"],[\"", ",-1,", ",0,\"", "\",\"", "\",0,", "[[\"", "\",", ",[0,", "S+U ", "U ", "S ",
).joinToString("")

/**
 * The preset dictionary of v4 route links (LINK_DICTIONARY_4 in web/shared/core.js, byte for
 * byte): [LINK_DICTIONARY] and after it the frames of rides that route links write most, picked
 * one by one for the shortest links of the sample connections in web/test/fixtures/route-samples.json.
 * It can never change either: a new dictionary needs a new format version.
 */
internal val LINK_DICTIONARY_4: String = LINK_DICTIONARY + listOf(
    ",\"tram\",\"", ",\"bus\",\"", ",\"suburban\",\"S ", ",\"subway\",\"U ", "\",0,0,0,", ",\"regional\",\"",
).joinToString("")

private fun jsonString(value: String): String {
    val out = StringBuilder("\"")
    for (c in value) {
        when {
            c == '"' -> out.append("\\\"")
            c == '\\' -> out.append("\\\\")
            c == '\n' -> out.append("\\n")
            c == '\r' -> out.append("\\r")
            c == '\t' -> out.append("\\t")
            c < ' ' || c == ' ' || c == ' ' -> out.append(String.format("\\u%04x", c.code))
            else -> out.append(c)
        }
    }
    return out.append('"').toString()
}

// endregion
