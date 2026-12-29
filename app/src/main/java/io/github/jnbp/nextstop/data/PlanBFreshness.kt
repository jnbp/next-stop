package io.github.jnbp.nextstop.data

/*
 * rv112: the freshness line in the head of Plan B ("Stand vor 40 s", "Stand vor 3 min"): how old
 * the shown ways are, and the guard for reloading them by a tap. Plan B refreshes by itself
 * while on screen (each minute, see planBAutoReloadDelayMillis); a long press asks now, but never
 * more often than the guard allows.
 */

/** Taps within this long of the last accepted tap are ignored. */
const val PLAN_B_TAP_GUARD_MILLIS = 5_000L

/** A tap may skip the window cap of the stop searches (PLAN_B_EXIT_CAP) at most once per this long. */
const val PLAN_B_TAP_BYPASS_MILLIS = 10_000L

/** The unit of the age shown: "now" below [PLAN_B_AGE_STEP_MILLIS], seconds below a minute, then whole minutes. */
enum class PlanBAgeUnit { Now, Seconds, Minutes }

/** Below a minute the age moves in steps of this long ("jetzt", 5 s, 10 s, ... 55 s). */
const val PLAN_B_AGE_STEP_MILLIS = 5_000L

/** The age of the shown ways as the line says it: [value] in [unit]. */
data class PlanBAge(val value: Long, val unit: PlanBAgeUnit)

/**
 * The age of data that came in [ageMillis] ago: "now" below 5 s, then 5 to 55 s in steps of 5 s,
 * then whole minutes from 60 s on. A negative age (a clock step) counts as 0.
 */
fun planBAge(ageMillis: Long): PlanBAge {
    val age = ageMillis.coerceAtLeast(0L)
    return when {
        age < PLAN_B_AGE_STEP_MILLIS -> PlanBAge(0L, PlanBAgeUnit.Now)
        age < 60_000L -> PlanBAge(age / PLAN_B_AGE_STEP_MILLIS * (PLAN_B_AGE_STEP_MILLIS / 1_000L), PlanBAgeUnit.Seconds)
        else -> PlanBAge(age / 60_000L, PlanBAgeUnit.Minutes)
    }
}

/**
 * How long until the age [ageMillis] says something else: the next step of the 5-s grid below a
 * minute, from a minute on the next whole minute.
 */
fun planBAgeNextTickMillis(ageMillis: Long): Long {
    val age = ageMillis.coerceAtLeast(0L)
    return if (age < 60_000L) PLAN_B_AGE_STEP_MILLIS - age % PLAN_B_AGE_STEP_MILLIS else 60_000L - age % 60_000L
}

/** How often Plan B of the followed trip searches again by itself while it is on screen. */
const val PLAN_B_AUTO_RELOAD_MILLIS = 60_000L

/**
 * Whether Plan B reloads by itself: only for the followed trip (not the detail before it), and only
 * while the app and the trip page are in front and the block is in view (battery: no work in the
 * background).
 */
fun planBAutoReloadRuns(followed: Boolean, appInFront: Boolean, pageInFront: Boolean, inView: Boolean): Boolean =
    followed && appInFront && pageInFront && inView

/**
 * How long until Plan B reloads by itself, at [nowMillis] (wall clock): once the shown data
 * ([standAt], the oldest part, see planBStandAt; null: nothing in yet) is [PLAN_B_AUTO_RELOAD_MILLIS]
 * old, but never sooner than that long after the last reload by itself ([lastAuto]; null: none
 * yet), so a part that stays old (a failed search) is not asked in a loop. A clock that went back
 * counts as no time passed.
 */
fun planBAutoReloadDelayMillis(nowMillis: Long, standAt: Long?, lastAuto: Long?): Long {
    fun left(since: Long?): Long = if (since == null) 0L else (PLAN_B_AUTO_RELOAD_MILLIS - (nowMillis - since).coerceAtLeast(0L)).coerceAtLeast(0L)
    val byData = if (standAt == null) PLAN_B_AUTO_RELOAD_MILLIS else left(standAt)
    return maxOf(byData, left(lastAuto))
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
