package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.BuildConfig

/**
 * rv138: the pace of the refresh rounds of open connections (see AppRoot, JOURNEY_REFRESH_MILLIS)
 * and how many rounds have ended, for the selection check of the UI walkthrough
 * (docs/ui-walkthrough.md): it captures right after each round instead of at fixed times, and
 * in debug builds it may ask for rounds at the shortest pace ([WALKTHROUGH_MIN_MILLIS], the
 * time after which a journey may be loaded again anyway), so a level is held for half as long
 * with as many rounds as before. Release builds always keep the app's own pace.
 */
object JourneyRefreshPace {
    /** The shortest pace the walkthrough may ask for: a journey is not loaded again sooner (JOURNEY_MIN_REFRESH_MILLIS). */
    const val WALKTHROUGH_MIN_MILLIS = 15_000L

    @Volatile
    private var walkthroughMillis: Long? = null

    /** How many refresh rounds of open connections have ended since the app started. */
    @Volatile
    var rounds: Long = 0L
        private set

    /** The pause before the next round: [normal], or in a debug build the pace the walkthrough asked for. */
    fun millis(normal: Long): Long = paceOf(normal, walkthroughMillis, BuildConfig.DEBUG)

    /** A round ended (whether or not it loaded anything). */
    fun roundDone() {
        rounds++
    }

    /** Debug builds only: the pace of the rounds for the walkthrough (never below [WALKTHROUGH_MIN_MILLIS]); null ends it. */
    fun walkthrough(millis: Long?) {
        walkthroughMillis = if (BuildConfig.DEBUG) millis?.coerceAtLeast(WALKTHROUGH_MIN_MILLIS) else null
    }
}

/** The pause before the next refresh round: [normal], or [asked] where the build allows it ([debug]), never below the shortest pace. */
internal fun paceOf(normal: Long, asked: Long?, debug: Boolean): Long =
    if (asked == null || !debug) normal else asked.coerceAtLeast(JourneyRefreshPace.WALKTHROUGH_MIN_MILLIS)
