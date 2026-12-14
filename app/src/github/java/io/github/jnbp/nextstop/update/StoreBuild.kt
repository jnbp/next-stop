package io.github.jnbp.nextstop.update

/**
 * rv145: the GitHub build (product flavour "github", the APK attached to each GitHub release).
 * Without any library of Google Play: it looks for a newer release itself ([GithubUpdateChecker]),
 * once a day while the app is in front, and the user can switch that off in the settings.
 * The Play build has its own StoreBuild in src/play.
 */
object StoreBuild {
    /** The name of the flavour, as in app/build.gradle.kts. */
    const val NAME = "github"

    /** True: the settings show "Nach Updates suchen" (see UpdateChecker.hasSetting). */
    const val UPDATE_SETTING = true

    val updates: UpdateChecker get() = GithubUpdateChecker
}
