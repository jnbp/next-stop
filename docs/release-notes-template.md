<!--
  The text of a GitHub release (used by .github/workflows/release.yml for the draft it creates;
  {{VERSION}} becomes the version, {{CHANGES}} the text of docs/release-notes-<version>.md, or a
  placeholder to write). GitHub releases are in English only; German release notes go to Google
  Play (fastlane/metadata/android/de-DE/changelogs). Check the text and the checksum, publish as
  the latest release.
-->
## Next Stop {{VERSION}}

{{CHANGES}}

### Install

- **Google Play:** updates come through Play.
- **APK from GitHub:** download `next-stop-{{VERSION}}.apk` below and install it; its checksum is
  in `next-stop-{{VERSION}}.apk.sha256` (`sha256sum -c next-stop-{{VERSION}}.apk.sha256`).
- **Watch (Wear OS):** `next-stop-wear-{{VERSION}}.apk` belongs to the phone app from GitHub;
  install it over the watch's wireless debugging (guide in docs/github-release.md, "Installing
  the watch app from GitHub").

> **Phone and watch from the same source:** the phone app from GitHub pairs only with the watch
> app from GitHub, the one from Google Play only with the one from Google Play.

> **Switching between Play and GitHub:** the two builds are signed differently. Android does not
> install one over the other: uninstall the app first, then install the other one. Settings and
> favourites are lost unless Android's backup restores them.

The APK from GitHub looks for a new version once a day (can be switched off in Settings › About
Next Stop › "Check for updates") and then only opens this page; it never downloads anything by
itself.

Source of this version: tag `v{{VERSION}}` (GPL-3.0).
