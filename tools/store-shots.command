#!/bin/bash
# Next Stop: die Bilder für den Play Store und die Website (docs/store-shots.md). Doppelklick im
# Finder genügt. Startet den Handy-Emulator "Medium Phone" und den Uhr-Emulator "Wear OS Small Round"
# aus dem Device Manager, falls sie nicht laufen, und nimmt auf beiden die Bilder auf, mit
# Beispieldaten (keine eigenen Orte), auf Deutsch und Englisch, hell und dunkel.
#
#   Ergebnis: fastlane/metadata/android/<Sprache>/images/phoneScreenshots-raw/ und …/wearScreenshots-raw/
#             (nicht im Git), dazu app/build/outputs/store-shots und wear/build/outputs/store-shots
#
# Im Terminal geht auch:  tools/store-shots.command --phone   (nur Handy)   --watch   (nur Uhr)
set -u
cd "$(dirname "$0")/.." || exit 1

say() { printf '%s\n' "$*"; }
fail() { say ""; say "FEHLER: $*"; say ""; say "Das Fenster kann geschlossen werden."; exit 1; }

DO_PHONE=1
DO_WATCH=1
for arg in "$@"; do
    case "$arg" in
        --phone) DO_WATCH=0 ;;
        --watch) DO_PHONE=0 ;;
    esac
done

PHONE_AVD="${NEXTSTOP_PHONE_AVD:-Medium_Phone}"
WATCH_AVD="${NEXTSTOP_WATCH_AVD:-Wear_OS_Small_Round}"
# Öffentlicher Ort für den Standort der Bilder: Alexanderplatz.
DEMO_LON="13.4132"
DEMO_LAT="52.5219"

say "Next Stop · Bilder für Store und Website"
say ""

STUDIO_JDK="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
if [ -z "${JAVA_HOME:-}" ] && [ -d "$STUDIO_JDK" ]; then
    export JAVA_HOME="$STUDIO_JDK"
fi

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ] && [ -f local.properties ]; then
    SDK=$(sed -n 's/^sdk\.dir=//p' local.properties | tail -1)
fi
[ -z "$SDK" ] && [ -d "$HOME/Library/Android/sdk" ] && SDK="$HOME/Library/Android/sdk"
ADB="$SDK/platform-tools/adb"
EMULATOR="$SDK/emulator/emulator"
[ -x "$ADB" ] || fail "adb nicht gefunden. Android Studio einmal öffnen (es legt das SDK an) und noch einmal starten."

is_watch() { "$ADB" -s "$1" shell getprop ro.build.characteristics 2>/dev/null | tr -d '\r' | grep -q watch; }

# Der laufende Emulator der Art (phone/watch); sonst leer.
running() {
    for serial in $("$ADB" devices | awk '$2 == "device" && $1 ~ /^emulator-/ { print $1 }'); do
        if [ "$1" = watch ]; then is_watch "$serial" && { echo "$serial"; return; }; else is_watch "$serial" || { echo "$serial"; return; }; fi
    done
}

# Startet das AVD [name] und wartet, bis ein Emulator der Art [kind] bereit ist.
boot() {
    local kind="$1" avd="$2" serial
    serial=$(running "$kind")
    if [ -n "$serial" ]; then echo "$serial"; return; fi
    [ -x "$EMULATOR" ] || return 1
    "$EMULATOR" -list-avds | grep -qx "$avd" || avd=$("$EMULATOR" -list-avds | grep -i "$( [ "$kind" = watch ] && echo wear || echo phone )" | head -1)
    [ -n "$avd" ] || return 1
    say "Starte Emulator $avd …" >&2
    nohup "$EMULATOR" -avd "$avd" -no-snapshot-save > /dev/null 2>&1 &
    for _ in $(seq 1 90); do
        sleep 4
        serial=$(running "$kind")
        if [ -n "$serial" ] && [ "$("$ADB" -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
            sleep 6
            echo "$serial"
            return
        fi
    done
    return 1
}

copy_raw() {
    local from="$1" sub="$2"
    for localeDir in "$from"/*/; do
        [ -d "$localeDir" ] || continue
        local locale; locale=$(basename "$localeDir")
        local target="fastlane/metadata/android/$locale/images/$sub"
        rm -rf "$target"; mkdir -p "$target"
        find "$localeDir" -name '*.png' | while read -r f; do
            local theme; theme=$(basename "$(dirname "$f")")
            cp "$f" "$target/$theme-$(basename "$f")"
        done
        say "  $target"
    done
}

status=0
if [ "$DO_PHONE" = 1 ]; then
    PHONE=$(boot phone "$PHONE_AVD") || fail "Kein Handy-Emulator. Im Device Manager \"Medium Phone\" starten und noch einmal doppelklicken."
    say "Handy: $PHONE"
    "$ADB" -s "$PHONE" emu geo fix "$DEMO_LON" "$DEMO_LAT" > /dev/null 2>&1
    ANDROID_SERIAL="$PHONE" ./gradlew :app:storeShots || status=$?
    copy_raw app/build/outputs/store-shots phoneScreenshots-raw
fi
if [ "$DO_WATCH" = 1 ]; then
    WATCH=$(boot watch "$WATCH_AVD") || fail "Kein Uhr-Emulator. Im Device Manager \"Wear OS Small Round\" starten und noch einmal doppelklicken."
    say "Uhr: $WATCH"
    ANDROID_SERIAL="$WATCH" ./gradlew :wear:storeShots || status=$?
    copy_raw wear/build/outputs/store-shots wearScreenshots-raw
fi
say ""
if [ "$status" = 0 ]; then say "Fertig. Claude Bescheid sagen."; else say "Mit Fehlern fertig (siehe oben). Claude Bescheid sagen."; fi
exit $status
