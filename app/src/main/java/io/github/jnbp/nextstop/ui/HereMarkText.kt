package io.github.jnbp.nextstop.ui

// The text side of the sign of "my position" (see HereMark.kt), free of the interface for its tests.

/**
 * Where the sign goes in [label] for each of [names] that is "my position": in front of the
 * name, searched from where the one before ended ("Von A" has it after "Von "). Sorted; a
 * name that is not in the label gets none.
 */
fun hereMarkOffsets(label: String, names: List<String>): List<Int> {
    val found = mutableListOf<Int>()
    var from = 0
    for (name in names) {
        if (name.isEmpty()) continue
        val at = label.indexOf(name, from)
        if (at < 0) continue
        found.add(at)
        from = at + name.length
    }
    return found
}

/** [label] cut at [offsets] (sorted, see [hereMarkOffsets]): the sign goes between two parts. */
fun hereMarkParts(label: String, offsets: List<Int>): List<String> {
    val parts = mutableListOf<String>()
    var done = 0
    for (at in offsets) {
        parts.add(label.substring(done, at))
        done = at
    }
    parts.add(label.substring(done))
    return parts
}
