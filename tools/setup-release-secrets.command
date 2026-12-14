#!/bin/bash
# Next Stop: richtet die Schlüssel und GitHub-Secrets für den Release-Workflow ein
# (.github/workflows/release.yml, Anleitung: docs/play-upload.md). Doppelklick im Finder.
#
# - Legt den GitHub-Release-Schlüssel (für die APKs auf GitHub) mit keytool an, in einem Ordner
#   AUSSERHALB des Repositorys (Standard: ~/NextStop-Schluessel), falls es ihn dort noch nicht gibt.
# - Setzt die Secrets nur mit "gh secret set", nur wenn gh installiert und angemeldet ist, und
#   fragt vor jedem einzelnen. Ohne gh zeigt es, was wo einzutragen ist.
# - Bietet an, die Repository-Variable PLAY_TRACK=internal zu setzen (fragt vorher).
# - Passwörter werden verdeckt eingegeben, nie angezeigt, nie in eine Datei geschrieben und nur
#   über die Standardeingabe an gh gegeben (nicht als Argument, also nicht in der Prozessliste).
set -u
set +x
umask 077
REPO="jnbp/next-stop"
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"

cleanup() {
    unset GH_STORE_PASS GH_KEY_PASS PLAY_STORE_PASS PLAY_KEY_PASS value
}
trap cleanup EXIT

say() { printf '\n%s\n' "$*"; }
ask_yes() {
    local answer
    # Von der Tastatur, nicht aus einer Pipe (set_secret bekommt den Wert über die Standardeingabe).
    read -r -p "$1 [j/N] " answer < /dev/tty
    [[ "$answer" =~ ^[jJyY]$ ]]
}
read_secret() {
    # read_secret <prompt> <variable>: verdeckt, zweimal zur Kontrolle.
    local a b
    while true; do
        read -r -s -p "$1: " a < /dev/tty; echo
        read -r -s -p "$1 (wiederholen): " b < /dev/tty; echo
        if [ -n "$a" ] && [ "$a" = "$b" ]; then printf -v "$2" '%s' "$a"; return; fi
        echo "Leer oder nicht gleich, bitte noch einmal."
    done
}
inside_repo() {
    # 0, wenn der Ordner $1 im Repository liegt (dort darf kein Schlüssel hin).
    local real
    real="$(cd "$1" 2>/dev/null && pwd -P)" || return 1
    case "$real/" in "$(cd "$ROOT" && pwd -P)/"*) return 0 ;; esac
    return 1
}

# keytool: eines, das wirklich läuft. macOS hat unter /usr/bin einen Platzhalter, der ohne
# installiertes Java scheitert; dann das von Android Studio (JetBrains Runtime) nehmen.
KEYTOOL=""
for k in "$(command -v keytool || true)" \
         "/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool" \
         "$HOME/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool" \
         /Applications/Android\ Studio*.app/Contents/jbr/Contents/Home/bin/keytool; do
    if [ -n "$k" ] && [ -x "$k" ] && "$k" -help > /dev/null 2>&1; then KEYTOOL="$k"; break; fi
done
if [ -z "$KEYTOOL" ]; then
    echo "keytool nicht gefunden. Android Studio installieren (es bringt keytool mit) und neu starten."
    read -r -p "Enter zum Schließen. " _; exit 1
fi

GH_OK=0
if command -v gh > /dev/null 2>&1 && gh auth status > /dev/null 2>&1; then
    GH_OK=1
    echo "gh ist angemeldet: Secrets können direkt in $REPO gesetzt werden (vor jedem wird gefragt)."
else
    echo "gh ist nicht installiert oder nicht angemeldet: Secrets bitte von Hand eintragen"
    echo "(GitHub › $REPO › Settings › Secrets and variables › Actions › New repository secret)."
fi

set_secret() {
    # set_secret <NAME> <Beschreibung>; der Wert kommt über die Standardeingabe.
    if [ "$GH_OK" = 1 ] && ask_yes "Secret $1 ($2) jetzt in $REPO setzen?"; then
        if gh secret set "$1" --repo "$REPO" > /dev/null; then echo "  $1 gesetzt."; else echo "  $1: gh meldet einen Fehler."; fi
    else
        cat > /dev/null
        echo "  $1 nicht gesetzt (von Hand eintragen, siehe docs/play-upload.md)."
    fi
}

say "== Teil 1: GitHub-Release-Schlüssel (signiert die APKs von Handy und Uhr auf GitHub) =="
read -r -p "Ordner für die Schlüssel, außerhalb des Repositorys [$HOME/NextStop-Schluessel]: " KEYDIR
KEYDIR="${KEYDIR:-$HOME/NextStop-Schluessel}"
KEYDIR="${KEYDIR/#\~/$HOME}"
KEYDIR_NEW=0; [ -d "$KEYDIR" ] || KEYDIR_NEW=1
mkdir -p "$KEYDIR"
if inside_repo "$KEYDIR"; then
    # Den eben angelegten leeren Ordner wieder entfernen.
    [ "$KEYDIR_NEW" = 1 ] && rmdir "$KEYDIR" 2>/dev/null
    echo "Der Ordner liegt im Repository. Abgebrochen: Schlüssel gehören nie ins Repository."
    read -r -p "Enter zum Schließen. " _; exit 1
fi
GH_KS="$KEYDIR/next-stop-github.jks"
GH_ALIAS="nextstop-github"
if [ -f "$GH_KS" ]; then
    echo "Es gibt schon $GH_KS: der wird verwendet (nie überschreiben, sonst lassen sich installierte APKs nicht mehr aktualisieren)."
    read -r -p "Alias des Schlüssels [$GH_ALIAS]: " a; GH_ALIAS="${a:-$GH_ALIAS}"
    read_secret "Passwort des Keystores" GH_STORE_PASS
    read_secret "Passwort des Schlüssels (oft dasselbe)" GH_KEY_PASS
    export GH_STORE_PASS
    if ! "$KEYTOOL" -list -keystore "$GH_KS" -alias "$GH_ALIAS" -storepass:env GH_STORE_PASS > /dev/null 2>&1; then
        echo "Keystore, Alias oder Passwort passen nicht zusammen. Abgebrochen."; read -r -p "Enter zum Schließen. " _; exit 1
    fi
else
    if ask_yes "Neuen GitHub-Release-Schlüssel in $GH_KS anlegen?"; then
        read_secret "Neues Passwort (mindestens 6 Zeichen; im Passwort-Manager notieren)" GH_STORE_PASS
        GH_KEY_PASS="$GH_STORE_PASS"
        export GH_STORE_PASS GH_KEY_PASS
        "$KEYTOOL" -genkeypair -keystore "$GH_KS" -storetype PKCS12 -alias "$GH_ALIAS" -keyalg RSA -keysize 4096 \
            -validity 10000 -dname "CN=Next Stop GitHub release" -storepass:env GH_STORE_PASS -keypass:env GH_KEY_PASS \
            || { echo "keytool ist gescheitert."; read -r -p "Enter zum Schließen. " _; exit 1; }
        echo "Angelegt. Sichere $GH_KS und das Passwort an zwei Orten: geht er verloren, lassen sich"
        echo "installierte GitHub-Versionen nicht mehr aktualisieren."
    else
        echo "Übersprungen."; GH_KS=""
    fi
fi
if [ -n "$GH_KS" ]; then
    export GH_STORE_PASS
    echo; echo "SHA-256 des Zertifikats (öffentlich, für README/Release-Notes):"
    "$KEYTOOL" -list -v -keystore "$GH_KS" -alias "$GH_ALIAS" -storepass:env GH_STORE_PASS 2>/dev/null | grep -i "SHA256:" | head -1
    if [ "$GH_OK" != 1 ] && ask_yes "Base64 des Keystores für das Secret KEYSTORE_BASE64 in die Zwischenablage kopieren?"; then
        base64 < "$GH_KS" | tr -d '\n' | pbcopy && echo "  In der Zwischenablage (danach etwas anderes kopieren)."
    fi
    base64 < "$GH_KS" | tr -d '\n' | set_secret KEYSTORE_BASE64 "der Keystore als Base64"
    printf '%s' "$GH_STORE_PASS" | set_secret KEYSTORE_PASSWORD "Passwort des Keystores"
    printf '%s' "$GH_ALIAS" | set_secret KEY_ALIAS "Alias, hier $GH_ALIAS"
    printf '%s' "$GH_KEY_PASS" | set_secret KEY_PASSWORD "Passwort des Schlüssels"
fi

say "== Teil 2: Google Play (Upload-Schlüssel und Dienstkonto) =="
if ask_yes "Die Play-Secrets jetzt einrichten? (Upload-Keystore aus Android Studio und JSON-Schlüssel des Dienstkontos nötig, siehe docs/play-upload.md)"; then
    read -r -p "Pfad zum Upload-Keystore (.jks): " PLAY_KS; PLAY_KS="${PLAY_KS/#\~/$HOME}"
    if [ ! -f "$PLAY_KS" ]; then echo "Nicht gefunden: $PLAY_KS"; read -r -p "Enter zum Schließen. " _; exit 1; fi
    read -r -p "Alias des Upload-Schlüssels [upload]: " PLAY_ALIAS; PLAY_ALIAS="${PLAY_ALIAS:-upload}"
    read_secret "Passwort des Upload-Keystores" PLAY_STORE_PASS
    read_secret "Passwort des Upload-Schlüssels (oft dasselbe)" PLAY_KEY_PASS
    export PLAY_STORE_PASS
    if ! "$KEYTOOL" -list -keystore "$PLAY_KS" -alias "$PLAY_ALIAS" -storepass:env PLAY_STORE_PASS > /dev/null 2>&1; then
        echo "Keystore, Alias oder Passwort passen nicht zusammen. Abgebrochen."; read -r -p "Enter zum Schließen. " _; exit 1
    fi
    base64 < "$PLAY_KS" | tr -d '\n' | set_secret PLAY_UPLOAD_KEYSTORE_BASE64 "Upload-Keystore als Base64"
    printf '%s' "$PLAY_STORE_PASS" | set_secret PLAY_UPLOAD_KEYSTORE_PASSWORD "Passwort des Upload-Keystores"
    printf '%s' "$PLAY_ALIAS" | set_secret PLAY_UPLOAD_KEY_ALIAS "Alias, hier $PLAY_ALIAS"
    printf '%s' "$PLAY_KEY_PASS" | set_secret PLAY_UPLOAD_KEY_PASSWORD "Passwort des Upload-Schlüssels"
    read -r -p "Pfad zur JSON-Datei des Dienstkontos (leer: überspringen): " SA; SA="${SA/#\~/$HOME}"
    if [ -n "$SA" ] && [ -f "$SA" ]; then
        if python3 -c 'import json,sys; d=json.load(open(sys.argv[1])); sys.exit(0 if d.get("type")=="service_account" and d.get("private_key") else 1)' "$SA" 2>/dev/null; then
            set_secret PLAY_SERVICE_ACCOUNT_JSON "JSON-Schlüssel des Dienstkontos" < "$SA"
            echo "Tipp: Die JSON-Datei danach außerhalb von Downloads sicher ablegen oder löschen."
        else
            echo "Das ist kein JSON-Schlüssel eines Dienstkontos. Übersprungen."
        fi
    fi
fi

say "== Teil 3: Play-Track (Repository-Variable PLAY_TRACK, kein Secret) =="
echo "Ohne die Variable lädt der Workflow die Entwürfe in den internen Test (Handy: internal,"
echo "Uhr: wear:internal). Später, wenn Play die Produktion freigegeben hat: PLAY_TRACK=production"
echo "(docs/play-upload.md, \"Switch the track\")."
if [ "$GH_OK" = 1 ]; then
    CURRENT_TRACK="$(gh variable list --repo "$REPO" 2>/dev/null | awk '$1 == "PLAY_TRACK" { print $2 }')"
    echo "Jetzt gesetzt: ${CURRENT_TRACK:-nichts (also internal)}"
    if [ "$CURRENT_TRACK" != "internal" ] && ask_yes "PLAY_TRACK=internal in $REPO setzen?"; then
        if gh variable set PLAY_TRACK --body internal --repo "$REPO" > /dev/null; then echo "  PLAY_TRACK=internal gesetzt."; else echo "  PLAY_TRACK: gh meldet einen Fehler."; fi
    fi
else
    echo "Von Hand: GitHub › $REPO › Settings › Secrets and variables › Actions › Variables."
fi

say "Fertig. Nichts davon liegt im Repository. Offene Schritte: docs/play-upload.md, Checkliste."
read -r -p "Enter zum Schließen. " _
