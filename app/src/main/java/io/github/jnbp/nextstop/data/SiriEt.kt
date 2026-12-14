package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime

/*
 * A small reader of SIRI-ET (Estimated Timetable, XML) for the realtime overlays: the KVV feed
 * (see OverlaySource.KvvSiri). Only what the app uses: each vehicle journey's line, direction,
 * whether it is cancelled, and its calls with planned (aimed) and expected times. Pure string
 * scanning instead of an XML parser, so it runs on the JVM in tests; namespace prefixes
 * ("siri:") are ignored.
 */

/** One call of a journey: the stop by [stopRef] and [stopName], aimed and expected times, platform, cancelled. */
data class SiriCall(
    val stopRef: String?,
    val stopName: String?,
    val aimedArrival: OffsetDateTime?,
    val expectedArrival: OffsetDateTime?,
    val aimedDeparture: OffsetDateTime?,
    val expectedDeparture: OffsetDateTime?,
    val platform: String? = null,
    val cancelled: Boolean = false,
)

/** A vehicle journey of SIRI-ET. [recordedAt] is when its data was recorded, where the feed says so. */
data class SiriJourney(
    val line: String?,
    val direction: String?,
    val journeyRef: String?,
    val cancelled: Boolean,
    val recordedAt: OffsetDateTime?,
    val calls: List<SiriCall>,
)

/** A SIRI-ET delivery: its [timestamp] (ResponseTimestamp) and journeys. */
data class SiriDelivery(val timestamp: OffsetDateTime?, val journeys: List<SiriJourney>)

/** Reads the SIRI-ET document [xml]; [keepLine] picks the journeys kept by their line (all by default). */
fun parseSiriEt(xml: String, keepLine: (String?) -> Boolean = { true }): SiriDelivery {
    val text = withoutPrefixes(xml)
    val timestamp = firstText(text, "ResponseTimestamp", 0, text.length)?.let(::siriTime)
    val journeys = ArrayList<SiriJourney>()
    forEachElement(text, "EstimatedVehicleJourney", 0, text.length) { start, end ->
        val line = firstText(text, "PublishedLineName", start, end) ?: firstText(text, "LineRef", start, end)
        if (!keepLine(line)) return@forEachElement
        val calls = ArrayList<SiriCall>()
        for (kind in arrayOf("RecordedCall", "EstimatedCall")) {
            forEachElement(text, kind, start, end) { callStart, callEnd -> calls.add(callOf(text, callStart, callEnd)) }
        }
        journeys.add(
            SiriJourney(
                line = line,
                direction = firstText(text, "DestinationName", start, end) ?: firstText(text, "DirectionName", start, end),
                journeyRef = firstText(text, "DatedVehicleJourneyRef", start, end) ?: firstText(text, "DatedVehicleJourneyCode", start, end),
                cancelled = firstText(text, "Cancellation", start, end, direct = true) == "true",
                recordedAt = firstText(text, "RecordedAtTime", start, end)?.let(::siriTime),
                calls = calls.sortedBy { (it.aimedDeparture ?: it.aimedArrival)?.toEpochSecond() ?: Long.MAX_VALUE },
            ),
        )
    }
    return SiriDelivery(timestamp, journeys)
}

private fun callOf(text: String, start: Int, end: Int): SiriCall = SiriCall(
    stopRef = firstText(text, "StopPointRef", start, end),
    stopName = firstText(text, "StopPointName", start, end),
    aimedArrival = firstText(text, "AimedArrivalTime", start, end)?.let(::siriTime),
    expectedArrival = (firstText(text, "ExpectedArrivalTime", start, end) ?: firstText(text, "ActualArrivalTime", start, end))?.let(::siriTime),
    aimedDeparture = firstText(text, "AimedDepartureTime", start, end)?.let(::siriTime),
    expectedDeparture = (firstText(text, "ExpectedDepartureTime", start, end) ?: firstText(text, "ActualDepartureTime", start, end))?.let(::siriTime),
    platform = firstText(text, "DeparturePlatformName", start, end) ?: firstText(text, "ArrivalPlatformName", start, end),
    cancelled = firstText(text, "Cancellation", start, end) == "true",
)

private fun siriTime(value: String): OffsetDateTime? = try {
    OffsetDateTime.parse(value.trim())
} catch (e: Exception) {
    null
}

// "<siri:Tag" and "</siri:Tag" as "<Tag" and "</Tag".
private val PREFIX = Regex("<(/?)[A-Za-z][A-Za-z0-9_.-]*:")

private fun withoutPrefixes(xml: String): String = if (xml.indexOf(':') < 0) xml else PREFIX.replace(xml, "<$1")

// Where the element [name] that opens at [from] (or later) starts, or -1.
private fun openTag(text: String, name: String, from: Int, until: Int): Int {
    var at = from
    while (true) {
        val found = text.indexOf("<$name", at)
        if (found < 0 || found >= until) return -1
        val next = text.getOrNull(found + name.length + 1)
        if (next == '>' || next == ' ' || next == '/' || next == '\t' || next == '\n' || next == '\r') return found
        at = found + 1
    }
}

/** Calls [action] with the content range of each element [name] between [from] and [until]. */
private fun forEachElement(text: String, name: String, from: Int, until: Int, action: (Int, Int) -> Unit) {
    var at = from
    while (true) {
        val open = openTag(text, name, at, until)
        if (open < 0) return
        val openEnd = text.indexOf('>', open)
        if (openEnd < 0 || openEnd >= until) return
        if (text[openEnd - 1] == '/') {
            at = openEnd + 1
            continue
        }
        val close = text.indexOf("</$name>", openEnd)
        if (close < 0 || close > until) return
        action(openEnd + 1, close)
        at = close + name.length + 3
    }
}

/**
 * The text of the first element [name] between [from] and [until], entities decoded; null
 * where there is none or it is empty. [direct]: only one not inside a call (for the journey's own Cancellation).
 */
private fun firstText(text: String, name: String, from: Int, until: Int, direct: Boolean = false): String? {
    var at = from
    while (true) {
        val open = openTag(text, name, at, until)
        if (open < 0) return null
        val openEnd = text.indexOf('>', open)
        if (openEnd < 0 || openEnd >= until) return null
        if (text[openEnd - 1] == '/') {
            at = openEnd + 1
            continue
        }
        val close = text.indexOf("</$name>", openEnd)
        if (close < 0 || close > until) return null
        if (direct && insideCall(text, from, open)) {
            at = close + 1
            continue
        }
        return decodeEntities(text.substring(openEnd + 1, close).trim()).ifEmpty { null }
    }
}

// True when [at] lies inside a call that opened after [from].
private fun insideCall(text: String, from: Int, at: Int): Boolean {
    for (kind in arrayOf("EstimatedCall", "RecordedCall")) {
        val open = text.lastIndexOf("<$kind", at)
        if (open >= from && text.lastIndexOf("</$kind>", at).let { it < open }) return true
    }
    return false
}

private fun decodeEntities(value: String): String {
    if (value.indexOf('&') < 0) return value
    return value.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
}

/** What [journey] knows live, as stops of a [RunLive] (see RideLive): calls with an expected time or cancelled. */
fun siriRunLive(journey: SiriJourney, atMillis: Long): RunLive {
    val stops = journey.calls.mapNotNull { call ->
        val live = call.expectedArrival != null || call.expectedDeparture != null
        if (!live && !call.cancelled && !journey.cancelled) return@mapNotNull null
        LiveStop(
            place = null,
            name = call.stopName.orEmpty(),
            plannedArrival = call.aimedArrival,
            arrival = call.expectedArrival ?: if (call.cancelled || journey.cancelled) call.aimedArrival else null,
            plannedDeparture = call.aimedDeparture,
            departure = call.expectedDeparture ?: if (call.cancelled || journey.cancelled) call.aimedDeparture else null,
            platform = call.platform,
            cancelled = call.cancelled || journey.cancelled,
        )
    }
    return RunLive(stops, wholeRun = true, atMillis = atMillis)
}
