# Next Stop 0.4: what the app does

An inventory of every user-visible feature at version 0.4.0, for the store listing, the release
notes and the screenshots. **Status:** *new* in 0.4, *improved* in 0.4, or *existing* (0.3.1 or
earlier). **Shot:** a screenshot would show it well; the column names the screen and the demo
data. Demo data only uses public places (big stations, sights), never a home area or a person.

Sources: `git log` since "Version 0.3.1" (34ce499), the settings index (`ui/SettingsIndex.kt`)
and the string resources of phone and watch.

## Planning and transfer levels

| Feature | Status | Shot |
|---|---|---|
| Transfer levels Relaxed, Normal, Knapp (Tight), Sprint, rated by the walking pace each change needs; level bar (design B4) with "+N" | improved | Yes: Route chart, Hauptbahnhof → Alexanderplatz at rush hour, bar on Knapp |
| Chart of journeys on a time axis, or a list; switch in the overview's options, same choice in Settings and the setup ("Verbindungen als Liste oder Diagramm?") | improved (switch in options is new) | Yes: chart and list side by side |
| "Frühere Verbindungen zeigen" (0 to 10 min, default 3): columns you only make by hurrying, words "jetzt los" / "hopp hopp" (EN "go now" / "quick!") | new | Yes: chart with one hurry column |
| No running assumed with "Langsamer unterwegs" (own factor) or step-free | new | No |
| "Jede Minute zählt": Sprint for this trip, constant search, shortcut alert | existing | No |
| Earlier start ("Relaxed: 14:26 los"), "sonst hh:mm" under a tight change | improved | Maybe, in the chart |
| Tap on an estimated time ("~09:20", "ca.") explains what it rests on | new | Yes: the sheet over a journey page |
| Times legend "So liest du die Zeiten" | new | No |
| Modes, Deutschlandticket switch, bike only, Fahrrad-Kombi | existing | No |
| Search built from the bottom, stops before places of the same name, stations worldwide in local or English names | improved | Maybe: search with a foreign city |
| Planned trips: countdown card on the start page, last check, repeat ("Wiederholen") | new | Yes: start page with the countdown card |
| Trip import from shared text, calendar entry (.ics) or ticket PDF; "Importieren" in the share sheet and in "Meine Wege" | new | Yes: import sheet for a long-distance trip (two ICE/IC rides) |
| Through-running ("sitzen bleiben") | existing | No |

## Live trip and Plan B

| Feature | Status | Shot |
|---|---|---|
| Live trip with next step, countdown, stops with live times, live notification | existing | Yes: live trip banner on a ride |
| Banner shows the provider's time first, GPS estimate beside it; delay as a coloured badge | new | With the live trip shot |
| Plan B under every change: other ways with time gained; list (default) or chart, setting "Plan B anzeigen als"; head folded by default ("Anschluss unterwegs wählen"), long press reloads, age as text | new | Yes: Plan B unfolded as a list under a change |
| Boarding hint front / middle / back, "Test" vibration | existing | Yes, in the live trip shot |
| Shortcut alert ("Schnellere Wege melden"), get-off reminder with sound and vibration, replan from GPS arrival | improved | No |
| "Wo bin ich?" pin for a ride underground | existing | No |
| Diversions and cancellations carried into the live trip | improved | No |

## Transfers, walk maps, stations

| Feature | Status | Shot |
|---|---|---|
| Measured transfer path through the station (stairs, lifts, passages, exits) with platform labels ("Gl. 5", "Pos. Gl. 2") | improved | Yes: change card with the mini map at a big interchange |
| One walk shape for mini map, full-screen map and the live trip route | new | Yes: full-screen walk map |
| Walk to the stop position of a bus or tram, stops on the side of their direction of travel | new | Maybe |
| Station details: entrances, lifts with status, boarding positions | existing | No |
| Line course sheet with end markers | improved | Maybe |

## Map and live vehicles

| Feature | Status | Shot |
|---|---|---|
| Live vehicles with direction, pop in and out at zoom tiers, calm on weak phones (`MapMotion`) | new | Yes: map tab over a city centre at dusk |
| Search docked at the bottom of the map tab | new | Yes, same shot |
| Stop signs, "H" signs, live pulse ring | improved | Same shot |
| "In Google Maps öffnen" in every stop menu | new | No |
| Departures for several stops at once, with walking time; saved combinations | existing | Yes: departures board |

## Regions and data (worldwide)

| Feature | Status | Shot |
|---|---|---|
| Worldwide routing via Transitous wherever it has feeds; times abroad in local time | new | Yes: a journey in another country |
| Station packs per region from GitHub release "packs", download manager, "x von y MB auf dem Handy", automatic downloads | new | Yes: regions page by country |
| Coverage map: what each country offers, flight from the world to the region | new | Yes: coverage map |
| Setup step "Deine Region" | new | No |
| Provider failover (a failing source waits while another stands in) | new | No |
| Optional official VBB source (own key) | existing | No |

## Notices and disruptions

| Feature | Status | Shot |
|---|---|---|
| Hide a notice until it changes ("ausgeblendet"), one hide across sources and languages | new | Maybe: journey with the notice row |
| "Ausblenden" button on disruption-watch notifications, works from the lock screen | new | No |
| Lift and step-free notices only when switched on ("Hinweise zu Aufzügen und Barrieren"); always on with step-free search; lift notifications only then | new | No |
| Notices in the app's language, grouped by line, "Original anzeigen" | existing | No |
| Disruption watch per route and place, check times | existing | No |

## Accessibility

| Feature | Status | Shot |
|---|---|---|
| Step-free routing, "Langsamer unterwegs" with own factor | existing | No |
| Lift notice setting (see above) | new | No |
| TalkBack labels on chart and level bar, reduced motion respected everywhere | improved | No |

## Watch (Wear OS)

| Feature | Status | Shot |
|---|---|---|
| Plan B under the next change of the live trip, folded row, cards, "Diesen nehmen" | new | Yes: watch Plan B card |
| Brighter map option ("Karte heller anzeigen") | new | No |
| Next planned trip on the start page, "morgen" for tomorrow | new | Maybe |
| Tiles, complication, departures, search by keyboard or voice, standalone | existing | Yes: tile |
| Live trip pages, boarding page, change map | improved | Yes: live ring |

## Sharing, widgets

| Feature | Status | Shot |
|---|---|---|
| Live link (friends follow in the browser), route link v4 page | improved | Maybe: the web page |
| Widgets for departures, favourites, trip, appointment; planned trip countdown | improved | No |

## Privacy and battery

| Feature | Status | Shot |
|---|---|---|
| No account, ads, analytics, tracking or crash reports; no own server | existing | No |
| Network in the background only for a live trip, planned-trip checks and the disruption watch | existing | No |
| Region packs come from GitHub (named in the privacy policy) | new | No |

## Settings, setup, updates

| Feature | Status | Shot |
|---|---|---|
| Search in the settings with the value in the hit's line | new | Maybe |
| Setup guide: chart or list as two tiles, region step, lift notice switch | improved | Maybe |
| Two builds: Google Play (Play's in-app update) and GitHub APK (daily check that opens the release page, "Nach Updates suchen") | new | No |
| Developer option: simulated live trip ("Simulation") | new | No, internal |
