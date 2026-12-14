package io.github.jnbp.nextstop.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.theme.AppColors
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.OsmStations
import io.github.jnbp.nextstop.data.shownWalkMinutes
import io.github.jnbp.nextstop.data.stationAreaPoints
import io.github.jnbp.nextstop.data.walkStaysInStation

/**
 * r62: true where the last leg of [journey] is a walk right after its last ride that only leads
 * into the station that ride arrives at (see walkStaysInStation): the destination was picked as
 * a place that is the station itself. The detail then shows no walk "to S Adlershof" after the
 * arrival at S Adlershof, but a quiet "Im Bahnhof 4′" (see InStationNote). Reads the bundled station data (nothing where it is not loaded).
 */
internal fun lastWalkStaysInStation(journey: Journey): Boolean {
    val legs = journey.legs
    val walk = legs.lastOrNull()?.takeIf { it.walking && !it.cycling } ?: return false
    val ride = legs.getOrNull(legs.lastIndex - 1)?.takeIf { !it.walking } ?: return false
    val stop = ride.toPlace ?: walk.fromPlace
    val stopAt = stop?.position ?: walk.path.firstOrNull()
    val placeAt = walk.toPlace?.position ?: walk.path.lastOrNull()
    // rv62: the station's middle and platforms only; the stop positions of its bus stops lie on
    // the street, beside shops and houses that are destinations of their own.
    val points = if (stopAt == null) emptyList() else stationAreaPoints(OsmStations.station(stop?.id, ride.to, stopAt))
    return walkStaysInStation(ride.to, stopAt, walk.to, placeAt, points)
}

/**
 * rv62: in place of the last walk that only leads into the station (see lastWalkStaysInStation),
 * a quiet line with its minutes: the time of arrival at the top still holds them, and a walk
 * hidden without a word left minutes unexplained between the last stop and that time.
 */
@Composable
internal fun InStationNote(journey: Journey, modifier: Modifier = Modifier) {
    val walk = journey.legs.lastOrNull() ?: return
    Text(
        text = stringResource(R.string.rv62_in_station, shownWalkMinutes(walk)),
        color = AppColors.Muted,
        fontSize = 13.sp,
        modifier = modifier.testTag(UiTags.JOURNEY_IN_STATION),
    )
}
