#!/bin/bash
# Next Stop: UI-Rundgang der Uhr-App (docs/ui-walkthrough.md, Teil "Watch") auf dem laufenden
# Wear-OS-Emulator. Doppelklick im Finder genügt; vorher den Uhr-Emulator im Device Manager von
# Android Studio starten.
#
#   Ergebnis: wear/build/ui-walkthrough/ (report.md, report.json, Screenshots, logcat.txt)
#
# Braucht kein Handy: die Daten des Handys (Favoriten, geplante Fahrt, eine Live-Fahrt) sind
# erfunden und werden der Uhr direkt gegeben. Mit Handy (gekoppelter Handy-Emulator, dessen
# Entwickler-Simulation eine Fahrt startet): tools/watch-walkthrough-paired.command.
# Nimmt nie ein echtes Gerät: der Lauf entfernt die App danach vom Emulator, mit ihren Daten.
#
# Im Terminal geht auch:  tools/watch-walkthrough.command --paired
#   ANDROID_SERIAL=emulator-5556 tools/watch-walkthrough.command
set -u
cd "$(dirname "$0")/.." || exit 1

say() { printf '%s\n' "$*"; }
fail() { say ""; say "FEHLER: $*"; say ""; say "Das Fenster kann geschlossen werden."; exit 1; }

PAIRED=""
for arg in "$@"; do
    [ "$arg" = "--paired" ] && PAIRED="-Pnextstop.wear.paired=on"
done

say "Next Stop · Rundgang der Uhr-App${PAIRED:+ (mit Handy)}"
say ""

# Gradle braucht ein JDK; das von Android Studio, wo keins gesetzt ist.
STUDIO_JDK="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
if [ -z "${JAVA_HOME:-}" ] && [ -d "$STUDIO_JDK" ]; then
    export JAVA_HOME="$STUDIO_JDK"
fi

# adb des SDK, mit dem das Projekt baut.
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ] && [ -f local.properties ]; then
    SDK=$(sed -n 's/^sdk\.dir=//p' local.properties | tail -1)
fi
[ -z "$SDK" ] && [ -d "$HOME/Library/Android/sdk" ] && SDK="$HOME/Library/Android/sdk"
ADB="$SDK/platform-tools/adb"
[ -x "$ADB" ] || ADB=adb
command -v "$ADB" >/dev/null 2>&1 || [ -x "$ADB" ] || fail "adb nicht gefunden. Android Studio einmal öffnen (es legt das SDK an) und noch einmal starten."

# Ob ein Gerät ein laufender Wear-OS-Emulator ist: nur "emulator-…" (nie ein Handy oder eine Uhr am
# Kabel), mit "watch" in ro.build.characteristics. Der Lauf installiert die Uhr-App auf dieses Gerät
# und entfernt sie danach mit ihren Daten; die Handy-App hat dieselbe App-ID.
is_watch_emulator() {
    case "$1" in emulator-*) ;; *) return 1 ;; esac
    case "$("$ADB" -s "$1" shell getprop ro.build.characteristics 2>/dev/null | tr -d '\r')" in
        *watch*) return 0 ;;
    esac
    return 1
}

# Ein vorgegebenes ANDROID_SERIAL muss ein Uhr-Emulator sein; sonst der erste laufende Uhr-Emulator.
if [ -n "${ANDROID_SERIAL:-}" ]; then
    is_watch_emulator "$ANDROID_SERIAL" || fail "ANDROID_SERIAL=$ANDROID_SERIAL ist kein laufender Wear-OS-Emulator. Ohne ANDROID_SERIAL starten: dann wird der Uhr-Emulator selbst gesucht."
else
    for serial in $("$ADB" devices | awk '$2 == "device" && $1 ~ /^emulator-/ { print $1 }'); do
        if is_watch_emulator "$serial"; then
            ANDROID_SERIAL=$serial
            break
        fi
    done
fi
[ -n "${ANDROID_SERIAL:-}" ] || fail "Kein laufender Wear-OS-Emulator. Im Device Manager von Android Studio die Uhr starten (docs/ui-walkthrough.md, Teil Watch) und noch einmal doppelklicken."
export ANDROID_SERIAL
say "Uhr: $ANDROID_SERIAL"
say "Ein erster Lauf baut die App und dauert ein paar Minuten; der Rundgang selbst etwa vier."
say ""

status=0
./gradlew :wear:uiWalkthrough $PAIRED || status=$?
RESULT="$(pwd)/wear/build/ui-walkthrough"
say ""
say "Ergebnis: $RESULT (report.md, Screenshots)"
[ -d "$RESULT" ] && command -v open >/dev/null 2>&1 && open "$RESULT"
[ $status -eq 0 ] || say "Der Lauf endete mit einem Fehler (siehe oben und logcat.txt im Ergebnis)."
say ""
say "Das Fenster kann geschlossen werden."
exit $status
