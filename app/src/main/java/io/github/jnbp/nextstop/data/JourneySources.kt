package io.github.jnbp.nextstop.data

/*
 * #277b: where the times of a journey come from right now, for the small line below the
 * colour legend of the detail and the Live-Fahrt ("Daten: Transitous · Echtzeit: BVG").
 */

/**
 * Where live times of a journey come from: its provider, a HAFAS source that knows the same run
 * (#274), a realtime overlay that was fresher (see RealtimeOverlay), or the app's estimate.
 */
enum class LiveOrigin { Provider, Hafas, Overlay, Estimate }

/**
 * The [provider] of a journey (null where no handle tells it), the origins of its live times,
 * each once, in that order, and the [overlays] its rides took live times from.
 */
data class JourneySources(val provider: Backend?, val live: List<LiveOrigin>, val overlays: List<OverlaySource> = emptyList())

/**
 * The sources of [journey]: the backend its rides came from, by the tag of their handles (see
 * [Backend.tag], [DataSource.prefix]), and whether their live times are the provider's own,
 * from HAFAS ([Leg.hafasLive]), from a realtime overlay ([Leg.liveSource]) or the app's estimate ([Leg.arrivalEstimated], [Stopover.estimated]).
 */
fun journeySources(journey: Journey): JourneySources {
    val rides = journey.legs.filter { !it.walking }
    val handle = rides.firstNotNullOfOrNull { it.tripId } ?: journey.refreshToken
    val live = ArrayList<LiveOrigin>(4)
    val overlays = rides.mapNotNull { OverlaySource.byKey(it.liveSource) }.distinct()
    if (rides.any { it.realtime && !it.hafasLive && it.liveSource == null }) live.add(LiveOrigin.Provider)
    if (rides.any { it.hafasLive }) live.add(LiveOrigin.Hafas)
    if (overlays.isNotEmpty()) live.add(LiveOrigin.Overlay)
    if (journey.legs.any { it.arrivalEstimated } || rides.any { ride -> ride.stopovers.any { it.estimated } }) live.add(LiveOrigin.Estimate)
    return JourneySources(handle?.let { backendOfHandle(it) }, live, overlays)
}

/** The backend a ride handle or refresh token came from: Transitous by its prefix, else the HAFAS family by its tag. */
fun backendOfHandle(value: String): Backend =
    if (DataSource.Transitous.prefix.isNotEmpty() && value.startsWith(DataSource.Transitous.prefix)) Backend.Transitous else backendOf(DataSource.Bvg, value)
