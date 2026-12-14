package io.github.jnbp.nextstop.data

/*
 * "Alle Einstellungen zurücksetzen" at the bottom of the settings: which stored keys of the
 * settings file (AppPrefs.PREFS_NAME, shared by AppPrefs, UxPrefs, CompanionLayoutPrefs and
 * DetailStyleSetting) go back to their defaults. Only what the settings page lets the user
 * choose; never favourites, places, routes, habits, history, the live link, access keys (a file
 * of their own anyway) or the markers of migrations, hints and the setup. The data sources and
 * the own server go back only when the dialog's checkbox asks for it (SETTINGS_RESET_SOURCE_KEYS).
 * A key absent from every list stays: an unknown key is never removed.
 */

/** The keys of the settings, by the class that stores them; removed means "back to the default". */
val SETTINGS_RESET_KEYS: Set<String> = setOf(
    // AppPrefs: look and map.
    "delayDisplay", "delaySeparate", "fitLine", "startVehicles", "mapVehicles", "mapVehiclesLevel", "startMap",
    "stationDetails", "entranceMode", "stopNames", "mapNotices", "vehicleHint", "showApproaches", "nightLinesOnlyAtNight",
    "colorChoice", "darkChoice", "mapStyle", "mapStyleAutoLight", "mapStyleAutoDark", "vehicleDirection", "accentColor", "notificationLook", "widgetColors",
    // AppPrefs: start page.
    "startClassic", "startCards", "startDepartures", "startCalendar", "startFrom", "preselectStop", "nearbyRadius", "nearbyDepartures", "leaveOrder",
    // AppPrefs: connections and searches.
    "planFirst", "connectionsList", "planBView", "planBRowStyleTest", "connectionChoice", "walkMapsOpen", "walkMapsMode", "connectionsFull",
    "chartChangeStops", "chartMissed", "chartFoldSameWays", "chartShortLegs", "transferChoice", "relaxedBufferMinutes", "transferComfort", "hurryEarlierMinutes",
    "products", "local_only", "bike", "bike_combo", "walkingSpeed", "slowerWalking", "ownWalkFactor", "accessibility",
    "transferNormalSpare", "transferRelaxedSpare", "transferChangeBufferSeconds",
    // AppPrefs: on the way.
    "boardingHints", "trainFormation", "alightReminders", "companionLocation", "gpsReplanAuto", "wakeAlarmMode", "wakeAlarmMinutes", "wakeAlarmSound",
    "platformAlerts", "plannedLeadMinutes", "plannedWatch", "shortcutAlert", "shortcutSameComfort", "shortcutQuietStart", "shortcutMinutes",
    // UxPrefs.
    "batterySaver", "batterySaverLevel", "haptics", "sunSide", "bikeSpeedKmh", "appointmentAfterMinutes", "calendarIds", "calendarsCustom",
    // CompanionLayoutPrefs and DetailStyleSetting.
    "companionPickers", "companionLayout", "companionMapChoice", "detailStyle",
    // UpdatePrefs (rv145): "Nach Updates suchen" of the GitHub build.
    "updateCheck",
)

/**
 * The keys of the data sources: which backends answer timetables and routes, in which order
 * (and the switches of before that list), the realtime overlays switched on or off by hand
 * (VBN, gtfs.de, the RMV switch among them) and the own server. Kept unless the reset includes
 * the data sources; the access keys themselves live in a file of their own and always stay.
 */
val SETTINGS_RESET_SOURCE_KEYS: Set<String> = setOf(
    "sourceOrder", "sourcesEnabled", "sourcesAutomatic", "sources", "overlayOff", "overlayOn", "ownServer", "vbbTestOn",
)

/**
 * The keys of the same file that a reset of the settings never touches, even if one were listed
 * above by mistake: the user's data, the live link, the access keys (should one ever be stored
 * here), and the markers of the setup, migrations, hints seen and developer options.
 */
val SETTINGS_RESET_KEPT: Set<String> = setOf(
    "home", "work", "favorites", "favoriteStopGroups", "favoritePlaces", "savedPlaces", "searchHistory", "watchPicksAt",
    "routes", "recentRoutes", "savedPatterns",
    "liveBaseUrl", "liveName", "liveNameAsked",
    "rmvAccessId", "vbbAccessId", "pteAuthorization",
    "setupDone", "regionStepSeen", "defaults2", "products_split", "startSheetStage", "veryRiskyHintSeen", "everyMinuteHintSeen",
    "companionPickersFoldedDefault",
    "developerOptions", "simulateFaster", "sunSideTest", "sunSideIntroSeen", "sunChipRides",
    "widgetLatitude", "widgetLongitude", "widgetPositionAt",
)

/**
 * The keys of [stored] a reset of the settings removes, in the order of [stored]: those in
 * [settings], with [withSources] also those in [sources], without it never one of [sources];
 * never one in [kept] ([kept] always wins).
 */
fun settingsKeysToReset(
    stored: Collection<String>,
    withSources: Boolean = false,
    settings: Set<String> = SETTINGS_RESET_KEYS,
    sources: Set<String> = SETTINGS_RESET_SOURCE_KEYS,
    kept: Set<String> = SETTINGS_RESET_KEPT,
): List<String> {
    val reset = if (withSources) settings + sources else settings - sources
    return stored.filter { it in reset && it !in kept }
}
