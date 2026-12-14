package io.github.jnbp.nextstop.wear.walkthrough

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * rv117: the report of the phone's walkthrough (app/src/androidTest), for the watch.
 *
 * What a walkthrough found: its steps with their outcome, the facts they noted and the names of
 * their screenshots. Written again after every step as report.json (for tools) and report.md
 * (to read), so a run that is cut short still leaves all it had done.
 */
internal class WalkReport(private val dir: File, private val title: String = "Watch walkthrough") {
    class Step(val number: Int, val name: String) {
        /** "ok", "failed" or "skipped". */
        var status: String = "ok"
        var message: String? = null
        var millis: Long = 0
        val screenshots = ArrayList<String>()
        val facts = LinkedHashMap<String, Any?>()
    }

    /** About the run as a whole: the device, the app, the time. */
    val info = LinkedHashMap<String, Any?>()
    val steps = ArrayList<Step>()

    val failed: Int get() = steps.count { it.status == "failed" }

    private fun json(value: Any?): Any = when (value) {
        null -> JSONObject.NULL
        is Collection<*> -> JSONArray().also { array -> value.forEach { array.put(json(it)) } }
        is Map<*, *> -> JSONObject().also { map -> value.forEach { (key, inner) -> map.put(key.toString(), json(inner)) } }
        is Number, is Boolean -> value
        else -> value.toString()
    }

    fun write() {
        val root = JSONObject()
        info.forEach { (key, value) -> root.put(key, json(value)) }
        root.put("failedSteps", failed)
        val list = JSONArray()
        steps.forEach { step ->
            list.put(
                JSONObject()
                    .put("number", step.number)
                    .put("name", step.name)
                    .put("status", step.status)
                    .put("message", json(step.message))
                    .put("millis", step.millis)
                    .put("screenshots", json(step.screenshots))
                    .put("facts", json(step.facts)),
            )
        }
        root.put("steps", list)
        File(dir, "report.json").writeText(root.toString(2))

        val text = StringBuilder("# ").append(title).append("\n\n")
        info.forEach { (key, value) -> text.append("- ").append(key).append(": ").append(value).append('\n') }
        text.append("- failedSteps: ").append(failed).append(" of ").append(steps.size).append("\n\n")
        steps.forEach { step ->
            text.append("## ").append(step.number).append(". ").append(step.name).append(": ").append(step.status.uppercase())
                .append(" (").append(step.millis / 1000.0).append(" s)\n\n")
            step.message?.let { text.append("> ").append(it.replace("\n", "\n> ")).append("\n\n") }
            step.facts.forEach { (key, value) -> text.append("- ").append(key).append(": ").append(value).append('\n') }
            if (step.screenshots.isNotEmpty()) text.append("- screenshots: ").append(step.screenshots.joinToString(", ")).append('\n')
            text.append('\n')
        }
        File(dir, "report.md").writeText(text.toString())
    }
}
