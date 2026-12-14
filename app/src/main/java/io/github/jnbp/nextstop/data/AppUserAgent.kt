package io.github.jnbp.nextstop.data

/**
 * The app's own User-Agent (name, version, project page; see TransitousSource.userAgent) for
 * the clients that are built without a Context: set once when the app starts (NextStopApp),
 * before any request. Until then, and in tests, the name and project page without a version.
 */
object AppUserAgent {
    /** The User-Agent before the app has set its own: no version, but the contact. */
    const val FALLBACK = "NextStop (+https://github.com/jnbp/next-stop)"

    @Volatile
    var value: String = FALLBACK
}
