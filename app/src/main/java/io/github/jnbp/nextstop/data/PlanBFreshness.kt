package io.github.jnbp.nextstop.data

/*
 * rv112: the freshness line in the head of Plan B ("Stand vor 40 s", "Stand vor 3 min"): how old
 * the shown ways are, and the guard for reloading them by a tap. Plan B refreshes by itself
 * while on screen; a tap asks now, but never more often than the guard allows.
 */

/** Taps within this long of the last accepted tap are ignored. */
const val PLAN_B_TAP_GUARD_MILLIS = 5_000L

/** A tap may skip the window cap of the stop searches (PLAN_B_EXIT_CAP) at most once per this long. */
const val PLAN_B_TAP_BYPASS_MILLIS = 10_000L

/** The unit of the age shown: seconds below a minute, then whole minutes. */
enum class PlanBAgeUnit { Seconds, Minutes }

/** The age of the shown ways as the line says it: [value] in [unit]. */
data class PlanBAge(val value: Long, val unit: PlanBAgeUnit)

/** The age of data that came in [ageMillis] ago: 1 to 59 s, then whole minutes from 60 s on. */
fun planBAge(ageMillis: Long): PlanBAge {
    val seconds = ageMillis.coerceAtLeast(0L) / 1_000L
    return if (seconds < 60L) PlanBAge(seconds.coerceAtLeast(1L), PlanBAgeUnit.Seconds) else PlanBAge(seconds / 60L, PlanBAgeUnit.Minutes)
}

/** How long until the age [ageMillis] says something else: the next whole second, from a minute on the next whole minute. */
fun planBAgeNextTickMillis(ageMillis: Long): Long {
    val age = ageMillis.coerceAtLeast(0L)
    return if (age < 60_000L) 1_000L - age % 1_000L else 60_000L - age % 60_000L
}

/**
 * How old the shown Plan B data is, as one time: the OLDEST of the [arrivals] of its parts (null:
 * none in yet). Plan B shows every part at once (the folded row counts them all), so "Stand vor
 * 40 s" holds only where nothing shown is older; the latest arrival would call the block fresh
 * after one part came in while another, shown beside it, is minutes old. Parts not in yet (the
 * first search under way) are no part of it: nothing of them is shown.
 */
fun planBStandAt(vararg arrivals: Long?): Long? = arrivals.filterNotNull().minOrNull()

/** What a tap on the freshness line does: whether it reloads at all, and whether it may skip the window cap. */
data class PlanBTap(val accepted: Boolean, val bypassCap: Boolean)

/**
 * A tap at [now] (elapsed ms): ignored within [PLAN_B_TAP_GUARD_MILLIS] of the last accepted tap
 * [lastTap]; it may skip the window cap where the last tap that did ([lastBypass]) is at least
 * [PLAN_B_TAP_BYPASS_MILLIS] ago. A clock that went back (a reboot) counts as no tap before.
 */
fun planBTap(now: Long, lastTap: Long?, lastBypass: Long?): PlanBTap {
    if (lastTap != null && now >= lastTap && now - lastTap < PLAN_B_TAP_GUARD_MILLIS) return PlanBTap(accepted = false, bypassCap = false)
    val bypass = lastBypass == null || now < lastBypass || now - lastBypass >= PLAN_B_TAP_BYPASS_MILLIS
    return PlanBTap(accepted = true, bypassCap = bypass)
}

/**
 * The stop searches a tap asks for now: those of [points] not under way ([running], by
 * planBExitKey), asked again even where asked before; as many as the window allows
 * ([sentAt], see planBExitAsks), or with [bypassCap] up to [PLAN_B_EXIT_CAP] whatever was sent.
 */
fun planBManualAsks(
    points: List<ReplanPoint>,
    running: Set<String>,
    sentAt: List<Long>,
    nowMillis: Long,
    bypassCap: Boolean,
): List<ReplanPoint> {
    val recent = sentAt.count { nowMillis - it < PLAN_B_EXIT_WINDOW_MILLIS }
    val budget = if (bypassCap) PLAN_B_EXIT_CAP else (PLAN_B_EXIT_CAP - recent).coerceAtLeast(0)
    return points.filter { planBExitKey(it) !in running }.distinctBy { planBExitKey(it) }.take(budget)
}
