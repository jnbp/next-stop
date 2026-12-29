package io.github.jnbp.nextstop.wear.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId

/**
 * rv117: the test tags of the watch app, the names by which its UI walkthrough
 * (wear/src/androidTest, see docs/ui-walkthrough.md) finds a page or a control, whatever the
 * language. They change nothing on screen and nothing a screen reader says. A tag the
 * walkthrough uses is listed here and nowhere else, so a renamed one breaks the build of the
 * test instead of a run. All start with "nsw_" (the phone's with "ns_").
 */
object WatchUiTags {
    /** Every page of the navigation carries "nsw_page_" and its route (see Routes), e.g. "nsw_page_trip". */
    const val PAGE_PREFIX = "nsw_page_"

    /** The pages of the trip's pager: "nsw_trip_action" (the step of now) and "nsw_trip_overview" (the whole connection). */
    const val TRIP_ACTION = "nsw_trip_action"
    const val TRIP_OVERVIEW = "nsw_trip_overview"

    /** "Plan B" at the end of the overview, and its menu over the pages. */
    const val TRIP_PLAN_B = "nsw_trip_plan_b"
    const val TRIP_PLAN_B_MENU = "nsw_trip_plan_b_menu"

    /** rv144watchplanb: the phone's Plan B under the next change of the overview: its folding row, the plan's card, each way's card, a way's page and its buttons. */
    const val TRIP_PLAN_B_ROW = "nsw_trip_plan_b_row"
    const val TRIP_PLAN_B_OWN = "nsw_trip_plan_b_own"
    const val TRIP_PLAN_B_WAY = "nsw_trip_plan_b_way"
    const val TRIP_PLAN_B_DETAIL = "nsw_trip_plan_b_detail"
    const val TRIP_PLAN_B_TAKE = "nsw_trip_plan_b_take"
    const val TRIP_PLAN_B_BACK = "nsw_trip_plan_b_back"

    /** The phone's rescue offer as a card over the pages. */
    const val TRIP_RESCUE = "nsw_trip_rescue"

    /** The start page: the card of the running trip, the planned trip with its countdown, the settings. */
    const val START_TRIP_CARD = "nsw_start_trip_card"
    const val START_PLANNED = "nsw_start_planned"
    const val START_SETTINGS = "nsw_start_settings"

    /** rv190: the header of the nearest station's live departures on the start page (its name, products, distance). */
    const val START_NEARBY_HEADER = "nsw_start_nearby_header"

    /** rv142: the button "Karte" of the start page, and the switch "Karte heller anzeigen" in the settings. */
    const val START_MAP = "nsw_start_map"
    const val START_HOME = "nsw_start_home"
    const val START_FAVORITES = "nsw_start_favorites"
    const val SETTINGS_MAP_BRIGHTEN = "nsw_settings_map_brighten"
    const val SETTINGS_MAP_FADE = "nsw_settings_map_fade"

    /** The two looks of the app at the top of the settings (see Look.kt). */
    const val SETTINGS_LOOK_NEW = "nsw_settings_look_new"
    const val SETTINGS_LOOK_CLASSIC = "nsw_settings_look_classic"

    /** rv188: the chosen stop's name on the map (a tap opens its departures), and the placeholder rows while departures load. */
    const val MAP_STOP_CHOSEN = "nsw_map_stop_chosen"
    const val DEPARTURES_LOADING = "nsw_departures_loading"

    fun page(route: String): String = PAGE_PREFIX + route
}

/** Hands the test tags of what is inside to the accessibility tree as resource ids (see [WatchUiTags]). */
fun Modifier.watchUiTagsAsIds(): Modifier = semantics { testTagsAsResourceId = true }
