# Automatic upload to Google Play (and the GitHub release key)

The workflow **Release** (`.github/workflows/release.yml`) runs when a version tag `vX.Y.Z` is
pushed. Its job **Google Play (draft)** builds the phone bundle (flavour `play`) and the watch
bundle, signs both with the **upload key**, and uploads them to Google Play as a **draft**:

- phone bundle → track `internal` (internal test, status *draft*),
- watch bundle → the Wear OS internal test `wear:internal` of the same app (status *draft*),
- a version code already on Play is this release's own bundle from an earlier run (the phone went
  up, the watch failed): that upload is skipped with a warning and the other one runs, so pushing
  the tag again finishes a half-done release; both codes on Play already stop the job,
- another track (later: production) only through the repository variable `PLAY_TRACK`
  ("Switch the track" below),
- release notes German and English from `fastlane/metadata/android/{de-DE,en-US}/changelogs/<versionCode>.txt`
  (at most 500 characters each, no names of transit operators; the job fails before building
  when a file is missing),
- before anything is built it asks Play which version codes are used and **fails early** when
  the phone's or the watch's version code was used before or is not above the highest one Play
  has of that device (phone codes below 1 000 000, watch codes from 1 000 000 on;
  `tools/play_release.py`).

**Nothing goes live by itself.** A draft is not rolled out and not sent for review: in the Play
Console you open the release, check it and press **„Zur Überprüfung senden“** (*Send for
review*) yourself. The job runs only when all five Play secrets exist; without them it is
skipped and the GitHub job (APKs on GitHub) runs as before.

Part A sets up Google Play once, part B the GitHub release key, part C the secrets. Shortcut
for parts B and C on the Mac: double-click `tools/setup-release-secrets.command` (it asks before
every step, keeps the keys in a folder outside the repository and sets the secrets with `gh`
if it is installed and signed in).

Labels below are the German ones of the Play Console and Google Cloud console, with the English
ones in brackets; Google renames them now and then, so look for the closest match.

## A. Google Play: a service account that may upload

1. **Google Cloud project.** One project for **all** your Android apps is enough (recommended:
   one place, one API switch, one service account). If you already have one (for example
   „Play Releases“), select it and go on with step 2 (or skip to step 5 if its service account
   exists). Otherwise: open <https://console.cloud.google.com/> with the Google account of the
   Play developer account › top bar › project picker › **„Neues Projekt“** (*New project*),
   a name that is not tied to one app, e.g. `Play Releases` › **„Erstellen“** (*Create*).
2. **Enable the API.** **„APIs & Dienste“ › „Bibliothek“** (*APIs & Services › Library*) › search
   **Google Play Android Developer API** › **„Aktivieren“** (*Enable*).
3. **Service account.** **„IAM und Verwaltung“ › „Dienstkonten“** (*IAM & Admin › Service
   accounts*) › **„Dienstkonto erstellen“** (*Create service account*): name e.g. `play-publisher`
   (one for all apps; each app gets its own permissions in step 5)
   › **„Erstellen und fortfahren“** › skip the optional role steps › **„Fertig“** (*Done*).
   It gets **no** role in Google Cloud; its rights come from the Play Console (step 5).
   Copy its e-mail address (`play-publisher@<project>.iam.gserviceaccount.com`).
4. **JSON key.** Open the service account › tab **„Schlüssel“** (*Keys*) › **„Schlüssel
   hinzufügen“ › „Neuen Schlüssel erstellen“** (*Add key › Create new key*) › **JSON** ›
   **„Erstellen“**. The file downloads once; keep it like a password (it goes into the secret
   `PLAY_SERVICE_ACCOUNT_JSON`, then delete it from *Downloads* or move it to a safe place).
   If Google refuses with an organisation policy (*iam.disableServiceAccountKeyCreation*), the
   account belongs to an organisation that forbids keys; a personal Google account has none.
5. **Invite it in the Play Console.** <https://play.google.com/console> › **„Nutzer und
   Berechtigungen“** (*Users and permissions*) › **„Neue Nutzer einladen“** (*Invite new users*)
   › e-mail address of the service account › tab **„App-Berechtigungen“** (*App permissions*)
   › **„App hinzufügen“** (*Add app*) › Next Stop › tick only:
   - **„Apps für Test-Tracks freigeben“** (*Release apps to testing tracks*),
   - **„Für die Produktion freigeben, Geräte ausschließen und die Play App-Signatur verwenden“**
     (*Release to production, exclude devices, and use Play App Signing*) – only needed once
     drafts go to production (can be added later),
   - **„App-Informationen ansehen und Bulk-Berichte herunterladen (nur Lesezugriff)“** (*View app
     information and download bulk reports (read-only)*) – for the version-code check.
   Nothing under *Account permissions*, no financial data. Using the same service account for
   another app later: add that app in the same tab, with the same ticks.
   › **„Nutzer einladen“** (*Invite user*). It can take a few minutes until the API accepts it.
6. **Before the first automatic upload** (Play's rules, see [play-release.md](play-release.md)):
   - the app exists in the Play Console and its **first bundle was uploaded by hand** (the API
     cannot create the app); Play App Signing is on;
   - Wear OS is added as a form factor (**„Erweiterte Einstellungen“ › „Formfaktoren“**,
     *Advanced settings › Form factors*), else the upload to `wear:internal` fails;
   - the default track is the **internal test** (`internal` / `wear:internal`), because the app is not
     in production yet: a personal account needs the closed test of 12 testers over 14 days
     before production is unlocked, and a draft on `production` is refused until then.

### Switch the track

The track is the repository **variable** `PLAY_TRACK` (not a secret): GitHub › repository ›
**Settings › Secrets and variables › Actions › tab Variables › New repository variable**, name
`PLAY_TRACK`, value `internal` (internal test), `alpha` (closed test), `beta` (open test),
`production` or the name of another closed test. Without it: `internal`. The watch goes to
the matching Wear OS track; Play names these tracks `wear:` plus the track (the internal test is
`wear:internal`; Play rejected `wear:qa` when 0.4.0 went up):

| value of `PLAY_TRACK` | phone | watch |
|---|---|---|
| `internal` (or not set) | `internal` | `wear:internal` |
| `alpha` (the closed test for the 12 testers) | `alpha` | `wear:alpha` |
| `beta` | `beta` | `wear:beta` |
| `production` | `production` | `wear:production` |
| another closed test | its name | `wear:<its name>` |

A closed test of the watch must have the same name as the phone's for this (create it in the
Play Console under the Wear OS form factor). The workflow stops before anything is uploaded if
`PLAY_TRACK` is not a track name, and the upload action stops if Play does not know the track.
The status is always *draft*; there is no switch for an automatic rollout on purpose.

**Later, to production** (once Play has unlocked production for Next Stop): tick the permission
*Release to production* for the service account (step 5), then set the variable to `production`,
in the browser as above or in Terminal: `gh variable set PLAY_TRACK --body production --repo
jnbp/next-stop`. The next tag then puts its drafts on `production` and `wear:production`.
`tools/setup-release-secrets.command` offers to set `PLAY_TRACK=internal` (it asks first).

## B. The GitHub release key (APKs on GitHub)

The APKs of phone and watch on GitHub are signed with a key of their own, never the Play upload
key. Create it once, **outside the repository**:

```sh
mkdir -p ~/NextStop-Schluessel
keytool -genkeypair -keystore ~/NextStop-Schluessel/next-stop-github.jks -storetype PKCS12 \
  -alias nextstop-github -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Next Stop GitHub release"
```

(`keytool` comes with Android Studio: `/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool`.)
Keep the file and its password in two safe places: with a lost key, installed GitHub versions
can no longer be updated. Its certificate's SHA-256 (`keytool -list -v -keystore … | grep SHA256`)
is public and may go into the README so people can check an APK.

## C. The GitHub secrets

GitHub › repository › **Settings › Secrets and variables › Actions › New repository secret**:

| Secret | Content | Job |
|---|---|---|
| `KEYSTORE_BASE64` | the GitHub keystore as Base64 on one line: `base64 -i next-stop-github.jks \| tr -d '\n' \| pbcopy` | github |
| `KEYSTORE_PASSWORD` | its keystore password | github |
| `KEY_ALIAS` | `nextstop-github` | github |
| `KEY_PASSWORD` | its key password (the same as the keystore's with PKCS12) | github |
| `PLAY_UPLOAD_KEYSTORE_BASE64` | the **upload** keystore of Play as Base64 (as above) | play |
| `PLAY_UPLOAD_KEYSTORE_PASSWORD` | its keystore password | play |
| `PLAY_UPLOAD_KEY_ALIAS` | its alias (e.g. `upload`) | play |
| `PLAY_UPLOAD_KEY_PASSWORD` | its key password | play |
| `PLAY_SERVICE_ACCOUNT_JSON` | the whole JSON file of part A, step 4 | play |

Optional variable (not secret): `PLAY_TRACK` (see above; not set means `internal`). Never put any of these into a file of
the repository, an issue or a log; the workflow only ever writes the keystores into the runner's
temporary folder and removes them at the end of the step.

## Checklist

- [ ] Google Cloud project (one for all apps), Play Android Developer API enabled
- [ ] Service account created (no Cloud roles), JSON key downloaded
- [ ] Service account invited in the Play Console for Next Stop only, with the three permissions above
- [ ] First bundle uploaded by hand, Wear OS form factor added (drafts go to the internal test until `PLAY_TRACK` says otherwise)
- [ ] GitHub release key created outside the repository and backed up twice
- [ ] Nine secrets set (or `tools/setup-release-secrets.command`)
- [ ] The release `packs` (station packs) marked as **pre-release**: GitHub › Releases › `packs` ›
      *Edit* › tick **Set as a pre-release** › *Update release* (the app's update check reads the
      latest release; `packs` must never be it)
- [ ] For each release: `versionCode`/`versionName` raised in `app/` and `wear/build.gradle.kts`
      (watch = 1 000 000 + phone), changelogs `<versionCode>.txt` in `de-DE` and `en-US`, then the tag
- [ ] After the run: GitHub draft release checked and published as latest; in the Play Console
      the two drafts checked and **„Zur Überprüfung senden“** pressed
