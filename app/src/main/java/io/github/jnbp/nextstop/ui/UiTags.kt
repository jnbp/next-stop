package io.github.jnbp.nextstop.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import io.github.jnbp.nextstop.data.TransferComfort

/**
 * The test tags of the app: the names by which the UI walkthrough (app/src/androidTest, see
 * docs/ui-walkthrough.md) finds a control, whatever the language of the app. They change
 * nothing on screen and nothing a screen reader says. A tag used by the walkthrough is listed
 * here and nowhere else, so a renamed one breaks the build of the test instead of a run.
 */
object UiTags {
    /** rv146: "In Google Maps öffnen" in the menu of a stop. */
    const val STOP_MENU_GOOGLE_MAPS = "ns_stop_menu_google_maps"
    /** rv119: the sheet of a trip shared by another app ("Reise übernehmen"). */
    const val TRIP_IMPORT_SHEET = "ns_trip_import_sheet"
    /** rv119: what was read from the share (from → to, day, times, trains). */
    const val TRIP_IMPORT_RECOGNISED = "ns_trip_import_recognised"
    /** rv119: the card of the connection found for it. */
    const val TRIP_IMPORT_CARD = "ns_trip_import_card"
    /** rv119: the line that says what is going on or why nothing was found. */
    const val TRIP_IMPORT_STATUS = "ns_trip_import_status"
    /** rv119: "Übernehmen" (plans the connection). */
    const val TRIP_IMPORT_TAKE = "ns_trip_import_take"
    /** rv119: "Live-Fahrt starten" (only shortly before or during the trip). */
    const val TRIP_IMPORT_LIVE = "ns_trip_import_live"
    /** rv119: "Andere Verbindung wählen". */
    const val TRIP_IMPORT_OTHER = "ns_trip_import_other"
    const val TRIP_IMPORT_LATER = "ns_trip_import_later"
    const val TRIP_IMPORT_OPEN_PLANNED = "ns_trip_import_open_planned"
    const val TRIP_IMPORT_REPLACE = "ns_trip_import_replace"
    const val TRIP_IMPORT_HINT = "ns_trip_import_hint"
    /** rv119: "Selbst suchen" where nothing was recognised. */
    const val TRIP_IMPORT_MANUAL = "ns_trip_import_manual"
    /** rv119: the one-time tip under the planned trips that trips can be shared into the app. */
    const val TRIP_IMPORT_TIP = "ns_trip_import_tip"
    /** rv119: "Importieren" of the tip: opens the page "Reise importieren". */
    const val TRIP_IMPORT_TIP_OPEN = "ns_trip_import_tip_open"
    /** rv169: "Mehr" of the slim tip: unfolds its sentence and its two buttons. */
    const val TRIP_IMPORT_TIP_MORE = "ns_trip_import_tip_more"
    /** rv119: the round button "Reise importieren" of the search. */
    const val TRIP_IMPORT_SEARCH = "ns_trip_import_search"
    /** rv129share: the row "Reise importieren" under the planned trips of "Meine Wege" (shown also without any). */
    const val TRIP_IMPORT_PLANNED = "ns_trip_import_planned"
    /** rv119: the page "Reise importieren" (a file or a pasted text). */
    const val TRIP_IMPORT_PAGE = "ns_trip_import_page"
    /** rv119: "Datei wählen" of the page. */
    const val TRIP_IMPORT_PICK = "ns_trip_import_pick"
    /** rv119: the field for a pasted text on the page. */
    const val TRIP_IMPORT_TEXT = "ns_trip_import_text"
    /** rv119: "Einfügen" (from the clipboard, on this tap only) of the page. */
    const val TRIP_IMPORT_PASTE = "ns_trip_import_paste"
    /** rv119: "Lesen" of the page: the pasted text into the import. */
    const val TRIP_IMPORT_READ = "ns_trip_import_read"
    /** rv131: the small arrival above the departure of a stop of a course with a long stop ("an 05:00"). */
    const val COURSE_ARRIVAL = "ns_course_arrival"
    const val START_FROM = "ns_start_from"
    /** rv71: the handle at the top edge of a sheet that can be put away (the line route's list of stops). */
    const val SHEET_HANDLE = "ns_sheet_handle"
    /** rv71: the link "Linienverlauf" in the head of an unfolded ride of the journey details. */
    const val RIDE_COURSE_LINK = "ns_ride_course_link"
    /** rv71: the action of the line under "Von" ("Rückgängig" after the start went back to the own position). */
    const val START_NOTICE_ACTION = "ns_start_notice_action"
    /** rv136: the chips of the hint under "Von" ("Start: [stop · 120 m] [Mein Standort] ✕") and its "✕". */
    const val START_HINT_STOP = "ns_start_hint_stop"
    const val START_HINT_HERE = "ns_start_hint_here"
    const val START_HINT_CLOSE = "ns_start_hint_close"
    const val START_TO = "ns_start_to"
    /** rv106: the line under a departures board abroad saying its times are the stop's local time. */
    const val BOARD_ZONE_HINT = "ns_board_zone_hint"
    const val START_SETTINGS = "ns_start_settings"
    const val SEARCH_FIELD = "ns_search_field"
    /** rv109: the search pill of the map tab (docked at the bottom, at the top while a card is open). */
    const val MAP_SEARCH = "ns_map_search"
    /** rv109: the tab "Karte" of the tab bar. */
    const val NAV_MAP = "ns_nav_map"
    /** rv129share: the tab "Meine Wege" of the floating bar. */
    const val NAV_WAYS = "ns_nav_ways"
    const val SEARCH_RESULT = "ns_search_result"
    /** A result of the search that is a stop or station (the others, addresses and places, are [SEARCH_RESULT]). */
    const val SEARCH_RESULT_STOP = "ns_search_result_stop"
    /** rv75: "Keine Treffer" under the search field: the search came back with nothing to show. */
    const val SEARCH_NONE = "ns_search_none"
    const val PLAN_SHOW = "ns_plan_show"
    const val CHART_COLUMN = "ns_chart_column"
    const val CHART_LEVEL_WORD = "ns_chart_level_word"
    /** rv134: the word of a column shown only if you hurry ("jetzt los", "hopp hopp"), the line of such a row of the list, and the setting. */
    const val CHART_HURRY = "ns_chart_hurry"
    const val LIST_HURRY = "ns_list_hurry"
    const val SETTINGS_HURRY = "ns_settings_hurry"
    /** rv87: the outlined pill of "now" at the top of the chart's axis while now lies above the hours shown. */
    const val CHART_NOW_ABOVE = "ns_chart_now_above"
    /** r59: the hint of an earlier start under a chart column, under a row of the list and its link in the details. */
    const val CHART_EARLIER_START = "ns_chart_earlier_start"
    const val LIST_EARLIER_START = "ns_list_earlier_start"
    const val DETAIL_EARLIER_START = "ns_detail_earlier_start"
    const val DETAIL_REPAIR = "ns_detail_repair"
    /** rv62: the quiet line in place of a last walk that only leads into the station. */
    const val JOURNEY_IN_STATION = "ns_journey_in_station"
    const val JOURNEY_DETAIL = "ns_journey_detail"

    /** rv173: the round button on a walk's small map that opens the big map (MapFullScreenButton). */
    const val WALK_MAP_FULL = "ns_walk_map_full"
    /** rv74: the main button of a journey's page: "Start", or "Planen" / "Geplant" far ahead. */
    const val DETAIL_START = "ns_detail_start"
    /** rv74: "Geplante Fahrten im Hintergrund prüfen" in the settings. */
    const val PLANNED_WATCH = "ns_planned_watch"
    /** rv88plan: the card of the next planned trip on the start page (countdown and state), and its "Starten". */
    const val PLANNED_NEXT = "ns_planned_next"
    const val PLANNED_NEXT_START = "ns_planned_next_start"

    /** rv153: the thin edges under the next planned trip on the start page (more are planned). */
    const val PLANNED_STACK = "ns_planned_stack"

    /** rv153: the planned trips on "Meine Wege", grouped by day along a line. */
    const val PLANNED_TIMELINE = "ns_planned_timeline"

    /** rv153: one trip in that line. */
    const val PLANNED_TIMELINE_ROW = "ns_planned_timeline_row"

    /** My routes: the row "N weitere geplant" / "Weniger anzeigen" under the folded planned trips. */
    const val PLANNED_FOLD = "ns_planned_fold"

    /** My routes: the map opened large over the page, and its close button. */
    const val WAYS_MAP_LARGE = "ns_ways_map_large"
    const val WAYS_MAP_LARGE_CLOSE = "ns_ways_map_large_close"

    /** rv88plan: "Wiederholen" of a saved route, its sheet, and the sheet's buttons. */
    const val ROUTE_REPEAT = "ns_route_repeat"
    const val REPEAT_SHEET = "ns_repeat_sheet"
    const val REPEAT_SAVE = "ns_repeat_save"
    const val REPEAT_SKIP = "ns_repeat_skip"
    const val REPEAT_STOP = "ns_repeat_stop"
    const val REPEAT_CANCEL = "ns_repeat_cancel"
    /** rv88plan: the list of recurring trips on "Meine Wege". */
    const val REPEAT_SECTION = "ns_repeat_section"
    /** rv88plan: the menu button of a journey's page, and its entry "Wiederholen" (a planned trip). */
    const val JOURNEY_MORE = "ns_journey_more"
    const val JOURNEY_REPEAT = "ns_journey_repeat"
    /**
     * r64: in the journey details, the head of every ride and what stands between its ends: a
     * listed stop between, the folded count ("5 Zwischenhalte"), the row while they load, the
     * row once they are not available, or that there are none.
     */
    const val RIDE_HEAD = "ns_ride_head"
    const val RIDE_STOP_BETWEEN = "ns_ride_stop_between"
    const val RIDE_STOPS_COUNT = "ns_ride_stops_count"
    const val RIDE_STOPS_LOADING = "ns_ride_stops_loading"
    const val RIDE_STOPS_UNAVAILABLE = "ns_ride_stops_unavailable"
    const val RIDE_STOPS_NONE = "ns_ride_stops_none"
    const val TIMES_LEGEND = "ns_times_legend"
    /** rv110: the folding row of the legend of the times (a button), its unfolded card, and the line of the estimated time in it. */
    const val TIMES_LEGEND_TOGGLE = "ns_times_legend_toggle"
    const val TIMES_LEGEND_CARD = "ns_times_legend_card"
    const val TIMES_LEGEND_ESTIMATED = "ns_times_legend_estimated"
    /** rv111: an estimated time ("~09:20") that opens why it is estimated, the sheet that says it, and its words. */
    const val ESTIMATED_TIME = "ns_estimated_time"
    const val WHY_SHEET = "ns_why_sheet"
    const val WHY_TEXT = "ns_why_text"
    const val FRESHNESS_CHIP = "ns_freshness_chip"
    /** rv76: Plan B under a change of the Live-Fahrt (rv90: and of the journey details): its folding row, an option (a row of the list; rv148: the bars are gone), the filled take button, the link to the sheet, and the sheet. */
    const val PLAN_B_ROW = "ns_plan_b_row"
    const val PLAN_B_OPTION = "ns_plan_b_option"
    const val PLAN_B_TAKE = "ns_plan_b_take"
    const val PLAN_B_ALL = "ns_plan_b_all"
    // rv99: the small chart of Plan B unfolded (variant F, the chart view).
    const val PLAN_B_CHART = "ns_plan_b_chart"
    // rv148: the list of Plan B unfolded (the default of "Plan B anzeigen als"); its rows carry PLAN_B_OPTION.
    const val PLAN_B_LIST = "ns_plan_b_list"
    /** rv151: the entry in the search options that switches the overview between list and chart. */
    const val OVERVIEW_FORM_ENTRY = "ns_overview_form_entry"
    /** rv174: the chip "Optionen" of the search that opens the search options (SearchOptionsChip). */
    const val SEARCH_OPTIONS_CHIP = "ns_search_options_chip"
    const val LIST_LATER = "ns_list_later"
    const val PLAN_B_STAND_IN = "ns_plan_b_stand_in"
    const val PLAN_B_SHEET = "ns_plan_b_sheet"
    /**
     * rv124 (design A): the age of Plan B at the right of its head row, before the arrow, folded
     * and unfolded ("vor 40 s"). rv132: plain text, no button (the refresh mark and its own tap are
     * gone): a tap on the head folds, a long press on the head reloads. Read out with the head
     * ("Stand vor 40 Sekunden", ", lädt" while a search runs), so in the accessibility tree its words
     * are part of [PLAN_B_ROW]; this tag is for Compose tests of the unmerged tree.
     */
    const val PLAN_B_FRESH = "ns_plan_b_fresh"

    // rv81: the suggestion view of a faster way, and correcting the live trip by hand.
    const val SUGGESTION_VIEW = "ns_suggestion_view"
    const val SUGGESTION_CHANGE = "ns_suggestion_change"
    const val SUGGESTION_COMMON = "ns_suggestion_common"
    const val SUGGESTION_TAKE = "ns_suggestion_take"
    const val SUGGESTION_IGNORE = "ns_suggestion_ignore"
    /** rv110: the scrolling list of the Live-Fahrt (calm view and the sheet over the map), where its footer with the legend ends. */
    const val TRIP_LIST = "ns_trip_list"

    /** rv132: the bar of actions at the foot of the Live-Fahrt ("Plan B", "Umstieg", …). */
    const val COMPANION_BAR = "ns_companion_bar"
    /** rv113: the handle of the sheet over the map in the Live-Fahrt; it starts put away, without [TRIP_LIST]. */
    const val TRIP_SHEET_HANDLE = "ns_trip_sheet_handle"
    const val TRIP_PROGRESS_MENU = "ns_trip_progress_menu"
    const val TRIP_PROGRESS_UNPIN = "ns_trip_progress_unpin"
    const val TRIP_PROGRESS_ENTRY = "ns_trip_progress_entry"
    const val TRIP_PROGRESS_CHOICE = "ns_trip_progress_choice"
    const val SOURCE_HINT = "ns_source_hint"
    /** r66: the chip of the time of a search on the page of the connections, and in its sheet the quick choices "Jetzt" and "+1 h". */
    const val TIME_CHIP = "ns_time_chip"
    const val TIME_NOW = "ns_time_now"
    const val TIME_PLUS_HOUR = "ns_time_plus_hour"
    const val SETTINGS_LIST = "ns_settings_list"
    /** rv75: "Auswählen" of the sound of the wake-up alarm (settings, alarms on the way). */
    const val WAKE_SOUND_PICK = "ns_wake_sound_pick"
    const val SETTINGS_ADVANCED = "ns_settings_advanced"
    const val ADVANCED_LIST = "ns_advanced_list"
    const val REGIONS_ENTRY = "ns_regions_entry"
    const val REGIONS_SHEET = "ns_regions_sheet"
    const val REGIONS_HERE = "ns_regions_here"
    const val REGIONS_MANAGER = "ns_regions_manager"
    const val HERE_CARD = "ns_here_card"
    const val HERE_CLOSE = "ns_here_close"
    const val HERE_ALL = "ns_here_all"
    const val REGIONS_SOURCES_LINK = "ns_regions_sources_link"
    /** rv83: the coverage map (setup step and page "Regionen & Daten") and what a tapped area is. */
    const val COVERAGE_MAP = "ns_coverage_map"
    const val COVERAGE_MAP_INFO = "ns_coverage_map_info"

    /** rv105world: "3 von 51 Regionen geladen" in the card of a tapped country of many regions. */
    const val COVERAGE_MAP_AREA_COUNT = "ns_coverage_map_area_count"
    /** rv89: "Ansicht zurücksetzen" over the coverage map once it was moved; the nearest regions with station data where the phone's has none. */
    const val COVERAGE_MAP_RESET = "ns_coverage_map_reset"
    /** rv89 review: "Mit zwei Fingern verschieben" after a drag with one finger on the coverage map. */
    const val COVERAGE_MAP_HINT = "ns_coverage_map_hint"
    const val REGION_NEAREST = "ns_region_nearest"
    /** rv104: what is live in a region ("Echtzeit: Fernverkehr ja · ..."), next to its level word. */
    const val REGION_REALTIME_OFFER = "ns_region_realtime_offer"
    /** rv104: the legend of the marks (yes, partly, no, unknown) at the top of the list of countries. */
    const val REGIONS_LEGEND = "ns_regions_legend"
    /** rv83: the detected region on the page "Regionen & Daten", its level line, and "Selbst auswählen" where none is known. */
    const val REGIONS_DETECTED = "ns_regions_detected"
    const val REGION_LEVEL = "ns_region_level"
    /** rv130: the bar of a region pack that loads (see PackProgressBar). */
    const val PACK_PROGRESS = "ns_pack_progress"
    const val REGION_CHOOSE = "ns_region_choose"
    /** rv83: the quiet link "Alles löschen" under the downloaded regions. */
    const val REGIONS_DELETE_ALL = "ns_regions_delete_all"
    /** rv118map: the search of the countries on the page "Regionen & Daten", its line when nothing is found, and Germany's line "Ganz Deutschland". */
    const val REGIONS_SEARCH = "ns_regions_search"
    const val REGIONS_SEARCH_NONE = "ns_regions_search_none"
    const val REGIONS_GERMANY_WIDE = "ns_regions_germany_wide"
    /** rv95: the two tiles of the setup's question "Verbindungen als Liste oder Diagramm?". */
    const val SETUP_VIEW_CHART = "ns_setup_view_chart"
    const val SETUP_VIEW_LIST = "ns_setup_view_list"
    const val SETUP_QUICK = "ns_setup_quick"
    const val SETUP_NEXT = "ns_setup_next"
    const val SETUP_SKIP = "ns_setup_skip"
    const val SETUP_REGION = "ns_setup_region"
    const val SETUP_REGION_LATER = "ns_setup_region_later"
    const val SETUP_REGION_AUTO = "ns_setup_region_auto"
    const val SETUP_REGION_AUTO_GO = "ns_setup_region_auto_go"
    const val SETUP_REGION_STATUS = "ns_setup_region_status"
    const val SETUP_REGION_QUALITY = "ns_setup_region_quality"
    const val SETUP_REGION_WHAT = "ns_setup_region_what"
    const val SETUP_REGION_WHAT_LIST = "ns_setup_region_what_list"
    const val SETUP_REGION_DONE = "ns_setup_region_done"
    const val SETUP_REGION_GRID = "ns_setup_region_grid"
    const val SETUP_REGION_ALL_COUNTRIES = "ns_setup_region_all_countries"
    const val SETUP_REGION_SHEET = "ns_setup_region_sheet"
    const val SETUP_REGION_SHEET_ALL = "ns_setup_region_sheet_all"
    const val SETUP_REGION_SHEET_DONE = "ns_setup_region_sheet_done"
    const val SETUP_REGION_SHEET_CLOSE = "ns_setup_region_sheet_close"
    const val SETUP_REGION_REMOVE_YES = "ns_setup_region_remove_yes"

    // rv69: the step "Deine Region" once on its own screen after an update (RegionUpgradePage).
    const val REGION_UPGRADE = "ns_region_upgrade"
    const val TIMES_SOURCES = "ns_times_sources"
    const val VERSION = "ns_version"
    /** rv145: the calm notice of a newer version (UpdateNoticeUi) and its two buttons. */
    const val UPDATE_NOTICE = "ns_update_notice"
    const val UPDATE_NOTICE_LATER = "ns_update_notice_later"
    const val UPDATE_NOTICE_ACTION = "ns_update_notice_action"
    /** rv145: the switch "Nach Updates suchen" in "About Next Stop" (GitHub build only). */
    const val SETTINGS_UPDATE_CHECK = "ns_settings_update_check"
    /** rv116: the row "Simulierte Live-Fahrt" of the developer options, its dialog, a scenario in it and its start. */
    const val DEV_SIMULATION = "ns_dev_simulation"
    const val SIM_DIALOG = "ns_sim_dialog"
    const val SIM_SCENARIO = "ns_sim_scenario"
    const val SIM_START = "ns_sim_start"
    /** rv116: the banner "Simulation" of a simulated live trip, and its pause, next event and end. */
    const val SIM_BANNER = "ns_sim_banner"
    const val SIM_PAUSE = "ns_sim_pause"
    const val SIM_NEXT = "ns_sim_next"
    const val SIM_END = "ns_sim_end"
    const val SETTINGS_SEARCH = "ns_settings_search"
    const val SETTINGS_RESULTS = "ns_settings_results"
    const val SETTINGS_HIT = "ns_settings_hit"
    /** r65: the small line under the arrival in the live trip ("laut GPS ca. 17:06", "Fahrplan 17:02"). */
    const val ETA_EXTRA_LINE = "ns_eta_extra_line"
    /** rv139: the line under getting off in the blue box of the live trip ("an 18:42 +9′ · laut GPS ca. 18:39"), see LiveArrivalLine. */
    const val ARRIVAL_LINE = "ns_arrival_line"
    /** r65: "Anschluss neu berechnen (ab ca. 17:06 laut GPS)" in the live trip, and its setting. */
    const val REPLAN_FROM_GPS = "ns_replan_from_gps"
    const val REPLAN_GPS_AUTO = "ns_replan_gps_auto"

    // rv79: what the appointment tile shows on its right: the time to leave, the search, or the way to the connections.
    const val APPOINTMENT_LEAVE = "ns_appointment_leave"
    const val APPOINTMENT_SEARCHING = "ns_appointment_searching"
    const val APPOINTMENT_OPEN = "ns_appointment_open"
    /** rv89: "Nein danke" on the card that asks for the calendar: the card goes for good. */
    const val APPOINTMENT_NO_THANKS = "ns_appointment_no_thanks"

    /** The tag of a transfer level on the level bar: "ns_level_relaxed" up to "ns_level_veryrisky". */
    fun level(level: TransferComfort): String = "ns_level_" + level.name.lowercase()

    /** The tag of a country on the page of the regions, by its code: "ns_region_country_lu". */
    fun regionCountry(code: String): String = "ns_region_country_" + code.lowercase()

    /** The tag of the fold-out of the operators of a country: "ns_region_operators_lu". */
    fun regionOperators(code: String): String = "ns_region_operators_" + code.lowercase()

    /** rv118map: what the fold-out of the operators of a country shows once open: "ns_region_operators_list_de". */
    fun regionOperatorsList(code: String): String = "ns_region_operators_list_" + code.lowercase()

    /** The tag of the line that counts the data sets of a country instead of listing them: "ns_region_datasets_fr". */
    fun regionDatasets(code: String): String = "ns_region_datasets_" + code.lowercase()

    /** The tag of the button that loads the pack of a region: "ns_region_load_luxembourg". */
    fun regionLoad(id: String): String = "ns_region_load_$id"

    /** rv83: a downloaded region in the list of the page "Regionen & Daten", and its "Löschen". */
    fun regionDownloaded(id: String): String = "ns_region_downloaded_$id"

    fun regionDelete(id: String): String = "ns_region_delete_$id"

    /** rv120: the row of the notices of a journey (the warning sign, "1 Hinweis"); a tap unfolds it. */
    const val NOTICE_SUMMARY = "ns_notice_summary"

    /** rv160: the flag of a ride that carries a notice ("⚠ Störung"), and the text it unfolds. */
    const val LEG_NOTICE_FLAG = "ns_leg_notice_flag"
    const val LEG_NOTICE_BODY = "ns_leg_notice_body"

    /** rv120: "Ausblenden" under a notice unfolded (the page of a journey, "Störungen"). */
    const val NOTICE_HIDE = "ns_notice_hide"

    /** rv120: "Ausgeblendet · Rückgängig" right after a notice was hidden. */
    const val NOTICE_UNDO = "ns_notice_undo"

    /** rv120: the quiet line "1 ausgeblendete Meldung" on the page of a journey; a tap unfolds it. */
    const val NOTICES_HIDDEN = "ns_notices_hidden"

    /** rv120: "Wieder anzeigen" under a hidden notice. */
    const val NOTICE_SHOW_AGAIN = "ns_notice_show_again"

    /** rv120: the folded section "Ausgeblendet" at the end of "Störungen". */
    const val DISRUPTIONS_HIDDEN = "ns_disruptions_hidden"

    /** A region to pick on the step "Deine Region" of the setup, by its id. */
    fun setupRegionPick(id: String): String = "ns_setup_region_pick_$id"

    /** rv77: the line of what a region lacks on the page "Regionen". */
    fun regionGap(id: String): String = "ns_region_gap_$id"

    /** A country with several regions on that step, by its code. */
    fun setupRegionCountry(code: String): String = "ns_setup_region_country_" + code.lowercase()

    /** The tag of the header of a category of the settings, by its id: "ns_category_map". */
    fun category(id: String): String = "ns_category_$id"
}

/**
 * Hands the test tags below this node to the accessibility tree as resource ids, which is where
 * a UI test that drives the installed app reads them. Once at the root of the app, and once in
 * every window of its own (a sheet, a dialog) that a test needs to look into.
 */
fun Modifier.uiTagsAsIds(): Modifier = semantics { testTagsAsResourceId = true }
