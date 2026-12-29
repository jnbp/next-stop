<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/hero-dark.svg">
  <img src="docs/images/hero.svg" width="100%" alt="Next Stop – public transport for Android and Wear OS that rides along with you">
</picture>

<br>

[![Android](https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white)](#getting-started)
[![Wear OS](https://img.shields.io/badge/Wear%20OS-3%2B-4285F4?logo=wearos&logoColor=white)](#live-trip)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-1B4FD8)](LICENSE)
[![No ads · no tracking](https://img.shields.io/badge/no%20ads%20%C2%B7%20no%20tracking-C8F16B)](#privacy)

**The fastest way, only with Next Stop.**<br>
Tells you where to board so the change stays short, finds connections that only work with a sprint<br>
and speaks up when a faster way turns up. Plan B under every transfer, the live trip to the end –<br>
on the phone and on the watch, wherever Transitous has timetables.

[Highlights](#highlights) · [How it works](#how-it-works) · [Getting started](#getting-started) · [Data & attribution](#data-sources-and-attribution) · [Privacy](#privacy) · [Roadmap](#roadmap)

</div>

<table>
<tr>
<td align="center" width="25%"><img src="docs/screenshots/en-US/01_chart.png" width="190" alt="The fastest way: connections as columns on a time axis"></td>
<td align="center" width="25%"><img src="docs/screenshots/en-US/02_live_trip.png" width="190" alt="Board at the front, save minutes: the boarding hint in the live trip"></td>
<td align="center" width="25%"><img src="docs/screenshots/en-US/04_chart.png" width="190" alt="Sprint transfers in the chart"></td>
<td align="center" width="25%"><img src="docs/screenshots/en-US/06_watch.png" width="190" alt="The live trip on the watch"></td>
</tr>
</table>

> [!NOTE]
> **Version 0.4.2.** The phone and watch APKs are on [GitHub releases](https://github.com/jnbp/next-stop/releases); Google Play is in testing. More pictures under [Screenshots](#screenshots).

<details>
<summary><b>Contents</b></summary>

- [Highlights](#highlights) · [All features](#all-features)
- [How it works](#how-it-works)
  - [Transfer levels](#transfer-levels) · [Chart view](#chart-view) · [Setup and settings](#setup-and-settings) · [Live trip](#live-trip)
  - [Live link and route link](#live-link-and-route-link) · [Little motions](#little-motions) · [Timetable sources](#timetable-sources) · [From OpenStreetMap to the app](#from-openstreetmap-to-the-app)
- [Screenshots](#screenshots)
- [Architecture](#architecture)
- [Getting started](#getting-started) – build, keys, tests, station data, web pages
- [Data sources and attribution](#data-sources-and-attribution)
- [Privacy](#privacy) · [Roadmap](#roadmap) · [Contributing](#contributing) · [For developers](#for-developers) · [License](#license)

</details>

## Highlights

Most journey planners stop caring the moment you pick a connection. Next Stop keeps going – built
on open data and community services, with no account and no server of its own.

<table>
<tr>
<td width="33%" valign="top">
<img src="docs/images/icon-boarding.svg" width="40" height="40" alt=""><br>
<b>Boarding hints</b><br>
<i>Board at the front, middle or rear</i> – and be first at the stairs for your connection.
</td>
<td width="33%" valign="top">
<img src="docs/images/icon-levels.svg" width="40" height="40" alt=""><br>
<b>Transfer levels up to Sprint</b><br>
Every change rated <i>relaxed</i>, <i>normal</i>, <i>tight</i> or <i>sprint</i> by the walking pace it needs. You set how tight you go, and earlier connections you can still catch show up.
</td>
<td width="33%" valign="top">
<img src="docs/images/icon-shortcut.svg" width="40" height="40" alt=""><br>
<b>Shortcut alert</b><br>
Keeps searching while you ride and speaks up when a faster way turns up.
</td>
</tr>
<tr>
<td valign="top">
<img src="docs/images/icon-alert.svg" width="40" height="40" alt=""><br>
<b>Plan B under every transfer</b><br>
Other ways with the time they save, as a list or a chart – ready before a change goes wrong.
</td>
<td valign="top">
<img src="docs/images/icon-companion.svg" width="40" height="40" alt=""><br>
<b>Live trip</b><br>
Next step, countdown and stops left with live times, in the app and as a live notification, with a reminder before you get off.
</td>
<td valign="top">
<img src="docs/images/icon-watch.svg" width="40" height="40" alt=""><br>
<b>Made for Wear OS</b><br>
Live trip and Plan B on the wrist, tiles, a complication, a map and standalone search.
</td>
</tr>
<tr>
<td valign="top">
<img src="docs/images/icon-walks.svg" width="40" height="40" alt=""><br>
<b>Exact transfer walks</b><br>
Measured on the station's OpenStreetMap footways – stairs, lifts and platforms, on the small and the big map.
</td>
<td valign="top">
<img src="docs/images/icon-map.svg" width="40" height="40" alt=""><br>
<b>Live vehicles</b><br>
Buses and trains around you on the map, placed from real-time data, with their direction.
</td>
<td valign="top">
<img src="docs/images/icon-packs.svg" width="40" height="40" alt=""><br>
<b>Worldwide</b><br>
Connections wherever Transitous has timetables. Station data is a download per region; Berlin and Brandenburg go deepest.
</td>
</tr>
<tr>
<td valign="top">
<img src="docs/images/icon-station.svg" width="40" height="40" alt=""><br>
<b>Bring in trips</b><br>
Shared text, a calendar entry or a ticket PDF from another app becomes a trip you can follow live.
</td>
<td valign="top">
<img src="docs/images/icon-link.svg" width="40" height="40" alt=""><br>
<b>Live link</b><br>
Friends follow your trip in any browser – or get a connection as a step-by-step page to travel themselves.
</td>
<td valign="top">
<img src="docs/images/icon-privacy.svg" width="40" height="40" alt=""><br>
<b>Private by design</b><br>
No account, no ads, no tracking – and no server of ours in between.
</td>
</tr>
</table>

### All features

<details>
<summary><b>Plan</b> – transfer levels, through-runs, means of transport, bike combo, chart view</summary>

| | |
|---|---|
| **Transfer levels** | Every change is rated by the live times and the walking pace it needs: *relaxed* (plenty of buffer, stroll), *normal* (normal walking pace), *tight* (works at a brisk pace) and *sprint* (only running or with luck, and every 0–1 min change). German UI: Entspannt, Normal, Knapp, Sprint. |
| **Relaxed buffer** | With the level selector on and a level chosen, more relaxed connections only show while they arrive at most a few minutes after the best one of that level – 10 minutes by default, 0 to 60 in the settings, 0 shows them all. See [Relaxed buffer](#relaxed-buffer). |
| **Slower on the move** | With luggage, a pram or a walking aid every walk counts 1.3 times as long, at every level. |
| **Exact transfer walks** | Change walks are measured on the OpenStreetMap footway network of the station. |
| **Through-runs** | When your train continues as another line, the app tells you to *stay seated* and which line it continues as. |
| **Means of transport** | S-Bahn, U-Bahn, tram, bus, ferry, regional – plus *Long-distance* (ICE, IC, EC, RJ …) and *Coach* (FlixBus …) as categories of their own, globally or per search. |
| **Deutschlandticket** | One switch turns long-distance and coach off together (the ticket covers neither); off again turns them back on. |
| **With bicycle** | Only show rides that take a bicycle along. |
| **Bike combo** | Cycle the first and last mile, take the bike on S-Bahn, U-Bahn, tram and regional trains; buses and coaches only where they carry bikes, otherwise that stretch is cycled. |
| **Chart or list** | Connections as columns on a shared time axis, one block per leg, the change minutes in the colour of their wait – or as a classic list. Via stops with an optional stay. |
| **Delays** | Three ways to show a late departure: new time + delay (default, `12:09 +2`), planned time + delay (`12:07 +2`), or the coloured new time alone. |

</details>

<details>
<summary><b>Ride</b> – live trip, boarding hints, shortcut alert, reminders</summary>

| | |
|---|---|
| **Live trip** | Follows your trip with live times: the next step, the countdown to the departure, the stops left – in the app and as a live notification. |
| **Boarding hints** | *Board at the front / middle / rear* from change-position data; estimated for changes to buses and trams. |
| **Train formation** | Optional and unofficial (*Wagenreihung*): for ICE, IC, EC and RE, where each coach stops – sections, 1st class, bistro, direction of travel – in the connection detail and the boarding area of the live trip. Off by default; see [Data sources](#data-sources-and-attribution). |
| **Shortcut alert** | Searches in the background while you ride and alerts you when a faster way turns up – optionally only equally comfortable ones. |
| **Every minute counts** | A per-trip mode: sprint changes allowed, shortcut alert on, searching again from the next stop you can reach. |
| **Get-off reminders** | Sound and vibration one stop before you get off and shortly before arrival, at every change. |
| **Plan B** | Under every transfer: other ways to the destination with the time they save, as a list by default or as a chart. A long press reloads. |
| **Hints on the ride** | How full, bicycles and step-free boarding as an icon with a word; each can be hidden under *Settings › Appearance*. With a step-free search the step-free hint is left out. |
| **Walk rerouting** | If you leave the planned walk, the way is recomputed and tells you what it costs. |

</details>

<details>
<summary><b>Map</b> – live vehicles, stations, stop positions, search</summary>

| | |
|---|---|
| **Live vehicles** | Buses and trains around you, placed from real-time data, with a live dot and their direction; without a dot they run by the timetable. |
| **One card at a time** | Tap a stop, a vehicle or a place and one card shows it – with distances, and a map style of your choice (light, colourful, dark or automatic). |
| **Stations up close** | Entrances and exits of U- and S-Bahn stations, accesses through buildings and lifts – shown automatically by zoom, always, or only at the station you picked. |
| **Stop positions** | The individual stop positions (*Pos.*) of bus and tram stops, with the lines that stop at each. |
| **Night lines** | Optional *Nachtlinien nur nachts*: the OpenStreetMap line lists of stop positions leave out night lines (N and a number) from 6:00 to 21:59. Off by default; real-time departures are never filtered. |
| **Train tracks** | Where a provider only knows straight lines between stations, a train's route is drawn along the long-distance network the app already keeps for the map. Drawing only, no extra request. |
| **Search** | Place search over OpenStreetMap data, plus saved places, recent trips and contacts. |

</details>

<details>
<summary><b>Watch</b> – tiles, complication, live trip pages, map, search</summary>

| | |
|---|---|
| **Tiles & complication** | *Next departure*, *Favourite* and *Störungen* tiles and a complication on the watch face. |
| **Disruptions tile** | Up to three notices on your own ways (belled connections and routes, favourite and saved places, belled favourite stops) that the phone has already found and sent over; the watch loads nothing for it, and data older than four hours never reads as "all is well". |
| **At a change** | Under every change of a connection's overview: *Anschluss* (later departures of the next line) and *Andere Wege* (other ways to the destination), searched once from the change stop with the watch's usual search – through the phone, else its own BVG or Transitous requests. *Nehmen* keeps the connection up to the change. |
| **"jetzt"** | In lists (board, start page, connections) a departure that is due says *jetzt* with a gentle breathing pulse (no pulse with animations off or in always-on mode); countdowns in seconds are left to the live trip. |
| **Live trip pages** | Swipe through depart, ride, change and overview pages during a trip; get-off alerts with haptics. |
| **Map** | A map of the stops and departures nearby. |
| **Standalone search** | Type or speak a destination on the watch; it uses the phone's position or its own. |

</details>

<details>
<summary><b>Share, data and more</b> – live link, route link, state packs, widgets, settings</summary>

| | |
|---|---|
| **As text** | A clean text summary of the connection for any messenger. |
| **Live link** | A static web page (`web/live`) where others watch your trip live in the browser. |
| **Route link** | A static web page (`web/route`, "So kommst du hin") that turns a shared connection into steps to travel yourself, with live times. |
| **State packs** | Station, entrance, change-position and transfer-walk data for all 16 German states, built from OpenStreetMap. |
| **Line colours** | From the providers' feeds and OpenStreetMap route relations, picked by place – tram 1 in Mannheim is not tram 1 in Karlsruhe. |
| **Many sources** | Berlin/Brandenburg through VBB and BVG, the rest of Germany and the world (long-distance trains included) through Transitous. |
| **Widgets** | Departures, favourite, current trip, mini, next appointment and an automatic one that shows what matters now. |
| **Disruptions** | Notices for your saved routes, with an optional morning check. |
| **Lift status** | accessibility.cloud and DB FaSta, with warnings for lifts out of order on a journey. |
| **Fare zone hint** | A tag when a journey reaches VBB zone C. |
| **Next appointment** | From your calendar, with when to leave for it. |
| **Settings** | Everyday choices up front; data sources, API keys, an own server, the live page address and developer options under *Advanced*. |

</details>

## How it works

### Transfer levels

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/diagram-transfer-levels-dark.svg">
  <img src="docs/images/diagram-transfer-levels.svg" width="100%" alt="A change rated by walking pace: Relaxed with 5 or more minutes to spare, Normal with 2 to 4, Tight when it works at a brisk pace, Sprint only running or with luck">
</picture>

A change needs 1 min on the same platform, 3 to another, 5 at large rail stations, or its walk
plus 1 min. Beyond that, 5 spare minutes are *relaxed* and 2 *normal*. If it still works at a brisk
pace – the walk ×0.8 and no buffer, at least 2 min – it is *tight*; otherwise it is a *sprint*. A
journey found only by a search without any minimum change time counts as tight at least. The
rules live in `Models.kt` (`changeNeed`, `paceTightness`, `journeyChangeRatings`) and
`WalkPace.kt` (brisk and slower walking).

### Relaxed buffer

With the level selector on (*Umstiegszeiten wählen*) you pick how tight you go; connections of
that level and tighter show, and more relaxed ones show beside them. The relaxed buffer keeps
those from crowding the list when they arrive much later: a more relaxed connection only shows
while it arrives at most *buffer* minutes after the earliest connection of the chosen level.

Example: level *Normal*, buffer 10 minutes (the default). The best *Normal* connection arrives at
17:01, so *Relaxed* connections arriving by 17:11 still show; one arriving at 17:20 is hidden.

Nothing is hidden that you would miss:

- If there is no connection at the chosen level that is not cancelled, every relaxed one stays.
  If the only connection has a 15-minute wait at its change (so it counts as *Relaxed*), it stays.
- Relaxed connections arriving earlier than the best one of the chosen level always stay.
- Direct connections (no change, staying on board included) are never hidden.
- The connection open in the detail view or followed as a live trip is never hidden, nor one you
  rebuilt by swapping a ride.
- With the level selector off, or the level *Relaxed* chosen, the buffer has no effect.

The buffer is set in the settings (0 to 60 minutes, 0 shows all). It only filters the shown
list; the searches stay as they are. Code: `withinRelaxedBuffer` in `data/RelaxedBuffer.kt`,
called from `journeySelection` in `ui/JourneySelection.kt`.

### Chart view

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/diagram-chart-dark.svg">
  <img src="docs/images/diagram-chart.svg" width="100%" alt="Five connections as columns on a time axis, one coloured block per ride, the change minutes between them in green, grey, red, magenta or amber">
</picture>

### Setup and settings

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/diagram-setup-dark.svg">
  <img src="docs/images/diagram-setup.svg" width="100%" alt="Setup sketches: four mini maps for the map style, the transfer level bar, three ways to show a delay, and two vehicles on a loop track, one with a live dot">
</picture>

The same sketches move when you pick an option, and stand still when the system has animations
turned off.

### Live trip

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/diagram-companion-dark.svg">
  <img src="docs/images/diagram-companion.svg" width="100%" alt="Phone and watch showing the next departure with a countdown ring and a boarding hint">
</picture>

### Live link and route link

<table>
<tr>
<td width="50%" valign="top">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/preview-live-page-dark.svg">
  <img src="docs/images/preview-live-page.svg" width="100%" alt="Live page on a phone: arrival time, countdown, progress bar and the U8 on the map">
</picture>

</td>
<td width="50%" valign="top">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/preview-route-page-dark.svg">
  <img src="docs/images/preview-route-page.svg" width="100%" alt="Route page on a phone: header with the start time, the route on a map, and the first steps">
</picture>

</td>
</tr>
</table>

Both are static pages in `web/`; the trip or connection travels in the link fragment, and the
viewer's browser asks the public timetable APIs itself.

### Little motions

<table>
<tr>
<td width="33%" align="center"><picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/anim-train-loader-dark.svg">
  <img src="docs/images/anim-train-loader.svg" width="100%" alt="A small train of three blue cars glides over a dashed track">
</picture><br><sub>Loading</sub></td>
<td width="33%" align="center"><picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/anim-stop-hop-dark.svg">
  <img src="docs/images/anim-stop-hop.svg" width="100%" alt="A stop sign hops on the map and its stop positions pop in">
</picture><br><sub>Picking a stop</sub></td>
<td width="33%" align="center"><picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/anim-arrival-dark.svg">
  <img src="docs/images/anim-arrival.svg" width="100%" alt="A check mark and a short burst of confetti on arrival">
</picture><br><sub>Arrival</sub></td>
</tr>
</table>

Short, soft and never in the way – and off when the system asks for reduced motion.

### Timetable sources

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/diagram-data-sources-dark.svg">
  <img src="docs/images/diagram-data-sources.svg" width="100%" alt="Fallback chain: VBB HAFAS ReST, BVG REST, public-transport-enabler, Transitous">
</picture>

The first three share VBB stop ids, so a stop found by one can be asked about at another.
Details: `SourceChain.kt` and `FamilySource.kt`.

### From OpenStreetMap to the app

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/diagram-osm-pipeline-dark.svg">
  <img src="docs/images/diagram-osm-pipeline.svg" width="100%" alt="Geofabrik extract, extract script, build scripts, state packs, app">
</picture>

The pipeline needs no public server: it reads local Geofabrik `.osm.pbf` files. See
[tools/README.md](tools/README.md).

## Screenshots

<table>
<tr>
<td align="center" width="25%"><img src="docs/screenshots/en-US/01_chart.png" width="190" alt="The fastest way"><br><sub>The fastest way</sub></td>
<td align="center" width="25%"><img src="docs/screenshots/en-US/02_live_trip.png" width="190" alt="Board in the right spot"><br><sub>Board in the right spot</sub></td>
<td align="center" width="25%"><img src="docs/screenshots/en-US/03_plan_b.png" width="190" alt="Plan B under every transfer"><br><sub>Plan B under every transfer</sub></td>
<td align="center" width="25%"><img src="docs/screenshots/en-US/04_chart.png" width="190" alt="Sprint transfers"><br><sub>Sprint transfers</sub></td>
</tr>
<tr>
<td align="center" width="25%"><img src="docs/screenshots/en-US/05_live_trip.png" width="190" alt="Live to the destination"><br><sub>Live to the destination</sub></td>
<td align="center" width="25%"><img src="docs/screenshots/en-US/06_watch.png" width="190" alt="On the wrist"><br><sub>On the wrist</sub></td>
<td align="center" width="25%"><img src="docs/screenshots/en-US/07_notice_at_line.png" width="190" alt="Notices where they matter"><br><sub>Notices where they matter</sub></td>
<td align="center" width="25%"><img src="docs/screenshots/en-US/08_regions.png" width="190" alt="Berlin and beyond"><br><sub>Berlin and beyond</sub></td>
</tr>
<tr>
<td align="center" width="25%"><img src="docs/screenshots/en-US/11_map.png" width="190" alt="Live vehicles"><br><sub>Live vehicles</sub></td>
<td align="center" width="25%"><img src="docs/screenshots/en-US/12_import.png" width="190" alt="Bring in trips"><br><sub>Bring in trips</sub></td>
<td align="center" width="25%"><img src="docs/screenshots/en-US/13_walk_map.png" width="190" alt="The way through the station"><br><sub>The way through the station</sub></td>
<td align="center" width="25%"><img src="docs/screenshots/en-US/14_planned_stack.png" width="190" alt="Planned trips"><br><sub>Planned trips</sub></td>
</tr>
<tr>
<td align="center" width="25%"><img src="docs/screenshots/en-US/15_shortcut.png" width="190" alt="Shortcut alert"><br><sub>Shortcut alert</sub></td>
</tr>
</table>

The same pictures with the German interface: [docs/screenshots/de-DE](docs/screenshots/de-DE). How they are made: [docs/store-shots.md](docs/store-shots.md).

## Architecture

```
app/     Android phone app – Kotlin, Jetpack Compose, MapLibre, Glance widgets
wear/    Wear OS app – Compose for Wear OS, tiles, complication, Data Layer link to the phone
web/     Static pages: live tracking, route links and the info site – plain JS, no build step, offline tests
tools/   Python pipeline that turns OpenStreetMap data into the app's station assets
docs/    Design spec, key handling, licences, README images
```

<details>
<summary><b>Tech stack</b></summary>

| | Version |
|---|---|
| Kotlin | 2.2.10 |
| Android Gradle Plugin / Gradle | 9.5.1 / 9.6.0 |
| Jetpack Compose BOM (Material 3) | 2026.02.01 |
| Activity Compose | 1.13.0 |
| Kotlin Coroutines | 1.10.2 |
| MapLibre Android | 11.8.0 |
| Glance (widgets) | 1.2.0 |
| WorkManager | 2.12.0 |
| OkHttp | 5.4.0 |
| Compose for Wear OS | 1.7.1 |
| Wear Tiles / ProtoLayout | 1.6.2 / 1.4.2 |
| Play Services Wearable | 20.0.1 |
| public-transport-enabler | pinned commit via JitPack |

Phone: min SDK 31 (Android 12), target SDK 37. Watch: min SDK 30 (Wear OS 3), target SDK 36.

</details>

## Getting started

**You need** a recent Android Studio, JDK 17 or newer (the bundled JetBrains Runtime works),
Node.js for the web tests and Python 3 for the data tools.

```bash
git clone <this repository>
cd next-stop
./gradlew assembleDebug          # phone and watch debug APKs (both builds of the phone app)
./gradlew :app:installPlayDebug  # install the phone app on a connected device
```

### Two builds of the phone app

From 0.4 the phone app comes in two product flavours of the same code (`app/build.gradle.kts`):

| | `play` (default) | `github` |
|---|---|---|
| Where | Google Play (App Bundle; the workflow uploads a draft) | the APK attached to each [GitHub release](https://github.com/jnbp/next-stop/releases), with the watch APK |
| Updates | Google Play, plus Play's In-App Updates (flexible, never forced) | a check of the latest GitHub release once a day while the app is open; can be switched off; it only opens the release page, never downloads or installs |
| Google Play libraries | In-App Updates (`app-update-ktx`) | none of its own (see below) |
| Signed by | Google (Play App Signing; we keep the upload key) | the project's GitHub release key |

Both use the same application id and version code. Because the signatures differ, **Android
does not update one build with the other: to switch between the Play and the GitHub build,
uninstall the app first, then install the other one** (settings, favourites and places of the
old install go with it unless Android's backup brings them back). Both builds still contain
Play Services Wearable for the watch connection. **Phone and watch must come from the same
source:** the phone app from GitHub pairs only with the watch APK from GitHub (sideloaded, see
[docs/github-release.md](docs/github-release.md)), the phone app from Play only with the watch app from Play. Variants: `playDebug`, `githubDebug`,
`playRelease`, `githubRelease` (and `…Staging`). Release steps: [docs/github-release.md](docs/github-release.md); the automatic Play upload and the secrets: [docs/play-upload.md](docs/play-upload.md).

### Keys (optional)

Some sources need an access key. Copy `secrets.properties.example` to `secrets.properties`
(gitignored) and fill in what you have; the build turns the values into built-in keys. Without
it, keyed sources stay off until a key is entered in the settings – and a key entered there
always wins. Never commit keys and do not publish builds with keys built in.
More: [docs/keys.md](docs/keys.md).

<details>
<summary><b>Building without public-transport-enabler</b></summary>

The library comes from JitPack, pinned to a commit. If JitPack fails to build it, set

```properties
# gradle.properties
nextstop.pte=false
```

The app then compiles `app/src/nopte/` instead of `app/src/pte/` and shows that source as
"not included in this build".

</details>

### Tests

```bash
./gradlew test                              # unit tests (phone and watch)
node web/test/live.test.js                  # live page, offline
node web/test/route.test.js                 # route page, offline
python3 tools/test_build_station_asset.py   # data pipeline self-tests
python3 tools/test_build_transfer_walks.py
python3 tools/test_extract_osm_pbf.py
```

### Station data and web pages

- **Station data** – the OpenStreetMap assets are committed. To rebuild them from a Geofabrik
  extract (state by state or all of Germany), follow [tools/README.md](tools/README.md).
- **Live and route pages** – `web/` is static and served at `https://nextstop.bapo.me`, where the
  app's links lead by default. To use your own copy, upload it to any static host (Cloudflare
  Pages, GitHub Pages, …) and enter its address in the app's settings (*Advanced*). Open `…/live/#demo`
  or `…/route/#demo` for made-up examples. See [web/README.md](web/README.md).
- **Info site** – `web/index.html` (German) and `web/en/` (English) are the project's website,
  with its assets in `web/site/`. They sit beside the pages above and need nothing else.

## Data sources and attribution

| Data | Source | License |
|---|---|---|
| Map and station data | © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright) | ODbL 1.0 |
| Map tiles | [OpenFreeMap](https://openfreemap.org), © [OpenMapTiles](https://openmaptiles.org) | OpenStreetMap data, ODbL; OpenMapTiles schema CC BY 4.0 |
| Place search | [Photon](https://photon.komoot.io) (komoot) | OpenStreetMap data, ODbL |
| Walking and cycling paths | [OSRM](https://routing.openstreetmap.de) (FOSSGIS e.V.); map errors: [fix the map](https://www.openstreetmap.org/fixthemap) | OpenStreetMap data, ODbL |
| Timetables, Germany | [Transitous](https://transitous.org) – sources at [transitous.org/sources](https://transitous.org/sources/) | per feed |
| Timetables, Berlin/Brandenburg | VBB HAFAS ReST API, BVG REST ([v6.bvg.transport.rest](https://v6.bvg.transport.rest)) | per provider terms |
| Realtime overlays, open feeds | [VBB GTFS-RT](https://production.gtfsrt.vbb.de), [VBN GTFS-RT](https://www.vbn.de/service/entwicklerinfos/open-data-und-open-service), KVV SIRI-ET ([Mobilithek](https://mobilithek.info/offers/832218391386144768)) – see [Realtime overlays](#realtime-overlays) | CC BY 4.0 (VBB, KVV), CC BY-SA 4.0 (VBN) |
| Disruption notices (optional, off by default) | [gtfs.de](https://gtfs.de/de/realtime/) ServiceAlerts (beta, without warranty) | CC BY-SA 4.0 |
| Realtime overlays, EFA servers (optional, off by default) | Public timetable servers of 14 transit associations through public-transport-enabler – **unofficial** | no open licence |
| Change positions | [vbb-change-positions](https://github.com/derhuerst/vbb-change-positions) (Julius Tens and contributors) | ODbL 1.0 |
| Lift status | [accessibility.cloud](https://accessibility.cloud) (brokenlifts.org), DB FaSta | provider terms |
| Cloud cover (sunny side hint) | Weather data by [Open-Meteo.com](https://open-meteo.com) | CC BY 4.0 |
| Train formation (optional, off by default) | bahn.de (Deutsche Bahn) – **unofficial**, not a public interface | no open licence |
| Library | [public-transport-enabler](https://github.com/schildbach/public-transport-enabler) | GPL-3.0 |
| Font | Google Sans Flex | SIL OFL 1.1 ([text](docs/licenses/GoogleSansFlex-OFL.txt)) |

The app lists every source with its attribution under *Settings › About Next Stop › Data sources
& attribution*, which the small "i" under the location button of the map opens too; "Map data
© OpenStreetMap contributors" also stays at the end of the settings, below place search results
and as "© OpenStreetMap" on the watch maps and the still map pictures of the phone, and the Transitous sources are linked there and in *Advanced*.
The train formation (*Wagenreihung*) is opt-in under *Settings › Advanced › Data sources*. Only
then does the phone itself ask `https://www.bahn.de/web/api/reisebegleitung/wagenreihung/vehicle-sequence`
and, for a stop without an EVA number, the bahn.de station search `/web/api/reiseloesung/orte` –
only while a ride is shown, with nothing but the train's category and number, its departure and
the station. The source is the JSON behind the bahn.de formation pages, not an official API: the
strip may be missing, wrong or stop working at any time. The format was understood with the help
of the open-source projects [KDE KPublicTransport](https://invent.kde.org/libraries/kpublictransport)
and [Travel::Status::DE::DBWagenreihung](https://metacpan.org/pod/Travel::Status::DE::DBWagenreihung);
no code of theirs is used (`data/TrainFormation.kt`, `data/TrainFormationSource.kt`).

Third-party components are listed in [NOTICE](NOTICE) and in the app (*About Next Stop ›
Open-source licenses*, from `data/ThirdPartyNotices.kt`, which a unit test holds against
`gradle/libs.versions.toml`). The licence texts that must go with the binaries (GPL, Apache-2.0,
MapLibre Native with its bundled components, MapLibre gestures, SLF4J, OFL) are bundled in
`app/src/main/assets/licenses/` and shown in full in the app (*Open-source licenses › License texts*).

**Bundled data is ODbL, not GPL.** The data files in `app/src/main/assets` (`osm-*.json`,
`transfer-*.json`, `osm-change-positions*.ndjson`, `rail-tunnels-germany.json`, `osm-regions/`)
are Derivative Databases of OpenStreetMap, and `vbb-change-positions.ndjson` is the
vbb-change-positions dataset. They are offered under the
[Open Database License 1.0](https://opendatacommons.org/licenses/odbl/1-0/), here and in the app
(`assets/licenses/ODbL-data-notice.txt`); the scripts that build them are in `tools/`. See [NOTICE](NOTICE).

### Realtime overlays

On top of Transitous the app asks further realtime sources that need no key and takes the freshest
plausible live time of each ride (`data/RealtimeOverlay.kt`, `data/RealtimeOverlays.kt`). Every one
can be switched on or off under *Settings › Advanced › Data sources › Echtzeit*; the open feeds of VBB
and KVV start on, VBN, gtfs.de and the EFA servers start off (the EFA servers are unofficial and have
no open licence, so they are only asked on the user's own choice; installs that never touched their
switches get them off too). Out of the box every connection of the app is https. A source is only asked
while the app is in front or a live trip runs, and only when a ride or departure of Transitous in its
region is shown (for the feeds of VBB and VBN: a ride of their own timetable) – never on a timer of
its own. The watch asks none of them.

| Source | Host the phone contacts | Default | When | What is sent | Licence |
|---|---|---|---|---|---|
| VBB GTFS-RT | `https://production.gtfsrt.vbb.de/data` | on | a ride of the VBB timetable that is on or leaves within the hour is shown; at most every 45 s, over mobile data at most every 5 min and 20 MB a day | nothing but a download of the whole feed (User-Agent `NextStop/<version> (io.github.jnbp.nextstop; +https://github.com/jnbp/next-stop)`, `If-None-Match`/`If-Modified-Since`); the trips shown are picked out on the device | CC BY 4.0, VBB Verkehrsverbund Berlin-Brandenburg GmbH |
| VBN GTFS-RT | `http://gtfsr.vbn.de/gtfsr_connect.bin` (**plain http**: the feed is only served that way; the one cleartext exception in `res/xml/network_security_config.xml`) | **off** | switched on, and a ride of the VBN timetable is shown; at most every 60 s | as for VBB | CC BY-SA 4.0, VBN / connect |
| KVV SIRI-ET | `https://cdn.k118.de/siri-et/bw-kvv/latest.xml` | on | a ride boarded in the Karlsruhe area is shown; at most every 60 s | as for VBB | CC BY 4.0, KVV via Mobilithek |
| gtfs.de ServiceAlerts | `https://realtime.gtfs.de/realtime-free.pb` | **off** | switched on, and only on unmetered Wi-Fi or Ethernet (the feed is tens of MB); a ride or board in Germany is shown; at most every 15 min | as for VBB | CC BY-SA 4.0, gtfs.de (beta, without warranty) |
| EFA servers (public-transport-enabler) | `projekte.kvv-efa.de` (KVV), `www3.vvs.de` (VVS), `www.ding.eu` (DING), `www.vrn.de` (VRN), `www.efa-bw.de` (NVBW / bwegt), `efa.vgn.de` (VGN), `efa.mvv-muenchen.de` (MVV), `mobile.defas-fgi.de` (VVM and Bayern), `www.vrr.de` (VRR), `efa.vvo-online.de` (VVO), `app.efa.de` (GVH), `bsvg.efa.de` (BSVG), `fahrplanauskunft-mv.de` (VMV) – all https | **off** (only in builds with the library) | a ride or departure boarded in the server's area is shown (only the most local server there); a board is kept 60 s, at most 6 lookups per list. For a connection opened in its detail, a live trip or a saved way in "Meine Wege" also the notices of up to 3 of its rides, at most every 10 min. Also the developer option *Datenquellen-Prüfung* while it is open | the coordinates of the boarding stop (to find the server's station within 400 m, once per stop), then that station's id and a time for its departures; for notices the coordinates of the ride's boarding and alighting stops (found the same way), the server's ids of those stations and the planned departure (a journey search). Nothing about the user and not the user's position; no app User-Agent is set (the library's default), and some servers set a session cookie that is kept in memory only | none: unofficial, as Öffi uses them; may change or be blocked |

The hosts of the EFA servers are those of public-transport-enabler at the commit pinned in
`gradle/libs.versions.toml` (`app/src/pte/.../PteEfa.kt` picks the providers). Each request carries
the device's IP address. The in-app list (*About Next Stop › Data sources & attribution*) shows every
one of these sources with its holder and licence. An entry for the official RMV API with the
user's own key is in the settings, but the app does not ask it yet.

## Privacy

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/diagram-privacy-dark.svg">
  <img src="docs/images/diagram-privacy.svg" width="100%" alt="The shared trip travels in the link fragment, which browsers never send to the server">
</picture>

- **No account, no ads, no analytics, no crash reporting.** The app contains no tracking SDK.
- **No server of ours.** Requests go straight from your device to the timetable, map and search
  services you enabled; the live page asks the public APIs from the viewer's browser.
- **Optional sources ask only when you turn them on.** The train formation sends the train
  (category, number, departure) and the station to bahn.de, nothing about you; it is off by
  default. Night lines and the drawing of train tracks work on data already on the device.
- **Realtime overlays send nothing about you.** The open feeds (VBB, VBN, KVV, gtfs.de) are
  downloaded whole and filtered on the device; the EFA servers of the transit associations get the
  coordinates and ids of the stops of the rides shown, never your position. Only while the app is
  in front or a live trip runs; each can be switched on or off, gtfs.de, VBN and the EFA servers are off by default. The VBN
  feed, once switched on, is the one request over plain http (the provider offers no https). See
  [Realtime overlays](#realtime-overlays).
- **Your keys stay on your device** and are excluded from backups.
- **Map links you open with Next Stop** ("navigate here" from another app) are read on your
  device. Only a short link of Google Maps (maps.app.goo.gl/…) has to be asked once at its own
  host where it leads; the map page behind it is not loaded.
- **Android's backup** (Google backup and phone-to-phone transfer) takes your settings,
  favourites, saved places, "Meine Wege" and recent destinations, so a new phone starts where the
  old one left off; cloud backup only where Android can encrypt it on the device (a screen lock is
  set). Keys, caches, downloaded OpenStreetMap data and the widgets' state are left out
  (`app/src/main/res/xml/data_extraction_rules.xml`; the watch app likewise keeps its settings and
  leaves out cached departures). The settings show when the last backup ran. Turn it off in the system settings under Google › Backup.
- **Update check of the GitHub build only:** once a day, while the app is open and unless you
  switch it off ("Nach Updates suchen"), the APK from GitHub asks GitHub's API for the latest
  release; GitHub sees your IP address and the app's name and version. The Play build leaves
  updates to Google Play.
- **Permissions for features only:** location (nearby stops, the live trip), notifications (trip
  and get-off reminders), and – only if you turn them on – contacts and calendar.

## Roadmap

- [x] GPL-3.0 `LICENSE`
- [x] First release (0.4 on GitHub, Google Play in testing)
- [x] Screenshots and a store listing
- [ ] More networks beyond Berlin/Brandenburg with the same depth (boarding hints, lifts)
- [ ] Keep the OpenStreetMap state packs fresh with a regular rebuild

## Contributing

Bug reports, ideas and pull requests are welcome.

- Everything in the repository is written in English (the app itself has English and German UI).
- No personal data, credentials, or home or work addresses in code, sample data or screenshots;
  use well-known central stations as examples.
- Never commit keys (see [docs/keys.md](docs/keys.md)), and run the tests above before opening a
  pull request.
- Design notes live in [docs/design-spec.md](docs/design-spec.md).
- By opening a pull request you agree that your contribution is licensed under GPLv3 with the
  [app store permission](LICENSE-EXCEPTION.md).

## For developers

- [ARCHITECTURE.md](ARCHITECTURE.md) – modules, package map, data sources and routing, offline OSM data, map rendering, disruptions, walks, startup, the Wear OS app
- [docs/development.md](docs/development.md) – setup, building phone and watch, signing, tests, regenerating the station data, audits, debugging
- [docs/conventions.md](docs/conventions.md) – the engineering rules of the project
- [CONTRIBUTING.md](CONTRIBUTING.md) – how to contribute
- Also: [docs/design-spec.md](docs/design-spec.md), [docs/keys.md](docs/keys.md), [docs/play-release.md](docs/play-release.md), [tools/README.md](tools/README.md), [web/README.md](web/README.md)

## License

Next Stop is licensed under the [GNU General Public License v3.0](LICENSE) – it links
[public-transport-enabler](https://github.com/schildbach/public-transport-enabler), which is
GPL-3.0 as well. Third-party components and their licences are listed in [NOTICE](NOTICE).

**App store permission.** Next Stop's own code comes with an
[additional permission under GPLv3 section 7](LICENSE-EXCEPTION.md): it may also be
distributed through app stores whose terms add restrictions for users (such as Apple's App
Store), as long as the full source stays freely available under GPLv3 and the app says where
to find it. The permission covers only Next Stop's own code – third-party components such as
public-transport-enabler keep their plain licences. Contributions are accepted under GPLv3
with this permission.

Map data © OpenStreetMap contributors, available under the Open Database License. The bundled
data files are ODbL databases, not GPL code (see [NOTICE](NOTICE)).
