# UI walkthrough

An instrumented test that uses the app on an emulator as a user would and leaves screenshots and
a report in the build folder. It is there to look at the real app without sitting in front of it:
after a change, run it and read the result.

## Run it

Start a phone emulator (Device Manager of Android Studio), then from the project root:

```bash
sh tools/ui-walkthrough.sh
```

The script picks the running phone emulator (never a watch, never a real device), runs
`./gradlew :app:uiWalkthrough` on it and prints the result folder. A first run builds the app and
takes a few minutes; the walkthrough itself takes two to three. It needs network on the emulator
(live data). To choose the device yourself: `ANDROID_SERIAL=emulator-5554 ./gradlew :app:uiWalkthrough`
(the task refuses to run without a serial).

rv145: the phone app has two product flavours (`play`, the default, and `github`, see
[github-release.md](github-release.md)). The walkthrough and the selection check run on
`playDebug` (`connectedPlayDebugAndroidTest`); `-Pnextstop.walkthrough.store=github` runs them on
`githubDebug` instead (run configuration "UI walkthrough (GitHub build)"). The run
configurations and the scripts are otherwise unchanged.

The run **removes the app from the emulator afterwards, with its data** (the Android Gradle
Plugin does that after instrumented tests), so every run starts from a fresh install. Add
`-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true` to keep it.

It also runs from Android Studio: the run configuration "UI walkthrough" (shared in `.run/`,
with `ANDROID_SERIAL=emulator-5554`; edit the serial there for another emulator) does what the
script does. The green arrow next to `UiWalkthroughTest` runs it too, but the results then stay
on the device, in `/sdcard/Android/media/io.github.jnbp.nextstop/additional_test_output/`.

## Results

Always in `app/build/ui-walkthrough/`. A walkthrough empties and fills the files at the top of
it; the folder `selection/` of the selection check (part 2) stays, and a selection check empties
and fills only that folder (`-Pnextstop.walkthrough=selection` tells `collectUiWalkthrough` which
part it collects, also when it is run on its own):

| File | What |
| --- | --- |
| `report.md`, `report.json` | Every step with `ok`, `failed` or `skipped`, how long it took, what it noted, its screenshots |
| `NN-label.png` | A screenshot, numbered in the order taken; `NN-FAILED-step.png` where a step failed |
| `NN-label.txt` | The same screen as text: every tagged, labelled or described node with its place |
| `logcat.txt` | The device log of the run; where the run ended with "Process crashed", the crash is in it (a native one too) |

The Gradle run is green as long as a report was written; whether the app did well is in the
report. A step that fails is noted with a screenshot and the next one goes on; steps that need
something an earlier one did not reach are `skipped`. Nothing waits longer than its own limit,
and the whole walkthrough ends after 13 minutes at most (rv128: was 7; rv169: was 9, which the run of 14 Dec ran into five steps before its end).

## What it does

`app/src/androidTest/java/io/github/jnbp/nextstop/walkthrough/UiWalkthroughTest.kt`:

1. Marks the setup as done, unlocks the developer options and switches "choose transfer times"
   on in the app's settings (off by default; only with it the connections have the level bar),
   grants the position and notification permissions, starts the app; screenshot of the start page
   (rv89: fact `appointmentNoThanks`, the "Nein danke" of the calendar card; rv99: pressed, `appointmentCardGone` and, in the step "here card", `appointmentCardBack` say whether it stays away; the setting is put back at the end, see `startCalendarRestored` and `transferChoiceRestored`, which are true when the setting is as before the run).
   Where the screen "Deine Region" after an update comes at the start instead (rv69: setup done
   before, no pack on the phone; `ns_region_upgrade`), it is shot (`region-upgrade`) and closed
   with "Später" (`ns_setup_region_later`, fixed at the foot of the card; scrolled to where it is not in sight, the screen closed with Back as a last way out, fact `laterButton`) before the start page; else the next step opens it
   as the app would (`RegionUpgradeState.open`) for the same shot and closes it again.
   Then (rv69) opens the setup as the settings do, takes the quick path to the step "Deine
   Region" (rv95: on the way, the first quick page with its two tiles chart and list,
   `ns_setup_view_chart` / `ns_setup_view_list`, facts `viewChartTile` and `viewListTile`
   expected true, rv169 fact `previewForm` "plain-animated", shot `setup-view-choice`) (`ns_setup_region`; a build with a pack server only) and shoots it as it comes
   (`setup-region`; rv77: the box "Automatisch nachladen" `ns_setup_region_auto` comes ticked,
   fact `autoChecked`; the detected region `ns_setup_region_status` with its level
   `ns_region_level`, whether its download started at once (`detectedLoading`), the tiles
   `ns_setup_region_quality` as facts; rv83: the compact coverage map; rv99regions: its flight
   waits until the map is in view, so the walkthrough scrolls it up into view and shoots it
   while the world is held (`setup-region-map-world`) and after the flight (`setup-region-map`);
   rv89: fact `nearest`, the nearest regions with station data where the phone stands in a country without, "none" in Berlin), opens "Welche Daten sind das?" (`ns_setup_region_what`,
   shot `setup-region-what`) and folds it again, switches "Automatisch nachladen" off (rv99regions:
   a switch, as on the page "Regionen & Daten"; fact `autoCheckedAfterTap` expected false) so that the country tiles come
   (shot `setup-region-manual`; the tiles `ns_setup_region_grid` below the map, scrolled to, fact `grid`, shot `setup-region-grid`; rv130: the search above the tiles, `ns_regions_search` as on "Regionen & Daten", typed "osterreich", facts `setupSearch …` expected the tile of Austria and no Germany, shot `setup-region-search`, cleared again); rv99regions: in every run
   it opens Germany's sheet (`ns_setup_region_country_de`, `ns_setup_region_sheet`,
   shot `setup-region-sheet`; rv97: the row "Alle Regionen" above the list, `ns_setup_region_sheet_all`,
   facts `sheetAll` and, once Berlin is there, `sheetAllLoaded` with its box: checked, or partly); where Berlin is on the phone already it closes the sheet unchanged, else it ticks Berlin there (`ns_setup_region_pick_berlin`, which loads
   at once), or asks the download manager directly where that row is not on screen (any network
   will do since rv77), shoots the progress (`setup-region-loading`; rv130: fact `packProgressBar` true while the bar `ns_pack_progress` shows, gliding, indeterminate until the size is known) and the end (`setup-region-loaded`, at
   most 150 s) and closes the setup with "Skip". The step "Berlin's station data" then loads the
   pack directly if it is still missing: the searches below rate their changes with it (every
   region is a download now, docs/regions.md). It fails where the host offers no pack of Berlin.
   rv136: the step "start page: start hint" puts the hint under "Von" on the start page with a
   made-up stop whose chips only note the tap ("Start:" with the chips `ns_start_hint_stop` and
   `ns_start_hint_here`, then "✕" `ns_start_hint_close`; it replaces the old line "Du bist jetzt am …
   Als Start nehmen? Nehmen"): shot `start-hint`, facts `stopChip` / `hereChip` / `close` (the
   TalkBack labels, expected "Haltestelle … als Start nehmen" and "Meinen Standort als Start
   nehmen"), one tap on the stop chip (fact `tapped` expected "stop", the row gone at once); then the
   row with a very long stop name, shot `start-hint-long` (the name ends in "…" or the chips wrap,
   nothing cut off), put away with "✕" (fact `tappedAfterClose` still "stop"). The start of the
   next steps stays untouched.
   rv145: the step "update notice" sets the calm notice of a newer version with a made-up release
   9.9.9 (no request to GitHub or Play; `ns_update_notice`): shot `update-notice`, facts `notice`
   and `action` (expected "Ansehen"), then "Später" (`ns_update_notice_later`) must put it away.
   The step "settings: update check" (after the settings search) finds "Nach Updates suchen" by
   the search of the settings and shoots it (`settings-update-check`, row `ns_settings_update_check`);
   it exists only in the GitHub build, so a run on the Play build (the default) skips it.
2. Types "U Alt-Tegel" as the start and "S Adlershof" as the destination and picks the station
   each time: a result that is a stop (tag `ns_search_result_stop`) with exactly that name,
   before a stop whose row holds every longer word of the query (the Postplatz of Dresden, not
   that of another town), before a stop that only holds the word, before an address or a place (tag
   `ns_search_result`; the shop or street named after a station starts every journey with a
   walk). Of stops with exactly that name the main stop comes before a sub-stop of it ("U
   Alt-Tegel" before "U Alt-Tegel [Bus …]"). The report says which kind was picked (`pickedKind`)
   and how many stop rows were listed (`stopRows`). The search is built from below (rv91): the
   field sits at the bottom and the best row right above it, so rows of the same kind are taken
   from the bottom of the screen up; `fieldBelowRows` notes that the picked row is above the
   field. Where no stop row came and an address or place had to be taken, the step
   says so (`placeTaken`) and the top of the report names it (`originTookPlace`,
   `destinationTookPlace`): the journey then may end with a walk to that place.
3. Waits for the chart (through the page with the options, if it comes first) and notes the
   columns on screen, the level words, the freshness chip and the hint of the answering source
   (rv87: `nowAbove`, the line "Jetzt …, vor dem gezeigten Zeitraum" above the hours where the
   axis starts shortly before the first departure, `ns_chart_now_above`);
   notes the same again 8 seconds later (the hint and every text with "Transitous" in it).
4. Picks each transfer level on the level bar, with a screenshot each, and the first one again.
   The walkthrough switches the setting "choose transfer times" on (`AppPrefs.transferChoice`)
   and puts it back to what it was at the end. A chart without the level bar while the setting
   is on is a failure (`levelBar: MISSING`); skipped only where the setting is off after all.
5. Opens a journey, the first with a change (a column with a level word), screenshot. rv120/rv130: the step
   "journey page: hide a notice" hides a notice of the page ("Ausblenden", shots `journey-notice-hidden`,
   `journey-notice-hidden-open`) and shows it again; where the journey has none it puts a made-up one there
   (`NoticeDrill`, fact `noticeSource: NoticeDrill`) and takes it away after the step, so it never skips. rv160:
   the notices sit in one calm summary row at the top (`summaryShown`); a notice a ride carries is told at that
   ride, whose head has a flag "Störung"/"Hinweis" (their number in `legFlags`): the row then leads to the ride
   and unfolds the text there, and after hiding the step scrolls back up for the line of hidden notices. On its
   page, under a change: the folded row of Plan B (`change-plan-b`, its words in `planBFolded`),
   then unfolded (`change-plan-b-open`: the list or the small chart, as "Plan B anzeigen als" is set (rv148: the list unless changed); the
   number of ways in `planBOptions`; rv156: the list is compact rows of two lines, the tallest in
   `planBRowMaxDp`, a failure above 96 dp). (rv124, design A; rv132: plain text, no refresh button) The
   age of Plan B sits at the right of its head row, before the arrow, folded and unfolded ("vor 8 s",
   read out with the head "Stand vor 8 Sekunden", so it is read from `ns_plan_b_row`; folded in
   `planBFoldedAge` and `planBFoldedAgeAgain`). Unfolded, once its age is at least 8 s a screenshot
   (`change-plan-b-fresh`, its words in `planBFreshBefore`; whether the head offers TalkBack the
   action "Neu laden" in `planBReloadAction`), then a real long press in the middle of the head
   reloads Plan B (`planBFreshPressed`, ", lädt" read out meanwhile, the age dims). A failure where
   that long press folds Plan B (`planBFreshKeptOpen`), and where the age does not come back to at
   most 5 s within 20 s (`planBFreshAfter`) and no search ran after it (`planBFreshSawLoading`); the
   age is that of the oldest part shown, so a part that did not answer in time is only noted
   (`planBFreshNote`). The separate freshness line under the head (rv112) is gone. Then folded again; nothing is taken. Skipped where the
   journey has no change. (rv166) Then a walk's small map opens the big map (shot `walk-both-maps`): the
   way the small map handed over and the way the big map drew must be the same points (facts
   `miniWalkHash`, `bigWalkHash`), and the big map draws no dotted link to its ends
   (`extraWalkSegments`, must be 0). (rv169) Where the open journey has no change with a walk (`journeyHasChange` false),
   the other journeys of the chart are opened in turn, those with a change first (at most 6), and the first with a walk's
   small map is used and left open for the next steps (`picked`, `journeysTried`, `journeysWithChange`); skipped only with
   "no journey in the results has a change" or "no journey in the results has a change with a walk". Then scrolls to the end of its page (the legend of the times and the sources,
   `journey-foot`), screenshot, noting where the link to an earlier start is on screen
   (`earlierStartLink`; beneath a pinned ride head it fades as one piece). (rv110) The legend is
   one folded row (`ns_times_legend_toggle`): tapped, its card of example times unfolds
   (`ns_times_legend_card`, `journey-foot-legend-open`; facts with its words and whether it has
   the line of the estimated time, `ns_times_legend_estimated`), then it is folded again. Then (rv81), where
   the page offers "Start" now, starts the live trip briefly: a screenshot of it (`live-trip`),
   of its ⋯ with "Wo bin ich?" (`ns_trip_progress_menu`, `live-trip-more`), of that sheet with
   its choices (`ns_trip_progress_choice`, fact `progressChoices`, `live-trip-where-am-i`), of
   its legend of the times unfolded at the end of its list (`ns_trip_list`,
   `live-trip-legend-open`, always with the line of the estimated time), (rv111) of the sheet
   "Why ~09:20?" after a tap on the first estimated time of its list (`ns_estimated_time`,
   `ns_why_sheet`, `live-trip-why`, facts with its words; skipped where the trip shows none), and
   of the suggestion view of a made-up faster way (the developer simulation, `ns_suggestion_view`,
   `suggestion`, and with its common part unfolded, `suggestion-common-open`); then the trip
   ends and Back leads to the page of the journey. Back.
   (rv116) Then, at any hour (on by default; `-Pnextstop.walkthrough.sim=off` leaves it out), the
   simulated live trip of the developer options (see "Simulated live trip" below): the scenario
   "Keine Live-Daten" on board the S3 at 09:19:30 of the scenario (the calm view with the banner
   `ns_sim_banner`, `sim-live-trip`, facts `banner`, `status`), the map for a moment with its
   sheet brought up (`sim-map-sheet`; rv132: then the badge pictures of the map's vehicles, drawn at
   the device's density in four line colours with and without the live dot and the rim, are checked
   for a pixel on their edge, fact `badgeEdges`, a failure of the step where one touches), the legend
   unfolded (`sim-legend-open`), "Warum geschätzt?"
   on the GPS estimate (`sim-why`); then "Umstieg verpasst" at 09:25 after the broken change
   (`sim-change-broken`, Plan B `ns_plan_b_row` scrolled to, fact `planB`; rv132: it is folded there
   at first, `planBFoldedAtFirst`, as "Anschluss unterwegs wählen" says by its default "Immer
   eingeklappt" (fact `pickersMode`, `Folded`; with "Nur nächstes ausgeklappt" chosen it opens by itself), then unfolded by a tap and its chart pulled clear above the bar of
   actions `ns_companion_bar` before `sim-plan-b`, fact `planBShown`) and the
   notification shade with the trip's notification marked "Simulation" (`sim-notification`).
   The simulation ends and Back leads to the page of the journey. About 40 seconds.
   (rv88plan) Then a planned trip 50 minutes ahead is put in directly (Berlin Hbf to Potsdam
   Hbf, checked just now): a screenshot of the card of the next planned trip on the start page
   with its countdown, state and "Starten" (`ns_planned_next`, `ns_planned_next_start`, shot
   `planned-countdown`, facts `card` and `start`); a tap opens its page, the menu
   (`ns_journey_more`) its entry "Wiederholen" (`ns_journey_repeat`) and the sheet of the
   repeat (`ns_repeat_sheet`, shot `repeat-sheet`). (rv153) Then a second trip tomorrow, the
   other way: the start page still shows one card (fact `nextCards`, expect 1) with thin edges
   under it (`ns_planned_stack`, shot `planned-stack`); a tap on them opens "Meine Wege" with
   both trips along a line grouped by day (`ns_planned_timeline`, rows `ns_planned_timeline_row`,
   fact `timelineRows`, expect 2, shot `planned-timeline`). Both trips and any repeat go again.
   (rv122) Then the search of the map tab (part 12 below), before the long part of the settings
   and the regions, so the time limit of the run never cuts it. A step that fails after the limit
   was reached stays `failed`; its message adds that the limit came during the step (every wait
   ends at once then, so look at the screenshot before blaming the app).
   rv119: the start page shows the one-time tip about importing trips (`ns_trip_import_tip`,
   with "Importieren" `ns_trip_import_tip_open`; fact `importTip`). rv169: the tip is a slim band; "Mehr"
   (`ns_trip_import_tip_more`) unfolds it (fact `hintExpanded` expected true, shot `import-tip-open`) and folds it again. Then (step "import: a shared trip") a synthetic text in the form of DB
   Navigator's "Reise teilen" (Berlin Hbf to Potsdam Hbf, RE 1, in about an hour) is sent to the
   app as a share (ACTION_SEND, text/plain; rv129share: through the entry of other apps,
   `ShareReceiverActivity`, with a new document and task as a share sheet may start it; facts
   `tasks` and `tasksAtEnd` list the first page of each of the app's tasks and the step fails
   unless there is exactly one with MainActivity, one card in the recent apps): the sheet "Reise übernehmen" (`ns_trip_import_sheet`)
   while it searches (shot `trip-import-searching`, where it is quick enough to catch) and with
   the connection found (`ns_trip_import_card`, shot `trip-import-sheet`; facts `recognised`,
   `card`, `status`, `take`, `live`, `other`; rv155: `hint`, the line `ns_trip_import_hint` saying
   why a connection cannot simply be taken (over, planned already, overlapping another planned
   trip), and `wayOn`, the buttons offered besides another connection, never empty). Nothing is
   taken over: Back closes it (`closed`).
   At most about 45 seconds. Then (step "import: the page") the search's round button "Reise
   importieren" (`ns_trip_import_search`) opens the page of that name (`ns_trip_import_page`,
   shot `trip-import-page`; facts `tip`, `pick`, `text`, `paste`, `read`): nothing is picked or
   pasted, Back closes it (`closed`). rv129share: then the tab "Meine Wege" (`ns_nav_ways`) and
   its row "Reise importieren" under the planned trips (`ns_trip_import_planned`, shown also
   without any; shot `trip-import-planned-row`, facts `plannedRow`, `fromPlanned`,
   `closedFromPlanned`) opens the same page. About 15 seconds.
6. Opens the settings and takes a screenshot of every screenful.
7. Types "puffer" into the search of the settings (screenshot of the hits), taps the first hit
   (two screenshots of the row it jumps to, while its ground glows) and types a word without
   any hit (screenshot of the empty result).
8. Takes a screenshot of every screenful of the page Advanced (with the developer option for
   the regions on).
9. Back on the settings page, opens "Regionen & Daten" (rv83: its own entry above
   "Advanced", `ns_regions_entry`): screenshots of its top (the detected region with its level
   `ns_region_level`, the coverage map `ns_coverage_map`, the switch, the downloaded regions with
   the quiet link `ns_regions_delete_all`), then Berlin selected on the map as a tap would
   (`CoverageMapPick`, shot `regions-map-berlin`; rv99regions: a tap zooms gently to the area, so "Ansicht zurücksetzen" comes, fact `resetAfterPick` expected true, and is tapped before the drag; the manager and `ns_regions_delete_all` are read on whichever screenful shows them), fact `mapInfo`; rv89: a drag with one finger across the map, which leaves the map where it is and shows "Mit zwei Fingern verschieben" (`ns_coverage_map_hint`, facts `twoFingersHint` expected true and `resetAfterOneFinger` expected false, shot `regions-map-two-fingers`; rv99regions: fact `hintGoneAfter3s` expected true), then a double tap that zooms in, fact `resetOffered`, shot `regions-map-moved`; rv105world: the United States picked, facts `mapInfoUS` and `areaCountUS` (`ns_coverage_map_area_count`, "3 von 51 Regionen geladen", there once the host has the packs of the world), shot `regions-map-us`); then folds out the first
   country (Germany on an emulator in Berlin) and its list "Verkehrsunternehmen und
   Datenquellen", with a screenshot each; then France and its list, which counts the data sets
   instead of naming them (one screenshot). rv118map: on Germany's list the facts
   `operatorsOpened` and `operatorsListInView` (both expected true: opened, it scrolls itself
   into view) and `germanyWide` (the line "Ganz Deutschland: Fern-, Regional- und Nahverkehr");
   then the search above the countries (`ns_regions_search`): "osterreich" finds Austria (shot
   `regions-search-austria`), "bayern" Germany, nonsense the line `ns_regions_search_none`
   (shot `regions-search-none`); cleared at the end.
10. Back on the start page it switches "Automatisch laden" off and tells the app to stand in
   Luxembourg (`RegionPacks.debugHere("LU")`, which does nothing in a release build), takes a
   screenshot of the one quiet line about missing station data (`ns_here_card`; rv83: no card
   any more; rv99regions: shot `here-card-simulated-luxembourg`, fact `position`: the place is
   made up for this shot, the map behind still shows the real one) and notes what it says; then
   the switch and the place are as before (facts `restoredHere`, `restoredAuto`). Where
   Luxembourg's pack is on the phone already, no line is right and the step is skipped.
11. Types "Leipzig Hauptbahnhof" into the destination (shot `search-far-main-station`), then
   (rv106) "Tokyo Station" (shot `search-station-abroad`, fact `shown`): Transitous answers
   worldwide, so the station in Tokyo is found from Berlin; the ranking that keeps Berlin's own
   results first for a common name is checked by the unit tests (WorldSearchTest).
12. rv109 (run after part 5, see there): opens the tab "Karte" (`ns_nav_map`): its search (`ns_map_search`) is docked at the
   bottom (shot `map-tab-search-bottom`, facts `searchTop`, `dockedAtBottom`, and since rv163 `mapMotion` (how the map animates on this phone and why) and `mapMotionInstant`); a tap opens the
   search, "Alexanderplatz" is typed (shot `map-tab-search-results`, fact `fieldBelowResults`:
   the results lie above the field); the lowest stop (the best) is picked, its card opens and the
   search goes to the top (shot `map-tab-search-top`, fact `searchTopWithCard`). Back to the start.

The search does not depend on the clock: no line links the two stations at any hour (an
underground terminus in the north-west, an S-Bahn station in the south-east, other buses at
night), so every journey has a change, the chart has level words and the journey page a change.
A fixed time ("next weekday 08:00") would need the time sheet driven by the test and still
change with the timetable; two stations without a common line do not.

The data is live, so the report notes what was on screen and judges only the structure: a page
came up, a control was there. The counts are of what is on screen (a column cut by the edge counts).

## Selection check

Part 2 of the walkthrough checks the selection of the chart (docs/journey-selection.md) on live
data and over time; it runs instead of the walkthrough, never with it:

```bash
sh tools/ui-walkthrough.sh -Pnextstop.walkthrough=selection
```

or the run configuration "Selection check" of Android Studio (shared in `.run/`, as "Selection
check (wide)" and "UI walkthrough"; they set the property and `ANDROID_SERIAL=emulator-5554`).
A pair that cannot start with 140 s left is skipped, and the report says so.
`-Pnextstop.selection.full=true` holds every level of every pair (about 8 minutes a pair).

### Which pairs

Eleven fixed pairs (`SELECTION_PAIRS` in `SelectionCheckPlan.kt`) run every time, unchanged (ids,
order, the level each holds), so runs stay comparable. Beside them a pool of 24 more
(`SELECTION_POOL` in `app/src/selectionPlan/.../SelectionPool.kt`, ids `p01…p24`; that folder is a
source folder of both the walkthrough and the unit tests, which check the picking in
`SelectionPoolTest`). The pool covers what the fixed pairs do not: other districts (Spandau,
Reinickendorf, Marzahn, Köpenick, the south-west), whole lines ridden without a change (U5, U8,
S7), Brandenburg's regional trains (Cottbus, Frankfurt (Oder), Brandenburg an der Havel, Lübben),
the airport, long-distance trains from Berlin (Leipzig, Hamburg, Dresden) and abroad whose kind is
looked up (Prague, Warsaw), and five places abroad that only Transitous answers (Paris, Vienna,
Zurich, Tokyo, New York). Each end is typed as the search lists it (far places with their town
in front: "Paris Gare de Lyon"), so the stop row with exactly that name is taken.

`-Pnextstop.selection=` picks the run:

| value | pairs | about | limit |
|---|---|---|---|
| (none), `day` | the 11 fixed and 3 of the pool, picked by the date | 24 min (rv138; was 35) | 38 min |
| `fixed` | the 11 fixed only, as before the pool | 19 min (was 27) | 30 min |
| `wide` | the 11 fixed and all 24 of the pool (before a release) | 60 min (was 90) | 96 min |
| `pairs:01direct,p20paris` | the pairs named, in the order of the plan | 1.7 min a pair | |

The older `-Pnextstop.selection.pairs=01direct,07walk` is the same as `pairs:` (both at once are
refused, as are unknown values and ids). A pair takes about 1.7 minutes (search, the levels,
the search an hour later; rv138: was 2.5, estimated from the timings of the run of 11 Dec); the limit is 30 minutes for the eleven and 165 s for each pair beyond
them (with every level held 100 minutes and 460 s; never past 145 minutes).

The day's three: one of each third of the pool (Berlin; Brandenburg and long distance; abroad),
the pool's place moving on by one each day (by the day since 1970, so New Year is no jump): in
eight days every pair has run once. Each pool pair always holds the same level, and the three of
a day hold three different ones; over the pool each level is held six times. `report.json` of the
run says how it picked: `mode`, `runDate`, `pairs`, `poolPick`, `worldPairs` (the pairs abroad),
`held` (the level each pair held) and `limitMinutes`. To run a day's pick again: `pairs:` with
the ids of its `poolPick`.

What it does (`selectionCheck` in `UiWalkthroughTest.kt`, the pairs in `SelectionCheckPlan.kt` and `SelectionPool.kt`):
after the same preparation as the walkthrough (setup done, developer options, "choose transfer
times" on and put back at the end, the level picked at the start picked again at the end, Berlin's
pack loaded where it is not on the phone), for
each pair of well-known stations (the eleven fixed ones: a direct ride, one change between S-Bahn and U-Bahn, two
changes, bus and tram, a tram every 20 minutes, a regional or long-distance train and the S-Bahn,
a long-distance train with a change at the far end (Berlin Hbf to Dresden Postplatz), one stop with a walk as the alternative, a change at Ostkreuz, Potsdam to Spandau, a branch line
often served by replacement buses; and those of the pool picked) it searches as the walkthrough does and, on the chart:

1. picks each level but one and captures its selection once, with a screenshot;
2. holds the remaining level (the levels in turn from fixed pair to fixed pair, so each is held
   two or three times; a pair of the pool always its own, see "Which pairs") over three refresh
   rounds of the connections: six captures, screenshots at the first and the last. rv138: the
   check asks for the rounds at their shortest pace (15 s instead of 30 s; `JourneyRefreshPace`,
   debug builds only) and captures at once, right after each round (once the selection rested
   for a second) and once between two rounds; about 50 s, where it held a fixed 100 s before,
   whose captures every 20 s often saw the same data. Where no round ends within 45 s (a build
   that keeps the app's pace waits that long at most), the rest come 10 s apart. `manifest.tsv`
   gives the rounds since the level was picked (`refreshRounds`);
3. searches an hour later (the quick choice "+1 h" of the time sheet; a later fixed time would
   need the clock face of the sheet driven) and captures that level once more, with a
   screenshot, once its selection rested for 1.5 s with the departures boards of rule 3 in (at
   most 6 s; rv138: before, a fixed 6 s). The time is not set back to "now" (rv138: that started
   a search nobody looked at, whose requests ran on into the next pair); the next pair's search
   leaves the page, which sets it back. Where that search gets no answer within 25 s the
   network stalled (the provider or the connection): the step is skipped as "network", not failed,
   and the run goes on.

A capture is what "Diagramm-Auswahl kopieren" copies, made in the app's own process
(`SelectionCaptureLatest.full()`: the selection of the chart on screen, at full detail and of any
length) and written zipped (`NSGZ1:`, gzip + Base64) as `sel-<pair>-<level>-<n>.nsgz` (n = 1 to 6,
or `later`). `manifest.tsv` has a line per capture with what the screen showed beside it: the
columns on screen, the texts of the level bar ("+N") and the hints of an earlier start. The bar is
read in the same moment as the capture: while the journeys noted change around the reading (a
search still paging in), both are read again (three times at most); `journeysAtRead` and
`barReads` say what was noted then and how often it was read.

The selection check runs only its own steps (preparation, launch, Berlin's data, the pairs, the
level as before): the steps of part 1 (the live trip, the regions, the setup's map, the line
about the station data) stay out of it, so its time limit (see "Which pairs") holds the pairs
(`WalkthroughSelectionStepsTest` keeps it so).

Results in `app/build/ui-walkthrough/selection/`: the captures, `manifest.tsv`, the screenshots
(`sel-….png` and the screen as text `sel-….txt`; the numbered ones are of the searches), and
`report.md`/`report.json` of the run, and `logcat.txt`. The run of part 2 empties only
`app/build/ui-walkthrough/selection/` first; the walkthrough's own files at the top stay, as the
folder `selection/` stays through a walkthrough.

### The analysis

On a computer, never on the device:

```bash
./gradlew :app:testPlayDebugUnitTest --tests '*SelectionCheckRunTest' -Pnextstop.selection.dir=app/build/ui-walkthrough/selection
```

writes `selection-check.md` into that folder (or, without Gradle, `SelectionCheckKt <folder> [file]`
writes `<folder>/sc-report.md` or the file named, `-` for the screen; it refuses the
walkthrough's own `report.md`): a line per pair and level (captures, columns,
violations and notes by kind, screenshots), then every finding with its capture and screenshot.
`SelectionCheck` (unit tests, `ui/SelectionCheck.kt`) checks each capture with the code of the
suites: the replay (`selectionCaptureReplay`, as `SelectionCaptureTest`) makes the same columns,
decisions, "+N", "sonst" times, folds and memory; no rides twice and no ride into the next
(`ridesKey`, `ridesOverlap`, as `BigSearchInvariantsTest` and `ChartSanityTest`); no hole of more
than 20 minutes (and twice the headway) while a journey of the level that could be taken was
hidden inside (the hole guard, `HoleGuardTest`); no column that another one shown would hide by
the outrun rule or as the simpler journey, in the order of the pass, or that one beats in every
way (`outrunHides`, `simplerHides`); no column tighter than the level unless held, kept, direct or
standing in; "+N" as the next level shows it and as the level bar said (a bar of a longer
journey list than the capture's, by `journeysAtRead` or in an older folder by the next capture
of the level held, is a note); earlier starts folded only
at Normal and named (`EarlierStartFoldTest`); "sonst" only at Knapp and Sprint and never before
the column's arrival. Over the six captures of a level held: a column that goes and comes back
(a violation where the journeys and boards did not change in between, else a note), columns of
unchanged times that change places, columns gone before they leave, and the span of the chart.
rv127: these rules judge this build's replay of each capture (with the phone's inputs, and a
column of the hole guard shown at once as the session does), so a folder recorded before a change
of the logic is judged by the logic now: a replay that differs from the phone is a note ("this
build decides otherwise than the phone"), as is a finding of the phone's own columns that the
replay does not have ("on the phone only"). `SelectionCheckKt <folder> [file] --phone` judges the
phone's captures instead (for captures of this very build): a replay that differs is then a
violation.
A capture whose journeys the phone rated otherwise than this code (an older app, other change
times in its settings) is not judged on what this code decides anew (replay, outrun, "+N"): it
says so. A column the hole guard picks, or one an earlier start still to leave is folded into,
shows at once (they repair the chart, see `selectionRepairs` in SelectionSession.kt); where one
waits 20 s as a journey new to the screen (`SELECTION_APPEAR_MILLIS`), that is a violation.

The pairs of the pool (`p01…`) come after the fixed ones, in a table and lists of their own
("Pool pairs"), with their own counts in the head of the report beside how the run picked them
(`mode`, the date, the pool pick, from `report.json`; a folder of an older run has none of it and
reads as before). For the pairs abroad (`worldPairs`; only Transitous answers, and there is no
station data for them on the phone or the computer) a capture this code cannot read or replay is
a note, not a violation; every other check holds for them as for the rest. Times in the report
are in Berlin time, also for the pairs abroad. A capture the analysis cannot read no longer ends
the report: it is a finding of its own.

### Captures as fixtures

```bash
sh tools/selection_fixtures.sh            # per pair the first capture of the level held
sh tools/selection_fixtures.sh app/build/ui-walkthrough/selection sel-08ostkreuz-risky-1.nsgz
```

copies captures into `app/src/test/resources/selection-captures/` (with their lines of
`manifest.tsv`), only of the pairs of the selection check. `NEXTSTOP_PRIVATE_NAMES` must name a
file outside the repository with one place name per line: a capture that holds any of them anywhere
(a stop on the way, a walk in a journey's id too) is refused. Without it nothing is copied
(`NEXTSTOP_PRIVATE_NAMES=none` copies unchecked). `SelectionCaptureFixturesTest` makes the selection anew from each
fixture's inputs with the code of the day and runs every check on it; where a rule changed on
purpose, the replay of the old decisions is printed, not judged.

## Simulated live trip

The live trip needs trains that run; at night there are none. The developer options (Settings >
Advanced, tap the version seven times) have "Simulierte Live-Fahrt": a made-up trip between real,
neutral Berlin stations with scripted events, run on the app's own seams (no screen of its own):
the followed trip, the positions of the companion, and the searches and runs of its stops, which
are answered by the simulation and never sent to a provider. Speed 1x, 10x or 60x, pause, "next
event" (the events and each departure and arrival). It runs only while the app is in front (it
holds in the background), is never stored, resumed after an update or counted in the statistics,
and shows the calm banner "Simulation" in the live trip, "Simulation" in the head of the
notification, and `"sim": true` in the trip state for the watch. The times show on the clock
of the phone: the scenario's time is laid onto it (a scenario that says 09:20 shows now + its offset).

Scenarios (`data/SimScenarios.kt`): `berlin-change` (S5 Alexanderplatz to Ostkreuz, S9 to
Adlershof; the S5 three minutes late, a tight change, the S9 without live data), `punctual`,
`wobbly` (delay, the change gets tight), `missed` (the change breaks: Plan B; then the next U5 is
cancelled), `no-live` (only the timetable while the S3 runs late: GPS estimate; an implausible
prognosis; the provider's arrival passes on board), `long-distance` (ICE with its formation and a
change of platform), `night` (the last runs: Plan B finds nothing).

From a test in the app's process: `TripSimulation.start(context, "missed", speed = 10)`,
`nextEvent(context)`, `jump(context, seconds)` (0 is 09:00 of the scenario), `stop(context)`.
From adb (the watch walkthrough does this; a debug build, or the developer options unlocked;
the receiver takes only senders holding `android.permission.DUMP`, i.e. the shell):

```bash
adb shell am start -n io.github.jnbp.nextstop/.MainActivity   # the simulation runs only in front
adb shell am broadcast -a io.github.jnbp.nextstop.debug.SIMULATE_TRIP -p io.github.jnbp.nextstop --es scenario berlin-change
adb shell am broadcast -a io.github.jnbp.nextstop.debug.SIMULATE_TRIP -p io.github.jnbp.nextstop --es command next
adb shell am broadcast -a io.github.jnbp.nextstop.debug.SIMULATE_TRIP_STOP -p io.github.jnbp.nextstop
```

Extras of `SIMULATE_TRIP`: `scenario` (default `berlin-change`), `--ei speed 10`, `--ez replace
false` (default true: a trip that runs makes room), `command` (`next`, `pause`, `resume`, `speed`).

## How it finds things

By test tag, never by text, so it works in every language of the app. The tags are in
`app/src/main/java/io/github/jnbp/nextstop/ui/UiTags.kt`; the app hands them to the
accessibility tree as resource ids (`Modifier.uiTagsAsIds()` at the root in `MainActivity`).
`UiDriver.kt` reads that tree through the platform's `UiAutomation` and presses, types and
scrolls through it. No library beyond the test runner is needed.

Two things to know: Compose lists only what is on screen and not covered, so a control further
down a page is reached with `ui.findByScrolling(listTag, tag)`; and a dialog or sheet is a
window of its own, whose content needs `uiTagsAsIds()` once more (see `RegionsSheet`).

## Add a step

1. Give the control a tag: a constant in `UiTags`, and `.testTag(UiTags.NAME)` on a modifier it
   already has (in a composable of its own, not in the body of `AppRoot`).
2. Add a `step("name") { ... }` to `walkthrough()`. Inside, use `ui.waitFor(tag, millis, "what")`
   (fails the step with a clear message), `ui.click(node)`, `ui.setText(node, text)`,
   `ui.back()`, `shot("label")` and `step.facts["key"] = value` for what the report should say.
   Throw `StepSkip` where the step needs something that is not there.

## Watch

The same for the Wear OS app (rv117): `wear/src/androidTest/java/io/github/jnbp/nextstop/wear/walkthrough/`
(`WatchWalkthroughTest`, `WatchDriver`, `WalkReport`), run by `./gradlew :wear:uiWalkthrough` on a
Wear OS emulator, results in **`wear/build/ui-walkthrough/`** (`report.md`, `report.json`,
`NN-label.png` with `NN-label.txt`, `logcat.txt`, as for the phone). It never runs from the
phone's task, and the phone's never from it. It ends after 6 minutes at most (about 4 usually).

(rv128) It runs without the phone: while it runs the watch app leaves the data items and messages
of a paired phone alone (`WatchStore.phoneIsolated`), so a phone emulator paired with the watch
cannot replace the made-up favourites and trip with its own; at the end the app reads the phone's
again. A made-up trip ended by hand in an earlier run ("End trip") is forgotten first (fact
`endedOnWatchBefore`), so it cannot drop the trip of this run. Only `-Pnextstop.wear.paired=on`
walks with the phone's real data.

### Set up the watch emulator (once)

1. Android Studio: **Device Manager** (the phone-and-watch icon at the right edge) → **+** →
   **Create Virtual Device**.
2. Category **Wear OS** → **Wear OS Small Round** → Next. The smallest round screen is the one
   to walk: what fits there fits on every watch. **Wear OS Large Round** is a useful second run
   (a second emulator; start only one of them for a run, or name it with `ANDROID_SERIAL`).
3. System image: **API 37** (the newest Wear OS image; any image from API 30, the app's `minSdk`,
   runs it) → download it if asked → Next → Finish.
4. Start it with the triangle in the Device Manager. Leave it running.

### Run it (no phone needed)

- **Double-click `tools/watch-walkthrough.command`** in the Finder. It finds the running watch
  emulator by itself: only an emulator (`emulator-…`) whose `ro.build.characteristics` says
  `watch`, never the phone emulator and never a phone or watch on the cable. A preset
  `ANDROID_SERIAL` that is not such an emulator stops it with a message. It runs the walkthrough
  and opens the result folder when it is done. A first run builds the app and takes a few minutes.
- Or in Android Studio: the run configuration **"Watch walkthrough"** (shared in `.run/`) with
  `ANDROID_SERIAL=emulator-5556`. That is the serial the watch gets when the phone emulator
  (`emulator-5554`) was started first; with the watch alone it is `emulator-5554`: the serial is
  in the Device Manager (or in the title of the emulator window) and is changed under Run → Edit
  Configurations → Environment variables. The double-click file needs no serial.
- Either way the build checks the serial first (task `wearCheckWatchDevice`) and stops before
  installing anything when it is not a running Wear OS emulator: the watch app has the phone
  app's application id, and the run removes it afterwards.
- Only `./gradlew :wear:uiWalkthrough` runs it; a bare `./gradlew uiWalkthrough` is the phone's
  walkthrough alone.

The run **removes the watch app from the emulator afterwards, with its data**, as the phone's does.

### What it sees of cut-off drawing (rv132)

The phone's walkthrough reads the screen through the accessibility tree: texts and their boxes.
rv132 review: the phone has a check of cut texts too (`UiDriver.clippedTexts`, after every
screenshot): a text of the app whose box meets an edge of something around it is asked for the
screen boxes of its characters (Compose cuts them to what is seen); characters without a box are
cut off. Each is listed as the fact `clipped` (`<screenshot>: "text" [box] id=tag (n of m characters
not seen)`), counted as `clippedTexts` at the top of the report and noted at the end of the
screenshot's text file (`# clipped:`). One that is new fails its step at the end (the step's own
facts stay): not in something that scrolls (lists, chip rows, the row of the Plan B chart: cut at
their edge by design), not a field one types in, and not in `CLIPS_ALLOWED` (UiWalkthroughTest.kt,
by test tag with its reason; empty at first: the first runs show what to allow).
`-Pnextstop.walkthrough.clips=report` only tells them. A text shortened with "…" inside its box is
not listed (every character keeps a box), the screenshot shows it. At most 60 texts are asked per
screen. Neither check sees what is drawn without a node of its own: the badges of vehicles on the map are
pictures inside MapLibre (no node at all), and the pills and lines of the chart are drawn in its
columns. So for those:

- The badge pictures themselves are checked on the device (`badgeEdges`, see above) and their
  layout by a unit test (`BadgeImageLayoutTest`: a clear pixel round the box and the live dot,
  the dot in the corner the map never stretches).
- The chart's pills are placed by pure functions with unit tests (`ChartTopPillsTest`: no chip
  above the top of its column, none half on a thin bar, the line of now clear of the departure
  times in Plan B; `LineChipPlaceTest`).
- How the map frames the trip between the blue box and the sheet is a unit test of the paddings
  (`MapFramePaddingTest`); whether the route on screen really lies clear of the box shows only in
  the screenshot (`sim-map-sheet`), and a badge of another vehicle may always pass under the edge
  of the sheet, as anything of a map does.

What still needs eyes on the screenshots: a picture correctly made but drawn under another layer
or an overlay, and colours that make a whole pill look cut.

### Small screens

Nothing in the walkthrough assumes a size: gestures are fractions of the screen, lists are
scrolled until the control is found (up to 10–20 screens). Each screenshot is checked for texts
that reach past the round screen in its middle band: they are listed as the fact `clipped`
(`<screenshot>: <text> [box]`), counted as `clippedTexts` at the top of the report and noted at the
end of the screen's `.txt`. A hint, not a failure; a text shortened with "…" inside its box is not
seen by it (the screenshot shows that).

### What it does (standalone, the default)

**Both looks of the app** (`ui/Look.kt`, setting "Watch design"): `./gradlew :wear:uiWalkthrough
-Pnextstop.wear.looks=on` photographs every page twice on the same made-up data, as
`NN-new-label.png` and `NN-classic-label.png`, in German, with a board, the connections (both need
the network) and the wake-up alarm besides. About eight minutes.

No phone is needed: what the phone would send is made up (`wear/src/walkFixtures/.../WatchScenarios.kt`:
two favourites, one saved place, a planned trip, and one connection through Berlin with a change,
S5 Alexanderplatz → Ostkreuz, S9 → Adlershof, public stations only) and fed to the watch through
the same path the phone's data items take (`PhoneItems.take`, which `WatchDataService` calls for
every item of the phone). Each state is written anew right before its step, so it is never stale.
The made-up states come from their own node (`nsw-walkthrough`): a phone paired with the emulator
does not end them, and they end the trip again at the end of the run.

| Step | What it shows (screenshot labels) | Gestures |
| --- | --- | --- |
| launch | the start page (`start`) | |
| start page: crown and finger | the list scrolled (`start-crown-down`, `start-finger-down`) | crown, finger up |
| start page: planned trip | the planned trip with its countdown "los in 42 min · pünktlich" (`start-planned`), then gone again | |
| settings | the settings, scrolled to the end (`settings`, `settings-crown`, `settings-end`) | tap, crown, finger |
| settings: map brighter (rv142) | the switch "Karte heller anzeigen" / "Brighten screen on map", as it is, off by default (`settings-map-brighten`); skipped without it | crown / finger to it |
| settings: swipe back | the start page again (`settings-back`) | swipe from the left edge |
| map (rv142) | the map of the start page with the credit of the map data at the bottom edge (`map`; without a paired phone the sketch and "No phone connected"); back to the start page; skipped without the map button | tap, swipe from the left edge |
| live trip: on the way to the start | the trip page the app opens by itself (`trip-to-start`). rv122: where it does not, the step fails with what the watch holds (facts `storeAfterFeed`, `storeAfterWait`, `autoOpen`) and the page is opened as a tap on the trip's ongoing activity does (fact `openedByRequest`), so the steps after it still run | |
| live trip: boarding, on board | the calm view of the step (`trip-boarding`, `trip-on-board`) | |
| live trip: overview (swipe) | the whole connection (`trip-overview`, `trip-overview-crown`) | swipe to the left, crown |
| live trip: Plan B | its menu (`trip-plan-b`), closed again without picking | tap, swipe back |
| live trip: Plan B folded, open, detail | rv144watchplanb: the phone's Plan B under the change ahead (made-up state `PlanB`): folded (`trip-plan-b-folded`), unfolded with the plan's dashed card and a card per way (`trip-plan-b-open`, `trip-plan-b-open-crown`; facts `own`, `ways`), a way's page (`trip-plan-b-detail`, `trip-plan-b-detail-buttons`) left with "Zurück", never taken. The paired run has the same three steps, skipped where the phone sent no Plan B | tap, crown |
| live trip: back to the step (swipe) | the step again (`trip-action-again`) | swipe to the right |
| live trip: tight change | the change with its rating (`trip-change`) | |
| live trip: delayed, estimated time | +6 and the "ca." of an estimated time (`trip-delayed`; facts `delayShown`, `estimateMarked`) | |
| live trip: rescue offer | the phone's offer as a card (`trip-rescue`), put aside without switching | swipe back |
| live trip: walk to the end, arrived | `trip-walk-to-end`, `trip-arrived` | |
| complications | what the complications would show for the trip (facts only: they are drawn by a watch face) | |
| ambient mode | the trip in always-on (`ambient`), then woken again; skipped where the emulator gives no screenshot with the screen dimmed | sleep key |
| trip: swipe back | the start page with the trip card (`trip-swipe-back`) | swipe from the left edge |
| tiles | each of the eight tiles on the tile carousel (`tile-next`, `tile-livetrip`, ...), added, shown and removed through the debug surface of Wear OS (as Android Studio does it) | |
| trip ended | the start page without the trip (`trip-ended`) | |

The test fails (red in Gradle) where the app crashed or stopped responding during the run
(`crashes` and `anrs` at the top of the report; the cause is in `logcat.txt`), or where no report
was written. A step that does not find what it looks for is `failed` with a screenshot, and the
next one goes on.

### With the phone (paired, optional)

Checks the real way: the phone starts a live trip, the watch has to show it.

1. Start a phone emulator **with Google Play** (Device Manager: a phone image with the Play icon)
   and the watch emulator.
2. Pair them once: Device Manager → at the watch, the menu **⋮** → **Pair Wearable** (the Pairing
   Assistant), pick the phone, follow it (it installs the Wear OS app on the phone and pairs).
3. Install a **developer build of the phone app** on the phone emulator (run "app" once from
   Android Studio).
4. **Double-click `tools/watch-walkthrough-paired.command`** (or the run configuration
   "Watch walkthrough (paired)", or `./gradlew :wear:uiWalkthrough -Pnextstop.wear.paired=on`).

Before the test, the build (task `wearPairedPhoneTrip`) opens the phone app on the phone emulator
(the simulation runs only with the app in front) and asks it to start its simulated live trip, and after the run (`wearPairedPhoneTripStop`) to end it. The watch then has
60 seconds (`-Pnextstop.wear.pairedWait=90` for more) to show it; the steps shoot the trip, its
overview and the trip tile. The phone is the first running emulator that is not a watch, never a
phone on the cable (`-Pnextstop.wear.phone=emulator-5554` to name it).

The phone's side is the receiver of the simulated live trip (`ui.TripSimulationReceiver`, see
"Simulated live trip" above):

- a broadcast receiver of the developer build in the package `io.github.jnbp.nextstop`, for the
  action `io.github.jnbp.nextstop.debug.SIMULATE_TRIP` with the string extra `scenario`
  (the build sends `berlin-change`; `-Pnextstop.wear.scenario=…` for another), which calls
  `TripSimulation.start(scenarioId)`; and `io.github.jnbp.nextstop.debug.SIMULATE_TRIP_STOP` to end it;
- the simulated trip reaches the watch as every trip does (data item `/nextstop/trip`), marked
  `"sim": true`; the watch shows "Simulation" beside its clock and as the title of the trip tile, and
  the paired step takes only such a trip (`PairedContract.isPhoneTrip`), never a real one of the phone;
- the receiver answers `result=1` where it started the trip and `result=0` where it did not (a
  release build with the developer options locked, or no such scenario): the step is then skipped.

Where the phone app has no such receiver (checked with `cmd package query-receivers`) or no
phone emulator runs, the step says so and is **skipped**, not failed. The contract is written
down once, in `wear/src/walkFixtures/.../PairedContract.kt`.

### How it finds things on the watch

As on the phone, by test tag (`wear/src/main/java/io/github/jnbp/nextstop/wear/ui/WatchUiTags.kt`,
all `nsw_…`): every page of the navigation carries `nsw_page_<route>` (`nsw_page_start`,
`nsw_page_trip`, `nsw_page_settings`, see `Routes.kt`), the two pages of the trip
`nsw_trip_action` and `nsw_trip_overview`, and a few controls. `WatchDriver` adds the watch's
gestures to the phone's driver: `swipeBack()` (from the very left edge), `swipeToNextPage()` /
`swipeToPreviousPage()` (through the middle, never from the edge), `swipeVertical()` and
`rotary(detents)` (crown events of the rotary encoder; the fact says `injected`, `shell` where
only the shell's `input rotaryencoder` moved the list, or `none`).

### Things only a device shows

Whether the crown events reach the lists (the facts `crownDown`, `crown`), whether the debug
surface takes the tiles on the emulator image (`tiles`), and whether a screenshot in ambient mode
shows anything (`ambient`) depend on the emulator image; each step says what it saw and is
skipped, not failed, where the image cannot do it.
