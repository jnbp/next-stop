package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime

/**
 * True when the way to an appointment at [begin] can no longer be on time at [now]: the time
 * to leave ([leaveAt], the latest departure there by its start; the start itself while it is
 * not known) has passed. Then the way is searched leaving now and the leave time reads "now";
 * until then (also exactly at [leaveAt]) it is searched to arrive by [begin]. In epoch millis.
 */
fun appointmentLate(begin: Long, leaveAt: Long?, now: Long): Boolean = now > (leaveAt ?: begin)

/** [appointmentLate] for the times of the phone. */
fun appointmentLate(begin: OffsetDateTime, leaveAt: OffsetDateTime?, now: OffsetDateTime): Boolean =
    appointmentLate(begin.toInstant().toEpochMilli(), leaveAt?.toInstant()?.toEpochMilli(), now.toInstant().toEpochMilli())
