# Design spec: Next Stop (working title)

Date: 2026-11-11. Source: design sessions with the owner. All mockups are rough drafts with invented data.

## 1. Goal

A modern Android app (plus Wear OS) with the feature scope of Öffi NG and a contemporary interface. The graphical column view of connections is the core of the app.

## 2. Decisions

| Topic | Decision |
|---|---|
| Platform | Native Android app, Kotlin, Jetpack Compose. Wear OS app later. |
| Distribution | Google Play internal testing track (private profile on the owner's phone). Free testing on a second phone via USB first. |
| Data | `public-transport-enabler` (library behind Öffi). Berlin via the BVG provider, not VBB. Deutsche Bahn and other networks later. |
| Style | Material 3 Expressive with frosted-glass surfaces over a calm, light map ("Mix"). |
| Colours | Primary blue `#1B4FD8`, primary container `#DBE3FF`, on-container `#00174D`, live accent lime `#C8F16B` with text `#1A2600`, text `#171A21`, muted text `#454A57`. Line colours come from the transport network and never change. |
| Navigation | Floating bottom bar: Route, Departures, Map, Favourites. The active item shows icon and label, the others icon only. App starts on Route. Settings via a gear icon. |
| Name | "Next Stop" is a working title. Keep the application id neutral so the visible name can change. |

## 3. Screens (all drafted)

1. **Route (start):** map in the background; nearby stops as switchable chips with their next departures; saved places (home, work) as tiles with live travel time and a schematic leg bar; recent destinations; destination input at the bottom with a changeable origin.
2. **Connections, chart:** shared vertical time axis, one column per connection, one block per leg in line colour, transfer stop named in the gap, "now" line. Switch "Relaxed / Normal / Risky" for how tight transfers may be. Toggle chart/list.
3. **Connections, list:** one card per connection with times, leg bar and status.
4. **Bottom sheet:** tapping a column opens a sheet; swiping up shrinks the chart and shows legs, stops, platforms; per transfer the user can pick an earlier (risky) or later (relaxed) connecting service. Tapping a leg shows line, direction, platform and stops.
5. **Trip companion:** countdown to the next action, live line diagram per leg with vehicle position (including the approaching connecting train), transfer help with a carriage-and-door diagram, connection choice, "Missed the train", "Re-plan from here". A running companion is shown as a bar above the navigation in every section.
6. **Departures:** stop selector, line filter, departures with platform and delay.
7. **Map:** stops as markers, sheet for the selected stop.
8. **Favourites:** places, routes, stops.
9. **Settings:** network, transfers, default view, companion options, appearance.
10. **Watch:** departures, saved place, companion, best door.

## 4. Disruption display in the chart

| Case | Display |
|---|---|
| Late arrival | Hatched tail on the block, arrival time with "+n min" |
| Late departure | Planned position dashed, old time struck through |
| Tight transfer | Gap in red with remaining minutes |
| Cancellation | Whole column grey and hatched, labels struck through, red "cancelled" tag |
| Early departure | Yellow tag above the departure time |
| Replacement service | Separate block |

## 5. First build step (approved order)

1. Create the project, neutral application id.
2. Prove the data: one real request for the departures of one BVG stop.
3. Build the Route screen as drafted: light map, glass surfaces, nearby stops, departures, input, floating bar. Saved-place tiles are dummies.
4. Run on the test phone. Independent review against the requirements.
5. Stop for owner review.

Not part of this step: connection search, chart, companion, watch, Play Store.

## 6. Open points

- Map provider and style (calm, light) and a real blur effect on Android: biggest risk of the style, test on a device first.
- Data source for transfer help (best door, carriage, path) in Berlin.
- Does the BVG provider deliver disruption messages?
- Widgets, live notification and further watch views are designed later, when the basics run.
- Name check before any public release (other apps called "Nextstop"/"Next Stop" exist).
- Consequences of GPL-3.0 when distributing.

## Watch: the expressive and the classic look

The watch app has two looks, switched at the top of its settings (and with the phone's watch
settings, key `classicDesign`): the **expressive** one is the default, the **classic** one is the
app as it was up to 0.4. Both show the same state; a page asks `Look.expressive` only for how to
draw it. The classic composables stay where they were and hand over to their expressive twin at
their top, so nothing of what is shown or tapped is decided twice.

- `data/LineTones.kt` (tested): the tones of a line, all in its hue. `main` fills big shapes (the
  colour itself, lightened where it is too dark for black), `onMain` the dark ink on it, `deep`
  the ground of a card, `mid` a chip on it, `soft` light text. The badge of a line keeps the
  exact colour of its operator; only on a ground in that very colour (the filled boarding page, the
  best way of Plan B, the change taken) it turns dark with light text, or it would vanish.
- Minutes always carry their sign (4′), in both looks; no "min" on the watch.
- The countdown before a departure has no ring around the screen: it read as the progress of a ride
  that has not begun. The ring belongs to the ride, with a piece per stretch.
- The start page (expressive): icon and name, below them round buttons (`MainParts`): route, home,
  map, favourites, then the stop nearby and its departures. Only the route is in full colour, so the
  colours of the lines stand out. Home searches the way there; without a saved home the button is
  the departures nearby. "Favourites" scrolls to them further down. A planned trip to leave for
  within the hour stands above the buttons. While a trip runs, its card comes first.
- "Where to?" (expressive, `ui/ExpressiveRoute.kt`): start and destination under each other, joined
  by a dotted line; the destination is the search. Below home and work, then the recent places.
  "Where from?" has the own position on top instead of the start.
- The map of the surroundings opens without a position too: at home, work or another place of the
  user, saying "No position", until a fix is there. Pages that only load stand still (`LoadingPage`).
- A map moved by hand loads ahead (`data/MapAhead.kt`, `ui/MapAheadLayer.kt`): after the first small
  picture larger ones, the next while the view still moves and led in its direction. Pictures fade
  out at their edges into the ground of the map. What is in sight stays on top, down to its labels;
  a new picture of the same zoom comes in under it and only adds what is beyond. Stops are
  loaded while it moves too, and each sign springs up when it first comes into sight.
- The user's own place on a map is a plain round dot in both looks.
- `ui/Look.kt`: the wavy shapes with one big number (`CookieCount`: nine waves for stops and
  minutes, four for a way on foot, six for a platform, twelve for "done"), the ring with a piece per
  stretch between two stops (`drawStopRing`), chips and badges.
- `ui/ExpressiveTrip.kt`, `ExpressiveLists.kt`, `ExpressiveDetails.kt`, `tile/TileExpressive.kt`:
  the pages, cards, maps and tiles.
- The colour of the line fills the screen in the last two minutes before a departure, lime at the
  stop to get off. Lime also stands for the destination and the wake-up alarm.
- Always-on: white outlines and text on black, nothing filled, nothing moving.
- The edge buttons are Wear's own `EdgeButton` in both looks.

### Delays from a while ago

The delay of a late long-distance train is kept up to an hour after the last answer about it (see
`KnownTrains`), as it is still the best known. After ten minutes without a newer answer it is no
news any more: the results, the chart and the journey page show the time as "~14:40" in grey with a
grey "+72", not in red (`liveIsOld`, `shownTime`). With the next live answer it is red or green again.
