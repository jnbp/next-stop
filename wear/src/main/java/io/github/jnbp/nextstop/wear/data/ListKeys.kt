package io.github.jnbp.nextstop.wear.data

/**
 * Keys for the items of a list from their [bases] (r32wear): each base as it is, a second one
 * alike numbered ("base#1"), so no key is used twice (a lazy list throws on a key used twice)
 * and an item keeps its key while the ones above it come and go.
 */
fun uniqueKeys(bases: List<String>): List<String> {
    val seen = HashMap<String, Int>()
    return bases.map { base ->
        val n = seen[base] ?: 0
        seen[base] = n + 1
        if (n == 0) base else "$base#$n"
    }
}
