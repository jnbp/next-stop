package io.github.jnbp.nextstop.data

/*
 * Night lines in the line lists of OpenStreetMap (the lines that stop at a stop position, see
 * OsmLine): OSM lists every line that stops there, whatever the hour. With the setting
 * "Nachtlinien nur nachts" (off by default) the map leaves out the night lines ("N9") by day.
 * Only for these OSM lists, never for departures in real time.
 */

// A night line of the VBB and most German networks: "N" and a number ("N9", "N65").
private val NIGHT_LINE = Regex("^N\\d+$")

// The night lines are shown from this hour of the evening until before NIGHT_END_HOUR.
private const val NIGHT_START_HOUR = 22
private const val NIGHT_END_HOUR = 6

/** True for the name of a night line ("N9"), not for "M10", "N" alone or "NE5". */
fun isNightLine(name: String): Boolean = NIGHT_LINE.matches(name.trim())

/** True at the local [hour] (0 to 23) when night lines run: 22:00 to 5:59. */
fun nightLineHour(hour: Int): Boolean = hour >= NIGHT_START_HOUR || hour < NIGHT_END_HOUR

/**
 * The OSM [lines] of a stop position as the map shows them at the local [hour]: all of them,
 * unless [nightOnly] (the setting) is on and it is day, then without the night lines.
 */
fun shownOsmLines(lines: List<OsmLine>, nightOnly: Boolean, hour: Int): List<OsmLine> =
    if (!nightOnly || nightLineHour(hour) || lines.none { isNightLine(it.name) }) lines
    else lines.filter { !isNightLine(it.name) }
