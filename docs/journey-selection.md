# Connection search and chart selection

How the app finds journeys and decides which of them the chart, the list and the watch show.
This describes the code as it is (r44, r47, r49, r50, r59). Keep it in sync with `ui/JourneySelection.kt`,
`data/SelectionPass.kt`, `data/MissFallback.kt`, `data/OutrunTighter.kt` and the call sites in
`ui/AppRoot.kt`. The test cases at the end are unit tests in
`app/src/test/.../ui/JourneySelectionR44Test.kt` and `.../data/MissFallbackTest.kt`, on journeys of
real charts (`.../data/R44RealFixtures.kt`, generated from recorded searches).

## Terms

- **Level** (`TransferComfort`): Relaxed (UI "Entspannt"), Normal, Risky (UI "Knapp"), VeryRisky
  (UI "Sprint"); ordinal 0..3, "tighter" = higher ordinal.
- **Journey level** (`journeyComfort`): the level of the journey's tightest change
  (`journeyTightness` → `transferComfort`), capped at Normal where the journey has more changes
  than needed (r50, section 2a). A journey without a change is Relaxed.
- **Direct**: `journeyChangesOf(j).isEmpty()` (two rides of one vehicle, staying on board, count as none).
- **Departure** = start of the first walk (`journey.departure`); **arrival** = live arrival at the
  end, last walk included (`journey.arrival`).
- **Reachable** (`journeyReachable`): not cancelled, has legs, and at every change
  `changeGapMinutes(arriving, next) >= walkMinutes`.
- **Rival** (outrun rule, rule 4): reachable and, with `now`, not departed.
- **App-made journey**: put together by the app (`spliceJourney`, `withEarlierFeeder`); it carries
  `Journey.split` so its halves can be loaded again. **User swap**: the user changed the rest at a
  change (`adaptJourney`, `switchToAltChange`, the companion's other ways, the watch); marked
  `Journey.userSwap` (kept through refreshes and in the kept-journey JSON).

## 1. Searches

1. One search per distinct change time (`TransferComfort.entries.distinctBy { it.minutes }`:
   Relaxed 8 min, Normal 4, Risky 0; VeryRisky shares Risky's), in parallel, 6 results each.
2. Source: `RoutingSource` (VBB family inside the VBB area, Transitous elsewhere).
3. Later/earlier pages for every level when the chart reaches its edge.
4. Found level: per `journeyKey` the loosest level whose search found the journey.

### Follow-up searches (foreground only)

- **Tighter journeys** (`loadTighterJourneys`, only at Knapp and Sprint): for every change of every
  journey not made by the app (`tightRequests`, key `missChangeKey` = station id + arriving line +
  planned arrival), one connecting search from the change station to the destination (Risky, 8
  results, from `offerStart`). `tighterAlternatives` splices those that leave earlier and arrive
  earlier. The answer of each request is also kept (`OfferState.tightPages`) for the fallbacks.
- **Long-distance feeders** (`loadFeederJourneys`, every level but Sprint), at most 6 searches.
- **Departures boards for the fallbacks** (`loadMissBoards`, only at Knapp and Sprint with the
  setting on, and only while the results screen is on screen): for each change of the columns
  shown, once per change key, the departures of the stop of the next ride from the earlier of that
  ride's departure and the threshold (`departures`, 30 results, that ride's product, 60 min).
  r50: one at a time, and not where a board loaded already covers the change (same stop, a run of
  the line at or before the ride and runs for `MISS_BOARD_SHARE_MINUTES` = 20 after it,
  `MissInputs.covered`): the cap of 30 was spent on boards of the same stop an hour apart.
  Runs whose terminus differs from the ride's own get their course asked (`tripStopovers`), the
  first two per change. Caps per search: `MISS_BOARD_CAP` = 30 boards, `MISS_COURSE_CAP` = 12
  courses. Cached until the search closes. A failed board leaves that change unknown.

### Merge (`mergeSearchPages`)

Feeder walks, seated times, `distinctBy(journeyKey)`, `withoutSameRunTwins`, `withAltChanges`,
`shareLiveTimes`, `withoutReplacedJourneys`, `withSeatingInBounds`; sorted by `searchOrder`.

**The same vehicles, another change stop** (`withAltChanges`, `sameRidesOtherChange`): the same runs in
the same order from the same boarding to the same arrival, changed at another stop, are one journey; it
offers the other change stop in its details. Each pair of rides must be one run (the same handle, or the
same line at the same stop in the same planned minute at one end); any other vehicle is another journey.
The journeys the app puts together count too (`withTighterJourneys` runs the same step: before, "186 >
U9" stood there twice, once from the search and once made here): the easier change stays (worst rating,
then spare, then walk), except that a picked, open or followed journey stays the shown one. Where one of
the two is the app's own and the shown one would be of a tighter level than the one folded, both stay
(the level filter would hide the pair). Plan B folds one run from two feeds the same way as the chart
(`sameRidesAcrossSources` in `planBOptions`). Tests: `AltChangesTest`, `PlanBTest`.

## 2. Selection (`journeySelection`)

Inputs: the merged list, the chosen level, `keep` (followed, open, picked ids),
`relaxedBufferMinutes`, `now`, `showMissed`, `hiddenBefore` (the memory of the last call),
`missInputs` (boards and connecting searches, see 1) and `foldSameWays` (setting "Gleiche Wege
zusammenfassen", default on). Both call sites in `AppRoot` (the visible lists and the pages) pass
the same arguments.

Steps, in order:

0. `withChangeCaps` (r50, section 2a): which journeys have more changes than needed.
1. `withoutCancelledVariants` (#233). Exempt: user swaps.
2. `withoutDominated`. Exempt: user swaps, `keep` (r50).
3. `withoutDuplicateRides` (#57). rv123: also the same rides from two sources under other names
   (`sameRidesAcrossSources`: same mode family, same stations by id, name or 400 m, same planned
   minutes, and the same trip handle, the same line, or on rails one kind of train with two
   numbers from two sources); the copy kept: the user's swap, then (rv127) a live cancellation
   over a copy without live times on that ride, then one that runs, the one shown before, the
   better one, more live rides. A copy of a kept journey is never benched (`SourceTwinIndex`).
4. `withoutClearlyWorse(keep)`: `better` leaves no earlier, arrives no later (strictly better in
   one), no more changes, a level at least as relaxed, at most 2 min more walking, no more rides
   without a `RideFeature`; both reachable. Exempt: user swaps, `keptId`, `keep`.
   (`withoutTightTwins` of #130 is gone: it also removed the later-leaving journey with fewer changes.)
5. Reachability: without `showMissed` only reachable journeys or those in `keep`.
6. `shownAt(level)`:
   1. level filter (direct, `journeyComfort <= level`, or in `keep`: r50, the followed, open
      and selected journeys stay at every level, and are never capped away as Sprint extras);
   2. at Sprint the VeryRisky ones only as `newExtras` (6 per 60 min);
   3. `groupFeederAlternatives` (#57; rv123 also another short first bus or tram to the same
      trains, setting off within 2 min, `startFeederKey`); rv127: a journey of `keep` is never
      counted into another column;
   4. **the final pass** (`selectionPass`, section 3), which also decides the relaxed buffer
      (r47; before, `withinRelaxedBuffer` ran here, see 3.0).
7. **Never empty**: nothing at the level → the next tighter level whose shown list has a reachable
   journey (`tighterShown`); none at all → the missed ones greyed (`onlyMissed`).
8. **"+N"**: the next tighter level among the filtered ones; `nextCount` = journeys it shows
   by its rules that are not shown now, only reachable and not departed (r59: and not an earlier
   start folded into a column shown now, 3.9: Knapp shows it as a column again, but it is on
   the chart already, as the hint of its column). The level bar shows
   "+N" beside that level's name and nothing where it adds none (`levelOffer`). r51: never a
   minus part ("+4 · −2" read as minutes saved). `nextRemoved` (journeys shown now that the
   next level does not show: hidden there by rules 3/4 or replaced) is still counted, for the
   capture only.
9. **Memory**: `remembered` = the pass's memory, fed back as `hiddenBefore`.
10. **`levelAnchor(anchor, shown, hiders)`**: on a level switch the chart keeps the anchor column;
    if it is hidden at the new level, the column that hid it (rule 3, rule 4 or the outrun rule);
    else the first that leaves no earlier.

`JourneySelection` also returns `hiders`, `hideRules`, `tails`, `fallbacks` (per shown column),
`missNotes` (the slot, 3.4) and `earlierStarts` (per shown column, 3.9).

### 2a. More changes than needed (r50, `data/ChangeCaps.kt`)

The owner's rule: the number of changes counts for how relaxed a journey is, in proportion. A
journey is **Normal at best** when it has more changes than the fewest among the journeys of the
same list that can be done, are not cancelled and leave within `CHANGE_CAP_WINDOW_MINUTES` (60)
of it (itself included; none in the window: among all of the list), **and** more than
`CHANGE_CAP_FREE_CHANGES` (1: a single change is never "too many", also beside a direct line;
0 would cap every journey with a change wherever a direct one leaves within the hour). With as
many changes as the fewest it is not capped: where every way needs five changes, the one with
five can be Relaxed. Staying on board is no change. The rating of each change is untouched
(`journeyChangeRatings`, `tightestChange`); only `journeyTightness`/`journeyComfort` are capped.

- Worked out per list, before anything reads a level: at the start of `journeySelection`, in
  `levelsOf` (AppRoot: the level words) and in `watchJourneys`. Kept with the ratings of the
  journey (`RatedChanges.moreChanges`, read by `journeyMoreChanges`), so every copy of a journey
  (the same legs) has it and nothing of `Journey` changes (id, equality). A list of one (a
  journey outside a search) is left as it is; a journey never seen in a list is not capped.
- The watch: the phone sends `"more": true` with a journey of its own lists; for a search of its
  own the watch does the same sum (`withChangeCaps` in `wear/.../Protocol.kt`), and `journeyLevel`
  and `journeysWithin` read `Journey.moreChanges`.
- r51: **kept for the journey outside its list**. A journey leaves its list: fresh live data is a
  new `Journey` object, other rating settings rate every journey again, the details page and
  the followed trip refresh one journey by itself, a planned trip opens alone (`levelsOf` of a
  list of one). Each of them started without the cap, so the details and the header of the
  followed trip said "entspannt" where the chart said "Normal". `withChangeCaps` remembers what
  the last list said of each journey by `journeyStableKey` (`ChangeCapMemory`, the latest 512
  capped journeys; a journey a list no longer caps is forgotten), and every new rating starts
  with it (`carryChangeCap` in `ChangeRatings.of`; looked up only for journeys with more than
  one change while anything is capped). The next list that holds the journey decides anew. Not
  kept over a restart of the app.
- The session's holds (3.7) damp a level that flips when the only journey with fewer changes
  leaves the window.
- Tests: `ChangeCapsTest` (`aJourneyRatedAnewOrOpenedAloneKeepsTheLevelOfItsList`),
  `JourneySelectionR50Test`, wear `JourneyLevelTest`.

## 3. The final pass (`data/SelectionPass.kt`)

One pass over the journeys left after the relaxed buffer.

- **Candidates**: not direct, not in `keep`, no user swap, no `keptId`. Non-candidates are kept
  from the start without a check and may hide others.
- **Order**: arrival minute, then level (more relaxed first), then arrival in seconds, then later
  departure, then position. A journey in the memory counts 60 s later (the hysteresis band).
- **Order** (r47): within one arrival minute and level, fewer changes first (before the arrival in
  seconds), so a simpler journey is decided before one with more changes (3.1b).
- **Decision** for each candidate, only by the journeys already kept (so every hider is shown):
  0. the relaxed buffer (3.0), with a fixed level and the setting above 0; else
  1. the outrun rule (3.1); else
  1b. the simpler journey (3.1b); else
  2. rule 3 (3.2), only at Knapp and Sprint and with `foldSameWays`; else
  3. rule 4 (3.3), when the journey's level is below the chosen one.
- **After the loop** (r47): a slot holds B out only while its A is shown (3.4); then rule 4 in the
  same arrival minute (3.3), only for journeys that hid none, by journeys kept; then (r59, only
  at Normal) the twin of an earlier start (3.9).
- **After the rules** (r49; none of it changes what a rule decides, or the memory): the hole guard
  (3.8), then what the chart showed before (`SelectionHolds`, 3.7): columns held, journeys that
  wait. Beside the pass, out of the rules (they neither hide nor are decided): the journeys
  `withoutDominated` and `withoutClearlyWorse` took out that can be done (*benched*: one may fill
  a hole or be held) and the columns on screen that became tighter than the level.

This is a fixed point by construction: a hider arrives no later than its victim and is decided first.

`HideRule`: `Buffer`, `Outrun`, `Simpler`, `MissJourney`, `Comfort`, `Slot`, `EarlierStart`.

### 3.0 Relaxed buffer (r47: in the pass)

With a fixed level and the setting "Entspanntere Wege zeigen" above 0, a journey more relaxed than
the chosen level goes when a **kept** journey of the chosen level that can be done and has not left
**leaves at most 5 minutes earlier** (`RELAXED_BUFFER_EARLIER_MINUTES`; review of r47: it was "no
earlier", so a relaxed journey stayed beside a journey of the level two minutes before it that got
there half an hour earlier) and gets there more than the buffer earlier. The journey that hides is
always one that is shown (`JourneySelectionR47Test`: no hole at buffers 0, 5, 10 and 20 over three
refreshes).

Before r47 the buffer ran before the pass and counted any journey of the level "still under way"
when the relaxed one left, also one that left 20 minutes before it and one the pass hid later. At
Sprint (few Sprint journeys, see `newExtras`) one early Sprint journey took every knapp journey of
the next hour with it, and a Sprint journey whose level changed with a delay changed the set of
anchors, so a minute later the chart was another (the owner, 23 Nov: nothing between 17:31 and 18:20).
`withinRelaxedBuffer` (data/RelaxedBuffer.kt, no longer called by the selection) still has the
"leaves no earlier" rule.

### 3.1 Outrun rule (r43, `outrunHides`)

A kept rival `o` hides `j` when `o.level <= j.level`, the same bike flag, `o` leaves no earlier
than `j` − 59 s, `j` has no fewer-changes allowance (`j.duration − o.duration <= Δchanges ×
max(5 min, 0.15 × o.duration)` keeps `j`), and `o` arrives earlier by at least the margin + 60 s
(margin 60 s for an estimated change of `o` or a timetable-only `o` of the same level beside a
live `j`), or in the same minute with no margin. Same times (|Δarr| ≤ 59 s, `o` leaves ≤ `j` +
59 s): the one with fewer changes wins (r47), whatever the live times and with up to 12 min more
walking (r49, as 3.1b; not where a change of `o` is an estimate); else the more relaxed one; else
different lines keep both, on the same lines the earlier arrival, then the later departure, then
the first. A journey hidden before comes back only once the gain drops below margin − 60 s
(against the journey that hid it).

r49 (review on real data, each with its root cause):

- *Same departure and arrival, more changes, both shown* ([S7A>S7>RE1] beside [S7A>S7]; three
  changes beside two at night): the simpler one had only timetable times on its last ride, the
  other live ones, and the margin said "never by the same arrival". The changes saved are worth
  more than the minute in doubt: the fewer-changes case is decided before the margin. A second
  case was the walking tolerance of 2 minutes there (three changes beside two with nine minutes
  more on foot): now the 12 minutes of `simplerHides`.
- *A Sprint journey beside a Knapp one of the same arrival that leaves two minutes later*: the
  same margin (the Knapp one without live times). A more relaxed `o` is no longer held back by it.
  Two journeys of the **same** level and number of changes still both stay there (a timetable
  journey does not hide a live one by the same arrival): by design.
- *Three changes beside one, both left a minute ago*: a journey that has left hid nothing, so what
  it had hidden came back once both were gone. `OutrunFacts.rivalOf`: one that has left still
  hides a journey that left with it or before it (outrun rule, rule 4); never one still to leave.
  `withoutOutrunTighter` (the watch) decides fewer changes first within one arrival, as the pass.

### 3.1b Simpler journey (r47, `simplerHides`)

The mirror of the fewer-changes allowance: a kept rival `o` with fewer changes, at a level no
tighter, the same bike flag, arriving in the same minute or earlier, hides `j` when `j` leaves
later by at most `Δchanges × max(5 min, min(15 % of j's door-to-door time, 10 min))`
(`SIMPLER_SLACK_MAX_MINUTES`; review: 19:03 with two changes hid 19:32 with four to the same
arrival) and `o` walks at most 12 minutes more than `j` (`SIMPLER_WALK_MORE_MINUTES`; review: 30
minutes on foot hid a bus and a U-Bahn leaving four minutes later). Within that, walking is not
weighed (the owner: 11 minutes on foot to one S-Bahn beat a bus and a change to the same S-Bahn two
minutes later). Leaving no earlier is the outrun rule's case.

### 3.2 Rule 3: a miss journey is the fallback of the better one

Definitions (`data/MissFallback.kt`):

- **Same stop** (`missSameStop`): the same stop id, the same stop name, or at most 200 m apart. Never
  by station-complex name key (Schloßplatz Köpenick ≠ Krankenhaus Köpenick; S Erkner Bhf and
  S Erkner Bhf/ZOB are 230 m apart and two stops).
- **Same line** (`missLineEq`): equal line names; trains named by their number (`trainRunOf`:
  ICE/IC/EC/RJ…) count as one line per product.
- **Same run** (`missSameTrip`): the same trip id (or, without ids, the same line), boarded at the
  same stop, at the same planned departure (±2 min). The time keeps the laps of ring lines apart
  (S41/S42 keep their trip id all day).
- **Same way** (`missSameWay`): as many rides, each of the same line from the same stop, each but
  the last to the same stop (the last may end elsewhere: short-turns such as U2
  Ruhleben/Theodor-Heuss-Platz, S1 Wannsee/Zehlendorf).
- **Changes** (`missChanges`): the real changes of a journey (`journeyChangesOf`; staying on board is
  none). For change *i* between ride *k*−1 and ride *k*: `need` = its walk minutes, `threshold` =
  arrival of ride *k*−1 + `need`.

**Fallback of change i of B** (`missFallbacks`):

- **Next run R**: from the departures board of that change (`MissInputs.boardFor`: its own by
  key, else, r50, another board of the same stop that covers the ride: a run of the line at or
  before it and one after it) the earliest run that is not cancelled, of the same line as B's
  ride *k*, boarded at the same stop, not B's own run, leaving strictly after B's ride *k* (so
  where B takes the first run after it gets there, R is the one after that) and not before
  `threshold`, and known to go where B's ride *k* gets off (`servesBy`: `runServes`, its course
  after the stop contains that stop or its terminus is the one of B's ride; or, r50, a journey
  of the search or of the connecting search rides that very run from the stop to that stop,
  `KnownRides`). A run of another terminus with neither its course nor such a journey does not
  count (short-turns, ring lines, the other direction).
- **Continuation**: the earliest-arriving journey of the connecting search of that change or of
  the search itself that boards R and goes B's way on from ride *k*, with its later changes at B's
  level or looser. On B's last ride, the run's own arrival at B's stop (from its course) plus B's
  last walk does too.
- **Tail of the change** = the earlier of the continuation's arrival and the provider's best journey
  of the connecting search that is reachable, at B's level or looser, not on B's own run, leaving
  after B's run and not before `threshold`.
- **Known** only when R and the continuation exist; otherwise **unknown**: nothing is hidden at
  that change and the column gets no tail.
- **Column tail** (`missColumnTail`, r51) = the latest tail over the **tight changes** of the
  journey only: the changes rated Knapp or Sprint by themselves (`tightChangeLegs`:
  `journeyChangeRatings` of `Tightness.Risky`/`VeryRisky`, each as its `keepLegs`), and only when
  each of those is known. A journey whose changes are all Normal or Relaxed has no tail, whatever
  is known of them (the owner: "sonst" under a relaxed journey with ten minutes to change is
  pointless), unless a miss journey was folded into its column at one of them (see below:
  `foldLegs`, then that change counts too); an unknown fallback at a relaxed change no longer takes the tail of a tight one
  away. `fallbacks` still holds every change (rule 3 and the rescue read them).

**Hide A by B** when all hold:

- B is kept, reachable, not cancelled and not direct (no departure condition: A and B leave
  together; a greyed B hides nothing);
- B has the same bike flag as A and, for every `RideFeature`, no more rides without it than A
  (`missFeaturesOk`);
- A is a candidate (not direct, not in `keep`, no user swap);
- B arrives in an earlier minute than A (no equal-arrival branch);
- for some change of B with a known fallback, A rides B's runs up to the change, then R, then B's
  way on (`isMissJourney`).

**A folded journey still hides** (r50): A, folded into B, stands behind B's column (as its
"sonst" time where the change is tight). What A would hide as a column (outrun rule, simpler
journey) stays hidden, with B as its hider.

r51, no information is lost by folding: folding looks at the level of the chart (Knapp, Sprint),
the "sonst" line at the rating of the change. A miss journey folded at a change rated Normal
(buch-alex: 19:13 → 19:40 with a minute to spare, rated Normal, folds 19:13 → 19:45) would be
neither a column nor a line. The pass therefore notes where it folded (`foldLegs`: the column
and the change, as `keepLegs`), and that change counts for the tail and for the sentence in the
details like a tight one. "sonst" shows **iff the change is rated Knapp or Sprint, or a miss
journey was folded into the column at that change**; a relaxed journey with ten minutes to
change that folds nothing shows nothing.

r50, from a capture at Knapp (150 journeys): app-made journeys with a change of three minutes
(S-Bahn to U-Bahn) stood beside their own miss journeys. Root cause: the board holds both
directions and the line's runs end at four termini in turn in the evening; the run after B's had
another terminus than B's own, no course (12 per search, asked for the ride of whichever journey
asked for the board first), so no run counted and the change was "unknown". And the 30 boards
of the search were spent before the later changes (the same stops an hour on) got one.
`JourneySelectionR50Test` (made-up stops, the capture's times).

**Safer starts** (`isSaferStart`: leaving in an earlier minute onto the very same last runs) are no
miss journeys and are never hidden by rule 3.

### 3.3 Rule 4: a more relaxed column must be more comfortable

A journey `j` whose level is below the chosen level goes when a kept rival `o` has a tighter
level, rides other lines (`!sameRideLines`), leaves in the same minute or later, arrives in an
earlier minute (kept hidden while it arrives less than 60 s later, against the journey that hid it
before), and `j` has no comfort advantage: not fewer changes (a direct `j` is never a candidate)
and not at least 5 min less walking. r47: also in the same arrival minute when `o` leaves in a
later minute and has fewer changes (decided after the loop, as `o` comes after `j` in the order).

### 3.4 Realtime: the slot

B and the A it hides by rule 3 share one column.

- The memory holds the rule-3 hide (A, B, the change) besides the outrun memory key.
- When live times make B's change missed (B not reachable), A shows in its place (same first run,
  same departure) with the note "Umstieg in <Station> verpasst, weiter mit <Linie> <hh:mm>"
  (`missNotes`; chart column when selected, list row, details).
- While B is reachable again but has not yet had `need + 1` min at that change on two refreshes in
  a row (a refresh = another minute of the list clock), B stays out (`HideRule.Slot`, B hidden by A
  for the anchor) and A shows without the note. A miss in between starts the count anew.
- Then B shows again and hides A by rule 3.
- The slot never holds a journey in `keep` or a user swap.
- r47: B is held only while A is shown; where another journey beats A, B shows again at once
  (before, both went and the slot's column was gone).

### 3.5 Cost (r47, review)

Measured on the phone before (ChartPerf): 104 ms per selection on average, 5.2 s at most, 24 % slow
frames. The selection ran in the composition of AppRoot, again with every tick of the clock (15 s),
every board that came in and every list, and the ratings of the changes were lost with every copy
of a journey and with every tile of OpenStreetMap that came in.

- **Off the main thread** (`ui/SelectionHolder.kt`): the composition hands over a
  `SelectionRequest` (`rememberChartSelection`: a `SideEffect`, then `snapshotFlow` and
  `collectLatest`); one coroutine works the requests off on `Dispatchers.Default`, one after the
  other and never cancelled half-way (the memories of the session have one writer, and a result
  worked out is shown before the next begins). The chart keeps the last result meanwhile; with
  journeys of another search it shows none until the first result is there. Requests are gathered
  (`selectionWaitMillis`: 150 ms, and at most one selection per second, the last request of it: a
  round of refreshes brings a list per journey, 400 ms apart), except the first of a search,
  another level and a refresh of the user. The worker is woken when boards, a hold or a wait of
  the session are due. The clock counts by the minute. Both places of AppRoot read this one result (a page on its way out:
  the last one that had journeys). The first answer of a search is merged and rated off the main
  thread too (`mergedOffMain`).
- **A result says what it is of** (r49): the level it was made for (`JourneySelection.level`) and
  its search (`OfferState.searchKey`: a counter with from, to, time, options and via, set when a
  search starts). Right after a tap on another level the last result is still that of the level
  before: the anchoring of the chart (`LaunchedEffect(comfort, selectionLevel)` in Connections)
  waits for the result of the chosen level (it ran once with the old columns and never again), the
  share to the watch and the boards of rule 3 take the level of the result, and `forLevel` leaves
  "+N", the hidden journeys and the note of a level standing in out until then. The columns of
  another search are never shown.
- **Shown on the main thread** (r49): `work` (off the main thread) gives a `WorkedSelection`,
  `show` writes the result and moves the pick to the new id of its journey in one step on the main
  thread. Written from the worker in a snapshot of its own, a tap on a column at that moment made
  the snapshot fail to apply (`SnapshotApplyConflictException`).
- **Ratings** (`ChangeRatings`, `data/RatingKeep.kt`): kept with the journey object as before, and
  beside it by the very list of legs (a copy of a journey: grouped copies, the level of the search)
  and by what the rating reads of the legs (`RatingKey`: everything but notices, colours and
  occupancy; a refresh without news, journeys put together again), then bound to the legs of the
  journey that asks. Both tables hold 4,096 answers at most (least recently used first out); the
  list of legs is held weakly. What a change needs is asked once for the rating and the spare.
  r49: the key is made of the values themselves where that is cheap (every character of a string,
  the bits of a number, the fields of stops, stopovers and lists), not of their 32-bit hashCodes
  ("Aa" and "BB" share one); only what else an object holds goes in by its hashCode.
- **Data in pieces**: `OsmStations.ensureRegions` joins the tiles it reads and shows them to the
  readers once, with their change walks read where those were in use (before: each tile was new
  data, and the walks of the joined data were read by whoever rated a change first, on the main
  thread); `ChangeRatings.holdData`/`releaseData` around it: one clearing of the kept ratings per
  call where anything came in, the change positions of the states included.
- **Fallbacks** (r47): `FallbackMemo` keeps them per list of journeys (by identity, the last four),
  each with the lists it came from (`KeptFallbacks`).
- **r50** (a capture from the phone: 110 ms for 150 journeys with every rating kept). The phone
  runs this code about as fast as a desktop JVM without its compiler: `java -Xint` gives 143 ms
  for the same capture (2.1 ms compiled), so interpreted time is the measure. Where it went:
  the keys of the rides (`ridesKey` of `withoutDuplicateRides`, `feederPrefix` of
  `withoutClearlyWorse`, `journeyStableKey` of the session, twice per result: strings made with
  regular expressions for every journey at every selection) are kept with the journey object
  now, as are its `rides`; rule 3 worked out the changes, rides and ride features of both
  journeys for every pair of candidate and kept journey (now the known fallbacks and their ride
  once per kept journey and pass, the arrival and the number of rides checked first); the
  continuation of a fallback looks only at the journeys that ride the run (`KnownRides`).
  Same list: 143 ms → 49 ms interpreted (2.1 → 1.3 ms compiled); every journey a new object
  (keys and fallbacks anew): 178 → 112 ms. What is left: the pass compares the journeys with
  each other (twice per selection, the second for "+N"), `withoutClearlyWorse`, and the
  fallbacks worked out anew for every new list (44 ms interpreted; a refresh brings a list per
  journey).
- **ChartPerf** logs per window the selections, those on the main thread (0 now), their journeys
  and the ratings they had to work out.

Desktop JVM, the walk data of Berlin loaded, three rides per journey (ms per selection / ratings
worked out; before is r47 without the review):

| journeys | first | same list | copies of the journeys | refresh, no news | refresh, 10 % late |
|---|---|---|---|---|---|
| 49 before | 2.9 / 49 | 0.7 / 0 | 3.0 / 49 | 2.8 / 49 | 2.5 / 49 |
| 49 after | 3.1 / 49 | 0.6 / 0 | 0.6 / 0 | 0.7 / 0 | 0.9 / 5 |
| 300 before | 21 / 300 | 9.7 / 0 | 21 / 300 | 22 / 300 | 22 / 300 |
| 300 after | 26 / 300 | 8.4 / 0 | 9.5 / 0 | 10 / 0 | 11 / 30 |
| 600 before | 60 / 600 | 34 / 0 | 59 / 600 | 60 / 600 | 60 / 600 |
| 600 after | 57 / 600 | 31 / 0 | 31 / 0 | 34 / 0 | 38 / 60 |

What is left at 600 journeys is the pass itself (it compares the journeys with each other), now
off the main thread. `SelectionPerfR47Test` counts work (ratings, fallbacks), not milliseconds.

### 3.6 Developer capture (r47)

Developer options, "Diagramm-Auswahl kopieren": the inputs of the last selection of the visible
chart (`SelectionCaptureLatest`, noted by the holder with the arguments of the result shown) as
JSON to the clipboard (`selectionCaptureClip`; gzip + Base64 with the prefix `NSGZ1:` above
300,000 characters): the names of start and destination, level, settings, clock, memory, the
sticky and waiting ids of the session and the columns it holds (`hold`, `stay`), every journey
(legs with lines, trip ids, stops, planned and live times, platforms; level, ratings of the changes, app-made, user swap, kept), the boards
and connecting searches, per journey the decision (`shown`, or the step: `cancelledVariant`,
`dominated`, `duplicateRides`, `clearlyWorse`, `missed`, `waits`, `level`,
`grouped`/`groupedOrSprintExtra`, `pass:<HideRule>:<hider id>`; r49: `held:<step>` for a column
shown although that step hid it, `"holeFill": true` for one the hole guard shows), and the time it
took on the phone. `selectionCaptureReplay` makes the selection again from it (harness mode `cap`,
tests).

Review: the capture is made off the main thread and the selection runs once for it. A text longer
than 400,000 characters (`SELECTION_CAPTURE_CLIP_MAX_CHARS`; the clipboard takes about 1 MB) loses
detail step by step (`"detail"`: 1 without the stops on the way, 2 without the courses of the
boards, 3 without boards and connecting searches; a replay below 0 may decide differently, the
decisions noted are those of the phone); longer still, a toast says the search is too large. A
clipboard that refuses is caught.

### 3.7 Stability over refreshes (`ui/SelectionSession.kt`)

Columns jumped between refreshes (owner's tests of r47). The session of the open search keeps
them where they are; every rule below is tested in `SelectionSessionTest`.

1. **Journeys known by their rides.** `Journey.id` holds the times of the walks, live ones where a
   walk has no planned time: a refresh that timed the walk anew gave the same rides another id,
   and the memory, the kept columns and the pick were lost. `journeyStableKey` (the rides:
   `journeyKey`; trips where rides have no planned times; a walk-only way by its ends) carries the
   memory (hides, rule-3 hides, slots), the kept ids and the pick (`ConnectionsState.moveIds`)
   over to the ids of the new list; `levelAnchor` finds its column by it too.
2. **Sprint extras are sticky.** The cap of `newExtras` (6 within 60 minutes) was taken in order,
   so a journey a delay made a Sprint one pushed a later Sprint column out. Columns shown the time
   before are taken first; the cap only limits what comes new.
3. **Boards in batches.** The boards of rule 3 load one by one for many seconds, and a refresh
   forgot them all. They are applied: the first time once all boards asked for are there or
   2 s after they began to load (`SELECTION_BOARDS_FIRST_MILLIS`); after that only with a result
   that is due anyway (another list, minute or level) or once loading has ended
   (`OfferState.missLoading`). While the boards of a refresh load, those applied before stay, each
   replaced by its new one as it is applied (15 s at most without any new board). The visible part
   of the chart is not known to the selection: the rule is by time, not by what is on screen.
4. **Hysteresis, by time** (r49). The first one counted results: a column went when a rule hid it
   in two results in a row. But a refresh brings a result per journey (`replaceJourney`, up to
   eight in a round, 400 ms apart), each board another and each minute one more: two results were
   0.4 s, nothing was damped, and at Knapp it added jumps. Now, on a steady clock, with the same
   search, level and settings:
   - A column on screen stays `SELECTION_HOLD_MILLIS` (45 s, longer than a round of 30 s) after
     the first result whose rules hide it (outrun, simpler, comfort, buffer, rule 3,
     `withoutClearlyWorse`, `withoutDominated`), then goes if they still do. Held, it hides nothing.
   - A journey not on screen shows once the rules have shown it for `SELECTION_APPEAR_MILLIS`
     (20 s) without a break. Waiting, it hides as if shown (nothing comes in its place). At once
     where the column that hid it is gone, and where nothing else would show.
   - **Level flips.** A column on screen that live times made tighter than the level (shown at
     Knapp, a Sprint journey now) does not vanish: it stays in its place with its new level word
     for the same hold, and after it while no column the rules show replaces it (leaves no
     earlier and gets there no later); it goes when missed. It is not one of the hidden "+N".
     Where nothing but such columns is left, the tighter level stands in as before
     (`tighterShown`, with its note) and shows them as its own. A column a rule was hiding when
     it became tighter goes with its hold.
   - At once, always: a journey that cannot be done (missed, cancelled), the same rides twice,
     a grouped alternative, a journey new in the list (another page). And everything at the first
     result of a search, after another level or setting and after a refresh the user asked for
     (pull, "Erneut versuchen": `SelectionRequest.refresh`, counted when its answer is there;
     "Jetzt" is a new search).
   - The Sprint extras on screen are never capped away, as in 2 (stronger than a hold: the cap
     only limits what comes new).
   - The session wakes the worker when a hold or a wait ends (`SessionResult.wakeMillis`); r50:
    only while the results are shown and the app is on screen (the loop waits otherwise). One
     run of `journeySelection` per result (two where a waiting journey shows at once after all):
     the pass gives the verdict of the rules and what is shown (`JourneySelection.held`,
     `waiting`).
5. **One search** (r49). The session is of one search (`SelectionRequest.search`): another one
   starts afresh (no memory, no holds, no ids carried over), whatever rides the two share.
6. **Journeys that share their rides** with another one of the list (no stable key of their own)
   are known by their id while it stays, so they are held and wait like the others.

Measured with the reviewer's harness (`Stab.kt`: ten rounds a minute apart on the recorded
answers of five real routes at three to six times of day, 18 runs per level; each round 30 % of
the trips get a new delay of 0 to 3 minutes; `rounds`: the app's own refresh, a list per journey;
`boards`: a new list and its boards in four batches). All runs summed, before → after (before:
67ed4a2). *jumps*: results that changed the set of columns; *set changes*: columns that came or
went between the snapshots a minute apart; *came back*: columns that went and returned.

| pattern, level | jumps | set changes | came back | holes ≥ 15 min (runs) |
|---|---|---|---|---|
| rounds, Knapp | 364 → 200 | 474 → 368 | 117 → 62 | 1 → 0 |
| rounds, Sprint | 268 → 167 | 335 → 327 | 78 → 66 | 1 → 0 |
| boards, Knapp | 216 → 222 | 525 → 435 | 114 → 86 | 2 → 0 |
| boards, Sprint | 191 → 202 | 341 → 344 | 65 → 62 | 1 → 0 |

The harness' rounds are a minute apart, so a change of the rules there lasts at least a minute
and passes a hold of 45 s: what is left are changes that stand. With rounds of 30 s as in the app
(the same replay, twenty rounds): jumps 744 → 366 and 536 → 308 (`rounds`), set changes 937 → 607
and 658 → 536, came back 208 → 104 and 121 → 82; `boards`: set changes 1,034 → 696 and 711 → 615.

The price, same replay (30 s rounds, per level 18 runs of ten minutes): 320 to 355 columns held
against a rule, for 36 to 41 s on average and never longer than 45 s; 68 to 99 of them were shown
by the rules again within the hold and never left. 123 to 173 times a column held stood beside
one that beats it outright, for 28 to 34 s on average (45 s at most). 327 to 385 journeys waited
(20 s), 5 to 63 of them never showed. At Knapp 149 to 173 columns stayed as tighter ones, 26 to
29 of them were replaced later, the others stayed (81 to 111 s on average within the ten minutes).

### 3.8 The hole guard (r49, `fillHoles`)

No rule leaves a hole in the chart. Between two departures in a row of the journeys the rules show
(those that can be done and have not left), the gap may be `HOLE_MINUTES` (20), or twice the
median headway of the journeys hidden inside it where that is more (their departures, each minute
once; one hidden journey or several of one minute have no headway). Where a gap is longer the
best hidden journey inside it shows (the one there first, then with the fewest changes, then one
on screen), and the gaps beside it are looked at again. Hidden journeys: those a rule of the pass
hid or a step before it (benched); never a missed or cancelled one, the same rides twice, one
tighter than the level or one held out by a slot. A journey the guard shows hides nothing. For
the views it has no rule and no hider; the memory keeps what hid it (r50: it was forgotten, and
with it the hysteresis of that rule).

Review: at night (a bus every half hour) 57 minutes between two columns with a journey the relaxed
buffer had hidden inside, and an hour with four journeys of one minute the outrun rule had hidden.

The guard and the outrun rule pull against each other: a journey the guard shows is often one
that leaves earlier for the same arrival (the earlier S-Bahn to the same regional train, the bus
half an hour before the one that gets the same night bus). On the real routes these are the only
columns left that another one shown beats outright (11 to 13 snapshots per level in 180, at night
and on a regional route), beside one pair of the same level kept by the margin of 3.1. Leaving
those out of the guard (a candidate a shown column beats outright) would bring the hour at night
back.

### 3.9 The twin of an earlier start (r59, only at Normal)

The owner's chart: 14:31 an underground line and a tram, 9 minutes to change, relaxed, and beside
it 14:35 the same two lines, 5 minutes, Normal; the same tram, both there at 15:32. No rule made them one column: every rule
needs the journey that hides to be no tighter than the hidden one or to leave no earlier, and
the pair fails each one way or the other (`next-stop-analysis/twin-columns.md` goes through
them). The earlier start was the only way the chart could say "the same trip, but relaxed".

**The rule.** At level Normal and with the setting "Gleiche Wege zusammenfassen", a journey A is
folded into a column B when all hold:

- B stays (decided by the rules above), is of the chosen level (Normal) and can be done;
- A is a candidate (not direct, not in `keep`, no user swap), can be done and is **more
  relaxed** than B (so: Relaxed). A start that has left already is folded too, but named by no
  hint (rv59: 1 of the 114 folds of the measurement, in a search made the minute it
  left; unfolding it would make a column that can no longer be taken pop up in a session);
- the same bike flag, and the **same arrival minute**;
- A leaves in an earlier minute and is B **begun one run of its first line earlier**
  (`isEarlierRunTwin`, `data/MissFallback.kt`): as many rides, two at least; the first ride of
  the same line (`missLineEq`) between the same two stops (`missSameStop`), on another run that
  leaves earlier; every later ride the very same run (`missSameTrip`) between the same stops;
- rv59: A's first change is **no long wait** (`earlierStartWaitsLong`, `data/MissFallback.kt`:
  not `WaitTone.LongWait`, more than 15 minutes beyond what the change needs, the sand of every
  screen). A 26-minute wait for the bus is no "entspannt" start but a wait: such an A stays a
  column of its own.

Nothing else is folded: another feeder line to the same last ride, a ride more or fewer, another
stop to change at are other ways, and "entspannt ab hh:mm" would be wrong for them (variant B of
the measurement: 3 searches with a new hole at Normal).

**Which one is the column.** The later start: it is what a user of Normal takes. It names the
earlier one (`JourneySelection.earlierStarts`: column id to the folded journey; of several the
latest that is still to leave and is no column itself). rv59: it is named everywhere by the
departure of its first ride (`earlierStartCatch`), what the user has to catch: "U2 schon um 14:30
nehmen" in the details. rv104 (the owner could not read "entspannt: schon 16:09"): the chart, the
list, TalkBack and the watch name the time to leave instead (`earlierStartLeave`, the start of the
journey with its first walk), with the level word of that start as the level bar says it:
"Relaxed:" over "14:26 los" in a column, "Relaxed, wenn du um 14:26 losgehst" / "Relaxed if you
leave at 14:26" in the list and read out, "Relaxed: um 14:26 los" on the watch.

**Where in the pass.** After the loop: A comes before B in its order (the same minute, the more
relaxed first), so A cannot be decided by B inside it. `HideRule.EarlierStart`, hider B. What A
hid stays hidden in the name of B's column, as with a journey rule 3 folds (r50); the memory
keeps A as its hider too.

**Only at Normal** (`earlierStartFolds`). Measured (201 recorded searches, section 7): at Normal
the fold frees one column in twenty and opens no gap; at Knapp and Sprint the earlier start is
often the only column for a while (the later one is the tight one, and tight columns are rarer),
and folding opened a gap of more than 20 minutes in 7 searches. At Relaxed B is tighter than the
level, so A is the column. A level standing in (`tighterShown`) folds nothing: the pass runs at
that level.

**With the rest of the selection.**

- *Hole guard* (3.8): runs after the fold, and A is a hidden journey like any other: where B's
  column alone would leave a gap, A shows as a column again (then B names nothing).
- *"+N"* (section 2, step 8): a folded start is not counted for the next level.
- *"sonst hh:mm"* (3.2): the two lines never meet. The hint exists only in a pass at Normal,
  "sonst" only in a pass at Knapp or Sprint (rule 3). If they ever did, "sonst" wins
  (`JourneyMissView.earlierStart`: what happens when the change fails comes before what could be
  had more comfortably).
- *The session* (3.7): the fold is a rule of the pass like the others. An earlier start on
  screen that the fold begins to hide stays for the hold (45 s); one that it lets go waits 20 s.
  Live times flip which twin is "more relaxed" by the minute: where A becomes Normal it is a
  journey beaten in every way (`withoutClearlyWorse`) and stays hidden, only the hint goes;
  where B becomes relaxed too, the same; where B becomes Knapp, its column stays (a column that
  became tighter, 3.7) and A comes beside it after its wait. The chart keeps the room of the
  hint once a column had one (`JourneySelection.earlierStartRoom`, kept by the session for the
  search, level and settings), so its height does not change with each flip.
- *Stable keys*: A and B ride other runs of the first line, so each has a `journeyStableKey` of
  its own; memory, holds and the pick follow them over a refresh like any journey.
- *`keep`*: an earlier start that is open, picked or followed is no candidate and stays a
  column. That is how the details offer it: a tap opens it, and while it is open it is a column.
- *Capture* (3.6): the decision of A is `pass:EarlierStart:<id of B>`, B carries
  `"earlierStart": <id of A>`; a replay folds the same.
- *The setting*: under "Gleiche Wege zusammenfassen" (off: every variant its own column, also
  this one). It is the same promise as rule 3: one way, one column.

Tests: `EarlierStartFoldTest`.

### 3.10 Columns to hurry for (rv134, rv143; `data/HurryEarlier.kt`)

"Frühere Verbindungen zeigen" (0 to 10 minutes, default 3): a search from now also shows the
journeys whose walk to the first ride was due up to that long ago, as long as they can still be
made, marked in place of their level word. They are never the pick, never on the watch and start
no alarm.

- Knapp, "jetzt los" / "go now": the walk at a brisk pace (x 0.8) still makes the first ride.
- Sprint, "hopp hopp" / "quick!" in a column, "quick, quick" in the list: only running
  (x 0.6) makes it.
- Faster than that: not shown; a column shown goes by itself once its pace no longer makes it.

The words are the same in every mode and with the levels off (the list then says only "Nur wenn
du dich beeilst: jetzt los" / "… hopp hopp"); the app never tells anyone to run. With
"Langsamer unterwegs" (chosen at all, also with an own factor of 1 or less, or a walk factor
above 1) or step-free walks nobody is assumed to run (`hurryMayRun`): the walk, searched at the user's own pace, sped up by the brisk factor is the
most, there is no Sprint, and a journey that needs more is not shown. "hopp hopp" (the owner's word, rv143 review) is the widest
column word (5.2 em in the bold of the chart against 3.85 for "Relaxed"): the shrink floor is 5 sp
for it, so at twice the font size it is 52 dp in the 60 dp a 64 dp column leaves; it shrinks but
is never cut.

## 4. Views

- **Chart** (r50, the owner's variant B; r51): a column with a tight change (rated Knapp or
  Sprint) whose fallback is known, or with a change a miss journey was folded at (3.2), says "sonst hh:mm" (`r50_else_arrival`; English "else hh:mm")
  small and grey directly under its arrival, on a line of its own above the total time, the
  level word and the delay, selected or not; the latest tail of its tight changes
  (`missColumnTail`). A journey of Normal and Relaxed changes that folds nothing never has the line. The grey
  hairline with its tick and the words on the selected column are gone. While any column has
  the line (`JourneyMissView.elseLine`) the chart keeps `ELSE_LINE_HEIGHT` more below the
  arrivals and (r51) every column keeps that line, empty where it has none, so the total times
  and level words stand in one row. The delay hatching is unchanged.
- **Chart, changes** (r50, r51, r59): the minutes of a change always show as a number ("1′",
  "0′"): plain between the blocks where a line of text fits (rv59: in the same ink as on the
  seam, `changeMarkInkArgb`: the level colour only at Knapp, Sprint and missed)
  (`ChangeMarkForm.Minutes`), else as a small chip that sits on the seam between the two
  blocks, centred on the column (`ChangeMarkForm.Chip`; the margin placement of r50, `Beside`,
  is gone). r59, the look of the chip (the owner: the outlined pill was not pretty): no outline;
  the number in the colour of its level only at Knapp and Sprint and for a missed change, in
  the muted ink at Relaxed and Normal and for a long wait (`seamChipLevelInk`), extra bold only
  where coloured; a soft ground (the card colour at 92 %, no edge) only where the chip reaches
  into a block (`seamChipNeedsGround`), none where it lies in the gap. The number is made
  readable (4.5 : 1) on the card and on the soft ground over the darkest and the lightest block
  (`seamChipInkArgb`): the app's own light palette passes as it is, in the dark one the red of
  Knapp is a shade lighter, an own accent or the system's colours give way as far as needed.
  rv59: the chip of a line on a block too low for its name (`LineNameChip`) has no outline either,
  on the same soft ground, its name made readable the same way (`lineChipInkArgb`).
  The dot that stands in where the column is too narrow has the colour of the number. `seamChipPlace`
  decides where it lies from how far it may reach into each block without touching the name of
  the line (`seamChipReach`): centred on the seam where both names stay free, else shifted
  towards the block with the room; smaller (12 dp down to 10 dp) where both blocks are short;
  where even that has no room, the small chip in the middle, taking the same little off both.
  Never clipped, never sideways. A dot only where the column itself is too narrow for the chip.
- **Chart, earlier start** (r59, 3.9): the column an earlier start was folded into says
  "entspannt: schon 14:31" (English "relaxed: take 14:31"; rv98, before "entspannt ab 14:31",
  which read as "from 14:31 on") small and grey under its arrival, its duration and its level
  word (rv98: arrival, duration, level, then the small notes), in the
  place and style of "sonst hh:mm" (`ColumnHintLines`, `ui/EarlierStartHint.kt`), on two short
  lines ("Relaxed:" over "14:26 los", rv104): one line of 18 characters does not fit a column of
  64 dp at 9 sp and would shrink until it is hard to read. While a column has it, and from then on for this search and level, every column keeps
  two such lines (`JourneyMissView.hintLines`). Read out as one phrase.
- **Chart, the glide to the left** (`ui/ChartEarlierGlide.kt`, `ChartEarlierGlideTest`): columns to be
  quick for come in left of the first one shown, out of view. Once per search from now, when the chart
  stood still and untouched for 2.5 s (within 15 s after it came up), the row glides two columns to the
  left at most, to the furthest one that can still be caught, and stays there. Never at a picked time,
  after any touch on the page, with TalkBack, with animations off or while the battery saver is on.
- **Chart, low blocks**: a line's name on a block too low for it (`columnLineChips`) is left out where it
  would lie on the minutes of the next change or on the arrival time; minutes move up instead.
- **Level bar** (r51): "+N" beside the next tighter level, nothing else (section 2, step 8);
  rv98: as a small blue badge after the level's name, so the number reads as one.
- **List**: every row with a tail (see Chart) says "sonst hh:mm" small under the end of its times;
  a row an earlier start was folded into says "Relaxed, wenn du um hh:mm losgehst" there (rv104;
  English "Relaxed if you leave at hh:mm"; the level word is that of the earlier start).
- **Details**: under each tight change with a known fallback "Falls der Umstieg nicht klappt: an
  hh:mm" (`JourneyMissView.fallbackArrival(journey, keepLegs)`), and at a change a miss journey
  was folded at; not at any other Normal or Relaxed change. r59: under the first change of a
  column an earlier start was folded into, a link in the look of "Umstieg auch in … möglich":
  "Relaxed: U2 schon um 14:31 nehmen · 9 min zum Umsteigen" (`EarlierStartOffer`, rv104: the level word). A tap opens
  that journey (`adaptJourney` picks a journey of the search as it is); open, it is in `keep`
  and a column of its own.
- **Setting** "Gleiche Wege zusammenfassen" (chart settings, default on): off = rule 3 and the tails
  off and (r59) no earlier start folded at Normal, each variant its own column (rules 1, 2 and 4 stay).
- **Followed journey**: when a followed B's change is missed, the rescue of the trip view
  (`ConnectionRescue`, #98) offers the option that boards the fallback run of that change
  (`fallbackRescueChoice`) before any other that still works.

## 5. Watch

- While the phone's results screen shows a search, it publishes its selected set with the tails
  (`PhoneSelectionShare`). A search of the watch for the same start id, destination id and level
  within 3 minutes, leaving now, is answered with that set (reachable and not departed, the first
  `results`), each journey with `"tail"` (epoch ms); the watch shows it in the journey details.
- Otherwise the phone searches for the watch (no follow-up searches, so no fallbacks):
  `watchJourneys` = within the level, reachable (unless none), then the same final pass without
  rule 3 (`SelectionRules(rule3 = false)`: outrun rule and rule 4).
- r59: the watch folds the earlier start as the phone does (3.9), on both paths: the shared set
  is the phone's, and a search for the watch runs the same pass (`watchSelection`, at Normal;
  rv59: with the phone's setting "Gleiche Wege zusammenfassen", which the phone reads itself as
  it runs that search, so nothing new travels to the watch; off, nothing is folded). The phone sends
  `"relaxed"` (epoch ms) with the journey whose column names an earlier start that is still to
  leave (rv104: its time to leave), and the watch says "Relaxed: um 14:26 los" in the details of that journey
  (`Journey.relaxedFrom`), above the line of the fallback. A list of six rows gains more from one
  row less than the chart does. A search the watch makes without the phone has no final pass
  and folds nothing, as before.

## 6. Test cases

| # | case | test |
|---|---|---|
| 1 | buch-alex, Knapp: S2 19:13 > U2 19:29 → 19:40 hides S2 19:13 > U2 19:34 → 19:45; fallback "Pankow: U2 19:34 → 19:45"; every 10 min; r51: the change is rated Normal and still says "sonst 19:45", because 19:45 is folded there | `test01MissJourneyHidden` |
| 2 | ostbf-ffo: the 18:57 safer start stays; B's fallback at Erkner is the RE1 run of 21:31 | `test02SaferStartIsNeverHidden` |
| 3 | S Erkner Bhf and S Erkner Bhf/ZOB are two stops | `test03ErknerPartsAreTwoStops` |
| 4 | Schloßplatz Köpenick vs Krankenhaus Köpenick are two ways | `test04StopLevelNotComplex` |
| 5 | U2 Ruhleben/Theodor-Heuss-Platz one way; without the course the miss journey itself shows where the run goes (r50) | `test05ShortTurn` |
| 6 | antonplatz-turmstr: second change; at Normal the pair stays | `test06SecondChange` |
| 7 | rule 4 needs an earlier arrival | `test07RuleFourNeedsAnEarlierArrival` |
| 8 | app-made journeys compete; user swaps stay | `test08AppMadeJourneysCompete` |
| 9 | never empty | `test09NeverEmpty` |
| 10 | continuation at B's level or looser: 19:59, not 19:54 | `test10OptimisticContinuation` |
| 11 | rule 3 only at Knapp/Sprint; setting off | `test11OnlyAtKnappAndSprint` |
| 12 | no departure condition on B | `test12NoDepartureCondition` |
| 13 | ride features and bike flag | `test13Features` |
| 14 | chained hides | `test14ChainedHides` |
| 15 | slot: missed, held, back after two refreshes | `test15Slot` |
| 16 | "+N": only what the next level adds, never a minus (r51) | `test16NetPlusN` |
| 17 | levelAnchor follows the hider | `test17LevelAnchor` |
| 18 | a followed B hands over to its fallback (U2 19:14 → 19:25) | `test18FollowedHandsOver` |
| 19 | watch: the phone's set with tails; own search with rule 4 | `test19Watch` |

Parts of the fallbacks (ring laps, numbered trains, keys, boards, courses): `MissFallbackTest`.

r47 (`JourneySelectionR47Test`, made-up stops and lines modelled on the Sprint charts of 23 Nov):

| case | test |
|---|---|
| A1 17:21 walk > S > 3' U (Knapp, 17:59) hides A2 17:23 bus > same S > same U (Sprint) and A3 (three changes) | `screenshotA_theSimplerJourneyTwoMinutesEarlierHidesTheOnesWithMoreChanges` |
| of the same times the one with fewer changes stays | `screenshotA_ofTheSameTimesTheOneWithFewerChangesStays` |
| B2 17:31 (Knapp, one change, 18:09) hides B1 17:27 (Normal, two changes, 18:09) | `screenshotB_aTighterJourneyLeavingLaterToTheSameMinuteWithFewerChangesHidesTheRelaxedOne` |
| a Sprint journey that left before no longer empties the hour (buffer) | `screenshotB_aSprintJourneyThatLeftBeforeNoLongerEmptiesTheHour` |
| a minute later with the S-Bahn late the columns stay | `screenshotB_aMinuteLaterWithTheSBahnLateTheChartKeepsItsColumns` |
| only a shown journey of the level makes a relaxed one go | `onlyAShownJourneyOfTheLevelMakesARelaxedOneGo` |
| a slot holds B only for a shown A | `aSlotHoldsTheBetterJourneyOutOnlyForAShownMissJourney` |
| capture and replay | `SelectionCaptureTest` |
| r49: a column a rule hides stays 45 s however many results come; a hidden one shows after 20 s; level flips; another search; pacing of the worker; `forLevel` | `SelectionSessionTest` |
| r49: the hole guard (an hour at night, the relaxed buffer, the best of several, what fills none) | `HoleGuardTest` |
| r49: same times with more changes, a more relaxed timetable journey, journeys that have left | `OutrunRuleCasesTest` |
| r49: the rating key is made of values | `ChangeRatingsKeepTest.theKeyOfTheLegsIsMadeOfTheirValuesNotOfHashCodes` |
| cost | `SelectionPerfR47Test` |
| r50: the capture at Knapp (next run of another terminus, a board for the later changes, a folded journey still hides, keep through `withoutDominated` and the level filter, the hole guard's memory) | `JourneySelectionR50Test` |
| r50: more changes than needed; r51: the cap stays with a journey rated anew or opened alone | `ChangeCapsTest` |
| r51: "sonst" only at a tight change, the latest over the tight changes only | `JourneySelectionR50Test.onlyATightChangeSaysWhenTheJourneyGetsThereOtherwise`, `theOtherwiseTimeIsTheLatestOverTheTightChangesOnly` |
| r51: the chip of a change on the seam of two blocks | `ChangeMarkFormTest` |
| r59: the look of that chip (level colour only at Knapp and Sprint, a ground only on a block, contrast in light, dark and own accents) | `SeamChipLookTest` |
| r59: the twin of an earlier start (only at Normal, only the exact case, the setting, `keep`, "+N", the hole guard, live times with the session, the watch, the capture) | `EarlierStartFoldTest` |

## 7. Measured (r44 harness, 804 recorded charts)

The analysis harness runs this code (`journeySelection` of the app; the departures board of a
change is stood in for by the runs of the recorded connecting search from that station, each with
its alighting stop as the known part of its course, as the recorded data has no boards):

| level | columns | beaten by a shown tighter column | empty | rule-3 hides | rule-4 hides | columns with a tail |
|---|---|---|---|---|---|---|
| Relaxed | 1,846 | 0 | 0 | 0 | 0 | 0 |
| Normal | 2,068 | 56 | 0 | 0 | 20 | 0 |
| Knapp | 2,249 | 148 | 0 | 196 | 87 | 894 |
| Sprint | 2,377 | 230 | 0 | 147 | 102 | 938 |
| all | 8,540 | 434 | 0 | 343 | 209 | 1,832 |

The same as variant L2 of the analysis (8,541 / 435 / 0 / 341 / 210) except two long-distance
Sprint charts (one rule-3 hide more each). Tails differ by design: staying on board is no change,
the provider's best journey counts only after B's own run, the laps of ring lines are told apart,
and on the last ride the run's own arrival (from its course) stands in for a continuation.
Selection time: about 1 ms per chart, 22 ms at most.

### r59: the twin of an earlier start

201 recorded searches (route x time x source, all pages merged as AppRoot merges them), default
relaxed buffer (10), the clock of the recording, no session; the app's `journeySelection` with
the fold and without it (the setting off; without boards rule 3 does nothing either way).

| level | columns before → after | columns freed | searches affected | holes > 20 min before → after | searches with a new hole | columns that name an earlier start | folded without a hint | "+N" summed, before → after | columns of the hole guard before → after |
|---|---|---|---|---|---|---|---|---|---|
| Relaxed | 1,672 → 1,672 | 0 | 0 | 329 → 329 | 0 | 0 | 0 | 890 → 890 | 19 → 19 |
| Normal | 2,372 → 2,258 | 114 (4.8 %) | 16 | 426 → 426 | 0 | 113 | 1 | 579 → 579 | 73 → 76 |
| Knapp | 2,767 → 2,767 | 0 | 0 | 439 → 439 | 0 | 0 | 0 | 252 → 252 | 111 → 111 |
| Sprint | 2,958 → 2,958 | 0 | 0 | 435 → 435 | 0 | 0 | 0 | 0 → 0 | 110 → 110 |

At Normal the largest gap between two departures grows by 5 minutes at most. rv59: measured
again with the review's own harness (`MainRv`, raw + raw2) after the long wait was excluded:
before it 115 folds (17 searches, 2 without a hint, hole guard 73 → 77), after it 114 (16
searches); two pairs no longer fold, the 26-minute wait for a bus (the case of the review) and
a regional pair whose earlier start the hole guard showed anyway. 3 of the earlier starts show
again because the hole guard wants them (76 against 73); the one fold without a hint is a start
that left in the minute of the search. No
search loses its only relaxed journey without a hint (0 of 201). The recorded follow-up answers
(4,091 connecting searches, a handful of journeys each) and the capture from the phone (150
journeys) hold no such pair at Normal: nothing changes there.

Stability (the same 201 searches at Normal, each with a session: twenty rounds 30 s apart, in
each round 30 % of the trips get a new delay of 0 to 3 minutes; far more noise than live data
has). Without the fold → with it: results that changed the set of columns 2,308 → 2,325 of
about 6,470; columns that came or went 3,334 → 3,409 (+2 %); columns that went and came back
677 → 671. The extra changes are earlier starts that come beside a column that became Knapp and
go again. In the 36 searches that name an earlier start the hint changed (came, went or named
another start) in 430 results; the height of the chart never dropped (0). Knapp, as a check:
the same numbers with and without (the fold is off there).
