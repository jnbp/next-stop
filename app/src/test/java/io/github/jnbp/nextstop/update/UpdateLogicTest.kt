package io.github.jnbp.nextstop.update

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv145: the update check without a device (update/UpdateLogic.kt). */
class UpdateLogicTest {
    private val day = UPDATE_CHECK_INTERVAL_MILLIS
    private val now = 1_800_000_000_000L

    // ---- Versions ----

    @Test
    fun versionsCompareNumberByNumber() {
        assertTrue(compareVersions("0.4.0", "0.3.1") > 0)
        assertTrue(compareVersions("0.10.0", "0.9.9") > 0)
        assertTrue(compareVersions("1.0.0", "0.99.99") > 0)
        assertTrue(compareVersions("0.3.1", "0.3.2") < 0)
        assertEquals(0, compareVersions("0.4.0", "0.4.0"))
    }

    @Test
    fun aMissingNumberCountsAsZeroAndThePrefixVIsIgnored() {
        assertEquals(0, compareVersions("0.4", "0.4.0"))
        assertEquals(0, compareVersions("v0.4.0", "0.4.0"))
        assertEquals(0, compareVersions("0.4.0+7", "0.4.0"))
    }

    @Test
    fun aPrereleaseComesBeforeItsRelease() {
        assertTrue(compareVersions("0.4.0-beta.1", "0.4.0") < 0)
        assertTrue(compareVersions("0.4.0-beta.2", "0.4.0-beta.1") > 0)
        assertTrue(compareVersions("0.4.0-beta.10", "0.4.0-beta.9") > 0)
        assertTrue(compareVersions("0.4.0-rc.1", "0.4.0-beta.9") > 0)
        assertTrue(compareVersions("0.4.0-beta", "0.4.0-beta.1") < 0)
        assertTrue(compareVersions("0.4.1-beta.1", "0.4.0") > 0)
    }

    @Test
    fun onlyALaterVersionIsNewer() {
        assertTrue(isNewerVersion("0.4.0", "0.3.1"))
        assertFalse(isNewerVersion("0.3.1", "0.3.1"))
        assertFalse(isNewerVersion("0.3.0", "0.3.1"))
        // A build named with a suffix (staging, a prerelease) is older than the release of its number.
        assertTrue(isNewerVersion("0.4.0", "0.4.0-beta.1"))
    }

    @Test
    fun aNameThatIsNoVersionIsNeverNewer() {
        listOf("", "latest", "v", "0.4.x", "0..4", "0.4.0-", "1.2.3.4.5", "nightly-2026").forEach { name ->
            assertNull(name, parseVersion(name))
            assertFalse(name, isNewerVersion(name, "0.3.1"))
        }
    }

    // ---- The answer of GitHub ----

    private fun release(tag: String = "v0.4.0", url: String? = "https://github.com/jnbp/next-stop/releases/tag/v0.4.0", extra: String = ""): String =
        """{"url":"https://api.github.com/repos/jnbp/next-stop/releases/1","tag_name":"$tag",""" +
            (if (url != null) """"html_url":"$url",""" else "") +
            """"name":"Next Stop 0.4.0","draft":false,"prerelease":false,"body":"Notes",$extra"assets":[{"name":"next-stop-0.4.0.apk"}]}"""

    @Test
    fun theLatestReleaseIsRead() {
        val info = parseLatestRelease(release())
        assertEquals(ReleaseInfo("0.4.0", "v0.4.0", "https://github.com/jnbp/next-stop/releases/tag/v0.4.0"), info)
    }

    @Test
    fun aPageOutsideTheProjectsReleasesIsNeverOpened() {
        val info = parseLatestRelease(release(url = "https://example.org/phish"))
        assertEquals("https://github.com/jnbp/next-stop/releases/tag/v0.4.0", info?.pageUrl)
        assertEquals("https://github.com/jnbp/next-stop/releases/tag/v0.4.0", parseLatestRelease(release(url = null))?.pageUrl)
        // A look-alike repository with the same prefix is not ours either.
        assertEquals("https://github.com/jnbp/next-stop/releases/tag/v0.4.0",
            parseLatestRelease(release(url = "https://github.com/jnbp/next-stop-fork/releases/tag/v0.4.0"))?.pageUrl)
    }

    @Test
    fun draftsPrereleasesAndBrokenAnswersAreNoRelease() {
        assertNull(parseLatestRelease(release().replace("\"draft\":false", "\"draft\":true")))
        assertNull(parseLatestRelease(release().replace("\"prerelease\":false", "\"prerelease\":true")))
        assertNull(parseLatestRelease(release(tag = "nightly")))
        // Build metadata only of the characters semantic versioning allows (the tag can end up in an address).
        assertNull(parseLatestRelease(release(tag = "v0.4.0+a/b?c")))
        assertNull(parseLatestRelease(release(tag = "v0.4.0+")))
        assertNull(parseLatestRelease(release(tag = "v0.4.0-beta+ü")))
        assertEquals("0.4.0+build.7", parseLatestRelease(release(tag = "v0.4.0+build.7"))?.version)
        assertNull(parseLatestRelease("""{"message":"Not Found"}"""))
        assertNull(parseLatestRelease("<html>rate limited</html>"))
        assertNull(parseLatestRelease(""))
    }

    @Test
    fun theCacheFollowsTheAnswer() {
        val old = ReleaseCache("\"abc\"", ReleaseInfo("0.3.1", "v0.3.1", "$RELEASES_PAGE/tag/v0.3.1"))
        val fresh = releaseCacheAfter(200, release(), "\"def\"", old)
        assertEquals(ReleaseCache("\"def\"", ReleaseInfo("0.4.0", "v0.4.0", "$RELEASES_PAGE/tag/v0.4.0")), fresh)
        // 304, the answer to If-None-Match: what was there stays.
        assertEquals(old, releaseCacheAfter(304, null, null, old))
        // No release yet.
        assertEquals(ReleaseCache(null, null), releaseCacheAfter(404, "{}", null, old))
        // Errors and limits: nothing changes (null keeps the cache).
        assertNull(releaseCacheAfter(403, "{}", null, old))
        assertNull(releaseCacheAfter(500, null, null, old))
        assertNull(releaseCacheAfter(200, "not json", "\"x\"", old))
        // A 200 without an ETag keeps none.
        assertNull(releaseCacheAfter(200, release(), " ", old)?.etag)
    }

    // ---- Once a day, and off when switched off ----

    @Test
    fun aCheckIsDueOnceADay() {
        assertTrue(updateCheckDue(true, 0L, now))
        assertFalse(updateCheckDue(true, now - 1_000, now))
        assertFalse(updateCheckDue(true, now - day + 1, now))
        assertTrue(updateCheckDue(true, now - day, now))
        assertTrue(updateCheckDue(true, now - 3 * day, now))
    }

    @Test
    fun aClockSetBackNeverStopsTheChecks() {
        assertTrue(updateCheckDue(true, now + 5 * day, now))
    }

    @Test
    fun switchedOffNothingIsEverDue() {
        assertFalse(updateCheckDue(false, 0L, now))
        assertFalse(updateCheckDue(false, now - 30 * day, now))
        assertFalse(updateCheckDue(false, now + day, now))
    }

    // ---- The notice ----

    @Test
    fun theNoticeComesForANewerVersionUntilItIsPutAway() {
        val latest = ReleaseInfo("0.4.0", "v0.4.0", "$RELEASES_PAGE/tag/v0.4.0")
        assertEquals(latest, noticeFor(latest, "0.3.1", null))
        assertNull(noticeFor(latest, "0.4.0", null))
        assertNull(noticeFor(latest, "0.5.0", null))
        assertNull(noticeFor(null, "0.3.1", null))
        assertNull(noticeFor(latest, "0.3.1", "0.4.0"))
        // Put away for an older version: the next one comes again.
        assertEquals(latest, noticeFor(latest, "0.3.1", "0.3.5"))
    }

    // ---- Play: gentle, once per version ----

    @Test
    fun playAsksOncePerVersionAfterItSettled() {
        assertTrue(playShouldAsk(true, true, 2, 8, 7))
        assertTrue(playShouldAsk(true, true, 10, 8, 0))
        assertFalse("too fresh", playShouldAsk(true, true, 1, 8, 7))
        assertFalse("staleness unknown counts as 0", playShouldAsk(true, true, null, 8, 7))
        assertFalse("asked about this version", playShouldAsk(true, true, 5, 8, 8))
        assertFalse("no update", playShouldAsk(false, true, 5, 8, 7))
        assertFalse("not as a flexible update", playShouldAsk(true, false, 5, 8, 7))
    }

    // ---- The GitHub build stays free of Google Play's libraries ----

    private fun sources(set: String): List<File> {
        val root = listOf("src/$set", "app/src/$set").map(::File).first { it.isDirectory }
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    @Test
    fun onlyThePlayBuildUsesPlaysInAppUpdates() {
        val outside = (sources("main") + sources("github")).filter { "com.google.android.play" in it.readText() }
        assertEquals(emptyList<String>(), outside.map { it.name })
        assertTrue(sources("play").any { "com.google.android.play.core.appupdate" in it.readText() })
        val gradle = listOf("build.gradle.kts", "app/build.gradle.kts").map(::File).first { it.isFile && "productFlavors" in it.readText() }.readText()
        assertTrue(gradle.contains("\"playImplementation\"(libs.play.app.update.ktx)"))
        assertFalse(Regex("""(?<!")implementation\(libs\.play\.app\.update""").containsMatchIn(gradle))
    }

    @Test
    fun theGithubBuildNeverAsksToInstallPackages() {
        val manifests = listOf("src", "app/src").map(::File).first { it.isDirectory }
            .walkTopDown().filter { it.name == "AndroidManifest.xml" }.toList()
        assertTrue(manifests.isNotEmpty())
        manifests.forEach { assertFalse(it.path, "REQUEST_INSTALL_PACKAGES" in it.readText()) }
    }
}
