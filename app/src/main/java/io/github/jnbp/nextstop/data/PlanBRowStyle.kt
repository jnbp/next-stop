package io.github.jnbp.nextstop.data

/**
 * rv156: the form of a row of Plan B's compact list. B (two lines, the times with a small pill,
 * the lines and the level below) is the form of the app; A (one line), C (small bars on a shared
 * time axis) and D (a table: Ab / An / Linien / Gewinn) exist only to be compared on the device in
 * the debug builds (Settings › Darstellung › "Plan-B-Liste (Test)"). The unpicked ones go later.
 */
enum class PlanBRowStyle { A, B, C, D }

/** The form in use: the stored test choice in a debug build, always [PlanBRowStyle.B] otherwise. */
fun planBRowStyleInUse(debug: Boolean, stored: PlanBRowStyle): PlanBRowStyle = if (debug) stored else PlanBRowStyle.B
