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
#                         tools/store-shots.command --regions (nur das Bild der Regionen nachholen, ein paar Minuten)
#                         tools/store-shots.command --extras  (Regionen und Abkürzungs-Alarm nachholen)
#                         tools/store-shots.command --features (Liste, Optionen, Sonnenseite, Einsteigen, Wegekarte, Abkürzung nachholen)
#                         tools/store-shots.command --watch-map (nur das Kartenbild der Uhr, ein paar Minuten)
#                         tools/store-shots.command --watch-play (Startseite mit Station, gescrollt, Karte und Haltestelle der Uhr)
#                         tools/store-shots.command --pass=en-US:dark --pass=en-US:light  (nur diese Durchgänge)
set -u
cd "$(dirname "$0")/.." || exit 1

say() { printf '%s\n' "$*"; }
fail() { say ""; say "FEHLER: $*"; say ""; say "Das Fenster kann geschlossen werden."; exit 1; }

DO_PHONE=1
DO_WATCH=1
ONLY=""
WATCH_ONLY=""
PASSES=""
for arg in "$@"; do
    case "$arg" in
        --phone) DO_WATCH=0 ;;
        --watch) DO_PHONE=0 ;;
        --watch-map) DO_PHONE=0; WATCH_ONLY="map" ;;
        --watch-play) DO_PHONE=0; WATCH_ONLY="start-station,start-scrolled,map" ;;
        --regions) DO_WATCH=0; ONLY="regions" ;;
        --extras) DO_WATCH=0; ONLY="regions,shortcut" ;;
        --features) DO_WATCH=0; ONLY="features,shortcut" ;;
        --pass=*) DO_WATCH=0; PASSES="$PASSES ${arg#--pass=}" ;;
    esac
done

PHONE_AVD="${NEXTSTOP_PHONE_AVD:-Medium_Phone}"
WATCH_AVD="${NEXTSTOP_WATCH_AVD:-Wear_OS_Small_Round}"
# Öffentlicher Ort für den Standort der Bilder: Alexanderplatz.
DEMO_LON="13.411267"
DEMO_LAT="52.521512"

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
        mkdir -p "$target"
        find "$localeDir" -name '*.png' | while read -r f; do
            local theme; theme=$(basename "$(dirname "$f")")
            cp "$f" "$target/$theme-$(basename "$f")"
        done
    done
}

status=0
if [ "$DO_PHONE" = 1 ]; then
    PHONE=$(boot phone "$PHONE_AVD") || fail "Kein Handy-Emulator. Im Device Manager \"Medium Phone\" starten und noch einmal doppelklicken."
    say "Handy: $PHONE"
    "$ADB" -s "$PHONE" emu geo fix "$DEMO_LON" "$DEMO_LAT" > /dev/null 2>&1
    # rv177: one pass (language and look) per run of the test, each in a fresh process: a run of all
    # four in one process ended in a crash of the map renderer after 35 minutes. A whole run starts
    # from empty folders; a run of single pictures (--regions, --extras) keeps the others.
    # --pass=en-US:dark (more than once): only those passes, the other pictures stay.
    if [ -n "$PASSES" ]; then
        LIST="$PASSES"
    elif [ -z "$ONLY" ]; then
        rm -rf fastlane/metadata/android/*/images/phoneScreenshots-raw
        LIST="de-DE:light de-DE:dark en-US:light en-US:dark"
    elif [[ "$ONLY" == *features* ]]; then
        # rv180: list and boarding go on dark pictures, options, sun side and walk map on light ones.
        LIST="de-DE:light de-DE:dark en-US:light en-US:dark"
    else
        LIST="de-DE:dark en-US:dark"
    fi
    for pass in $LIST; do
        locale="${pass%%:*}"; theme="${pass##*:}"
        {
            say ""
            say "Durchgang $locale $theme …"
            args=(-Pnextstop.store.locales="$locale" -Pnextstop.store.themes="$theme")
            [ -n "$ONLY" ] && args+=(-Pnextstop.store.only="$ONLY")
            ANDROID_SERIAL="$PHONE" ./gradlew :app:storeShots "${args[@]}" || { status=1; say "Durchgang $locale $theme mit Fehler, weiter mit dem nächsten."; }
            copy_raw app/build/outputs/store-shots phoneScreenshots-raw
        }
    done
    say "  fastlane/metadata/android/*/images/phoneScreenshots-raw"
fi
if [ "$DO_WATCH" = 1 ]; then
    WATCH=$(boot watch "$WATCH_AVD") || fail "Kein Uhr-Emulator. Im Device Manager \"Wear OS Small Round\" starten und noch einmal doppelklicken."
    say "Uhr: $WATCH"
    # rv185: the watch at the same public place as the phone (the map needs a position). The
    # emulator takes a fix only now and then, so it is given again while the run goes on.
    "$ADB" -s "$WATCH" emu geo fix "$DEMO_LON" "$DEMO_LAT" > /dev/null 2>&1
    ( for _ in $(seq 1 120); do sleep 5; "$ADB" -s "$WATCH" emu geo fix "$DEMO_LON" "$DEMO_LAT" > /dev/null 2>&1 || break; done ) &
    GEO_PID=$!
    wargs=()
    if [ -n "$WATCH_ONLY" ]; then
        wargs+=(-Pnextstop.store.only="$WATCH_ONLY")
    else
        rm -rf fastlane/metadata/android/*/images/wearScreenshots-raw
    fi
    ANDROID_SERIAL="$WATCH" ./gradlew :wear:storeShots ${wargs[@]+"${wargs[@]}"} || status=$?
    kill "$GEO_PID" > /dev/null 2>&1
    copy_raw wear/build/outputs/store-shots wearScreenshots-raw
    say "  fastlane/metadata/android/*/images/wearScreenshots-raw"
fi
say ""
if [ "$status" = 0 ]; then say "Fertig. Claude Bescheid sagen."; else say "Mit Fehlern fertig (siehe oben). Claude Bescheid sagen."; fi
exit $status
