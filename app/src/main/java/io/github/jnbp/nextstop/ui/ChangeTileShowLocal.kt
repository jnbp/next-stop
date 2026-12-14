package io.github.jnbp.nextstop.ui

import androidx.compose.runtime.compositionLocalOf
import io.github.jnbp.nextstop.data.ChangeTileShow

/*
 * #243 put the two toggle chips "Anschluss" and "Andere Wege" under a change of the detail page
 * and of the Live-Fahrt (ChangeChips.kt). rv76 replaced them in the Live-Fahrt, rv90 in the
 * detail by Plan B (see PlanBBlock); only what the rows of connection tiles still read is left.
 */

/**
 * Which kinds of tiles a row of connection tiles shows (#257; see ChangeTileShow): both by
 * default. The row keeps the means to let a kind leave softly.
 */
internal val LocalChangeTileShow = compositionLocalOf { ChangeTileShow(connections = true, ways = true) }
