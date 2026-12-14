# Keys and secrets

Some data sources of Next Stop need an access key. A key can come from two places:

1. **Entered by the user** in the app's settings. It stays on the device, in a preferences file
   that is left out of every backup (`source_keys.xml`, `lift_keys.xml`). The rest of the
   settings is part of Android's backup (see `res/xml/data_extraction_rules.xml` and
   "Privacy" in the README), so after a restore the settings are back but every key has to be
   entered again.
2. **Built into the app** from a local file `secrets.properties` at build time. Builds made
   without that file simply have no built-in keys.

**A key the user enters always wins over the built-in one.** Clearing the field goes back to
the built-in key. The settings show "Integrierter Schlüssel aktiv" / "Built-in key active"
under a field while a built-in key is in use, and "Dein Schlüssel ersetzt den integrierten" /
"Your key replaces the built-in one" when an entered key overrides it. The app never shows the
built-in key itself.

## Rules

- **Never commit keys.** `secrets.properties` is in `.gitignore`; only
  `secrets.properties.example` (with empty values) is in the repository.
- **Never put keys into logs**, crash reports, issues, screenshots or shared links. The code
  logs at most whether a key is set (see `SourceChoice.toString`), never its value.
- A key built into an APK can be extracted from that APK. Only share such builds with people
  the key's terms allow (e.g. accessibility.cloud tokens are for non-commercial use), and do
  not publish APKs with built-in keys.

## The keys

| Key in `secrets.properties` | What it is for | Built in? | Where to get it |
|---|---|---|---|
| `accessibilityCloudToken` | App token of accessibility.cloud: lifts of BVG, S-Bahn and DB stations in Berlin and Brandenburg (the data of brokenlifts.org) | yes | accessibility.cloud account → organization "Next Stop" → API client "Next Stop" → app token |
| `vbbAccessId` | `accessId` of the official VBB Fahrinfo API (HAFAS ReST; data source "VBB") | yes, for development builds only (see below) | By mail to api@vbb.de for the demo system; the production system through the form on unternehmen.vbb.de, with the VBB's four conditions |
| `vbbBaseUrl` | Not a key: the system `vbbAccessId` is for. Empty = the demo system `https://vbb.demo.hafas.cloud/api/fahrinfo/latest` | yes | Production: `https://vbb.hafas.cloud/api/fahrinfo/latest`, once the VBB has enabled the id for it |
| `fastaClientId`, `fastaApiKey` | Optional: DB API Marketplace, FaSta API (lifts and escalators at DB stations) | yes, both or none | developers.deutschebahn.com (DB API Marketplace): create an application, subscribe it to "FaSta – Station Facilities Status", use its client id and API key |
| — | HAFAS client authorization for public-transport-enabler (JSON such as `{"type":"AID","aid":"…"}`) | **no**, entered by the user only | — |

The FaSta pair is used only as a pair: if the user enters only one half, the built-in pair is
used as a whole (parts of different pairs are never mixed).

## How a build picks them up

1. Copy `secrets.properties.example` to `secrets.properties` in the project root and fill in
   what you have. Empty or missing keys are fine.
2. `app/build.gradle.kts` reads the file (through a Gradle provider, so a change is noticed
   by the configuration cache) and turns each key into a `BuildConfig` field:
   `ACCESSIBILITY_CLOUD_TOKEN`, `VBB_ACCESS_ID`, `VBB_BASE_URL`, `FASTA_CLIENT_ID`,
   `FASTA_API_KEY` (`buildFeatures.buildConfig = true`). A missing key becomes `""`
   (`VBB_BASE_URL`: the demo system).
3. If a key is empty in the file, the build looks for a Gradle property `nextstop.<key>`
   (`nextstop.vbbAccessId`, `nextstop.vbbBaseUrl`, …) and then for an environment variable
   `NEXTSTOP_<KEY_IN_SNAKE_CASE>`: `NEXTSTOP_ACCESSIBILITY_CLOUD_TOKEN`,
   `NEXTSTOP_VBB_ACCESS_ID`, `NEXTSTOP_VBB_BASE_URL`, `NEXTSTOP_FASTA_CLIENT_ID`,
   `NEXTSTOP_FASTA_API_KEY`. A Gradle property with a key belongs in your own
   `~/.gradle/gradle.properties` or on the command line (`-Pnextstop.vbbAccessId=…`), **never
   in the project's `gradle.properties`**, which is committed.
4. In the app, `data/BuiltInKeys.kt` is the only place that reads these fields;
   `effectiveKey` / `effectiveKeyPair` pick the entered key first, else the built-in one.
   `LiftKeys.sources()` and `SourceChoice.vbbKey` use them.

### The official VBB API: demo system first

The VBB hands out one access id in two stages: first for its **demo system** (development and
tests, stricter request limits, "not for applications other people use"), later for the
**production system** (after its form and four conditions: no warranty for the data, no
entitlement to the service, efficient requests, and naming the VBB as the source of the
timetable data). Documentation: <https://opendatavbb.github.io/hafas-api-doku/>.

The id is built into **debug builds only**: `release` and `staging` builds leave `VBB_ACCESS_ID`
empty even when `secrets.properties` holds one, because the VBB asks that an id never ships in
app code handed to others. For a release build on your own device only, add
`-Pnextstop.vbbIdInRelease=true`; never publish such a build.

To try the demo system in your own build:

1. In `secrets.properties` (project root, git-ignored) set the line `vbbAccessId=<your id>`.
   Leave `vbbBaseUrl=` empty. (Or `nextstop.vbbAccessId=<your id>` in `~/.gradle/gradle.properties`.)
2. Build and install a debug build.
3. Settings > Advanced, tap the version seven times, then developer options > **"VBB-Zugang
   prüfen"**: one search and one departure board against the system, with OK or the HTTP
   status, the server's `errorCode` and `errorText`. Two requests per run; the id is never shown.
4. Settings > Advanced > data sources: the switch **"VBB (offiziell, Testsystem)"** (only there
   with an id and while the build asks the demo system). Off, nothing changes: the id alone never
   makes the demo system a data source. On, "Berlin – VBB (offiziell)" answers as its place in
   the list says, with the other sources standing in when it fails.

For the production system set `vbbBaseUrl=https://vbb.hafas.cloud/api/fahrinfo/latest`; the
switch is then gone and the source is in use whenever a key is there.

The id is part of every request address. The app never logs such an address: the log names the
service only, error texts of the server and of a failed connection are scrubbed of the id
(`vbbScrub`), every log line passes `LogSecrets.scrub`, and the bug report is redacted again
(`DiagRedaction`). `VbbHafasSourceTest` holds these. The VBB asks not to embed the id in
publicly delivered app code: **an APK with the id built in must not be published**; a public
release needs the user's own id or a proxy of our own that adds it.

### A build without secrets

Builds and runs as before: no source has a built-in key. The lift information stays off until
a token is entered, and the "VBB" data source shows "not set up" and is skipped until a key is
entered (and, for the demo system, switched on); the other sources (BVG REST, Transitous, public-transport-enabler with an entered
authorization) work as usual. Nothing fails at build time.

## CI (GitHub Actions)

The release workflow (`.github/workflows/release.yml`, see [github-release.md](github-release.md))
passes **no** keys on purpose: the APKs it attaches to the GitHub release are public, and the
bundles it uploads to Play are the same build. Its only secrets are the signing keys and the
Play service account (`KEYSTORE_*`, `KEY_*`, `PLAY_UPLOAD_*`, `PLAY_SERVICE_ACCOUNT_JSON`; see
[play-upload.md](play-upload.md)). For a workflow that may build with keys (never one that publishes):

1. Repository → Settings → Secrets and variables → Actions → *New repository secret*, one per
   key: `NEXTSTOP_ACCESSIBILITY_CLOUD_TOKEN`, `NEXTSTOP_VBB_ACCESS_ID`, and optionally
   `NEXTSTOP_FASTA_CLIENT_ID`, `NEXTSTOP_FASTA_API_KEY`.
2. Hand them to the build step as environment variables; the build reads them (step 3 above):

   ```yaml
   - name: Build
     run: ./gradlew assembleDebug
     env:
       NEXTSTOP_ACCESSIBILITY_CLOUD_TOKEN: ${{ secrets.NEXTSTOP_ACCESSIBILITY_CLOUD_TOKEN }}
       NEXTSTOP_VBB_ACCESS_ID: ${{ secrets.NEXTSTOP_VBB_ACCESS_ID }}
       NEXTSTOP_FASTA_CLIENT_ID: ${{ secrets.NEXTSTOP_FASTA_CLIENT_ID }}
       NEXTSTOP_FASTA_API_KEY: ${{ secrets.NEXTSTOP_FASTA_API_KEY }}
   ```

3. Do not upload APKs built with keys as public artifacts or releases (see the rules above).
   Pull requests from forks get no secrets and build without built-in keys, which is fine.
