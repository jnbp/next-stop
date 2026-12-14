# Releasing Next Stop: Play bundle and GitHub APK

From 0.4 every release of the phone app is built in two product flavours of the same code
(`app/build.gradle.kts`, dimension `store`):

| Flavour | Output | Updates | Signing |
|---|---|---|---|
| `play` (default) | App Bundle for Google Play | Google Play, plus Play's In-App Updates (`src/play/.../PlayUpdateChecker.kt`: flexible flow, asked once per version after it has been on Play for 2 days, never forced) | Play App Signing; we sign the upload with the **upload key** ([play-release.md](play-release.md), section 3) |
| `github` | APK attached to the GitHub release (with the watch APK, module `wear`, signed with the same key) | own check of the latest GitHub release (`src/github/.../GithubUpdateChecker.kt`): once a day, only while the app is in front, switchable ("Nach Updates suchen"), opens the release page in the browser; never downloads or installs, no `REQUEST_INSTALL_PACKAGES` | the **GitHub release key** (a key of its own, only in the repository secrets) |

Both flavours have the same `applicationId` (`io.github.jnbp.nextstop`) and the same
`versionCode`/`versionName`. Consequences:

- Android only updates an app with an APK of the **same signature**. The Play install and the
  GitHub install are signed differently, so **switching between them needs an uninstall and a
  new install** (the app's data goes with the uninstall unless Android's backup restores it).
  This stands in the release notes template and in the README.
- Only one of the two can be installed on a device at a time.
- The watch app finds the phone app over the Wearable Data Layer only when both carry the same
  signature. So each GitHub release also has a **watch APK signed with the GitHub key**: **the
  GitHub phone app pairs only with the GitHub watch app, the Play phone app only with the Play
  watch app.** Do not mix them (see "Installing the watch app from GitHub").

The GitHub flavour contains no library of Google Play of its own. It still contains Play Services
Wearable (`implementation` in `main`, used by the watch bridge `app/src/main/.../wear/`); a
build that is entirely free of Google's proprietary libraries (F-Droid) would need that bridge
behind the flavour as well (open point).

## Variants and tasks

| Before | Now |
|---|---|
| `assembleDebug` / `installDebug` | `assemblePlayDebug` / `installPlayDebug` (or `…GithubDebug`); `assembleDebug` builds both |
| `bundleRelease` | `bundlePlayRelease` |
| — | `assembleGithubRelease` (unsigned without the secrets; the workflow signs it) |
| `testDebugUnitTest` | `testPlayDebugUnitTest` (or `test` for every variant) |
| `connectedDebugAndroidTest` | `connectedPlayDebugAndroidTest` |
| Build Variants: `debug` / `staging` / `release` | `playDebug` (default) / `playStaging` / `playRelease` and the same with `github` |

The UI walkthrough and the selection check (`:app:uiWalkthrough`, the run configurations in
`.run/` and `tools/ui-walkthrough.sh`) run on `playDebug` as before;
`-Pnextstop.walkthrough.store=github` runs them on `githubDebug` (run configuration
"UI walkthrough (GitHub build)"), which also screenshots the switch "Nach Updates suchen". The
watch walkthrough is unchanged (the watch app has no flavours).

## One-time setup

The GitHub release key, the Play upload, all secret names and a checklist:
[play-upload.md](play-upload.md) (on the Mac: double-click `tools/setup-release-secrets.command`).
The release `packs` (station packs) must be marked as a **pre-release** (step in that checklist):
the app's update check reads GitHub's *latest* release, which must always be a version.

## Each release

1. `versionCode` and `versionName` raised in `app/build.gradle.kts` and `wear/build.gradle.kts`
   (watch code = 1 000 000 + phone code), changelogs
   `fastlane/metadata/android/{de-DE,en-US}/changelogs/<versionCode>.txt` (each at most 500 characters;
   German and English for Play) and `docs/release-notes-<version>.md` (English only, for GitHub).
2. Commit, then tag and push the tag (as before, [play-release.md](play-release.md), "Tag every
   Play release"): `git tag -a v0.4.0 -m "Next Stop 0.4.0"` and `git push origin v0.4.0`.
3. The workflow **Release** (`.github/workflows/release.yml`) runs on the tag:
   - **Check the version**: the tag matches `versionName` of phone and watch, the watch code is
     1 000 000 + the phone code; the tests of `tools/play_release.py` pass.
   - **GitHub release (APKs)**: builds `:app:assembleGithubRelease` and `:wear:assembleRelease`
     without built-in keys, signs both with the GitHub key, attaches `next-stop-X.Y.Z.apk`,
     `next-stop-wear-X.Y.Z.apk` and their `.sha256` to the release of the tag; if there is none
     yet, it creates a **draft** from [release-notes-template.md](release-notes-template.md).
   - **Google Play (draft)**, only with the Play secrets: see [play-upload.md](play-upload.md).
4. Open the GitHub draft, write the notes, publish it **as the latest release**.
5. In the Play Console: check the two drafts (phone and Wear OS; on the internal test unless
   `PLAY_TRACK` names another track, see [play-upload.md](play-upload.md)) and release them
   (on production: send them for review).

## Installing the watch app from GitHub

Only for people who installed the **phone app from GitHub**. Who has the phone app from Google
Play installs the watch app from Google Play on the watch; a GitHub watch app would not find a
Play phone app, and the other way round.

The watch APK cannot be installed from the watch itself; it is "sideloaded" over the watch's
developer options. Two ways:

**With a computer (ADB over Wi-Fi)**

1. On the watch: *Settings › System › About › Versions*, tap **Build number** seven times
   (developer options on). Then *Settings › Developer options*: **ADB debugging** on and
   **Wireless debugging** on (watch and computer in the same Wi-Fi). Under *Wireless debugging*
   the watch shows its IP address and port; **Pair new device** shows a pairing code and a second port.
2. On the computer, with the Android platform tools (`adb`, part of Android Studio or the
   "SDK Platform-Tools" download of Google):
   ```sh
   adb pair <ip>:<pairing-port>      # enter the pairing code
   adb connect <ip>:<port>
   adb -s <ip>:<port> install next-stop-wear-X.Y.Z.apk
   ```
3. Later versions: the same `adb install -r …`. Afterwards switch **Wireless debugging** off again
   (it also saves battery).

**Without a computer (an app on the phone)**

Several apps on Google Play install an APK on a Wear OS watch from the phone; they use the same
**Wireless debugging** of the watch (step 1 above) and pair with it by its code. Pick one you
trust; we do not recommend or test a particular one. Copy `next-stop-wear-X.Y.Z.apk` to the
phone, choose it in that app and install it on the watch. Check the SHA-256 against the
`.sha256` file of the release first if the app shows it.

Updates of a sideloaded watch app do not come by themselves: install the new watch APK of each
release the same way (the phone app's notice "Neue Version verfügbar" is the reminder).
