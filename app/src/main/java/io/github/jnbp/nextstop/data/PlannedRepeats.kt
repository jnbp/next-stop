package io.github.jnbp.nextstop.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * rv88plan: the recurring trips (see [PlannedRepeat]), one per route, kept on the device, as a
 * flow for the pages that show them (the saved routes, "Meine Wege"). Whoever changes them calls
 * [io.github.jnbp.nextstop.ui.RepeatPlanner.changed], which plans what is due and the jobs.
 */
object PlannedRepeats {
    private const val PREFS = "planned_repeats"
    private const val KEY = "repeats"
    private val state = MutableStateFlow<List<PlannedRepeat>>(emptyList())
    @Volatile private var loaded = false

    val repeats: StateFlow<List<PlannedRepeat>> get() = state

    // Read, change and store as one: callers run on several threads (app start, jobs, the pages).
    @Synchronized
    fun load(context: Context): List<PlannedRepeat> {
        if (!loaded) {
            val text = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            state.value = plannedRepeatsOf(text)
            loaded = true
        }
        return state.value
    }

    fun find(context: Context, id: String): PlannedRepeat? = load(context).firstOrNull { it.id == id }

    /** Puts [repeat] in place of the one of its route, or adds it. */
    @Synchronized
    fun put(context: Context, repeat: PlannedRepeat) {
        load(context)
        val list = state.value
        store(context, if (list.any { it.id == repeat.id }) list.map { if (it.id == repeat.id) repeat else it } else list + repeat)
    }

    /** The recurring trip [id] as [change] makes it of the one stored now; null where there is none. */
    @Synchronized
    fun update(context: Context, id: String, change: (PlannedRepeat) -> PlannedRepeat): PlannedRepeat? {
        load(context)
        val current = state.value.firstOrNull { it.id == id } ?: return null
        val changed = change(current)
        if (changed != current) store(context, state.value.map { if (it.id == id) changed else it })
        return changed
    }

    @Synchronized
    fun remove(context: Context, id: String) {
        load(context)
        if (state.value.any { it.id == id }) store(context, state.value.filter { it.id != id })
    }

    private fun store(context: Context, repeats: List<PlannedRepeat>) {
        state.value = repeats
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, plannedRepeatsJson(repeats)).apply()
    }
}
