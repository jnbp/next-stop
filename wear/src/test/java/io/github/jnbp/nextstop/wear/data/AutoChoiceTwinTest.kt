package io.github.jnbp.nextstop.wear.data

import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/*
 * The phone's choice (app/.../data/AutoChoice.kt) and its twin on the watch
 * (wear/.../data/AutoChoice.kt) decide alike: both run the same cases from the same fixture
 * (src/test/resources/auto-choice-twin-cases.txt in app and in wear), and where both modules
 * are at hand the two sources and the two fixtures must not differ. This file is the same in
 * app and wear but for its package: keep it so.
 */
class AutoChoiceTwinTest {
    @Test
    fun `every case of the fixture is decided as written`() {
        val cases = parseCases(fixture())
        assertTrue("the fixture has cases", cases.size >= 15)
        for (case in cases) assertEquals(case.name, case.expected, shown(decideAuto(case.inputs, case.skip)))
    }

    @Test
    fun `the twins and their fixtures are the same where both modules are at hand`() {
        val root = repoRoot() ?: return
        val phone = File(root, "app/src/main/java/io/github/jnbp/nextstop/data/AutoChoice.kt")
        val watch = File(root, "wear/src/main/java/io/github/jnbp/nextstop/wear/data/AutoChoice.kt")
        assertEquals("AutoChoice.kt of the watch is the phone's but for its package", body(phone.readText()), body(watch.readText()))
        val phoneCases = File(root, "app/src/test/resources/$FIXTURE")
        val watchCases = File(root, "wear/src/test/resources/$FIXTURE")
        assertEquals("the fixtures of the twins", phoneCases.readText(), watchCases.readText())
    }

    private class Case(val name: String, val inputs: AutoInputs, val skip: Set<AutoKind>, val expected: String)

    private val zone: ZoneId = ZoneId.of("Europe/Berlin")

    private fun shown(decision: AutoDecision): String =
        decision.kind.name + (decision.routeKey?.let { ":$it" } ?: "") + (if (decision.soon) ":soon" else "")

    private fun time(text: String): Long = LocalDateTime.parse(text.trim()).atZone(zone).toInstant().toEpochMilli()

    private fun point(lat: String, lon: String) = AutoPoint(lat.trim().toDouble(), lon.trim().toDouble())

    /**
     * One case per line, fields "key=value" separated by ";": case (its name), now, trip=true,
     * appt=begin[,leave], home=lat,lon, work=lat,lon, pos=lat,lon,ageMinutes[,accuracy],
     * stop=name,lat,lon or stop=name,-,-,metres, use=key,lat,lon,time[,endLat,endLon] (repeated),
     * saved=key[,lat,lon] (repeated), skip=Kind|Kind, expect=Kind[:routeKey][:soon]. Times are
     * local times of Europe/Berlin; "#" starts a comment line.
     */
    private fun parseCases(text: String): List<Case> = text.lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .map { line ->
            var name = ""
            var now = 0L
            var trip = false
            var appointment: AutoAppointment? = null
            var home: AutoPoint? = null
            var work: AutoPoint? = null
            var position: Triple<AutoPoint, Long, Float?>? = null
            var stop: AutoStop? = null
            val uses = ArrayList<AutoRouteUse>()
            val saved = ArrayList<AutoSavedRoute>()
            var skip = emptySet<AutoKind>()
            var expected = ""
            for (field in line.split(";")) {
                val key = field.substringBefore("=").trim()
                val value = field.substringAfter("=").trim()
                val parts = value.split(",").map { it.trim() }
                when (key) {
                    "case" -> name = value
                    "now" -> now = time(value)
                    "trip" -> trip = value == "true"
                    "appt" -> appointment = AutoAppointment(time(parts[0]), parts.getOrNull(1)?.let { time(it) })
                    "home" -> home = point(parts[0], parts[1])
                    "work" -> work = point(parts[0], parts[1])
                    "pos" -> position = Triple(point(parts[0], parts[1]), parts[2].toLong(), parts.getOrNull(3)?.toFloat())
                    "stop" -> stop = AutoStop(
                        parts[0],
                        if (parts[1] == "-") null else point(parts[1], parts[2]),
                        parts.getOrNull(3)?.toInt(),
                    )
                    "use" -> uses += AutoRouteUse(
                        parts[0],
                        point(parts[1], parts[2]),
                        time(parts[3]),
                        if (parts.size >= 6) point(parts[4], parts[5]) else null,
                    )
                    "saved" -> saved += AutoSavedRoute(parts[0], if (parts.size >= 3) point(parts[1], parts[2]) else null)
                    "skip" -> skip = value.split("|").map { AutoKind.valueOf(it.trim()) }.toSet()
                    "expect" -> expected = value
                    else -> throw IllegalArgumentException("unknown field $key in: $line")
                }
            }
            val at = position?.let { AutoPosition(it.first, now - it.second * 60_000L, it.third) }
            Case(name, AutoInputs(now, zone, trip, appointment, home, work, at, stop, uses, saved), skip, expected)
        }

    /** The fixture: from the class path (Gradle), else from the module or the repository folder. */
    private fun fixture(): String {
        javaClass.classLoader?.getResourceAsStream(FIXTURE)?.use { return it.readBytes().toString(Charsets.UTF_8) }
        val root = repoRoot()
        val candidates = listOfNotNull(
            File("src/test/resources/$FIXTURE"),
            root?.let { File(it, "app/src/test/resources/$FIXTURE") },
            root?.let { File(it, "wear/src/test/resources/$FIXTURE") },
        )
        val file = candidates.firstOrNull { it.isFile } ?: throw AssertionError("$FIXTURE not found")
        return file.readText()
    }

    /** The folder with both app/src and wear/src, from the working folder up; null where there is none. */
    private fun repoRoot(): File? {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "app/src").isDirectory && File(dir, "wear/src").isDirectory) return dir
            dir = dir.parentFile
        }
        return null
    }

    /** A source without its package line and the twin's note, from its first import on. */
    private fun body(source: String): String = source.lines()
        .filterNot { it.startsWith("package ") || it.startsWith("// Twin of ") || it.startsWith("// tile and complication decide exactly") }
        .joinToString("\n")
        .trim()

    private companion object {
        const val FIXTURE = "auto-choice-twin-cases.txt"
    }
}
