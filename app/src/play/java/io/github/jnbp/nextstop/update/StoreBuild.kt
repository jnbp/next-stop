package io.github.jnbp.nextstop.update

/**
 * rv145: the Play build (product flavour "play", the bundle uploaded to Google Play). Updates
 * come from Play: the app only uses Google Play's In-App Updates ([PlayUpdateChecker], the
 * flexible flow with Google's own dialog) and has no switch of its own; whether Play updates
 * the app automatically is a setting of the Play Store. The GitHub build has its own
 * StoreBuild in src/github.
 */
object StoreBuild {
    /** The name of the flavour, as in app/build.gradle.kts. */
    const val NAME = "play"

    /** False: no "Nach Updates suchen" in the settings (see UpdateChecker.hasSetting). */
    const val UPDATE_SETTING = false

    val updates: UpdateChecker get() = PlayUpdateChecker
}
