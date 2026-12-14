package io.github.jnbp.nextstop.data

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * rv172: the Play bundle of 0.4.0 failed in the release workflow at lint vital
 * (InvalidFragmentVersionForActivityResult): Google Play's app-update library brings an
 * androidx.fragment older than 1.3, and PlayUpdateChecker registers an Activity Result.
 * The Play build declares androidx.fragment itself, at 1.3 or newer.
 */
class PlayFragmentVersionTest {
    private fun file(path: String): String =
        listOf("../$path", path).map(::File).first { it.exists() }.readText()

    @Test
    fun playBuildDeclaresFragment() {
        val build = file("app/build.gradle.kts")
        assertTrue(
            "app/build.gradle.kts needs \"playImplementation\"(libs.androidx.fragment)",
            build.lines().any { it.trim() == "\"playImplementation\"(libs.androidx.fragment)" },
        )
    }

    @Test
    fun fragmentIsAtLeastOnePointThree() {
        val line = file("gradle/libs.versions.toml").lines().first { it.trim().startsWith("fragment =") }
        val (major, minor) = Regex("\"(\\d+)\\.(\\d+)").find(line)!!.destructured
        assertTrue("fragment must be 1.3 or newer, is $line", major.toInt() > 1 || minor.toInt() >= 3)
    }
}
