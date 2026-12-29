# Regions and station packs

Next Stop finds journeys wherever one of its sources answers (BVG and VBB in Berlin and
Brandenburg, Transitous everywhere else). What makes a change good to follow, though, comes from
OpenStreetMap: entrances, lifts, platforms, stop positions, change walks measured over the walking
network, and boarding positions. That data comes in **station packs**, one per region. This page
says what a pack is, how the app gets it, what the user sees of it (the step "Deine Region" of
the setup, the card "Hier", the page "Regionen", the download manager), how to build packs for a
new region, and what has to happen to publish them. The rules of the tools themselves are in [tools/README.md](../tools/README.md).

## What is where

Since 0.4 every region is a download, Berlin too (decided 7 December 2026: "einfach alles über
die Pakete"; the setup asks for the user's region, see "The setup"). The files stay in the
repository: the unit tests read them, and a build can still bundle them (see "Build settings").

| Region | Station data in the repository | In the app (default, `nextstop.bundledRegions=none`) |
|---|---|---|
| Berlin | `app/src/main/assets/`: `osm-berlin.json`, `osm-change-positions.ndjson`, `transfer-walks-berlin.json`, `transfer-paths-berlin.json` | downloadable pack `berlin` (0.44 MB, 2.77 MB installed) |
| 15 German states | `app/src/main/assets/osm-regions/` | downloadable packs (12.9 MB together) |
| Everything else | built with `tools/build_packs.py`, not committed | downloadable packs |

Without a pack journeys still work everywhere; changes are then rated by rules of thumb and the
ways inside stations are missing. What stays built in, and why:

| File | Why it stays in the APK |
|---|---|
| `vbb-change-positions.ndjson` (0.2 MB, about 30 KB packed) | the VBB's own dataset of boarding positions (not from OpenStreetMap, not made by the pack tools); a pack holds only its four files, and the records are keyed by VBB numbers that only Berlin and Brandenburg use |
| `rail-tunnels-germany.json` | the tunnels of the map for all of Germany, not per region |
| `region-coverage.json` | what the page "Regionen" says of every country before anything is loaded |
| `osm-regions/index.json` | where the bundled packs lie; read only for packs that are in the build (none by default) |

A pack of region `<id>` is up to four files, the same whether bundled or downloaded (Berlin's
boarding positions are `osm-change-positions.ndjson` in the assets and
`osm-change-positions-berlin.ndjson` as a pack; `build_pack_manifest.py` renames them):

| File | Content | Built by |
|---|---|---|
| `osm-<id>.json` | stations (platform axes, entrances, lifts), stop positions, stop areas with their lines, line colours | `tools/build_station_asset.py` |
| `osm-change-positions-<id>.ndjson` | boarding positions for short changes (left out when empty) | `tools/build_station_asset.py` |
| `transfer-walks-<id>.json` | seconds of every change walk, with and without steps | `tools/build_transfer_walks.py` |
| `transfer-paths-<id>.json` | the ways of those walks, for the map | `tools/build_transfer_walks.py --paths` |

Region ids are lower-case words joined by hyphens and are the names of the Geofabrik extracts
(`luxembourg`, `czech-republic`, `nordrhein-westfalen`). `tools/regions.py` (`PACK_REGIONS`) has
the German and English name, the country and the Geofabrik address of each known region; a region
that is not listed still builds and is named after its id. Poland is built per voivodeship: the
ids are `poland-<Geofabrik's name>` (`poland-slaskie`: "Schlesien", "Silesia"), so save its
extracts as `poland-slaskie-latest.osm.pbf`. A region listed after its pack was built gets its
names without building anew: `build_pack_manifest.py` renames the regions it keeps (an empty
`--packs-dir` rewrites the manifest only).

## Pack format 2: the manifest

Downloadable packs lie flat in one folder on a plain file host, beside `manifest.json`:

```json
{
  "format": 2,
  "generated": "2026-12-02",
  "attribution": "© OpenStreetMap contributors, ODbL 1.0, https://www.openstreetmap.org/copyright",
  "cell": 0.1,
  "regions": [
    {
      "id": "luxembourg",
      "name": {"de": "Luxemburg", "en": "Luxembourg"},
      "country": "LU",
      "dataDate": "2026-12-01",
      "source": "https://download.geofabrik.de/europe/luxembourg-latest.osm.pbf",
      "files": [
        {"name": "osm-luxembourg.json", "url": "20261201-osm-luxembourg.json.gz", "compression": "gzip",
         "size": 98401, "sha256": "1236...", "rawSize": 418798, "rawSha256": "94e7..."}
      ],
      "cover": [[494, 59, 63], [495, 58, 63]]
    }
  ]
}
```

- `format`: the app reads format 2. A higher number means "made for a newer app": the app then
  uses nothing of the manifest and says so on the page "Regionen". Change the number only when an
  older app would misread the files.
- `dataDate`: the day of the OpenStreetMap extract. An installed pack with an older day is offered
  as an update.
- `cover`: where the pack has stations or stops, as cells of `cell` degrees (row =
  floor(latitude / cell), column = floor(longitude / cell)), written as runs
  `[row, first column, last column]`. It follows the outline of the extract (Geofabrik's `.poly`
  of the region) without the app having to carry polygons, and is the same grid the loader uses
  (`OsmStations.REGION_CELL`). A place within about 2 km of a cell counts as covered, so covers
  of neighbours overlap at borders.
- `stations` (optional, since 0.4): what the station file holds, counted by
  `build_pack_manifest.py` over all its stations: `{"platforms": 120, "entrances": 35, "lifts": 4}`
  (lifts are elevators; escalators are not counted). The tile "Bahnhöfe" of the step "Deine Region" names only what
  is there; a manifest without it is read as before, and the tile then names the kinds of a
  station file (`StationCounts`, `packParts`).
- `files`: `name` is the installed file (only the four names of the region's own pack are
  accepted), `url` its packed copy beside the manifest (a plain file name, never a path or
  another host), `size` / `sha256` of the packed bytes, `rawSize` / `rawSha256` of the unpacked
  file. `compression` is `gzip` (or `none`). Zstandard would pack about a fifth smaller, but
  Android has no decoder a pure Kotlin app can call, so gzip it is.
- A packed file is called `<day>-<name>.gz`. A new build therefore never overwrites a file a
  phone is loading, hosts and proxies may cache the files for ever, and only `manifest.json`
  changes.

Parsing and its checks: `data/RegionManifest.kt` (`RegionManifestTest`). The writer:
`tools/build_pack_manifest.py` (`tools/test_build_packs.py`); the test of the app reads a
manifest the tool wrote.

## How the app installs a pack

`data/RegionPackStore.kt` (pure JVM code, `RegionPackStoreTest`), driven by the download manager
(`data/RegionPackQueue.kt`) from `ui/RegionPacks.kt`:

1. Each file is downloaded into `files/osm-regions/.incoming/<id>/` as a part file named after
   its checksum. A download that stops (no network, the app goes to the background) is continued
   later with an HTTP `Range` request; a host that ignores ranges simply sends the file again.
2. The packed file must have the size and SHA-256 of the manifest, the unpacked file likewise;
   unpacking stops at `rawSize`, whatever the archive claims. Anything else is thrown away.
3. Install: the region is noted as "installing" in `files/osm-regions/installed.json`, the files
   are moved to `files/osm-regions/<name>` (the station file last), then it is noted as
   "installed". A process that dies in between leaves the note "installing"; the next start
   removes those files. A pack is there whole or not at all.
4. Update: the region is noted as "replacing" together with the installed version, the old
   files are moved aside (`<name>.old`), the new ones moved in, then it is noted as "installed"
   and the old files go. A process that dies in between leaves "replacing": the next start puts
   the old files back. An update that did not finish leaves the version before it.
5. The loaders have always looked in `files/osm-regions/` before the assets
   (`OsmStations.regionStream`, `ChangePositions.readRegion`), so an installed pack is read like a
   bundled one, into the same model; the rest of the app does not know the difference. Berlin
   is read as before, whole and as the base of the data (`OsmStations.load`,
   `ChangePositions.load`), only from its download first (`builtInStream`, `readBerlin`), else
   the assets, else nothing; when its pack is installed or updated both read it anew
   (`reloadBase`, called by `RegionPacks`) and the packs of the states are read again where the
   app looks next.
   `OsmStations` adds the covers of installed packs to its index of where each pack has things and
   reads a replaced pack anew. Because the file in the app's storage wins, a download that is not
   newer than the pack the app bundles (the day in the head of the bundled station file,
   `bundledPackDay`) is removed when the app starts (`shadowedDownloads`): otherwise an old
   download would hide the newer pack an update of the app brought.
6. Delete removes the files of that region and its note. Data already in memory stays until the
   app is closed. Storage is counted per region from the files on disk.

What went wrong is told apart by where it went wrong: reading from the host is a network
failure (what was loaded is kept), a file that is not the manifest's is an integrity failure
(thrown away), a write that fails is "no space" where the storage is full and a storage failure
otherwise (a good download is kept for the next try).

### When the app downloads

The rules are in `data/RegionPackPolicy.kt` and `data/RegionPackQueue.kt` (tests of the same names):

- a download **starts** only while a page of the app is on screen (battery rule: network only in
  the foreground or during a live trip). Only one **the user started** (Laden, Fortsetzen,
  Erneut versuchen, Aktualisieren, a tap in the setup) that runs when the app leaves
  the screen may end there; one that "Automatisch laden" queued by itself pauses there and goes
  on when the app is back (Play allows user-initiated data transfer jobs only for transfers the
  user started: `packTransferFor`; `RegionPacks` keeps the ids it queued by itself in `autoIds`,
  with the queue in the preferences, and the user's own ask for one of them makes it theirs). A
  user's download may end off screen on Android 14 and newer as a *user-initiated data transfer job* (`ui/PackTransferJob.kt`,
  permission `RUN_USER_INITIATED_JOBS`), scheduled while the app is on screen, shown with the
  download notification and ended as soon as no download of the user's runs (it checks this
  itself, and `RegionPacks` cancels it, `PackTransferJob.stop`, so its flag never outlives it; a job
  the system starts late, after that download ended, finishes at once); the download itself stays on the
  thread of the queue, the job only keeps the app allowed to finish it
  (`PackConditions.finishInBackground`, `packWaitReason(..., running = true)`). The next download
  of the queue then waits for the app to be on screen. Before Android 14 (and where the system
  stops the job) a running download stops in the background and goes on by itself when the app
  is opened again, also after the app was closed (the queue is kept in the preferences, the part
  files in the storage). Alternatives considered: a foreground service of type `dataSync`
  (another permission and a type Google wants replaced by such jobs) and WorkManager (a library
  more, and its work may start later in the background, which the battery rule does not allow);
- over any network, Wi-Fi or mobile data (decided by the owner on 9 December 2026: the packs are
  0.06 to 3 MB, so a rule for Wi-Fi only cost more than it saved). Until rv77 there was a switch
  "Nur im WLAN", a wait "Wartet auf WLAN" and a button "Mobil laden"; they are gone, and a queue an
  older version kept in the preferences ("id,total,metered,user") is still read, its mark for
  mobile data ignored (`decodePackJobs`);
- without a network it waits ("Wartet auf Netz"); a transfer that breaks because the network
  went is not a failure;
- "Automatisch laden" (off until the user goes on from the setup's step with its box "Automatisch
  nachladen" ticked, which it is when the step comes, or switches it on on the page "Regionen")
  loads packs without asking (`packAutoDownload`): the pack of the region where the phone is (now,
  and later wherever the phone is while the app is open) and those of the regions of the last
  journey search or departure board (`packAutoPlaces`: a search for Zurich brings Switzerland,
  with the quiet notification below). Not the middle of the map: panning across a continent
  loads nothing. Like every download over any network, and started only on screen. Quick
  searches one after another do not pile up: a download it queued for a place left behind that
  has not started yet is dropped (`packAutoStale`; started, paused and the user's own stay), and
  switching it off drops its waiting ones too;
- one download at a time, in the order they were asked for;
- the manifest (a few kilobytes) is fetched by itself at most once a day while the app is on
  screen (`manifestDue`), and whenever the page "Regionen" or the step "Deine Region" is opened;
- a build that names no host (`nextstop.regionPacksUrl` empty) asks no host at all.

### The notification

A quiet notification follows the downloads (`ui/PackNotifications.kt`, rule `nextPackNotice` in
`data/PackNotice.kt`, `PackNoticeTest`): "Stationsdaten für Berlin werden geladen" with a bar (in
steps of ten percent, so it changes at most ten times), then "Stationsdaten für Berlin geladen"
("Umstiege dort werden jetzt genauer bewertet."). A failure is never announced, and a further try
the app makes by itself shows no progress.
A download that waits (for a network, for the app, for its next try) or is cancelled takes it away; the next download
replaces the end of the one before. Its own channel "Stationsdaten" (`station_packs`, low
importance: no sound, no vibration, no pop-up, no badge), apart from the channels of the live trip
(`AppChannel`), whose routing it does not touch. Without the permission to post notifications
(Android 13 and newer) or with notifications of the app switched off nothing is shown; the
downloads are the same. The transfer job of Android 14 shows the same notification under the same id.

### The download manager

Per region one of: not loaded ("Stationspaket verfügbar · 1,2 MB", Laden), queued, loading
(bytes and a bar; Anhalten, Abbrechen), paused by the user (Fortsetzen), waiting (for
a network, for the app to be on screen), loaded ("Geladen · 0,7 MB · Stand 01.12.2026",
Löschen), newer data available (Aktualisieren), failed: calmly "Lädt später weiter" (only a phone
without room or that cannot write says why; "Erneut versuchen" tries at once). A failed download is
tried again by itself after 15 s, 1, 5, 30 minutes and then every 2 hours (`packRetryWaitMillis`),
under the same rules as every download (on screen or during a trip, with a network), an automatic
one only while its region is still wanted; what was loaded is continued. Where the host no longer has
the file of the manifest (HTTP 4xx, another checksum), the manifest is fetched anew before the next try. The page shows it in three places with the same controls (`PackControls` in
`ui/RegionPacksUi.kt`): under "Hier", in the list "Geladene Stationsdaten" (header "3 Regionen ·
5,1 MB auf dem Handy", "Alle aktualisieren", "Alles löschen" with a second question) and in the
region's own row under its country. Cancel drops the part files; pause keeps them.

## What the user sees

Code: `ui/RegionHereCard.kt`, `ui/RegionsPage.kt`, `ui/RegionPacksUi.kt`; the rules of what
shows when are pure functions in `data/RegionOverview.kt` (`RegionOverviewTest`).

**The setup** (`ui/SetupRegionPage.kt`, rules in `data/RegionSetup.kt`, `RegionSetupTest`). With
a pack server in the build, both paths of the setup have the step "Deine Region" ("Your
region"), after the position was asked for (quick path: welcome, view, position and
notifications, region, done; detailed path: after "Permissions", before the watch). Since rv77
(the owner's design of 9 December 2026; before it, rv70, two choices "Automatisch" / "Selbst
auswählen" and a list) the page reads from top to bottom, inside the wizard's own "Zurück" /
"Weiter" and "Überspringen":

- **Header**: a small line drawing of a change (two platforms, a dotted walk between them, a
  chip "4′"; a Compose Canvas, silent to TalkBack) beside the title "Umstiege, die stimmen" and
  one line: "Die App weiß, wo Bahnsteige und Aufzüge liegen – und wie lange du wirklich brauchst."
- **One card**:
  - where the phone is (the last fix any app got, `lastKnownLocation`, else the one Next Stop
    has; nothing new is asked of the phone): a ring (full with a tick: loaded; filling: loading;
    an arrow: not loaded), "Du bist in" / "Berlin" / "geladen · 2,8 MB" ("wird geladen", "noch
    nicht geladen", for a place without a pack "keine Stationsdaten verfügbar"), `setupHere`.
    Where the position is not known: "Die App lädt deine Region, sobald sie weiß, wo du bist."
    Never a place only looked at;
  - "Datenlage hier: Gut" (the verdict of the region, below) with three tiles: Fahrplan
    ("vollständig", "teilweise", "keiner", "unbekannt"), Echtzeit (`realtimeTile`: in Berlin and
    Brandenburg the app's own sources as switched on now, e.g. "BVG, VBB"; in a country that is
    one pack the operators with live times that Transitous's feed list names, three at most,
    "... u. a." where there are more; in a part of a country, or where the list names data sets,
    only "überall" / "teilweise" / "keine"; "unbekannt" where region-coverage.json says
    nothing), Bahnhöfe (what the pack holds, `packParts`: from the manifest's counts where it has
    them, else the kinds of its files: "Wege, Aufzüge, Ausgänge, Gleise"; "keine" without a
    pack). For a country of several regions one more line: "Deutschland insgesamt: Gut bis sehr
    gut" (`countryVerdictRange`); a country of one region has no such line (it would say the same);
  - the switch **"Automatisch nachladen"** (rv99regions: a switch, as the same setting on the
    page "Regionen & Daten" and every on/off setting of the setup; check boxes stay for picking
    regions from a list), on when the page comes: "Wo du bist und wohin du suchst. Suchst du
    z. B. in Zürich, kommt die Schweiz dazu – mit leiser Mitteilung." On is "Automatisch laden"
    on (`packAutoDownload`, `packAutoPlaces`);
  - the fold "Welche Daten sind das?": Bahnsteige und Gleise, Ein- und Ausgänge, Aufzüge und
    Rolltreppen, Gemessene Umstiegswege, each with a small drawing and one line of what it is for,
    and a footnote "Aus OpenStreetMap, 0,1 bis 3 MB pro Region. Weder dein Standort noch deine
    Suchen werden gesendet, nur welche Region geladen wird." (The design said "Nichts über dich
    wird gesendet"; the host does see the IP address and the app's name, as the privacy policy
    says, so the line names what is not sent.)
- **On**: under the card only "Mehr musst du nicht tun. Ausgeschaltet wählst du die Regionen
  selbst aus."
- **Off**: "Selbst auswählen" with the countries that have packs as tiles, two by two
  (`countriesByNearness`: the country where the phone is first, then by the distance of their
  nearest region, `regionDistanceKm` over the covers of the packs; without a position in the
  order of their names), the first six and "Alle N Länder ›". A tile: name, verdict, and "16
  Regionen", "2 von 16 geladen" or, for a country of one region, its size, "wird geladen" or
  "geladen" (`countryTile`), with a small ring while loading or when all is there. A country of
  one region loads with a tap; a tap on a loaded one asks "Luxemburg entfernen?". A country of
  several opens a sheet: "Deutschland", "16 Regionen · zusammen 13 MB", a close button; then
  the row "Alle Regionen · 12 MB" with a box of three states (`allRegions`: none, some or all
  ticked; ticking loads what is still missing, unticking a box ticked through cancels the
  downloads running and keeps the packs on the phone; inert when there is nothing to do); under
  "NACH NÄHE" (`regionsByNearness`; "REGIONEN" without a position) the regions, the one where
  the phone is first with "Du bist hier"; each with a box (ticking loads at once, unticking a
  loaded one asks to remove it, a loading one is cancelled), its verdict and what it lacks
  ("Nur Fahrplan, keine Echtzeit", `regionGap`), "wird geladen" with a bar, or its size; "Fertig" at the
  bottom.

The setup's "Weiter" (and a swipe on) applies the box (`RegionStepChoice`, rule
`regionStepLeave`): ticked switches "Automatisch laden" on (`RegionPacks.chooseAutomatic`; the
setting on the page "Regionen" is the same switch), and the pack of the region where the phone
is starts at once where it is known, else as soon as the start page knows the position;
switched off leaves it off. "Überspringen" applies nothing. Packs tapped in the grid or the sheet are
the user's own downloads (they may finish off screen) and keep loading while the setup goes on.
Alternatives considered: the box as a switch (a switch reads as a setting that acts at once,
here the choice is applied with "Weiter"), and the sheet's list inline under the tile (Germany's
16 rows push everything else away).

The list of the host is asked for when the step comes on screen (as when the page "Regionen" is
opened); without a network the status row says that it loads once the position is known and the
grid says that the list cannot be reached. The last page of the setup still says in one sentence
that the app offers the data of another region when the user is there.

**After an update** (`ui/RegionUpgradePage.kt`, rule `regionUpgrade` in `data/RegionSetup.kt`,
`RegionUpgradeTest`). Those who finished the setup in 0.3, when Berlin and the German states were
built in, never saw the step, and that data is a download now. On the first start of a build that
names a pack server, the same page comes once in place of the app, on the plain ground of the setup,
with one more line under the title: "Seit diesem Update sind die Stationsdaten nicht mehr fest in
der App, auch die für Berlin nicht." ("Since this update, station data is no longer built into the
app, not even for Berlin."), only what changed, since the text of the step below says what the data
is for; the same card with the box "Automatisch nachladen" ticked, and at its foot "Später" (a text
button, applies nothing: a download the page started by itself because the box was ticked is
cancelled again, as is the case with Back) and "Weiter" (applies the box). "Später", "Weiter" or Back close
it and mark it seen (`regionStepSeen` in the app's preferences, kept by a reset of the settings);
the app then starts as after the setup. It does not come where the setup is still to come (a new
install has the step there; finishing or skipping a setup with the step marks it seen), where it was
seen, where a region is on the phone already (then it is only marked seen, read from the packs' note
`installed.json` without network: `RegionPackStore.hasRegions`), or in a build without a server
(nothing marked, so a later build with one still asks). The list of the host is asked for only while
the screen is shown. Alternatives considered: a card on the start page (easy to miss, and the start
page would show journeys rated without the data first) and the whole setup again (too much for one
change).

**The card "Hier"** lies among the cards of the start page (in their scrolling column, so it
covers no field): "Du bist hier: Luxemburg" (standing there; no article to get wrong, "in
Schweiz") or "Luxemburg: das geht hier" (only looked at), the verdict in one word, the five
marks, two plain sentences ("Abfahrten und Verbindungen nach Fahrplan; keine Echtzeit. Wege im
Bahnhof erst nach dem Laden."), and "Laden (0,2 MB)" / "Nicht jetzt" / the link "Alle Regionen".
Where there is nothing to load (the pack is in the app or on the phone, or the build names no
server) it has the verdict and "OK" only, without any tone of an error.

- "Here" is the region of the phone's position (the one the app has anyway for the dot on the
  map; nothing more is asked of the phone), else the first place the app looks at outside
  Berlin: the origin of a search, the middle of the map (`regionHere`). A region is known by the
  cover of its pack: on the phone, in the app, or in the manifest. A place no pack covers has no
  "here" (abroad without a manifest the card stays away; the page still lists the country).
- Standing in a region, the card comes once per region, whatever its pack. For a region that is
  only looked at, it comes only with a pack to load, only after a journey search or a departure
  board there (moving the map does not count: panning across Germany leaves no trail of cards),
  and at most one such card per run of the app (`hereCard`; the region of that one card is
  kept in memory, not in the preferences).
- Closed once ("Nicht jetzt", "OK"), the card of that region never comes again (`hereSeen` in
  the preferences); a pack loaded from the card closes it. The page has everything.
- In Berlin there is a card like anywhere else unless Berlin is built into the build (then none:
  everything is there).

**The page "Regionen"** is a sheet, opened by "Alle Regionen", by the entry under the data
sources on Settings > Advanced, by a tap on the note "Daten: Transitous" and on the line "Daten:
... · Echtzeit: ..." at the foot of a journey. From top to bottom: "Hier" (the same content as
the card, with its pack); the download manager and the switch "Automatisch laden" (left out in a build without
a server while nothing is loaded); the countries. The user's country comes first (where "here"
is, else the country of the phone's locale), the others by name in the language of the app.
rv104 (the owner read "Gut" in Bavaria as "no live times for me"): next to the verdict word a
positive line says what is live there (`RealtimeOffer`, `data/RealtimeOffer.kt`): in Berlin and
Brandenburg "Echtzeit: Fern-, Regional- und Nahverkehr"; in the rest of Germany "Echtzeit:
Fernverkehr ja · Regionalverkehr teilweise · Nahverkehr teilweise" (long-distance trains from
DELFI and, where it has none, the HAFAS stand-in of RideLive.kt; regional and local traffic as
far as the national feed carries it); elsewhere the operators with live times by name (a whole
country), or how many of its data sets have them, "Echtzeit bei allen Datenquellen", or "Alle
Verbindungen nach Fahrplan". The table knows nothing per mode outside Germany, so nothing per
mode is said there. It stands in the detected-region card, short in the rows of countries and
of regions, and in the card of a tapped area of the map; the gap line under a region then names
only what its stations lack (`regionStationGap`). The legend of the marks stands at the top of
the list of countries, under its header (rv104; it was after the last country).

A country is a row with its verdict and what is loaded of it
("0,9 von 3,8 MB auf dem Handy"; before loading the download, "Stationsdaten zum Laden · 1,8 MB"). The verdict is that of the least of its regions; where its regions
differ it reads as a range from the least to the best ("Gut bis sehr gut", `countryVerdictRange`;
a single word where they agree or the least is "Unbekannt"). Since rv77 a region under its
country also says what it lacks, in the words of the setup's sheet ("Nur Fahrplan, keine
Echtzeit", "Wege im Bahnhof nach dem Laden"; `regionGap`, `verdictLine`). It folds out to its regions (the 16 states of Germany, the
voivodeships of Poland; a country that is one pack or none has no level below it) and to
"Verkehrsunternehmen und Datenquellen": the feeds of that country as Transitous's feed list
names them, each with a mark for live times and for notices, capped ("... und 80 weitere"); a
"... flex" feed is shown under its operator's name. Where the list names mostly titles of data
sets rather than operators (France, Monaco: "datasetsOnly" in region-coverage.json, see
tools/build_region_coverage.py), there is no list but the count: "459 Datensätze bei
Transitous, davon 205 mit Echtzeit".
For Germany the list starts with the sources the app itself asks in Berlin and Brandenburg as
they are switched on now (BVG, VBB with the official API when it is on, Transitous as stand-in)
and a link to Settings > Advanced > Datenquellen; the entry "Regionen" stands right under that
list, which is the way back.

**Who sees it.** `regionsFeatureOn`: with `nextstop.regionPacksUrl` set, everyone, and the
developer option "Regionen-Pakete (Vorschau)" is gone. Without it, only with that developer
option on; then nothing can be loaded and the page says so in one plain line.

### Since rv83: "Regionen & Daten", the coverage map, the line on the start page

The owner's requests of 9 December 2026, which change parts of what is written above:

- **The setup** no longer asks about connections in full screen ("Zwei Karten" / "Einzelseiten");
  the default stays, the option is in the settings. The step "Deine Region" names the region
  detected right now (by position; a place only searched never counts) with its level once its
  data is there, in plain words: "Berlin · Sehr gut: Echtzeit, Gleise, Umstiegswege", or "Nur
  Fahrplan" (`regionExpect`, `expectLine` in `data/RegionSetup.kt`; `ui/RegionDetected.kt`).
  With "Automatisch nachladen" ticked that region loads at once on the page, with a bar, as the
  user's own download (`setupLoadsHere`; it may finish off screen); the user may go on. No
  region known: "Noch keine Region erkannt" and "Selbst auswählen", which opens the countries
  while the box stays as it is. Below the card, the compact coverage map.
- **The coverage map** (`data/CoverageMap.kt`, `ui/CoverageMapView.kt`): the countries of the
  world (coarse) and of Europe and, as areas of their own because they are packs of their own,
  the 16 German states and the 16 Polish voivodeships, filled in the colour of their level
  (legend: the four levels and "Auf dem Gerät"; rv99regions: one line under it says what the
  two best mean, "Sehr gut: Echtzeit überall und gemessene Umstiegswege. Gut: Echtzeit, aber nur zum
  Teil oder ohne gemessene Umstiegswege." (as `regionVerdict`: "Gut" is also full live times
  without measured change walks), so Poland or Czechia greener than most German states reads as intended: they have
  live times throughout, the German states outside Berlin and Brandenburg only in part), a dark outline where the data is on the phone
  (dashed while it loads), a dot where the phone is. The level of an area is what its data gives
  once its pack is there (`regionExpect` with the parts the host offers, as the card of the
  detected region says it): Berlin with its full pack is "Sehr gut" before it is loaded; the
  outline says whether it is. Areas too small to see keep a dot of their colour, but only where
  they have data or a pack (a grey dot for Liechtenstein read as the phone's position). Web
  Mercator. A state without a row of its own (before a manifest came) takes what the table says
  of its country without a pack, so never "Sehr gut" (rv95; not the least of the rows there are,
  which before a manifest is Berlin's alone). When the page opens it shows the whole world and,
  once the map is in view (rv99regions, `coverageInView`: nearly its full width and three
  quarters of its height in the window; the setup builds its pages ahead and shows the map below
  the fold, so the flight was over before anyone saw it), holds it 1.2 s and flies (2.5 s, a gentle ease-in-out; rv95: a region found during the hold waits out
  its rest; a jump where the system has animations off; two fingers end the hold or the flight)
  to the region detected or looked at with its neighbours, or to all of Europe where none is known. Two fingers zoom and move the map, a double tap zooms in
  (limits: the whole world out, about a city in); a drag with one finger stays the page's (it
  scrolls, or swipes the setup) and the map says "Mit zwei Fingern verschieben" for two seconds
  (rv89 review, `mapGestureStep`); "Ansicht zurücksetzen" brings the region back.
  A tap shows the area's name, level (once: below it only what the region lacks) and size with
  "Laden" or "Löschen", and (rv99regions) zooms gently there in 0.7 s (`coverageTapBox`: the area
  with half its size around, at least 2 degrees tall; "Ansicht zurücksetzen" goes back); the smallest area under
  or near the finger (10 dp on the screen, at any zoom) wins (Berlin in Brandenburg, Bremen,
  Hamburg). The outlines are `app/src/main/assets/coverage-map.txt` (about 43 KB, 18 KB packed),
  built by `tools/build_coverage_map.py` from Natural Earth (public domain; 1:110m countries of
  the world, 1:50m countries of Europe, simplified harder far from the packs, 1:10m states); the
  licence screen lists it. No tiles, no network. The outlines also name the country of a
  position no pack covers ("Du bist in der Schweiz", `mapPlaceAt`, `regionOfPlace`), before the
  time zones; such a country shows its level, what it lacks, and the nearest regions with
  station data (`nearestPacks`). The regions go by one position on every page
  (`regionPosition`: the app's own fresh fix, else the last fix any app got, looked at every
  5 s while a page is on screen).
- **"Automatisch"** loads in the background while the app is open and while a trip runs
  (`TripService` in the foreground; battery rule), with the quiet notification "Stationsdaten".
  It is information, not a task: the start page has no card and no map any more, only one quiet
  line while a region loads, or where the phone stands in a region without its data while
  "Automatisch" is off (`startHint`); a tap opens "Regionen & Daten".
- **Settings**: "Regionen & Daten" is an entry of its own on the settings page, above "Advanced"
  (no longer a group on "Advanced"). The page: the detected region with its level (and "Laden"
  where "Automatisch" is off), the coverage map, the switch "Automatisch laden", the downloaded
  regions one line each (size, date, "Aktualisieren", "Löschen"; "Alles löschen" a quiet link at
  the end, asked in a dialog), the countries with their levels.

### Since rv105world: any number of regions, any country

The app reads a manifest of the whole world (about 250 regions in 92 countries, some 0.5 MB;
`MANIFEST_MAX_BYTES` is 4 MB) the way it read 40: fetched and parsed on the IO thread, looked up
by id (`RegionManifest.region`, `regionRows`), the rows kept until the manifest, the installed or
the bundled packs change. Nothing assumes Germany, Poland or Europe:

- **Countries.** A country is every row of its code; one row is the country itself, several fold
  out (the United States: 51). Countries of the coverage table without a pack keep their row
  `country-xx`; a country with packs has none. Packs outside Europe are offered like any other
  (the owner, 10 December 2026: worldwide search comes in 0.4 too), with no hint.
- **Where the phone is.** A place held by several covers goes to a region whose cells hold the
  place itself; of those, one lying inside another (`coverLiesIn`, 90 % of its cells) wins, the
  smallest such (`regionIdAt`): Singapore, cut out of the extract of Malaysia, Singapore and
  Brunei, wins over Malaysia; Berlin over Brandenburg. Neighbours that only share the cells along
  their border (Frankfurt (Oder) and Slubice) keep the order of the covers, the packs on the
  phone first. A place between the covers of a country
  of several packs (a village in Nevada) is in the nearest region of that country within 150 km
  (`regionOfPlace` with `nearestRegionOfCountry`): such a country has no row of its own to fall
  back on.
- **The coverage map.** Areas are the countries and the German and Polish states; a region of
  another country (a US state, a French region) is coloured and outlined as part of its country.
  A tapped country of more than four regions says "3 von 51 Regionen geladen" and lists only the
  region of the phone, those loading and those on the phone (at most three), then "Alle 51
  Regionen stehen in der Liste der Länder." (`areaRows`). Countries with packs but no outline in
  the asset (Singapore, Hong Kong, Bermuda) get the box around their covers as an area
  (`coverageMapWithPackAreas`), drawn as a dot at most zooms. Alternatives considered: outlines of
  the US states and other sub-regions in the asset (more than doubles it, and Natural Earth's
  admin-1 outlines do not match Geofabrik's regions everywhere) and listing all regions in the
  card (51 rows under a map).
- **Lists.** The page "Regionen & Daten" and a country's sheet in the setup are lazy lists; the
  order by nearness measures each region once (`countriesByNearness`, `regionsByNearness`; it was
  once per comparison, which with the cells of the US states took seconds on the main thread).

Tests: `RegionWorldTest`.

## What the app says a region offers

`data/RegionCapabilities.kt` and `data/RegionCoverage.kt` (tests of the same names):

| Mark | Yes | Partly | No |
|---|---|---|---|
| Fahrplan | a source answers there | | |
| Echtzeit | the app's own sources (Berlin, Brandenburg); a country whose feeds nearly all have a realtime feed | some feeds do | none does |
| Störungsmeldungen | the app's own sources | a realtime feed says it carries alerts | no realtime feed |
| Stationsdetails und Umstiegswege | a pack with measured walks is on the phone | a pack without walks | no pack |
| Einstiegshinweise | the pack has boarding positions | | it has none |

Realtime and alerts per country, and the operators the page lists, come from
`app/src/main/assets/region-coverage.json`, made by `tools/build_region_coverage.py` from the
feed list of Transitous (see below). A country the
table does not have is shown as "unbekannt"; the committed file is an empty placeholder, so
nothing is claimed before the script was run. The verdict is one word: "Sehr gut" (timetable,
realtime throughout, measured walks), "Gut" (timetable and at least some realtime), "Nur
Fahrplan" (no realtime), "Unbekannt".

Two things follow from the same data everywhere in the app, not only on that page:

- A list of journeys of which no ride has live times shows "Fahrplan · vor 10 s" instead of
  "Live · vor 10 s" (`LiveFreshness.mark`, `journeysCarryRealtime`).
- Where the app looks at a place without measured walks, the sheet "How transfers are rated"
  says in one line that the levels there are rules of thumb.

## Build settings

Both are Gradle properties (`gradle.properties`, or `-P` on the command line):

| Property | Default | Meaning |
|---|---|---|
| `nextstop.regionPacksUrl` | empty | The one address the manifest and the packed files lie under (must be https). It becomes `BuildConfig.REGION_PACKS_BASE_URL`. Empty: the app asks no host and shows downloads as "nicht verfügbar". |
| `nextstop.bundledRegions` | `all` (`gradle.properties`: `none`) | Which regions go into the APK: `all` (Berlin and every pack of `app/src/main/assets/osm-regions/`), `none` (every region a download), or ids separated by commas (`berlin,brandenburg`). Regions left out are filtered by file name (`androidResources.ignoreAssetsPatterns`: `*-<id>.json`, `*-<id>.ndjson`, and Berlin's `osm-change-positions.ndjson`); the committed files stay where they are. The app tells whether Berlin is built in by `osm-berlin.json` at the top of its assets (`berlinBuiltIn`). |

Sizes (data of 2026-11-13; inside the APK measured as deflated with zlib level 6, as assets are
stored): the 15 states are 58.0 MB as files, about 13.2 MB inside the APK; Berlin's four files
are 2.77 MB, about 0.45 MB inside the APK. `nextstop.bundledRegions=none` therefore makes the APK
about **13.7 MB smaller** than `all`. As downloads the 15 states are 12.9 MB together, between
0.06 MB (Bremen) and 3.0 MB (Nordrhein-Westfalen), and Berlin 0.44 MB.

## Hosting

The packs need a host that serves static files over https and nothing else. Decided: **GitHub
Releases** of the public repository. The alternative is kept here for the day it is needed.

| | GitHub Releases | Cloudflare R2 |
|---|---|---|
| Cost | none for a public repository | free up to 10 GB stored and a monthly allowance of requests, then pay per use; no charge for traffic |
| Limits | 2 GiB per file, 1000 files per release; no stated limit on downloads | per account |
| Setup | none beyond the repository | an account, a bucket, a public domain |
| Ranges (resume) | yes | yes |
| Who sees the download | GitHub (github.com, then its asset host after a redirect) | Cloudflare |
| Upload | `gh release upload` | `wrangler r2 object put` or any S3 client |

(Limits as documented by the hosts in 2026; check them before relying on a number.)

**Privacy.** A download is a plain https request from the phone to the host. The host learns the
phone's IP address, the time and which region was asked for, and the app's User-Agent (name and
version). The app sends no account, no device id and no position. This belongs into the privacy
policy before the feature is released (today the policy names the timetable sources and the map
tiles only).

**Address.** Use one fixed release with its own tag, not "latest" (the latest release of the
repository is an app release without a manifest):

```
nextstop.regionPacksUrl=https://github.com/jnbp/next-stop/releases/download/packs/
```

**What has to happen to publish packs** (first published on 7 December 2026 as the release `packs`
with 24 regions outside Germany; Berlin and the 15 states were built the same day into a second
folder, `packs-out-2`, holding only their 61 packed files and the new `manifest.json` of all 40
regions; upload its files, then its manifest, as below. The steps stay the same for a newer build):

1. Build the packs (below) into one folder; check `manifest.json` (names, days, sizes).
2. Create the release `packs` of the public repository and upload the folder (commands below).
   The files first, the manifest last.
3. Set the property in `gradle.properties` (or pass it with `-P` to the release build):
   `nextstop.regionPacksUrl=https://github.com/jnbp/next-stop/releases/download/packs/`.
   From that build on the regions are on for everyone and the developer option disappears.
4. Before the release: name the download host in the privacy policy (see "Privacy" above) and
   try one download, one update and one delete on a phone.

A later build of the packs is published the same way; phones see it as "Neuere Daten
verfügbar" within a day.

```bash
gh release create packs --title "Station packs" --notes "Station data (c) OpenStreetMap contributors, ODbL 1.0" || true
gh release upload packs /tmp/packs/*.gz              # new files first; names carry their day
gh release upload packs /tmp/packs/manifest.json --clobber   # then the manifest that names them
# a week later: delete the packed files of older days (gh release delete-asset packs <name>)
```

OpenStreetMap data is under the ODbL: the release notes and the page "Regionen" carry the
attribution, and the manifest has it in `attribution`.

## Building packs

Needs Python 3.8 or newer with `osmium` (pyosmium 4 or newer; `pip3 install --user osmium`) and no
network. Download the extracts from Geofabrik (`https://download.geofabrik.de/europe/<id>-latest.osm.pbf`),
then:

```bash
tools/build_packs.sh ~/osm /tmp/packs                 # every *.osm.pbf of the folder, smallest first
tools/build_packs.sh ~/osm /tmp/packs luxembourg      # one region
python3 tools/build_packs.py --out /tmp/packs --region saarland ~/osm/germany-latest.osm.pbf   # a German state
python3 tools/build_packs.py --out /tmp/packs --list ~/osm/*.osm.pbf                          # print the steps only
```

Per region it runs `extract_osm_pbf.py` (stations), `build_station_asset.py` (pack),
`walk_graph.py` (walking network), `build_transfer_walks.py` (walks and their ways) and
`build_pack_manifest.py`. The region of a file is its name and covers the whole file (its box
is read from the file's header); a German state is cut out by its stop ids as the bundled packs
are; `germany-latest.osm.pbf` gives the 15 states; Berlin is skipped there: its pack is made from
the files the app's own Berlin build writes (`tools/build_station_asset.py`,
`tools/build_transfer_walks.py` into `app/src/main/assets/`):
`python3 tools/build_pack_manifest.py --packs-dir app/src/main/assets --out <folder> --only berlin --data-date <day>`.
The 15 states of the repository likewise: `--packs-dir app/src/main/assets/osm-regions`. Finished steps
are skipped on the next run (`--force` builds anew), intermediate files and one log per region are
in `<out>/.work/`. Regions already in the manifest of the output folder stay in it, so countries
can be built one at a time. The output folder without `.work` is what goes onto the host.

Measured on the 4-core, 4 GB Linux VM of the Mac (extracts of 2026-12-01):

| Region | Extract | Time | Stations | Stop areas | Change walks | Download | Installed |
|---|---|---|---|---|---|---|---|
| Luxembourg | 46 MB | 13 s | 73 | 2,775 | 1,102 | 0.16 MB | 0.71 MB |
| Hungary | 332 MB | 79 s | 1,433 | 23,186 | 8,775 | 1.18 MB | 5.05 MB |
| Denmark | 499 MB | 82 s | 573 | 8,612 | 3,618 | 0.43 MB | 1.66 MB |
| Switzerland | 553 MB | about 3 min | 1,865 | 23,488 | 15,632 | 1.63 MB | 7.13 MB |
| Belgium | 700 MB | 123 s | 684 | 34,605 | 11,399 | 1.51 MB | 6.66 MB |
| Austria | 817 MB | about 3.5 min | 1,579 | 34,753 | 10,984 | 1.81 MB | 7.62 MB |
| Czechia | 955 MB | about 3 min | 2,712 | 33,248 | 17,572 | 2.11 MB | 9.11 MB |
| Netherlands | 1,414 MB | about 4 min | 562 | 29,173 | 20,133 | 1.54 MB | 7.05 MB |

Roughly 20 to 35 seconds per 100 MB of extract, more where stations are dense (the walking
network dominates). Austria and Czechia were built with the work files on the Mac's own disk through the VM's
mount, which is slower than the VM's disk. Expect 6 to 10 minutes for Poland (not built
yet: its extract was still downloading). The pass caches of a region take 100 to 600 MB in
`.work/cache-<id>/` and can be deleted once it is built.

What the packs of other countries do **not** have yet: name rules for station words of other
languages (see the i18n audit), and, by default, boarding positions. Stations, entrances, lifts,
stop positions and measured walks work as in Germany.

**Boarding positions outside Germany** (`build_packs.py --generic-boarding`, which passes
`--generic-change-positions` to `build_station_asset.py`; off by default). The rule itself was
never Berlin's alone: for every pair of lines calling at a station complex it takes the platform
of each (from the route relations), the direction of travel (from the stops before and after) and
the shortest way between the two platforms over the mapped steps, lifts and footways, and says
how far along the arriving train that way starts. Two things kept it to Germany: a record needs
an id for each of its four stations and only VBB numbers and German DHIDs counted, and only
routes named like S- and U-Bahn lines (`S1`, `U55`) were read. With the flag a station without
either gets `ref:IFOPT`, else `uic:<uic_ref>`, else `osm:<type>/<id>` (the app matches such
records by station name), regional lines count too, and line names may look like `RE11`, `R32`,
`CFL-60`. Long-distance trains stay out. Luxembourg then has 369 records at 23 stations,
Switzerland 8,050 at 597 (2.9 MB unpacked; four of five say "same platform"). Not switched on for
the packs because nothing of it has been checked on a platform or against the line names
Transitous sends there: do that for a handful of stations first.

### The whole world (0.4)

`tools/build-world-packs.command` (double-click on the Mac; no Homebrew needed) builds a pack
for every country where Transitous has a timetable: 248 regions in 92 countries, listed in
`tools/world-packs.tsv` (id, country, extract size, Geofabrik address, German and English name,
an optional box, options). `tools/regions.py` reads the names and countries from that list, so
`build_pack_manifest.py` names every region. The 40 regions published in December 2026 keep their
ids; large countries are Geofabrik's sub-regions, each its own pack: the German states, the Polish
voivodeships, the old French regions (`france-<name>`), five parts of Italy (`italy-<name>`), the
Spanish communities (`spain-<name>`, the Canaries `canary-islands`), England, Scotland and Wales,
the US states (`us-<name>`, Puerto Rico apart), ten Canadian provinces (`canada-<name>`; the three
territories have no feed), the eight regions of Japan (`japan-<name>`), the six zones of India,
the five regions of Brazil; of Russia only the districts of Moscow and Saint Petersburg, of
Indonesia only Java (the only feeds there). Two extracts hold several countries: Singapore is cut
out of `malaysia-singapore-brunei` and the UAE and Oman out of `gcc-states` by a box (column 7,
`build_packs.py --bbox`); one download serves all regions of the same address. Berlin is packed
from the app's own assets (`repo:app/src/main/assets`, `date=2026-11-13`, so its files keep the
names and checksums already published). Not packed: the countries of `region-coverage.json`
without a timetable at Transitous (CD, DO, HN, PH, RW, SL, UG, ZW).

The script finds a Python 3.8 or newer (else it downloads a standalone CPython 3.12 of
python-build-standalone into `<out>/.tools/python`, checked against its `.sha256`), makes a venv
with pyosmium in `<out>/.tools/venv`, keeps the Mac awake (`caffeinate`) and runs
`tools/build_world_packs.py`, which per Geofabrik address: checks the free space (2.5 times the
extract plus 2 GB), downloads the extract with curl (continued where it stopped, checked against
Geofabrik's `.md5`; an address that is gone is looked up in Geofabrik's index), builds its regions
with `build_packs.py`, then deletes the extract, its pass caches and the large work files. A region
is done when the manifest of the output folder has it with its files and `.work/done/<id>` names
the address it was built from: stopped and started again, it goes on where it stopped. A region
whose extract has no stations is noted as empty and skipped. Progress and errors go to the window
and to `<out>/build-world.log`, with a summary in German at the end. Nothing is uploaded.

```bash
tools/build-world-packs.command                          # all, into ../next-stop-analysis/packs-world
tools/build-world-packs.command --estimate               # sizes and time only
tools/build-world-packs.command --only luxembourg --only singapore
tools/build-world-packs.command --local-osm ~/osm        # extracts already there are taken (and kept)
python3 tools/test_build_world_packs.py
```

Estimate (Geofabrik sizes of December 2026): 245 downloads, 65 GB together, the largest 1.6 GB
(England); at most about 6 GB of disk at a time. About 5.5 hours of building at the VM's 20 to
35 s per 100 MB (a recent Mac is faster), plus the downloads (65 GB: about 1.5 hours at
100 Mbit/s, 3 at 50). The packs: about 70 to 200 MB to download together (0.1 to 0.3 % of the
extracts, as the 40 regions of December), four to five times that unpacked.

### The coverage table

```bash
git clone --depth 1 https://github.com/public-transport/transitous /tmp/transitous
python3 tools/build_region_coverage.py /tmp/transitous/feeds --print
```

writes `app/src/main/assets/region-coverage.json` (country, then timetable, realtime, alerts as
`yes` / `partly` / `no` / `unknown`, with the feed counts, and `operators`: the timetable feeds
as readable names with a mark, 1 for realtime, 2 for alerts, 3 for both; at most 40 per country,
those with realtime first, the rest counted in `operatorsMore`; shared bikes and the coach brands
of many countries are left out as they are from the counts). With the feed list of 2026-12-01
the file is 31.6 KB (8.4 KB deflated in the APK): 743 operators named, nine countries capped
(France +363, Japan +475, United States +312, Poland +106, Spain +80, Canada +61, Hungary +48,
Italy +21, Australia +19). `--operators N` changes the cap. The rating is a rule of thumb over
the feed list (how many timetable feeds have a realtime feed of the same name; whether a realtime
feed says it carries alerts), documented at the top of the script; it is not a measurement of
the data. Commit the file with the date of the checkout in the message.

## Tests

```bash
python3 tools/test_build_packs.py
python3 tools/test_build_region_coverage.py
./gradlew :app:testPlayDebugUnitTest --tests 'io.github.jnbp.nextstop.data.Region*' --tests 'io.github.jnbp.nextstop.data.StopTimeZonesTest'
```
