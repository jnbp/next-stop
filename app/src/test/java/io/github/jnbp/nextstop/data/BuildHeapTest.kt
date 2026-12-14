package io.github.jnbp.nextstop.data

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * rv158: the Kotlin compile of :app ran out of heap in Android Studio with the 2 GB the Kotlin
 * daemon inherited from org.gradle.jvmargs. Both heaps are set in gradle.properties and must not
 * drop below what the module needs again.
 */
class BuildHeapTest {
    private val props: String =
        listOf("../gradle.properties", "gradle.properties").map(::File).first { it.exists() }.readText()

    private fun heapMb(key: String): Int {
        val line = props.lines().firstOrNull { it.trim().startsWith("$key=") } ?: return 0
        val m = Regex("-Xmx(\\d+)([gGmM])").find(line) ?: return 0
        val n = m.groupValues[1].toInt()
        return if (m.groupValues[2].lowercase() == "g") n * 1024 else n
    }

    @Test
    fun kotlinDaemonHasItsOwnHeapOfAtLeastThreeGigabytes() {
        assertTrue("kotlin.daemon.jvmargs needs -Xmx of at least 3g", heapMb("kotlin.daemon.jvmargs") >= 3072)
    }

    @Test
    fun gradleDaemonHeapIsAtLeastThreeGigabytes() {
        assertTrue("org.gradle.jvmargs needs -Xmx of at least 3g", heapMb("org.gradle.jvmargs") >= 3072)
    }
}
