package io.github.jnbp.nextstop.ui

import androidx.annotation.StringRes
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.OverlayKind
import io.github.jnbp.nextstop.data.OverlaySource

/*
 * The index of the settings for their search (see SettingsSearch.kt): one entry per row of the
 * settings page, of the page "Advanced" and of the sheet of the regions.
 *
 * The rows themselves are Compose calls spread over many files; nothing here draws them. An
 * entry names the strings its row already uses for its title and its explaining line (nothing
 * is written twice: the search reads both languages from the resources), adds keywords nobody
 * would find in those, says where the row lives and when it exists at all. The row is found
 * again on the page by its title (Modifier.settingAnchor, which every row has).
 *
 * SettingsIndexTest reads this file and the sources of the rows as text: a row of the settings
 * without an entry here, an entry whose strings are missing in a language, an entry whose row
 * is gone and a row without an anchor all fail the test. A new row therefore gets one line
 * here, in the block of its place and group, written as a call of `row` with its title, its text and
 * its keywords.
 */

/** Where a row of the settings lives: a folding category, the page itself, "Advanced" or a sheet on it. */
internal enum class SettingPlace(val category: String?, val title: Int, val advanced: Boolean = false) {
    PAGE(null, R.string.settings),
    APPEARANCE(SettingsCategoryId.APPEARANCE, R.string.settings_group_appearance),
    BATTERY(SettingsCategoryId.BATTERY, R.string.settings_group_battery),
    MAP(SettingsCategoryId.MAP, R.string.settings_group_map),
    CONNECTIONS(SettingsCategoryId.CONNECTIONS, R.string.settings_group_connections),
    ON_THE_WAY(SettingsCategoryId.ON_THE_WAY, R.string.settings_group_on_the_way),
    START(SettingsCategoryId.START, R.string.settings_group_start),
    WATCH(SettingsCategoryId.WATCH, R.string.watch_group),
    ACCESSIBILITY(SettingsCategoryId.ACCESSIBILITY, R.string.settings_group_accessibility),
    LIVE_LINK(SettingsCategoryId.LIVE_LINK, R.string.settings_live_link),
    ABOUT(SettingsCategoryId.ABOUT, R.string.about_title),
    ADVANCED(null, R.string.settings_advanced, advanced = true),

    /** The sheet "Regionen & Daten", opened from its row on the page itself (rv83; on "Advanced" before). */
    REGIONS(null, R.string.rv83_regions_entry),
}

/** What decides whether a row exists right now; read when a search starts (see settingsShownNow). */
internal class SettingsShown(
    /** The developer options are unlocked. */
    val developer: Boolean = false,
    /** The downloadable regions are switched on (a developer option for now). */
    val regions: Boolean = false,
    /** This build includes public-transport-enabler. */
    val pte: Boolean = false,
    /** This build asks the VBB's demo system and an access id is there. */
    val vbbTest: Boolean = false,
    /** Android 16 or newer: the look of the notification can be chosen. */
    val notificationLook: Boolean = false,
    /** rv145: the GitHub build, which has the switch "Nach Updates suchen" (StoreBuild.UPDATE_SETTING). */
    val updateCheck: Boolean = false,
    /** rv187: the Play build, which has "Open in the Play Store on the watch" (watchPlayOffered). */
    val playOnWatch: Boolean = false,
)

/**
 * One row of the settings as the search knows it: its [title] and explaining [text] as string
 * resources (0: none; [literal] instead of a title for names that are no resources), its
 * [keywords] in both languages, its [place] and the label of its [group] there (0: none), the
 * row it only shows [under] (0: always there; a switch or a choice that reveals it), and
 * whether it is [shown] at all right now. [isCategory]: the header of a category itself.
 */
internal class SettingEntry(
    val title: Int,
    val text: Int,
    val keywords: String,
    val place: SettingPlace,
    val group: Int,
    val under: Int,
    val shown: (SettingsShown) -> Boolean,
    val literal: String? = null,
    val isCategory: Boolean = false,
)

private val ALWAYS: (SettingsShown) -> Boolean = { true }

/** Collects the entries block by block, so a line of the index is short. */
internal class SettingsIndexBuilder {
    val entries = ArrayList<SettingEntry>()
    private var place = SettingPlace.PAGE
    private var group = 0
    private var shown = ALWAYS

    /** The rows of [where]; with [keywords] the category itself is found too (its header). */
    fun place(where: SettingPlace, keywords: String? = null, rows: SettingsIndexBuilder.() -> Unit) {
        place = where
        group = 0
        shown = ALWAYS
        if (keywords != null) entries += SettingEntry(where.title, 0, keywords, where, 0, 0, ALWAYS, isCategory = true)
        rows()
    }

    /** The rows under the group label [label] (0: without a label), all of them only while [whenShown]. */
    fun group(@StringRes label: Int, whenShown: (SettingsShown) -> Boolean = ALWAYS, rows: SettingsIndexBuilder.() -> Unit) {
        group = label
        shown = whenShown
        rows()
        group = 0
        shown = ALWAYS
    }

    fun row(
        @StringRes title: Int,
        @StringRes text: Int,
        keywords: String,
        @StringRes under: Int = 0,
        whenShown: ((SettingsShown) -> Boolean)? = null,
    ) {
        val outer = shown
        val both = if (whenShown == null) outer else { now: SettingsShown -> outer(now) && whenShown(now) }
        entries += SettingEntry(title, text, keywords, place, group, under, both)
    }

    /** A row whose name is not a string resource (the name of a data source). */
    fun named(name: String, keywords: String, whenShown: (SettingsShown) -> Boolean = ALWAYS) {
        val outer = shown
        entries += SettingEntry(0, 0, keywords, place, group, 0, { outer(it) && whenShown(it) }, literal = name)
    }
}

/** Every row of the settings, in the order of the pages. */
internal val SETTINGS_INDEX: List<SettingEntry> by lazy {
    SettingsIndexBuilder().apply {
        place(SettingPlace.PAGE) {
            row(R.string.setup_restart_title, R.string.setup_restart_short, "einrichtung assistent setup wizard onboarding neu starten erste schritte")
        }
        place(SettingPlace.APPEARANCE, "aussehen look design theme farbe colour color optik") {
            row(R.string.color_title, R.string.color_text, "farbe farben color colour theme design material you akzent blau dynamisch")
            row(R.string.accent_title, 0, "akzentfarbe accent farbe color colour eigene custom farbton", under = R.string.color_title)
            row(R.string.dark_title, R.string.dark_text, "dunkel dark nacht night nachtmodus dunkelmodus dark mode hell light theme design farbe schwarz")
            row(R.string.delay_display_title, R.string.delay_display_text, "verspätung delay minuten uhrzeit plus pünktlich anzeige")
            row(R.string.widget_colors_title, R.string.widget_colors_text, "widget startbildschirm home screen farbe color colour kachel")
            group(R.string.settings_group_comfort) {
                row(R.string.haptics_title, R.string.haptics_text, "haptik vibration vibrieren haptic feedback tick fühlen")
                row(R.string.sun_side_switch, R.string.sun_side_setting_text, "sonne sun schatten shade sitzplatz seat seite fenster blenden")
            }
            // rv179: "Hinweise zur Fahrt".
            group(R.string.rv179_ride_hints_title) {
                row(R.string.rv179_ride_hint_occupancy, R.string.rv179_ride_hint_occupancy_text, "auslastung voll leer occupancy crowded full busy hinweise fahrt ride hints")
                row(R.string.rv179_ride_hint_bikes, R.string.rv179_ride_hint_bikes_text, "fahrrad rad bike bicycle fahrradmitnahme mitnahme hinweise fahrt ride hints")
                row(R.string.rv179_ride_hint_step_free, R.string.rv179_ride_hint_step_free_text, "stufenfrei barrierefrei rollstuhl wheelchair step-free step free niederflur einstieg hinweise fahrt ride hints")
            }
            row(R.string.r6d_detail_style_title, R.string.r6d_detail_style_text, "details verbindung detail ansicht zeitleiste timeline klassisch classic stil style")
            row(R.string.companion_layout_title, R.string.companion_layout_text, "live fahrt begleiter companion ansicht layout karte map ruhig calm klassisch classic")
            row(R.string.connection_choice_title, R.string.connection_choice_text, "anschluss umstieg unterwegs wählen connection picker change transfer live fahrt plan b eingeklappt ausgeklappt folded unfolded")
            row(R.string.rv148_plan_b_view_title, R.string.rv148_plan_b_view_text, "plan b anzeigen als ansicht liste grafik chart list view andere wege umstieg alternative show as")
            row(R.string.r6s2_walk_maps_title, R.string.r6s2_walk_maps_text, "minikarte fußweg laufen walk map karte umstieg weg zu fuß")
        }
        place(SettingPlace.BATTERY, "akku battery strom energie power sparen saver") {
            row(R.string.battery_saver_title, R.string.battery_saver_text, "akku battery batterie strom energie power sparen saver energiesparen energiesparmodus sparmodus stromsparmodus low power")
        }
        place(SettingPlace.MAP, "karte map stadtplan plan") {
            row(R.string.map_style_title, R.string.map_style_text, "karte map stil style hell bunt dunkel 3d fjord dark light colourful kartenfarbe")
            row(R.string.map_vehicles_title, 0, "karte map fahrzeuge vehicles busse bahnen züge live position echtzeit bewegung")
            row(R.string.vehicle_direction_title, R.string.vehicle_direction_text, "karte map fahrtrichtung richtung direction pfeil arrow fahrzeug vehicle")
            row(R.string.start_vehicles_title, R.string.start_vehicles_text, "karte map fahrzeuge vehicles startseite start page live")
            row(R.string.station_details_title, R.string.station_details_text, "karte map haltepositionen gleise bahnsteig platform steig position stop")
            row(R.string.r35_night_lines_title, R.string.r35_night_lines_text, "karte map nachtlinien nacht night lines nachtbus nachtverkehr")
            row(R.string.entrance_mode_title, R.string.entrance_mode_text, "karte map eingang ausgang entrance exit aufzug lift elevator rolltreppe escalator zugang")
            row(R.string.stop_names_title, R.string.stop_names_text, "karte map haltestellen namen stops names grün green beschriftung label")
            row(R.string.map_notices_title, R.string.map_notices_text, "karte map störung störungen disruption baustelle meldung ausfall sperrung")
            row(R.string.vehicle_hint_setting_title, R.string.vehicle_hint_setting_text, "karte map hinweis hint fahrzeugposition geschätzt estimated genauigkeit")
            row(R.string.fit_line_title, R.string.fit_line_text, "karte map linie weg route fahrzeug vehicle zoom linienweg verlauf")
            row(R.string.approach_setting_title, R.string.approach_setting_text, "karte map spätere fahrzeuge later vehicles anfahrt approach nächste")
        }
        place(SettingPlace.CONNECTIONS, "verbindungen umstiege connections changes suche search route diagramm chart") {
            row(R.string.comfort_choice_title, R.string.comfort_choice_text, "umstieg umsteigen umsteigezeit umstiegszeit transfer change puffer buffer stufe level relaxed normal knapp sprint bequem comfort")
            row(R.string.r35rx_title, 0, "puffer buffer umstieg umsteigen umsteigezeit umstiegszeit transfer change relaxed entspannt minuten zeit reserve", under = R.string.comfort_choice_title)
            row(R.string.products_title, R.string.products_text, "verkehrsmittel produkte products bus tram straßenbahn u-bahn s-bahn regionalbahn fernverkehr ice fähre ferry means transport")
            row(R.string.skip_plan_title, R.string.skip_plan_text, "routenkarte route map plan überspringen skip direkt karte")
            row(R.string.view_title, R.string.view_text, "ansicht view diagramm chart liste list grafik darstellung verbindungen")
            row(R.string.connections_full_title, R.string.connections_full_text, "vollbild full screen fullscreen diagramm chart groß")
            row(R.string.chart_change_stops_title, R.string.chart_change_stops_text, "diagramm chart grafik umstieg umstiegshaltestelle change stop name")
            row(R.string.chart_short_legs_title, R.string.chart_short_legs_text, "diagramm chart grafik kurze abschnitte short legs breite linie")
            row(R.string.r43o_missed_title, R.string.r43o_missed_text, "diagramm chart verpasst missed vergangen abgefahren weg")
            row(R.string.rv134_hurry_title, R.string.rv134_hurry_off_text, "frühere earlier verbindungen connections beeilen hurry rennen run sprint knapp jetzt now losgehen leave minuten minutes")
            row(R.string.r44_fold_title, R.string.r44_fold_text, "diagramm chart gleiche wege zusammenfassen combine same ways falten fold spalten doppelt gruppieren")
            row(R.string.history_clear_title, R.string.history_clear_text, "verlauf history suchverlauf löschen clear delete letzte suchen datenschutz privacy")
            group(R.string.settings_ticket) {
                row(R.string.local_only_title, R.string.local_only_text, "deutschlandticket d-ticket 49 58 euro nahverkehr regional local ticket fahrschein fernverkehr ice ic")
                row(R.string.bike_title, R.string.bike_text, "fahrrad rad bike bicycle mitnahme fahrradmitnahme")
                row(R.string.bike_combo_title, R.string.bike_combo_text, "fahrrad rad bike bicycle kombi combo radeln bike and ride")
                row(R.string.bike_speed_title, R.string.bike_speed_text, "fahrrad rad bike tempo geschwindigkeit speed pace kmh km/h", under = R.string.bike_combo_title)
            }
        }
        place(SettingPlace.ON_THE_WAY, "unterwegs benachrichtigungen notifications live fahrt begleiter companion push") {
            row(R.string.boarding_hints_title, R.string.boarding_hints_text, "einstieg einsteigen boarding wagen tür door position vorne hinten mitte bahnsteig")
            row(R.string.companion_location_title, R.string.companion_location_text, "standort location gps position ortung live fahrt begleiter companion datenschutz privacy")
            row(R.string.r65_replan_auto_title, R.string.r65_replan_auto_text, "gps anschluss connection neu berechnen recalculate replan verspätung delay live fahrt umstieg change automatisch automatic")
            row(R.string.r6_handoff_setting_title, R.string.r6_handoff_setting_text, "google maps navigation übergabe handoff fußweg letzter weg karten app")
            group(R.string.setup_notifications_title) {
                row(R.string.alight_reminders_title, R.string.alight_reminders_text, "benachrichtigung notification push erinnerung reminder aussteigen get off alight ausstieg wecker")
                row(R.string.shortcut_alert, R.string.shortcut_alert_text, "benachrichtigung notification push abkürzung shortcut schneller faster alternative alarm früher ankommen")
                row(R.string.shortcut_minutes_title, R.string.shortcut_minutes_text, "abkürzung shortcut minuten minutes schwelle ersparnis", under = R.string.shortcut_alert)
                row(R.string.shortcut_same_comfort, R.string.shortcut_same_comfort_text, "abkürzung shortcut bequem comfort umstieg alternative stufe", under = R.string.shortcut_alert)
                row(R.string.shortcut_quiet_start, R.string.shortcut_quiet_start_text, "abkürzung shortcut ruhe quiet start stumm", under = R.string.shortcut_alert)
                AppChannel.entries.forEach { channel ->
                    row(channel.title, R.string.channel_sound_vibration, "benachrichtigung notification push kanal channel ton sound klang vibration lautlos stumm klingelton")
                }
            }
            group(R.string.settings_group_trip_alarms) {
                row(R.string.wake_alarm_title, R.string.wake_alarm_text, "wecker alarm aufwachen wake schlafen sleep einschlafen aussteigen klingeln")
                row(R.string.wake_alarm_minutes_title, R.string.wake_alarm_minutes_text, "wecker alarm aufwachen wake minuten minutes vorher", under = R.string.wake_alarm_title)
                row(R.string.wake_sound_title, R.string.wake_sound_text, "wecker alarm aufwachen wake ton sound klingelton weckton ringtone lautlos vibration", under = R.string.wake_alarm_title)
                row(R.string.platform_alerts_title, R.string.platform_alerts_text, "gleis gleiswechsel bahnsteig platform track change benachrichtigung notification push")
                row(R.string.planned_lead_title, R.string.planned_lead_text, "geplant planned fahrt trip erinnerung reminder vorlauf losgehen benachrichtigung notification")
                row(R.string.rv74_watch_title, R.string.rv74_watch_text, "geplant planned fahrt trip hintergrund background prüfen check verspätung delay ausfall cancelled plan b news benachrichtigung notification")
            }
            row(R.string.notification_look_title, R.string.notification_look_text, "benachrichtigung notification live update fortschritt progress aussehen look android 16", whenShown = { it.notificationLook })
            group(R.string.dwatch_group_title) {
                row(R.string.dwatch_what, 0, "störung störungen disruption wächter watch wege routes linien lines benachrichtigung notification push meldung ausfall")
                row(R.string.dwatch_places_title, R.string.dwatch_places_text, "störung disruption orte places favoriten zuhause arbeit home work benachrichtigung push")
                row(R.string.dwatch_radius_title, R.string.dwatch_radius_text, "störung disruption umkreis radius entfernung meter distance")
                row(R.string.dwatch_period_title, R.string.r4_dwatch_period_text, "störung disruption unterwegs prüfen check intervall minuten hintergrund background akku battery")
                row(R.string.dwatch_times_title, R.string.disruption_check_text, "störung disruption uhrzeit zeiten times morgens täglich daily prüfen check benachrichtigung push")
            }
            group(R.string.r6_stats_group) {
                row(R.string.r6_stats_reset_title, R.string.r6_stats_reset_text, "statistik statistics zurücksetzen reset löschen delete fahrten trips meine wege verlauf datenschutz")
            }
        }
        place(SettingPlace.START, "startseite start page home anfang startbildschirm") {
            row(R.string.start_layout_title, R.string.start_layout_text, "startseite start page layout aufbau klassisch classic blatt sheet karte")
            row(R.string.start_cards_title, R.string.start_cards_text, "startseite start page karten cards kacheln favoriten wege")
            row(R.string.start_departures_title, R.string.start_departures_text, "startseite start page abfahrten departures abfahrtsmonitor abfahrtstafel in der nähe nearby standort haltestelle")
            row(R.string.start_calendar_title, R.string.start_calendar_text, "startseite start page kalender calendar termin appointment event")
            row(R.string.appointments_after_title, R.string.appointments_after_text, "kalender calendar termin appointment begonnen laufend nach beginn", under = R.string.start_calendar_title)
            row(R.string.rv170_calendars_title, R.string.rv170_calendars_text, "kalender calendar termin appointment geteilt shared eigene own konto account", under = R.string.start_calendar_title)
            row(R.string.start_map_title, R.string.start_map_text, "startseite start page karte map")
            row(R.string.nearby_radius_title, R.string.nearby_radius_text, "umkreis radius in der nähe nearby entfernung meter distance haltestellen")
            row(R.string.r30tune_start_from_title, R.string.r30tune_start_from_text, "von from start standort location leer letzter abfahrtsort")
            row(R.string.rv71_start_open_title, R.string.rv71_start_open_text, "von from start startort öffnen open zurücksetzen reset standort location behalten keep klug smart")
            row(R.string.rv71_start_far_title, R.string.rv71_start_far_text, "von from start hinweis hint halt stop weit far nehmen")
            row(R.string.r40ui_preselect_stop_title, R.string.r40ui_preselect_stop_text, "haltestelle stop vorauswählen preselect öffnen nächste nearest standort")
        }
        place(SettingPlace.WATCH, "uhr watch wear os smartwatch pixel watch galaxy watch armbanduhr") {
            row(R.string.r60_watch_status, 0, "uhr watch wear verbunden connected verbinden connect koppeln pair verbindung status app installieren install")
            row(R.string.rv187_watch_play_title, R.string.rv187_watch_play_text, "uhr watch wear play store google play aktualisieren update neu installieren reinstall eintrag listing", whenShown = { it.playOnWatch })
            row(R.string.watch_live_departures_title, R.string.watch_live_departures_text, "uhr watch wear abfahrten departures live startseite echtzeit")
            row(R.string.watch_animations_title, R.string.watch_animations_text, "uhr watch wear animation bewegung motion akku battery")
            row(R.string.watch_map_style_title, R.string.watch_map_style_text, "uhr watch wear karte map stil style dunkel dark hell")
            row(R.string.watch_tile_title, R.string.watch_tile_text, "uhr watch wear kachel tile ziel destination zuhause home")
            row(R.string.alight_reminders_title, R.string.watch_reminder_text, "uhr watch wear erinnerung reminder aussteigen get off vibration benachrichtigung notification")
            row(R.string.watch_comfort_title, R.string.watch_comfort_text, "uhr watch wear umstieg umsteigezeit umstiegszeit transfer change stufe level puffer")
            row(R.string.watch_open_companion_title, R.string.watch_open_companion_text, "uhr watch wear live fahrt begleiter companion öffnen automatisch")
            row(R.string.r8wear_state_icons_title, R.string.r8wear_state_icons_text, "uhr watch wear komplikation complication symbol icon zifferblatt watch face")
            row(R.string.r8wear_time_travel_title, R.string.r8wear_time_travel_text, "uhr watch wear krone crown zeitreise time travel drehen später")
            row(R.string.rv189_watch_phone_off_title, R.string.rv189_watch_phone_off_text, "uhr watch wear ohne handy without phone allein alone solo lte durchgestrichen hinweis note ausblenden hide nicht mehr anzeigen")
            row(R.string.watch_classic_design_title, R.string.watch_classic_design_text, "uhr watch wear design aussehen look klassisch classic alt old neu new expressive material kacheln tiles")
            row(R.string.rv191_map_fade_title, R.string.rv191_map_fade_text, "uhr watch wear karte map einblenden fade animation weich soft langsam slow")
            row(R.string.r30wear_accent_title, R.string.r30wear_accent_text, "uhr watch wear farbe color colour akzent accent")
        }
        place(SettingPlace.ACCESSIBILITY, "barrierefrei barrierefreiheit accessibility rollstuhl wheelchair stufenlos") {
            row(R.string.accessibility_title, R.string.accessibility_text, "barrierefrei rollstuhl wheelchair stufenlos step-free aufzug lift elevator kinderwagen stroller rollator treppe stairs")
            row(R.string.slower_title, R.string.slower_text, "langsamer slower gehtempo gehgeschwindigkeit walking speed pace laufen fußweg umstieg zeit mehr zeit")
            row(R.string.rv149_barrier_title, R.string.rv149_barrier_text, "barriere barrieren hinweise aufzug aufzüge kaputt defekt lift lifts elevator rolltreppe escalator störung meldung benachrichtigung notification ausblenden hide accessibility notices")
        }
        place(SettingPlace.LIVE_LINK, "live link teilen share standort location freigabe mitverfolgen") {
            row(R.string.live_name_title, R.string.live_name_text, "name live link teilen share freigabe absender anzeigename")
        }
        place(SettingPlace.PAGE) {
            row(R.string.settings_advanced, R.string.settings_advanced_text, "erweitert advanced technik technisch datenquellen server entwickler experten")
        }
        place(SettingPlace.ABOUT, "über about info version impressum lizenz") {
            row(R.string.update_check_title, R.string.update_check_text, "update updates aktualisierung aktualisieren neue version new version github release", whenShown = { it.updateCheck })
            row(R.string.about_source, 0, "quellcode source code github open source repository")
            row(R.string.source_link_website, 0, "website webseite homepage internet")
            row(R.string.about_privacy, 0, "datenschutz privacy dsgvo gdpr daten")
            row(R.string.r36legal2_imprint, 0, "impressum imprint kontakt contact anbieter")
            row(R.string.about_report, 0, "problem fehler bug melden report feedback issue support hilfe")
            row(R.string.about_license, R.string.about_license_text, "lizenz license licence gpl open source")
            row(R.string.about_libraries, R.string.about_libraries_text, "lizenzen licenses bibliotheken libraries open source drittanbieter third party")
            row(R.string.about_sources, R.string.about_sources_text, "daten quelle datenquellen data sources namensnennung attribution openstreetmap osm vbb bvg transitous")
        }
        place(SettingPlace.PAGE) {
            group(R.string.backup_group) {
                row(R.string.backup_title, R.string.backup_text, "backup sicherung sichern gesichert google cloud wiederherstellen restore neues handy new phone daten data umzug")
            }
        }
        place(SettingPlace.PAGE) {
            group(R.string.r36set_reset_group) {
                row(R.string.r36set_reset_title, R.string.r36set_reset_text, "zurücksetzen reset standard default werkseinstellungen alles löschen neu")
            }
        }
        place(SettingPlace.PAGE) {
            // The line under the page that says how the language is chosen: no row, but looked for.
            row(R.string.r60_language, R.string.language_hint, "sprache language deutsch englisch german english lokalisierung übersetzung")
            // rv83: the entry "Regionen & Daten" above "Advanced".
            row(R.string.rv83_regions_entry, R.string.r61_regions_summary, "regionen regions daten data download herunterladen offline pakete packs stationsdaten stations speicher storage handy phone mb länder karte map abdeckung coverage", whenShown = { it.regions })
        }
        place(SettingPlace.ADVANCED) {
            group(R.string.r30src_timetable) {
                row(R.string.source_vbb, R.string.source_vbb_text, "daten quelle datenquelle data source vbb fahrinfo offiziell official berlin brandenburg server hafas")
                row(R.string.source_bvg, R.string.source_bvg_text, "daten quelle datenquelle data source bvg berlin server")
                row(R.string.source_pte, R.string.source_pte_text, "daten quelle datenquelle data source pte public transport enabler hafas server")
                row(R.string.source_transitous, R.string.source_transitous_text, "daten quelle datenquelle data source transitous motis deutschland germany europa server")
                row(R.string.vbb_key_title, R.string.vbb_key_text, "vbb schlüssel key zugang access id api token daten quelle")
                row(R.string.r56vbb_test_title, R.string.r56vbb_test_text, "vbb testsystem demo test system offiziell official daten quelle server", whenShown = { it.vbbTest })
                row(R.string.pte_key_title, R.string.pte_key_text, "hafas schlüssel key zugang access pte authorization", whenShown = { it.pte })
                row(R.string.own_server_title, R.string.own_server_text, "server eigener own self hosted selbst gehostet adresse url api daten quelle")
            }
            group(R.string.r30src_realtime) {
                OverlaySource.entries.forEach { source ->
                    named(
                        source.title,
                        "echtzeit realtime live daten quelle datenquelle data source feed gtfs verspätung delay " + source.shortName + " " + source.holder,
                        whenShown = if (source.kind == OverlayKind.Efa) { now -> now.pte } else ALWAYS,
                    )
                }
                row(R.string.r30src_rmv_title, R.string.r30src_rmv_text, "echtzeit realtime rmv hafas frankfurt rhein main schlüssel key daten quelle")
            }
            group(R.string.r35wagen_group) {
                row(R.string.r35wagen_title, R.string.r35wagen_setting_text, "wagenreihung wagen train formation coach sequence bahn.de zug ice wagenstand")
            }
            group(R.string.lift_group) {
                row(R.string.lift_ac_title, R.string.lift_ac_text, "aufzug aufzüge lift elevator defekt broken brokenlifts schlüssel key token barrierefrei")
                row(R.string.lift_db_title, R.string.lift_db_text, "aufzug aufzüge lift elevator bahn db fasta schlüssel key api barrierefrei")
            }
            group(R.string.settings_live_page) {
                row(R.string.live_base_url_title, R.string.live_base_url_text, "live seite page adresse url website link teilen share server domain")
            }
            group(R.string.developer_options, whenShown = { it.developer }) {
                row(R.string.developer_verbose, R.string.developer_verbose_text, "entwickler developer debug log protokoll aufzeichnung recording verbose")
                row(R.string.developer_report, R.string.developer_report_text, "entwickler developer fehlerbericht bug report log teilen share")
                row(R.string.developer_clear_logs, R.string.developer_clear_logs_text, "entwickler developer logs löschen clear protokoll")
                row(R.string.developer_perf_lab, R.string.developer_perf_lab_text, "entwickler developer performance labor lab leistung messen")
                row(R.string.net_count_title, R.string.net_count_text, "entwickler developer datenverbrauch mobile daten data usage traffic megabyte mb netz network")
                row(R.string.r30rt_check, R.string.r30rt_check_text, "entwickler developer datenquellen prüfung data source check echtzeit realtime")
                row(R.string.r56vbb_check, R.string.r56vbb_check_text, "entwickler developer vbb zugang access prüfen check schlüssel key")
                row(R.string.r5perf_jank_meter, R.string.r5perf_jank_meter_text, "entwickler developer jank ruckeln frames performance messer meter")
                row(R.string.r5perf_jank_reset, R.string.r5perf_jank_reset_text, "entwickler developer jank zurücksetzen reset", under = R.string.r5perf_jank_meter)
                row(R.string.r5perf_jank_copy, R.string.r5perf_jank_copy_text, "entwickler developer jank kopieren copy text", under = R.string.r5perf_jank_meter)
                row(R.string.r41chart_perf_copy, R.string.r41chart_perf_copy_text, "entwickler developer diagramm chart messung measurement kopieren copy performance")
                row(R.string.r47fix_selection_copy, R.string.r47fix_selection_copy_text, "entwickler developer diagramm chart auswahl selection kopieren copy")
                row(R.string.r53_dev_preview, R.string.r53_dev_preview_text, "entwickler developer regionen regions pakete packs download offline vorschau preview")
                row(R.string.developer_wake_test, R.string.developer_wake_test_text, "entwickler developer wecker alarm aufwachen wake test")
                row(R.string.developer_companion_test, R.string.developer_companion_test_text, "entwickler developer uhr watch wear live fahrt test")
                row(R.string.developer_sun_test, R.string.developer_sun_test_text, "entwickler developer sonne sun sonnenseite test")
                row(R.string.r5_developer_sun_intro, R.string.r5_developer_sun_intro_text, "entwickler developer sonne sun einführung intro")
                row(R.string.rv116_sim_title, R.string.rv116_sim_text, "entwickler developer simulieren simulate live fahrt trip szenario scenario verspätung delay plan b test")
                row(R.string.developer_simulate_faster, R.string.developer_simulate_faster_text, "entwickler developer simulieren simulate schneller faster abkürzung shortcut test")
                row(R.string.developer_hide, R.string.developer_hide_text, "entwickler developer ausblenden hide sperren lock verstecken")
            }
        }
        place(SettingPlace.REGIONS) {
            group(R.string.r53_regions_loading_group, whenShown = { it.regions }) {
                row(R.string.r53_auto, R.string.r53_auto_text, "regionen regions download automatisch automatic auto laden offline pakete besucht suche search wlan wifi mobil mobile daten mitteilung notification fahrt trip hintergrund background")
            }
        }
    }.entries
}
