package io.github.jnbp.nextstop.wear.data

import org.json.JSONArray
import org.json.JSONObject

/*
 * rv144watchplanb: the phone's Plan B of the next change, on the watch. During a live trip the
 * phone works out the ways on from the change ahead (in its Live-Fahrt, or with the app not in
 * front in its trip service, once per change); it sends what it found as "planB" of the trip state, compactly and
 * only when it changed. The overview of the watch shows it folded under that change ("Plan B ·
 * ab +6′ · 3 Wege"), unfolded the plan as a dashed card and each way as a small card; a way
 * taken on the watch goes back to the phone ([Protocol.MSG_PLAN_B_TAKE]), which switches the
 * trip exactly as its own Plan B does, and the next state of the trip shows it. Pure, so tested.
 */

/**
 * One way of Plan B: [key] names it for the phone; its first ride [line] ([product], [color]) leaves
 * [stop] ([platform]) at [departure], the way gets to the destination at [arrival], [deltaMinutes]
 * against the plan's arrival now (below 0: sooner); [walkMinutes] on foot before that ride; [level]
 * the level of its changes; [exit] the stop of an earlier or later exit where it is no way on from
 * the change itself.
 */
data class PlanBWay(
    val key: String,
    val line: String?,
    val product: String,
    val departure: Long,
    val arrival: Long,
    val deltaMinutes: Int,
    val stop: String,
    val platform: String? = null,
    val walkMinutes: Int = 0,
    val level: TransferComfort? = null,
    val color: Long? = null,
    val exit: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("key", key)
        put("line", line ?: JSONObject.NULL)
        put("product", product)
        put("dep", departure)
        put("arr", arrival)
        put("delta", deltaMinutes)
        put("stop", stop)
        platform?.let { put("platform", it) }
        if (walkMinutes > 0) put("walk", walkMinutes)
        level?.let { put("level", it.name) }
        color?.let { put("color", it) }
        exit?.let { put("exit", it) }
    }

    companion object {
        /** Null without a key or a departure. */
        fun parse(json: JSONObject): PlanBWay? {
            val key = json.optString("key", "")
            val departure = json.optLong("dep")
            if (key.isEmpty() || departure <= 0) return null
            return PlanBWay(
                key = key,
                line = json.textOf("line"),
                product = json.optString("product", ""),
                departure = departure,
                arrival = json.optLong("arr"),
                deltaMinutes = json.optInt("delta"),
                stop = json.optString("stop", ""),
                platform = json.textOf("platform"),
                walkMinutes = json.optInt("walk").coerceAtLeast(0),
                level = levelOf(json.textOf("level")),
                color = lineColorOf(json),
                exit = json.textOf("exit"),
            )
        }
    }
}

/** The plan itself from the change on, for the dashed card "Dein Plan": its next ride, when it gets there and its level. */
data class PlanBOwn(
    val line: String?,
    val product: String,
    val departure: Long,
    val arrival: Long,
    val level: TransferComfort? = null,
    val color: Long? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("line", line ?: JSONObject.NULL)
        put("product", product)
        put("dep", departure)
        put("arr", arrival)
        level?.let { put("level", it.name) }
        color?.let { put("color", it) }
    }

    companion object {
        fun parse(json: JSONObject): PlanBOwn? {
            val departure = json.optLong("dep")
            if (departure <= 0) return null
            return PlanBOwn(
                line = json.textOf("line"),
                product = json.optString("product", ""),
                departure = departure,
                arrival = json.optLong("arr"),
                level = levelOf(json.textOf("level")),
                color = lineColorOf(json),
            )
        }
    }
}

/**
 * Plan B of the change before the ride [ride] (its index in the plan of the trip state): [ways]
 * as the phone's block shows them (sooner first), [own] the plan, [at] when the phone found them
 * (epoch ms, for "vor 20 s"), [open] whether the phone's setting "Anschluss unterwegs wählen"
 * unfolds the next one by itself (else folded, its default "Immer eingeklappt").
 */
data class PlanBWays(
    val ride: Int,
    val ways: List<PlanBWay>,
    val own: PlanBOwn? = null,
    val at: Long = 0,
    val open: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("ride", ride)
        put("ways", JSONArray().apply { ways.forEach { put(it.toJson()) } })
        own?.let { put("own", it.toJson()) }
        if (at > 0) put("at", at)
        if (open) put("open", true)
    }

    /** The way named [key], or null (a newer state of the phone dropped it). */
    fun way(key: String?): PlanBWay? = ways.firstOrNull { it.key == key }

    companion object {
        /** Null without a change (ride below 1) or without a way that can be read. */
        fun parse(json: JSONObject): PlanBWays? {
            val ride = json.optInt("ride", -1)
            if (ride < 1) return null
            val list = json.optJSONArray("ways") ?: return null
            val ways = (0 until list.length()).mapNotNull { list.optJSONObject(it)?.let { way -> PlanBWay.parse(way) } }
            if (ways.isEmpty()) return null
            return PlanBWays(
                ride = ride,
                ways = ways,
                own = json.optJSONObject("own")?.let { PlanBOwn.parse(it) },
                at = json.optLong("at").coerceAtLeast(0L),
                open = json.optBoolean("open", false),
            )
        }

        /** The payload of [Protocol.MSG_PLAN_B_TAKE]: the way [way] of the trip [tripKey] (as the trip state names it). */
        fun takePayload(way: PlanBWay, tripKey: String?): ByteArray = JSONObject()
            .put("key", way.key)
            .put("trip", tripKey ?: JSONObject.NULL)
            .toString().toByteArray(Charsets.UTF_8)

        /** The key of the way in a payload of [Protocol.MSG_PLAN_B_TAKE], or null. */
        fun takenKey(payload: ByteArray): String? = try {
            JSONObject(String(payload, Charsets.UTF_8)).optString("key", "").ifEmpty { null }
        } catch (e: Exception) {
            null
        }
    }
}

/** The level a phone names ("Risky"), or null for none or one this watch does not know. */
private fun levelOf(name: String?): TransferComfort? = TransferComfort.entries.firstOrNull { it.name == name }

private fun JSONObject.textOf(key: String): String? = if (!has(key) || isNull(key)) null else optString(key).ifEmpty { null }

/** The minutes against the plan as the cards say them: "+6′", "−4′" (a real minus) or "±0′". */
fun planBDeltaText(minutes: Int): String = when {
    minutes > 0 -> "+$minutes′"
    minutes < 0 -> "−${-minutes}′"
    else -> "±0′"
}

/** How a delta reads: later than the plan (amber), sooner (green) or the same. */
enum class PlanBDeltaTone { Later, Sooner, Same }

fun planBDeltaTone(minutes: Int): PlanBDeltaTone = when {
    minutes > 0 -> PlanBDeltaTone.Later
    minutes < 0 -> PlanBDeltaTone.Sooner
    else -> PlanBDeltaTone.Same
}

/** The best (lowest) delta of [ways]: "ab +6′" of the folded row; null without a way. */
fun planBBest(ways: List<PlanBWay>): Int? = ways.minOfOrNull { it.deltaMinutes }

/**
 * The level of a card worth saying: only a tight one ("Knapp", "Sprint"), the others go without
 * a word (the card stays short; the detail names every level).
 */
fun planBCardLevel(level: TransferComfort?): TransferComfort? =
    level?.takeIf { it == TransferComfort.Risky || it == TransferComfort.VeryRisky }

/** One part of a line of a card: its text and how it is coloured. */
data class PlanBPiece(val text: String, val tone: PlanBPieceTone = PlanBPieceTone.Plain, val level: TransferComfort? = null)

enum class PlanBPieceTone { Plain, Later, Sooner, Level }

/**
 * The line under a way's times: "+6′ · 2′ zu Fuß · Knapp", the delta coloured by [planBDeltaTone],
 * the walk only where there is one ([walk] words it), the level only where it is tight ([levelName]).
 */
fun planBSubline(way: PlanBWay, walk: (Int) -> String, levelName: (TransferComfort) -> String): List<PlanBPiece> {
    val pieces = ArrayList<PlanBPiece>(3)
    val tone = when (planBDeltaTone(way.deltaMinutes)) {
        PlanBDeltaTone.Later -> PlanBPieceTone.Later
        PlanBDeltaTone.Sooner -> PlanBPieceTone.Sooner
        PlanBDeltaTone.Same -> PlanBPieceTone.Plain
    }
    pieces += PlanBPiece(planBDeltaText(way.deltaMinutes), tone)
    if (way.walkMinutes > 0) pieces += PlanBPiece(walk(way.walkMinutes))
    planBCardLevel(way.level)?.let { pieces += PlanBPiece(levelName(it), PlanBPieceTone.Level, it) }
    return pieces
}

/**
 * Whether Plan B under a change is unfolded: [open] as the user left it for the change [key] (the
 * trip and the ride after the change), else folded unless the phone's setting unfolds it.
 */
data class PlanBFold(val key: String, val open: Boolean) {
    fun toggled(): PlanBFold = copy(open = !open)
}

/** The fold for [ways] of the trip [tripKey]: [last] kept while it is the same change, else the phone's default. */
fun planBFoldFor(last: PlanBFold?, ways: PlanBWays, tripKey: String?): PlanBFold {
    val key = (tripKey ?: "") + "#" + ways.ride
    return if (last != null && last.key == key) last else PlanBFold(key, ways.open)
}

/**
 * Plan B as the overview shows it: only for a trip of the phone, under a change still ahead
 * ([PlanBWays.ride] after the ride of now, or the ride of now while boarding it after a change),
 * never once arrived. Null where not shown.
 */
fun planBShownOf(trip: TripSnapshot): PlanBWays? {
    val ways = trip.planB ?: return null
    if (!trip.active || !trip.fromPhone || trip.kind == StepKind.Arrived || trip.kind == StepKind.WalkToEnd) return null
    if (ways.ride >= trip.plan.size) return null
    val now = trip.planIndex
    val ahead = now < 0 || ways.ride > now || (ways.ride == now && trip.kind == StepKind.Board)
    return ways.takeIf { ahead }
}

/**
 * The wordings of a subline for a card, fullest first (for FittingText): every piece, then
 * without the walk, then the delta alone; so a narrow card on a round edge never cuts a word.
 */
fun planBSublineWordings(pieces: List<PlanBPiece>): List<List<PlanBPiece>> {
    if (pieces.isEmpty()) return emptyList()
    val withoutWalk = pieces.filter { it.tone != PlanBPieceTone.Plain || it === pieces.first() }
    return listOf(pieces, withoutWalk, pieces.take(1)).distinct()
}
