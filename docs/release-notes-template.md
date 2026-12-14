<!--
  The text of a GitHub release (used by .github/workflows/release.yml for the draft it creates;
  {{VERSION}} becomes the version, {{CHANGES}} the text of docs/release-notes-<version>.md, or a
  placeholder to write). Check the text and the checksum, publish as the latest release.
-->
## Next Stop {{VERSION}}

{{CHANGES}}

### Installieren / Install

- **Google Play:** Updates kommen über Play. / Updates come through Play.
- **APK von GitHub / APK from GitHub:** `next-stop-{{VERSION}}.apk` unten herunterladen und
  installieren; die Prüfsumme steht in `next-stop-{{VERSION}}.apk.sha256`
  (`sha256sum -c next-stop-{{VERSION}}.apk.sha256`). / Download `next-stop-{{VERSION}}.apk` below
  and install it; its checksum is in `next-stop-{{VERSION}}.apk.sha256`.
- **Uhr (Wear OS) / Watch:** `next-stop-wear-{{VERSION}}.apk` gehört zur Handy-App von GitHub und
  wird über das kabellose Debugging der Uhr installiert (Anleitung: docs/github-release.md,
  „Installing the watch app from GitHub“). / `next-stop-wear-{{VERSION}}.apk` belongs to the phone
  app from GitHub; install it over the watch's wireless debugging (guide in docs/github-release.md).

> **Handy und Uhr aus derselben Quelle:** Die Handy-App von GitHub verbindet sich nur mit der
> Uhr-App von GitHub, die von Google Play nur mit der von Google Play. / **Phone and watch from
> the same source:** the phone app from GitHub pairs only with the watch app from GitHub, the one
> from Google Play only with the one from Google Play.

> **Wechsel zwischen Play und GitHub:** Die beiden Versionen sind unterschiedlich signiert.
> Android installiert die eine nicht über die andere: erst die App deinstallieren, dann die
> andere installieren. Einstellungen und Favoriten gehen dabei verloren, wenn die
> Android-Sicherung sie nicht zurückbringt.
>
> **Switching between Play and GitHub:** the two builds are signed differently. Android does not
> install one over the other: uninstall the app first, then install the other one. Settings and
> favourites are lost unless Android's backup restores them.

Die APK von GitHub sucht einmal am Tag nach einer neuen Version (abschaltbar unter
Einstellungen › Über Next Stop › „Nach Updates suchen“) und öffnet dann nur diese Seite; sie lädt
nichts selbst herunter. / The APK from GitHub looks for a new version once a day (can be switched
off in Settings › About Next Stop › "Check for updates") and then only opens this page; it never
downloads anything by itself.

Quellcode dieser Version / Source of this version: Tag `v{{VERSION}}` (GPL-3.0).
