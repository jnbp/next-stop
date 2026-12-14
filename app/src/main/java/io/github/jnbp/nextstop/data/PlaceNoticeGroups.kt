package io.github.jnbp.nextstop.data

/*
 * One disruption near several watched places is one notification. The watch looks at each
 * place on its own (and remembers per place what it told, see rememberNotices), so the same
 * notice ("U9: Kein Halt: …") near home, work and a saved place came three times, once per
 * place. Here the new notices of all places of one run are put together by their text: the
 * notices near the same places go into one notification that names those places together.
 * rv73: the watched routes join in the same way (their [PlaceNotices.key] is the route's id),
 * so a notice on a route and near a place, or on several routes, is one notification as well.
 */

/** New notices of one watched place: its [key] (see placeDisruptionKey), its [name] and the [notices]. */
data class PlaceNotices<T>(val key: String, val name: String, val notices: List<T>)

/** Notices told together: those near exactly the places [names] (keys [keys]), each text once. */
data class PlaceNoticeGroup<T>(val keys: List<String>, val names: List<String>, val notices: List<T>)

/**
 * [found] grouped for the notifications: each notice by its text ([text]) once, in a group
 * with all other notices near exactly the same places; groups in the order their first notice
 * came, the places in the order of [found]. A place without new notices is in no group.
 */
fun <T> groupPlaceNotices(found: List<PlaceNotices<T>>, text: (T) -> String): List<PlaceNoticeGroup<T>> {
    // Per text: its first notice and the places (by index in found) it is near.
    val first = LinkedHashMap<String, T>()
    val near = HashMap<String, java.util.TreeSet<Int>>()
    found.forEachIndexed { index, place ->
        place.notices.forEach { notice ->
            val key = text(notice)
            first.putIfAbsent(key, notice)
            near.getOrPut(key) { java.util.TreeSet() }.add(index)
        }
    }
    val groups = LinkedHashMap<List<Int>, MutableList<T>>()
    first.forEach { (key, notice) -> groups.getOrPut(near.getValue(key).toList()) { mutableListOf() }.add(notice) }
    return groups.map { (places, notices) ->
        PlaceNoticeGroup(places.map { found[it].key }, places.map { found[it].name }, notices)
    }
}

/**
 * The places of a notification as one phrase: "A", "A und B", "A, B und C" ([and] is the word
 * between the last two); null from [MAX_NAMED_PLACES] + 1 places on, where the count says it.
 */
fun namedPlaces(names: List<String>, and: String): String? = when {
    names.isEmpty() || names.size > MAX_NAMED_PLACES -> null
    names.size == 1 -> names[0]
    else -> names.dropLast(1).joinToString(", ") + " " + and + " " + names.last()
}

/** The most places a notification names; more are counted ("an 4 gemerkten Orten"). */
const val MAX_NAMED_PLACES = 3

/** Whose notices one notification tells (see [noticeScope]). */
enum class NoticeScope { Route, Places, Mixed }

/**
 * Whose notices [group] tells, [isRoute] naming the keys of watched routes: one route alone
 * (its notification as always), places only (as before), or routes with others (rv73).
 */
fun noticeScope(group: PlaceNoticeGroup<*>, isRoute: (String) -> Boolean): NoticeScope {
    val routes = group.keys.count(isRoute)
    return when {
        routes == 0 -> NoticeScope.Places
        routes == 1 && group.keys.size == 1 -> NoticeScope.Route
        else -> NoticeScope.Mixed
    }
}

/**
 * The routes of [cancelled] (keys) that still need a notification of their own after [groups]
 * to say a journey on them is cancelled: those whose new notices all went into notifications
 * shared with other routes or places, or that had none.
 */
fun cancelledLeft(groups: List<PlaceNoticeGroup<*>>, cancelled: List<String>): List<String> =
    cancelled.filter { key -> groups.none { it.keys == listOf(key) } }
