package io.github.jnbp.nextstop.update

import org.json.JSONException
import org.json.JSONObject

/*
 * rv145: the parts of the update check that need no device (UpdateLogicTest): reading the answer
 * of GitHub about the latest release, comparing version names, and when a check is due.
 *
 * The GitHub build (src/github, GithubUpdateChecker) asks GitHub once a day while the app is in
 * front; the Play build (src/play, PlayUpdateChecker) leaves the asking to Google Play and only
 * uses the throttle. Neither downloads or installs anything itself.
 */

/** The address of the project's releases; a release page the app opens must lie below it. */
const val RELEASES_PAGE = "https://github.com/jnbp/next-stop/releases"

/** The API address of the latest release (no prereleases, no drafts; GitHub leaves them out itself). */
const val LATEST_RELEASE_API = "https://api.github.com/repos/jnbp/next-stop/releases/latest"

/** One day: the shortest time between two checks. */
const val UPDATE_CHECK_INTERVAL_MILLIS = 24L * 60 * 60 * 1000

/** The latest release as GitHub names it: its [version] (the tag without "v"), the [tag] and its [pageUrl]. */
data class ReleaseInfo(val version: String, val tag: String, val pageUrl: String)

/**
 * The latest release from the JSON of GitHub's "latest release" API; null for an answer that is
 * not one (no tag, a draft or prerelease, a tag that is no version, or a page outside
 * [RELEASES_PAGE], which the app would otherwise open in the browser).
 */
fun parseLatestRelease(json: String): ReleaseInfo? {
    val root = try {
        JSONObject(json)
    } catch (e: JSONException) {
        return null
    }
    if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) return null
    val tag = root.optString("tag_name", "").trim()
    val version = tag.removePrefix("v").removePrefix("V")
    if (parseVersion(version) == null) return null
    val page = root.optString("html_url", "").trim()
    val pageUrl = if (page.startsWith("$RELEASES_PAGE/")) page else "$RELEASES_PAGE/tag/$tag"
    return ReleaseInfo(version = version, tag = tag, pageUrl = pageUrl)
}

/** A version name split into its numbers and its prerelease part ("0.4.0-beta.2": [0, 4, 0], "beta.2"). */
internal class ParsedVersion(val numbers: List<Int>, val pre: String?)

/**
 * [name] as a version ("0.4.0", "0.4", "v1.2.3", "0.4.0-beta.2", "0.4.0+7"); null for anything
 * else. Build metadata after "+" is ignored, as semantic versioning says.
 */
internal fun parseVersion(name: String): ParsedVersion? {
    val full = name.trim().removePrefix("v").removePrefix("V")
    val plain = full.substringBefore('+')
    if (plain.isEmpty()) return null
    // Build metadata too only of the characters semantic versioning allows (the tag ends up in an address).
    if ('+' in full && !full.substringAfter('+').let { b -> b.isNotEmpty() && b.all(::isVersionChar) }) return null
    val core = plain.substringBefore('-')
    val pre = plain.substringAfter('-', "").takeIf { '-' in plain }
    // Semantic versioning: a prerelease part of letters, digits, dots and hyphens only (it may end up in an address).
    if (pre != null && (pre.isEmpty() || !pre.all(::isVersionChar))) return null
    val parts = core.split('.')
    if (parts.size > 4 || parts.any { it.isEmpty() || it.length > 9 || !it.all(Char::isDigit) }) return null
    return ParsedVersion(parts.map { it.toInt() }, pre)
}

/** A letter or digit of ASCII, a dot or a hyphen: what semantic versioning allows after "-" and "+". */
private fun isVersionChar(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '.' || c == '-'

/**
 * Compares two version names as semantic versioning does: number by number (a missing number
 * counts as 0, so "0.4" equals "0.4.0"), then a version with a prerelease part comes before
 * the same version without one ("0.4.0-beta" < "0.4.0"), prerelease parts compared field by
 * field (numbers as numbers, below words). A name that is no version sorts below every version.
 */
fun compareVersions(a: String, b: String): Int {
    val x = parseVersion(a)
    val y = parseVersion(b)
    if (x == null || y == null) return if (x == null && y == null) 0 else if (x == null) -1 else 1
    val length = maxOf(x.numbers.size, y.numbers.size)
    for (i in 0 until length) {
        val c = (x.numbers.getOrNull(i) ?: 0).compareTo(y.numbers.getOrNull(i) ?: 0)
        if (c != 0) return c
    }
    return comparePre(x.pre, y.pre)
}

private fun comparePre(a: String?, b: String?): Int {
    if (a == b) return 0
    if (a == null) return 1
    if (b == null) return -1
    val x = a.split('.')
    val y = b.split('.')
    for (i in 0 until minOf(x.size, y.size)) {
        val m = x[i].toIntOrNull()
        val n = y[i].toIntOrNull()
        val c = when {
            m != null && n != null -> m.compareTo(n)
            m != null -> -1
            n != null -> 1
            else -> x[i].compareTo(y[i])
        }
        if (c != 0) return c
    }
    return x.size.compareTo(y.size)
}

/** True when [remote] is a later version than [current] (the BuildConfig.VERSION_NAME of this build). */
fun isNewerVersion(remote: String, current: String): Boolean =
    parseVersion(remote) != null && compareVersions(remote, current) > 0

/**
 * Whether a check is due now ([nowMillis], wall clock): only with the setting [enabled], and at
 * most once per [UPDATE_CHECK_INTERVAL_MILLIS] after the last attempt ([lastAttemptMillis], 0:
 * never). A clock set back (the last attempt "in the future") makes it due, so a wrong clock
 * never stops the checks for good.
 */
fun updateCheckDue(enabled: Boolean, lastAttemptMillis: Long, nowMillis: Long): Boolean {
    if (!enabled) return false
    if (lastAttemptMillis <= 0L || lastAttemptMillis > nowMillis) return true
    return nowMillis - lastAttemptMillis >= UPDATE_CHECK_INTERVAL_MILLIS
}

/**
 * The notice to show after a check: [latest] when it is newer than [current] and the user has
 * not put away the notice of that very version ([dismissedVersion]); else null.
 */
fun noticeFor(latest: ReleaseInfo?, current: String, dismissedVersion: String?): ReleaseInfo? {
    if (latest == null || !isNewerVersion(latest.version, current)) return null
    if (dismissedVersion != null && compareVersions(dismissedVersion, latest.version) == 0) return null
    return latest
}

/** What the GitHub check keeps between two checks: the [etag] of the last answer and the [latest] release it named. */
data class ReleaseCache(val etag: String?, val latest: ReleaseInfo?)

/**
 * The cache after an answer of GitHub with the HTTP [code], its [body] and its ETag header
 * [etag], given the [cached] one: 200 a new release (and its ETag), 304 ("not modified", the
 * answer to If-None-Match) the cached one, 404 no release yet; null for any other answer (an
 * error, a limit of GitHub's): the cache stays and the next check is the next day's.
 */
fun releaseCacheAfter(code: Int, body: String?, etag: String?, cached: ReleaseCache): ReleaseCache? = when (code) {
    200 -> parseLatestRelease(body.orEmpty())?.let { ReleaseCache(etag?.takeIf { it.isNotBlank() }, it) }
    304 -> cached
    404 -> ReleaseCache(null, null)
    else -> null
}

/**
 * Play build: how many days an update has been on Play before the app asks about it (Play's
 * clientVersionStalenessDays). Gentle: a release settles for a couple of days first, and the
 * many who update automatically never see the question.
 */
const val PLAY_ASK_AFTER_DAYS = 2

/**
 * Play build: whether to start Google Play's flexible update flow now. Only for an update Play
 * offers ([available]) as a flexible one ([flexibleAllowed]) that has been there for
 * [PLAY_ASK_AFTER_DAYS] ([stalenessDays]; null when Play does not know, counted as 0), and only
 * once per version ([availableVersionCode] above the one asked about before, [askedVersionCode]):
 * a "No thanks" is not asked again until the next version.
 */
fun playShouldAsk(
    available: Boolean,
    flexibleAllowed: Boolean,
    stalenessDays: Int?,
    availableVersionCode: Int,
    askedVersionCode: Int,
    afterDays: Int = PLAY_ASK_AFTER_DAYS,
): Boolean = available && flexibleAllowed && availableVersionCode > askedVersionCode && (stalenessDays ?: 0) >= afterDays
