package io.github.jnbp.nextstop.data

import java.time.Instant
import java.time.ZoneId

/*
 * Appointments for what is typed in the search: unlike the start card, all of the current day
 * stay findable, also those long over. Pure: the appointments are read elsewhere.
 */

/** The local midnight that began the day of [nowMillis] in [zone]. */
fun startOfDayMillis(nowMillis: Long, zone: ZoneId): Long =
    Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

/**
 * [items] for the search: those not yet begun first, in their order, then those begun
 * since [dayStartMillis], the latest first. Earlier ones are left out.
 */
fun <T> appointmentsForSearch(items: List<T>, nowMillis: Long, dayStartMillis: Long, beginOf: (T) -> Long): List<T> {
    val upcoming = items.filter { beginOf(it) >= nowMillis }
    val past = items.filter { beginOf(it) in dayStartMillis until nowMillis }.sortedByDescending(beginOf)
    return upcoming + past
}
