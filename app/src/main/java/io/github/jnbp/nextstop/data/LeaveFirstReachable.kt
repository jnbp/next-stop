package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime

/**
 * Where "Wann los?" starts its list: the index in [leaves] (in the order shown, see
 * catchableLeaves) of the first departure the user can still reach on foot at [now], its time
 * to set off not yet past and the run not cancelled. The missed ones (greyed) stay above it, a
 * scroll up away. -1 when there is none: all missed, cancelled or without a time to set off.
 */
fun firstReachableLeave(leaves: List<LeaveTime>, now: OffsetDateTime): Int =
    leaves.indexOfFirst { leave -> !leave.departure.cancelled && (secondsToLeave(leave, now) ?: -1L) >= 0L }
