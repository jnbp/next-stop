# Store screenshots

Pictures for the Play Store listing and the website, taken by the app itself on emulators
(rv164). Nothing private is in them: the phone run searches between two public stations of
Berlin, the planned trips, the shared text and the live trip are the walkthrough's made-up ones,
the location is set to Alexanderplatz, the watch runs on made-up phone data.

## Running

Double-click `tools/store-shots.command`. It starts the emulators "Medium Phone" and
"Wear OS Small Round" (Device Manager) where they are not running, sets the location, and runs:

- `:app:storeShots` on the phone emulator: four passes, de-DE and en-US, light and dark, with
  the status bar in demo mode (12:00, full battery, no notification icons);
- `:wear:storeShots` on the watch emulator: de-DE and en-US.

In Android Studio the same is the run configurations "Store screenshots" (phone emulator
`emulator-5554`) and "Store screenshots (watch)" (`emulator-5556`).

Options (Gradle properties): `-Pnextstop.store.locales=de-DE`, `-Pnextstop.store.themes=dark`,
`-Pnextstop.store.from="S+U Alexanderplatz"`, `-Pnextstop.store.to="Potsdam Hbf"` (public places only).
`-Pnextstop.store.only=regions,shortcut` takes only those pictures and keeps the others (rv176;
double-click `tools/store-shots-nachholen.command`).
`-Pnextstop.store.only=features` (rv180; `tools/store-shots-funktionen.command`) takes the list, the
options, the sun side (from a search of its own along the Stadtbahn when the first one rides in
tunnels), where to board and the walk on the big map. The store run writes no cut-text
diagnostics and no text dumps (they took minutes on the page of a journey).

During the run the sun side shows on every ride above ground (the developer test "Sonnenseite
testen"); it and the choice between list and chart are put back at the end.

The data is live: run it in the daytime for full charts. A picture whose screen did not come
(for example no column to hurry for at that minute) is listed under `missing` in index.json;
the others are taken anyway.

## Results

- `app/build/outputs/store-shots/<locale>/<light|dark>/NN-key.png`, `index.json`, `report.json`
- `wear/build/outputs/store-shots/<locale>/watch/NN-key.png`, `index.json`
- copied by the double-click helper to `fastlane/metadata/android/<locale>/images/phoneScreenshots-raw/`
  and `…/wearScreenshots-raw/` (`<theme>-NN-key.png`; ignored by git). The final listing
  pictures (framed, with captions) are made from these.

index.json lists each picture with a caption key (`store_caption_<key>`); the captions are
written per language for the listing.

## Pictures

| Key | Screen |
|---|---|
| 01-start | start page |
| 02-chart | connections as chart |
| 03-chart-hurry | chart with an earlier column to hurry for |
| 04-journey | journey page |
| 05-notice-at-line | notice at its line (rv160) |
| 06-plan-b | Plan B under the change |
| 07-walk-map | the change's walk on the big map |
| 08-live-trip | simulated live trip |
| 09-live-plan-b | Plan B during the live trip |
| 10-planned-stack / 11-planned-timeline | planned trips on the start page and in "Meine Wege" |
| 12-map | map tab with live vehicles |
| 13-import | trip import sheet |
| 14-regions | regions and coverage map |
| 15-list | connections as a list (switched in the search options, then back to the chart) |
| 16-options | the search options open ("Optionen") |
| 17-sun-side | the sun side of a ride on the journey page (the developer test is on during the run) |
| 18-boarding | where to board for a short way at the change, on the journey page |
| 19-shortcut | the shortcut alert during the live trip (the made-up offer of the setup page) |
| watch 01–08 | start (01: the station nearby, 01b: scrolled to its departures, 01c: a planned trip), map (02, 02b: a stop opened from it), live trip, overview, Plan B, Plan B detail, tiles |

## Framed pictures (rv175)

`python3 tools/store_frames.py` turns the raw pictures into the listing pictures (Pillow, the app's
font Google Sans Flex, 1080 × 1920): two styles alternate, **F** (light, a wall of type, the phone
tilted in from the lower right; the last line of the headline in blue) and **H** (dark with a glow,
a big quiet word behind, an optional close-up of the raw picture). Which pictures, in which order,
with which headline per language: `tools/store_frames.json` (`play: true` marks the eight of Play).

- `fastlane/metadata/android/<locale>/images/phoneScreenshots/N_key.png`: the eight of Play
- `fastlane/metadata/android/<locale>/images/wearScreenshots/N_key.png`: the watch, unframed
  (Play wants the bare 1:1 screen of a watch)
- `docs/screenshots/<locale>/NN_key.png`: all of them at 720 × 1280 with 256 colours (well under
  500 KB each), for the website and the README

`python3 tools/store_feature.py` makes the feature graphic (1024 × 500, brand blue, headline per
language) as `fastlane/metadata/android/<locale>/images/featureGraphic.png`.
