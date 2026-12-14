package io.github.jnbp.nextstop.wear.data

/*
 * How much a departure board of a stop loads (r41wear): the stop's own board shows the next
 * departures of the hour; "Alle Abfahrten" below its rows opens the same board with the full
 * list (more departures over a longer time). Plain Kotlin, tested on the JVM (BoardSpanTest).
 */

/** How many departures a board asks for ([results]), and over how many minutes ([minutes], where the source takes it). */
data class BoardSpan(val results: Int, val minutes: Int)

/** The departures of a stop's own board. */
val STOP_BOARD_SPAN = BoardSpan(results = 12, minutes = 60)

/** The full list of a stop ("Alle Abfahrten"). */
val ALL_DEPARTURES_SPAN = BoardSpan(results = 40, minutes = 180)

/** What a board loads: the full list when it shows [all] departures, else the stop's own board. */
fun boardSpan(all: Boolean): BoardSpan = if (all) ALL_DEPARTURES_SPAN else STOP_BOARD_SPAN

/**
 * Whether a board shows "Alle Abfahrten" below its rows: not on the full list itself, and only
 * once a board is there ([loaded]; also an empty one, the longer time may find some).
 */
fun showsAllDepartures(all: Boolean, loaded: Boolean): Boolean = !all && loaded
