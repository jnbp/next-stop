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
| watch 01–08 | start, map, live trip, overview, Plan B, Plan B detail, tiles |
