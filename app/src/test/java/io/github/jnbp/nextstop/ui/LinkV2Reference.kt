package io.github.jnbp.nextstop.ui

import java.math.BigDecimal
import java.math.RoundingMode

/*
 * The encoders of the link formats before v3 (live link v2, route link v1/v2), as the app wrote
 * them up to 0.3: kept for the tests only, to measure how much shorter v3 is (LinkLengthTest).
 * The pages still read these formats (web/test/live.test.js, route.test.js).
 */

/** The fragment of a v2 link to [page] at [root] as the app wrote it: "#v=2&l=<language>&d=<data>". */
internal fun siteLinkV2(root: String, page: String, json: String, language: String?): String =
    "$root/$page/#v=2" + (language?.let { "&l=$it" } ?: "") + "&d=" + base64Url(deflateRaw(json))

internal fun liveLinkV2Json(
    name: String?,
    legs: List<LiveLeg>,
    destination: LivePlace,
    created: Long,
    origin: String? = null,
    destinationKind: String? = null,
): String {
    val base = legs.first().from.time ?: created
    fun at(place: LivePlace): String = ((place.time ?: base) - base).toString()
    fun position(value: Double?): String? = value?.takeIf { it.isFinite() }?.let { v2Number(it, 4) }
    val stops = mutableListOf<String>()
    val keys = HashMap<String, Int>()
    fun stopIndex(place: LivePlace): String {
        val id = place.id?.takeIf { it.isNotEmpty() }
        val lat = position(place.latitude)
        val lon = position(place.longitude)
        val where = if (lat != null && lon != null) "$lat,$lon" else ""
        val key = if (id != null) "i:$id|${place.name}" else "n:${place.name}|$where"
        keys[key]?.let { return it.toString() }
        val entry = mutableListOf(v2String(place.name))
        when {
            lat != null && lon != null -> entry += listOf(id?.let { v2String(it) } ?: "null", lat, lon)
            id != null -> entry += v2String(id)
        }
        stops += entry.joinToString(",", "[", "]")
        keys[key] = stops.size - 1
        return (stops.size - 1).toString()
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
                walkBefore = "[${at(leg.from)},${at(leg.to)}]"
            } else if (next == null && prev != null && !prev.walk && same(prev.to, leg.from)) {
                end = "[${at(leg.from)},${at(leg.to)}]"
            } else {
                rides += v2Object(
                    "k" to "1",
                    // The start of the trip is never in the link: a first walk starts where it leads.
                    "f" to stopIndex(if (i == 0) leg.to else leg.from),
                    "t" to stopIndex(leg.to),
                    "d" to at(leg.from),
                    "a" to at(leg.to),
                )
            }
            return@forEachIndexed
        }
        rides += v2Object(
            "f" to stopIndex(leg.from),
            "t" to stopIndex(leg.to),
            "d" to at(leg.from),
            "a" to at(leg.to),
            "dd" to leg.from.delayMinutes.takeIf { it != 0L }?.toString(),
            "ad" to leg.to.delayMinutes.takeIf { it != 0L }?.toString(),
            "p" to leg.provider?.takeIf { it.isNotEmpty() }?.let { v2String(it) },
            "i" to leg.trip?.takeIf { it.isNotEmpty() }?.let { v2String(it) },
            "l" to leg.line?.takeIf { it.isNotEmpty() }?.let { v2String(it) },
            "r" to leg.direction?.takeIf { it.isNotEmpty() }?.let { v2String(it) },
            "w" to walkBefore,
        )
        walkBefore = null
    }
    val destLat = position(destination.latitude)
    val destLon = position(destination.longitude)
    val z = listOf(v2String(destination.name)) + if (destLat != null && destLon != null) listOf(destLat, destLon) else emptyList()
    return v2Object(
        "n" to name?.trim()?.takeIf { it.isNotEmpty() }?.let { v2String(it) },
        "b" to base.toString(),
        "c" to (created - base).toString(),
        "s" to stops.joinToString(",", "[", "]"),
        "r" to rides.joinToString(",", "[", "]"),
        "o" to origin?.takeIf { it.isNotEmpty() }?.let { v2String(it) },
        "e" to end,
        "z" to z.joinToString(",", "[", "]"),
        "k" to destinationKind?.takeIf { it == "h" || it == "w" }?.let { v2String(it) },
    )
}

internal fun routeLinkV1Json(
    legs: List<RouteLeg>,
    destination: String,
    latitude: Double?,
    longitude: Double?,
    created: Long,
): String {
    fun text(value: String?) = value?.trim()?.takeIf { it.isNotEmpty() }?.let { v2String(it) }
    fun place(place: RoutePlace, timeKey: String, delayKey: String): String = v2Object(
        "name" to v2String(place.name),
        "id" to text(place.id),
        "lat" to place.latitude?.takeIf { it.isFinite() }?.let { v2Number(it) },
        "lon" to place.longitude?.takeIf { it.isFinite() }?.let { v2Number(it) },
        timeKey to place.time?.toString(),
        delayKey to place.delayMinutes.takeIf { it != 0L }?.toString(),
        "pl" to text(place.platform),
        "pos" to text(place.spot),
        "exit" to text(place.exit),
        "entr" to text(place.entrance),
    )
    val legList = legs.joinToString(",", "[", "]") { leg ->
        v2Object(
            "p" to leg.provider?.let { v2String(it) },
            "trip" to leg.trip?.let { v2String(it) },
            "line" to text(leg.line),
            "prod" to text(leg.product),
            "dir" to text(leg.direction),
            "from" to place(leg.from, "dep", "dd"),
            "to" to place(leg.to, "arr", "ad"),
            "walk" to if (leg.walk) "true" else null,
            "bike" to if (leg.walk && leg.bike) "true" else null,
            "m" to leg.meters?.takeIf { it > 0 }?.toString(),
            "n" to leg.stopCount?.takeIf { it >= 0 }?.toString(),
            "b" to leg.board?.takeIf { it == "f" || it == "m" || it == "r" }?.let { v2String(it) },
            "be" to if (leg.board != null && leg.boardEstimated) "true" else null,
            "x" to if (leg.cancelled) "true" else null,
            "poly" to leg.shape?.takeIf { it.isNotEmpty() }?.let { v2String(it) },
        )
    }
    return v2Object(
        "legs" to legList,
        "dest" to v2Object(
            "name" to v2String(destination),
            "lat" to latitude?.takeIf { it.isFinite() }?.let { v2Number(it) },
            "lon" to longitude?.takeIf { it.isFinite() }?.let { v2Number(it) },
        ),
        "t" to created.toString(),
    )
}

private fun v2Object(vararg entries: Pair<String, String?>): String =
    entries.filter { it.second != null }.joinToString(",", "{", "}") { (key, value) -> v2String(key) + ":" + value }

/** A coordinate rounded to [decimals] (5: about a metre, 4: about 10 m), without trailing zeros. */
private fun v2Number(value: Double, decimals: Int = 5): String =
    BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

private fun v2String(value: String): String {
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

