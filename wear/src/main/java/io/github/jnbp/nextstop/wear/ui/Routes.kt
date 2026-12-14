package io.github.jnbp.nextstop.wear.ui

/** The pages of the app (the routes of its navigation, see WearApp); rv117: in a file of their own, as the watch walkthrough names them too. */
object Routes {
    const val START = "start"
    const val NEARBY = "nearby"
    const val DEPARTURES = "departures"

    /**
     * The departures of a stop opened as a favourite of the start page (its route buttons come
     * first): a route of its own, so whether it was opened that way belongs to the page and can
     * not reach a board opened any other way.
     */
    const val FAVORITE_DEPARTURES = "departures-favorite"

    /** "Alle Abfahrten" of a stop's board (r41wear): the same board with the full list of the stop. */
    const val ALL_DEPARTURES = "departures-all"
    const val TRIP = "trip"

    /** "Anschluss" or "Andere Wege" at a change of the overview of a connection (r35wanschluss). */
    const val CHANGE_CHOICE = "change-choice"
    const val ROUTE = "route"
    const val RESULTS = "results"
    const val TILE_TARGET = "tile-target"
    const val MAP = "map"
    const val SETTINGS = "settings"
    const val ALL_RECENT = "all-recent"
    const val ALL_CONTACTS = "all-contacts"

    /** The choice of another start of a route search (r36wear), and its whole lists. */
    const val ROUTE_ORIGIN = "route-origin"
    const val ALL_RECENT_ORIGIN = "all-recent-origin"
    const val ALL_CONTACTS_ORIGIN = "all-contacts-origin"

    /** The overview of one journey of the results before it starts (#175). */
    const val JOURNEY = "journey"

    /** The choice of the accent colour of the watch (r30wear). */
    const val ACCENT = "accent"

    /** Where exactly a departure leaves, on a map (r33wear, see Selection.departure). */
    const val DEPARTURE_SPOT = "departure-spot"

    /** The stops of a departure's run as a list (r33wear, "Linienverlauf"). */
    const val COURSE = "course"

    /** The choice of the destination of the tile "Nach Hause" (r34tiles). */
    const val HOME_TILE_TARGET = "home-tile-target"

    /** The notices on the user's own ways in full, from the tile "Störungen" (r35stoer). */
    const val WAY_NOTICES = "way-notices"
}
